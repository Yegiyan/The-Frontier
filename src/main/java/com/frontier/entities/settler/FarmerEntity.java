package com.frontier.entities.settler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.frontier.goals.SettlerDepositExcessItemsGoal;
import com.frontier.goals.SettlerCraftingGoal;
import com.frontier.entities.util.SettlerCraftingRequest;
import com.frontier.goals.SelfDefenseGoal;
import com.frontier.goals.farmer.FarmerState;
import com.frontier.goals.farmer.SettlerFarmingGoal;
import com.frontier.settlements.FarmPlot;
import com.frontier.settlements.Settlement;
import com.frontier.structures.Structure;
import com.frontier.structures.StructureType;

import net.minecraft.block.PlantBlock;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.HoeItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

public class FarmerEntity extends SettlerEntity
{
	private static final TrackedData<Integer> HOE_STATUS = DataTracker.registerData(FarmerEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Integer> FARMER_STATE = DataTracker.registerData(FarmerEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Boolean> FARM_NORMAL_PLOTS = DataTracker.registerData(FarmerEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
	private static final TrackedData<Boolean> FARM_CUSTOM_PLOTS = DataTracker.registerData(FarmerEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
	
	public static final Identifier[] FARMER_TEXTURES_MALE = new Identifier[] {
			Identifier.of("frontier", "textures/entity/farmer/farmer_male_0.png"),
	};

	public static final Identifier[] FARMER_TEXTURES_FEMALE = new Identifier[] {
			Identifier.of("frontier", "textures/entity/farmer/farmer_female_0.png"),
	};

	private boolean searchingForBetterHoe;
	private boolean searchingForBoneMeal;
	private boolean readingCustomData;
	private boolean waitingForFarmPlotAssignmentRestore;
	private FarmerState currentState = FarmerState.IDLE;
	private FarmerState currentFarmingActivity = FarmerState.PLANT_CROPS;
	private List<FarmPlot> assignedFarmPlots = new ArrayList<>();
	private List<BlockPos> assignedFarmlandBlocks = new ArrayList<>();
	private Set<BlockPos> assignedFarmlandBlockSet = new HashSet<>();
	private ItemStack previousFarmingMainHandStack = ItemStack.EMPTY;
	private ItemStack displayedFarmingHoeStack = ItemStack.EMPTY;
	private boolean farmingHoeDisplayActive;
	private int farmingHoeEquippedUntilAge;
	private int farmWorkInteractionStartAge = -1;
	private int pendingFarmWorkPauseTicks;

	private static final int HOE_STATUS_READY = 0;
	private static final int HOE_STATUS_MISSING = 1;
	private static final int HOE_STATUS_TOO_ADVANCED = 2;
	private static final int HOE_CHECK_INTERVAL_TICKS = 20;
	private static final int HOE_UPGRADE_CHECK_INTERVAL_TICKS = 200;
	private static final double HOE_FETCH_SPEED = 0.45D;
	
	private static final double FARM_PLOT_TRAVEL_SPEED = 0.45D;
	private static final double FARM_PLOT_ARRIVAL_DISTANCE_SQUARED = 4.0D;
	private static final double FARM_PLOT_ARRIVAL_Y_DISTANCE = 1.0D;

	private static final int WOOD_HOE_SKILL = 0;
	private static final int STONE_HOE_SKILL = 20;
	private static final int IRON_HOE_SKILL = 40;
	private static final int DIAMOND_HOE_SKILL = 60;
	private static final int NETHERITE_HOE_SKILL = 80;
	private static final int MAX_HOE_SKILL = 100;
	private static final int BONE_MEAL_SKILL = 50;
	private static final int BONE_MEAL_TARGET_COUNT_LOW = 16;
	private static final int BONE_MEAL_TARGET_COUNT_HIGH = 32;
	private static final int CROP_DEPOSIT_SOURCE_SLOTS_PER_TICK = 1;
	private static final int CROP_DEPOSIT_ITEMS_PER_TICK = 64;

	private static final Item[] HOES_BEST_TO_WORST = new Item[]
	{
		Items.NETHERITE_HOE,
		Items.DIAMOND_HOE,
		Items.IRON_HOE,
		Items.GOLDEN_HOE,
		Items.STONE_HOE,
		Items.WOODEN_HOE
	};

	private static final SettlerCraftingRequest HOE_CRAFTING_REQUEST = new SettlerCraftingRequest()
	{
		@Override
		public Item[] getOutputCandidatesBestToWorst()
		{
			return getHoeCandidatesBestToWorst();
		}

		@Override
		public boolean canUseOutput(SettlerEntity settler, Item item)
		{
			int requiredSkill = getHoeRequiredSkill(item);
			if (requiredSkill < 0 || requiredSkill > settler.getSettlerSkill())
				return false;

			if (settler instanceof FarmerEntity farmer && farmer.isSearchingForBetterHoe())
				return farmer.isBetterHoeThanInventory(item);

			return true;
		}

		@Override
		public net.minecraft.block.Block getWorkstationBlock()
		{
			return Blocks.CRAFTING_TABLE;
		}

		@Override
		public boolean tryTransferOutputFromStorage(SettlerEntity settler, ServerWorld world, BlockPos containerPos, Item item)
		{
			return settler instanceof FarmerEntity farmer && farmer.trySwapHoeFromContainer(world, containerPos, item);
		}

		@Override
		public boolean isSatisfied(SettlerEntity settler)
		{
			if (settler.shouldRestInHome())
				return true;

			if (settler instanceof FarmerEntity farmer)
			{
				if (farmer.isSearchingForBetterHoe())
					return !farmer.canUseBetterHoeThanInventory();

				return farmer.hasUsableHoe();
			}

			return SettlerCraftingRequest.super.isSatisfied(settler);
		}

		@Override
		public void afterInventoryChanged(SettlerEntity settler)
		{
			if (settler instanceof FarmerEntity farmer)
			{
				farmer.refreshHoeStatus();
				if (!farmer.canUseBetterHoeThanInventory())
					farmer.setSearchingForBetterHoe(false);
			}
		}
	};

	private static final SettlerCraftingRequest BONE_MEAL_CRAFTING_REQUEST = new SettlerCraftingRequest()
	{
		@Override
		public Item[] getOutputCandidatesBestToWorst()
		{
			return new Item[] { Items.BONE_MEAL };
		}

		@Override
		public boolean canUseOutput(SettlerEntity settler, Item item)
		{
			return item == Items.BONE_MEAL
				&& settler instanceof FarmerEntity farmer
				&& farmer.canUseBoneMeal();
		}

		@Override
		public net.minecraft.block.Block getWorkstationBlock()
		{
			return Blocks.CRAFTING_TABLE;
		}

		@Override
		public List<Structure> getStorageStructures(SettlerEntity settler)
		{
			return settler.getConstructedOwnedWarehouseTownHallStorageStructures();
		}

		@Override
		public boolean isSatisfied(SettlerEntity settler)
		{
			if (settler.shouldRestInHome())
				return true;

			if (!(settler instanceof FarmerEntity farmer))
				return true;

			return !farmer.shouldTryAcquireBoneMeal();
		}

		@Override
		public void afterInventoryChanged(SettlerEntity settler)
		{
			if (settler instanceof FarmerEntity farmer && farmer.getBoneMealCount() >= farmer.getBoneMealTargetCount())
				farmer.setSearchingForBoneMeal(false);
		}
	};

	public FarmerEntity(EntityType<? extends PathAwareEntity> entityType, World world)
	{
		super(entityType, world);
	}

	@Override
	protected void initDataTracker(DataTracker.Builder builder)
	{
		super.initDataTracker(builder);
		builder.add(HOE_STATUS, HOE_STATUS_MISSING);
		builder.add(FARMER_STATE, FarmerState.IDLE.ordinal());
		builder.add(FARM_NORMAL_PLOTS, true);
		builder.add(FARM_CUSTOM_PLOTS, true);
	}

	@Override
	protected void initGoals()
	{
		super.initGoals();
		this.goalSelector.add(1, new SelfDefenseGoal(this));
		this.goalSelector.add(2, new SettlerCraftingGoal(this, HOE_CRAFTING_REQUEST, HOE_FETCH_SPEED));
		this.goalSelector.add(3, new SettlerDepositExcessItemsGoal(this, HOE_FETCH_SPEED, FarmerEntity::isHoe, this::canUseHoe, FarmerEntity::isBetterHoe, settler ->
		{
			if (settler instanceof FarmerEntity farmer)
				farmer.refreshHoeStatus();
		}));
		this.goalSelector.add(4, new SettlerCraftingGoal(this, BONE_MEAL_CRAFTING_REQUEST, HOE_FETCH_SPEED));
		this.goalSelector.add(5, new SettlerFarmingGoal(this, FARM_PLOT_TRAVEL_SPEED));
	}
	
	@Override
	public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason spawnReason, EntityData entityData)
	{
		entityData = super.initialize(world, difficulty, spawnReason, entityData);
		refreshHoeStatus();
		refreshPassiveState();
	    return entityData;
	}

	@Override
	public Identifier[] getTextures(boolean isMale)
	{
		return isMale ? FARMER_TEXTURES_MALE : FARMER_TEXTURES_FEMALE;
	}

	@Override
	public void readCustomDataFromNbt(NbtCompound nbt)
	{
		readingCustomData = true;
		try
		{
		    super.readCustomDataFromNbt(nbt);
		}
		finally
		{
			readingCustomData = false;
		}

	    if (nbt.contains("FarmerState"))
	    {
	        try
	        {
	            String state = nbt.getString("FarmerState");
	            this.currentState = FarmerState.valueOf(state);
	            if (isPersistableFarmingActivity(this.currentState))
	            	this.currentFarmingActivity = this.currentState;
	        }
	        catch (IllegalArgumentException e)
	        {
	            this.currentState = FarmerState.IDLE;
	        }
	    }

	    if (nbt.contains("FarmerActivity"))
	    {
	        try
	        {
	            this.currentFarmingActivity = FarmerState.valueOf(nbt.getString("FarmerActivity"));
	        }
	        catch (IllegalArgumentException e)
	        {
	            this.currentFarmingActivity = FarmerState.PLANT_CROPS;
	        }
	    }

	    if (!isPersistableFarmingActivity(this.currentFarmingActivity))
	    	this.currentFarmingActivity = FarmerState.PLANT_CROPS;

	    if (nbt.contains("FarmNormalPlots"))
	    	this.dataTracker.set(FARM_NORMAL_PLOTS, nbt.getBoolean("FarmNormalPlots"));
	    if (nbt.contains("FarmCustomPlots"))
	    	this.dataTracker.set(FARM_CUSTOM_PLOTS, nbt.getBoolean("FarmCustomPlots"));

	    waitingForFarmPlotAssignmentRestore = isPersistableFarmingActivity(this.currentFarmingActivity);
	    this.dataTracker.set(FARMER_STATE, this.currentState.ordinal());
	    refreshHoeStatus();
	    clearLoadedTransientMainHandEquipment();
	    restoreFarmPlotAssignmentIfNeeded();
	}

	@Override
	public void writeCustomDataToNbt(NbtCompound nbt)
	{
	    super.writeCustomDataToNbt(nbt);
	    nbt.putString("FarmerState", this.currentState.name());
	    nbt.putString("FarmerActivity", this.currentFarmingActivity.name());
	    nbt.putBoolean("FarmNormalPlots", shouldFarmNormalPlots());
	    nbt.putBoolean("FarmCustomPlots", shouldFarmCustomPlots());
	}

	public FarmerState getState()
	{
		int stateIndex = this.dataTracker.get(FARMER_STATE);
		if (stateIndex >= 0 && stateIndex < FarmerState.values().length)
			this.currentState = FarmerState.values()[stateIndex];

	    return this.currentState;
	}

	public void setState(FarmerState state)
	{
	    if (state == null || this.currentState == state)
	    	return;

	    this.currentState = state;
	    if (isPersistableFarmingActivity(state))
	    	this.currentFarmingActivity = state;
	    this.dataTracker.set(FARMER_STATE, state.ordinal());
	    //Frontier.LOGGER.info("Farmer state changed to: " + state);
	}

	public FarmerState getFarmingActivityState()
	{
		return currentFarmingActivity;
	}

	@Override
	public boolean shouldIdleInTownHall()
	{
		if (shouldWaitForFarmPlotAssignmentRestore())
			return false;

		if (shouldWorkAtFarmPlot())
			return false;

		if (!super.shouldIdleInTownHall() || isLingeringAfterStorageInteraction())
			return false;

		if (getWorld() instanceof ServerWorld world && hasExcessInventoryItem(FarmerEntity::isHoe, this::canUseHoe, FarmerEntity::isBetterHoe) && findOwnedHouseContainerClosestToClaimedBed(world) != null)
			return false;

		if (!needsUsableHoe())
			return true;

		if (!(getWorld() instanceof ServerWorld world))
			return true;

		return !SettlerCraftingGoal.hasAvailableWork(this, HOE_CRAFTING_REQUEST, world);
	}

	@Override
	public boolean shouldIdleInHome()
	{
		if (shouldWaitForFarmPlotAssignmentRestore())
			return false;

		return !shouldWorkAtFarmPlot() && !shouldDepositCropsBeforeHome() && super.shouldIdleInHome();
	}

	@Override
	public void mobTick()
	{
		super.mobTick();
		if (!getWorld().isClient)
		{
			restoreFarmPlotAssignmentIfNeeded();
			if (shouldRunIntervalCheck(HOE_CHECK_INTERVAL_TICKS))
				refreshHoeStatus();
			if (shouldRunIntervalCheck(HOE_UPGRADE_CHECK_INTERVAL_TICKS) && getWorld() instanceof ServerWorld world)
				refreshHoeUpgradeSearch(world);
			if (shouldRunIntervalCheck(HOE_CHECK_INTERVAL_TICKS))
				refreshPassiveState();
			tickFarmingHoeEquipment();
		}
	}

	@Override
	public void setGuiViewer(java.util.UUID playerUuid)
	{
		if (!isMovementPausedForInteraction())
			farmWorkInteractionStartAge = this.age;

		super.setGuiViewer(playerUuid);
	}

	@Override
	public void clearGuiViewer()
	{
		boolean wasPausedForInteraction = isMovementPausedForInteraction();
		super.clearGuiViewer();
		if (wasPausedForInteraction && !getWorld().isClient && farmWorkInteractionStartAge >= 0)
			pendingFarmWorkPauseTicks += Math.max(0, this.age - farmWorkInteractionStartAge);

		farmWorkInteractionStartAge = -1;
	}

	private boolean shouldRunIntervalCheck(int intervalTicks)
	{
		return intervalTicks > 0 && Math.floorMod(this.age + getId(), intervalTicks) == 0;
	}

	public void equipFarmingHoe(ItemStack hoeStack, int lingerTicks)
	{
		if (hoeStack == null || hoeStack.isEmpty())
			return;

		if (!farmingHoeDisplayActive)
			previousFarmingMainHandStack = getEquippedStack(EquipmentSlot.MAINHAND).copy();

		ItemStack displayStack = hoeStack.copy();
		displayStack.setCount(1);
		displayedFarmingHoeStack = displayStack;
		farmingHoeDisplayActive = true;
		farmingHoeEquippedUntilAge = this.age + Math.max(0, lingerTicks);
		equipStack(EquipmentSlot.MAINHAND, displayStack);
	}

	public void updateDisplayedFarmingHoe(ItemStack hoeStack)
	{
		if (!farmingHoeDisplayActive)
			return;

		if (hoeStack == null || hoeStack.isEmpty())
		{
			clearFarmingHoeEquipment();
			return;
		}

		ItemStack displayStack = hoeStack.copy();
		displayStack.setCount(1);
		displayedFarmingHoeStack = displayStack;
		equipStack(EquipmentSlot.MAINHAND, displayStack);
	}

	private void tickFarmingHoeEquipment()
	{
		if (!farmingHoeDisplayActive || isEatingFood() || this.age < farmingHoeEquippedUntilAge)
			return;

		clearFarmingHoeEquipment();
	}

	public void clearFarmingHoeEquipment()
	{
		if (!farmingHoeDisplayActive)
			return;

		ItemStack equippedStack = getEquippedStack(EquipmentSlot.MAINHAND);
		if (equippedStack == displayedFarmingHoeStack || ItemStack.areEqual(equippedStack, displayedFarmingHoeStack))
			equipStack(EquipmentSlot.MAINHAND, previousFarmingMainHandStack.copy());

		previousFarmingMainHandStack = ItemStack.EMPTY;
		displayedFarmingHoeStack = ItemStack.EMPTY;
		farmingHoeDisplayActive = false;
		farmingHoeEquippedUntilAge = 0;
	}

	public void clearMissingFarmingHoeEquipment()
	{
		ItemStack equippedStack = getEquippedStack(EquipmentSlot.MAINHAND);
		if (isHoe(equippedStack.getItem()))
			equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);

		previousFarmingMainHandStack = ItemStack.EMPTY;
		displayedFarmingHoeStack = ItemStack.EMPTY;
		farmingHoeDisplayActive = false;
		farmingHoeEquippedUntilAge = 0;
	}

	private void clearLoadedTransientMainHandEquipment()
	{
		equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		setEatingFood(false);
		previousFarmingMainHandStack = ItemStack.EMPTY;
		displayedFarmingHoeStack = ItemStack.EMPTY;
		farmingHoeDisplayActive = false;
		farmingHoeEquippedUntilAge = 0;
	}

	@Override
	protected void afterNearbyItemPickedUp()
	{
		refreshHoeStatus();
	}

	@Override
	public void setSettlerSkill(int skill)
	{
		super.setSettlerSkill(skill);
		refreshHoeStatus();
	}

	@Override
	public void setStack(int slot, ItemStack stack)
	{
		super.setStack(slot, stack);
		refreshHoeStatus();
	}

	@Override
	public ItemStack removeStack(int slot, int amount)
	{
		ItemStack removedStack = super.removeStack(slot, amount);
		refreshHoeStatus();
		return removedStack;
	}

	@Override
	public ItemStack removeStack(int slot)
	{
		ItemStack removedStack = super.removeStack(slot);
		refreshHoeStatus();
		return removedStack;
	}

	@Override
	public void setClientInventory(net.minecraft.util.collection.DefaultedList<ItemStack> inventory)
	{
		super.setClientInventory(inventory);
		refreshHoeStatus();
	}

	public boolean hasUsableHoe()
	{
		return getHoeStatus() == HOE_STATUS_READY;
	}

	public boolean needsUsableHoe()
	{
		return getHoeStatus() != HOE_STATUS_READY;
	}

	public String getHoeNeedTooltip()
	{
		return getHoeStatus() == HOE_STATUS_TOO_ADVANCED
			? "Hoe requires higher farming skill"
			: "Needs a hoe";
	}

	public ItemStack getBestUsableHoeStack()
	{
		return getBestInventoryItemStack(this::canUseHoe, FarmerEntity::isBetterHoe);
	}

	public List<FarmPlot> getAssignedFarmPlots()
	{
		return Collections.unmodifiableList(assignedFarmPlots);
	}

	public void setAssignedFarmPlots(List<FarmPlot> assignedFarmPlots)
	{
		this.assignedFarmPlots = assignedFarmPlots == null ? new ArrayList<>() : new ArrayList<>(assignedFarmPlots);
		rebuildAssignedFarmlandCache();
		waitingForFarmPlotAssignmentRestore = false;
		restoreFarmWorkStateAfterAssignment();
	}

	public List<BlockPos> getAssignedFarmlandBlocks()
	{
		return Collections.unmodifiableList(assignedFarmlandBlocks);
	}

	public List<BlockPos> getEffectiveAssignedFarmlandBlocks()
	{
		int capacity = getEffectiveFarmlandCapacity();
		if (assignedFarmlandBlocks.size() <= capacity)
			return Collections.unmodifiableList(assignedFarmlandBlocks);

		return Collections.unmodifiableList(assignedFarmlandBlocks.subList(0, capacity));
	}

	public boolean hasAssignedFarmland(BlockPos farmlandPos)
	{
		return assignedFarmlandBlockSet.contains(farmlandPos);
	}

	public boolean hasFarmPlotAssignment()
	{
		return !assignedFarmPlots.isEmpty();
	}

	public boolean hasUsableFarmPlotAssignment()
	{
		return !assignedFarmlandBlocks.isEmpty();
	}

	public boolean shouldWorkAtFarmPlot()
	{
		if (isMovementPausedForInteraction() || needsUsableHoe() || !hasUsableFarmPlotAssignment())
			return false;

		return getWorld() instanceof ServerWorld world && world.isDay();
	}

	public boolean shouldDepositCropsBeforeHome()
	{
		return !isMovementPausedForInteraction()
			&& getWorld() instanceof ServerWorld world
			&& !world.isDay()
			&& hasInventoryCrops()
			&& findCropDepositContainer(world) != null;
	}

	public int consumeFarmWorkPauseTicks()
	{
		int pauseTicks = pendingFarmWorkPauseTicks;
		pendingFarmWorkPauseTicks = 0;
		return pauseTicks;
	}

	public boolean isWithinAssignedFarmPlotRange()
	{
		for (BlockPos farmlandBlock : assignedFarmlandBlocks)
			if (isWithinOneBlockOfFarmland(farmlandBlock))
				return true;

		return false;
	}

	private void rebuildAssignedFarmlandCache()
	{
		List<BlockPos> farmlandBlocks = new ArrayList<>();
		Set<BlockPos> farmlandBlockSet = new HashSet<>();

		for (FarmPlot plot : assignedFarmPlots)
		{
			if (!canFarmPlot(plot))
				continue;

			for (BlockPos farmlandBlock : plot.getFarmlandBlocks())
			{
				BlockPos immutablePos = farmlandBlock.toImmutable();
				farmlandBlocks.add(immutablePos);
				farmlandBlockSet.add(immutablePos);
			}
		}

		this.assignedFarmlandBlocks = farmlandBlocks;
		this.assignedFarmlandBlockSet = farmlandBlockSet;
	}

	public boolean canFarmPlot(FarmPlot plot)
	{
		if (plot == null)
			return false;

		return plot.isCustom() ? shouldFarmCustomPlots() : shouldFarmNormalPlots();
	}

	public boolean shouldFarmNormalPlots()
	{
		return this.dataTracker.get(FARM_NORMAL_PLOTS);
	}

	public void setFarmNormalPlots(boolean farmNormalPlots)
	{
		this.dataTracker.set(FARM_NORMAL_PLOTS, farmNormalPlots);
		rebuildAssignedFarmlandCache();
		if (!getWorld().isClient)
			refreshPassiveState();
	}

	public boolean shouldFarmCustomPlots()
	{
		return this.dataTracker.get(FARM_CUSTOM_PLOTS);
	}

	public void setFarmCustomPlots(boolean farmCustomPlots)
	{
		this.dataTracker.set(FARM_CUSTOM_PLOTS, farmCustomPlots);
		rebuildAssignedFarmlandCache();
		if (!getWorld().isClient)
			refreshPassiveState();
	}

	private void refreshHoeStatus()
	{
		if (readingCustomData)
			return;

		int status = determineHoeStatus();
		this.dataTracker.set(HOE_STATUS, status);
		if (status != HOE_STATUS_READY)
			clearMissingFarmingHoeEquipment();
	}

	private void refreshPassiveState()
	{
		if (shouldDepositCropsBeforeHome())
		{
			setState(FarmerState.DEPOSIT_CROPS);
			return;
		}

		if (shouldRestInHome())
		{
			if (getWorld() instanceof ServerWorld world && isInsideOwnedHouse(world))
				setState(FarmerState.IDLE_IN_HOME);
			else
				setState(FarmerState.GOING_HOME);
			return;
		}

		if (isFarmingWorkState() && shouldWorkAtFarmPlot())
			return;

		if ((needsUsableHoe() || isSearchingForBetterHoe()) && getWorld() instanceof ServerWorld world && SettlerCraftingGoal.hasAvailableWork(this, HOE_CRAFTING_REQUEST, world))
		{
			setState(FarmerState.GATHER_TOOLS);
			return;
		}

		if (shouldTryAcquireBoneMeal() && getWorld() instanceof ServerWorld world && SettlerCraftingGoal.hasAvailableWork(this, BONE_MEAL_CRAFTING_REQUEST, world))
		{
			setState(FarmerState.GATHER_TOOLS);
			return;
		}

		if (shouldWorkAtFarmPlot())
		{
			setState(getPassiveFarmWorkState());
			return;
		}

		if (shouldIdleInTownHall())
		{
			setState(getNavigation().isIdle() ? FarmerState.IDLE_IN_TOWNHALL : FarmerState.GOING_TO_TOWNHALL);
			return;
		}

		if (shouldIdleInHome() && getWorld() instanceof ServerWorld world && isInsideOwnedHouse(world))
		{
			setState(FarmerState.IDLE_IN_HOME);
			return;
		}

		if (shouldIdleInHome())
		{
			setState(FarmerState.GOING_HOME);
			return;
		}

		setState(FarmerState.IDLE);
	}

	private boolean isFarmingWorkState()
	{
		FarmerState state = getState();
		return state == FarmerState.GATHER_SEEDS
			|| state == FarmerState.TILL_SOIL
			|| state == FarmerState.PLANT_CROPS
			|| state == FarmerState.HARVEST_CROPS
			|| state == FarmerState.DEPOSIT_CROPS
			|| state == FarmerState.INSPECT_CROPS;
	}

	private boolean isPersistableFarmingActivity(FarmerState state)
	{
		return state == FarmerState.GATHER_SEEDS
			|| state == FarmerState.TILL_SOIL
			|| state == FarmerState.PLANT_CROPS
			|| state == FarmerState.HARVEST_CROPS
			|| state == FarmerState.INSPECT_CROPS;
	}

	private boolean shouldWaitForFarmPlotAssignmentRestore()
	{
		return waitingForFarmPlotAssignmentRestore
			&& getWorld() instanceof ServerWorld world
			&& world.isDay();
	}

	private void restoreFarmWorkStateAfterAssignment()
	{
		if (shouldWorkAtFarmPlot())
			setState(getPassiveFarmWorkState());
	}

	private void restoreFarmPlotAssignmentIfNeeded()
	{
		if (!waitingForFarmPlotAssignmentRestore || hasFarmPlotAssignment())
			return;

		Settlement settlement = getSettlement();
		if (settlement != null)
			settlement.restoreFarmerPlotAssignment(this);
	}

	private FarmerState getPassiveFarmWorkState()
	{
		if (isPersistableFarmingActivity(currentFarmingActivity))
			return currentFarmingActivity;

		return FarmerState.PLANT_CROPS;
	}

	private boolean isWithinOneBlockOfFarmland(BlockPos farmlandBlock)
	{
		Vec3d farmlandCenter = Vec3d.ofCenter(farmlandBlock.up());
		double xDistance = getX() - farmlandCenter.x;
		double yDistance = Math.abs(getY() - (farmlandBlock.getY() + 1));
		double zDistance = getZ() - farmlandCenter.z;

		return xDistance * xDistance + zDistance * zDistance <= FARM_PLOT_ARRIVAL_DISTANCE_SQUARED
			&& yDistance <= FARM_PLOT_ARRIVAL_Y_DISTANCE;
	}

	private int determineHoeStatus()
	{
		boolean hasAnyHoe = false;

		for (int slot = 0; slot < getInventory().size(); slot++)
		{
			ItemStack stack = getInventory().getStack(slot);
			int requiredSkill = getHoeRequiredSkill(stack.getItem());
			if (requiredSkill < 0)
				continue;

			hasAnyHoe = true;
			if (requiredSkill <= getSettlerSkill())
				return HOE_STATUS_READY;
		}

		return hasAnyHoe ? HOE_STATUS_TOO_ADVANCED : HOE_STATUS_MISSING;
	}

	private int getHoeStatus()
	{
		return this.dataTracker.get(HOE_STATUS);
	}

	private boolean isSearchingForBetterHoe()
	{
		return searchingForBetterHoe;
	}

	private void setSearchingForBetterHoe(boolean searchingForBetterHoe)
	{
		this.searchingForBetterHoe = searchingForBetterHoe;
	}

	private void refreshHoeUpgradeSearch(ServerWorld world)
	{
		if (needsUsableHoe() || !canUseBetterHoeThanInventory())
		{
			searchingForBetterHoe = false;
			return;
		}

		searchingForBetterHoe = true;
		if (!SettlerCraftingGoal.hasAvailableWork(this, HOE_CRAFTING_REQUEST, world))
			searchingForBetterHoe = false;
	}

	private boolean canUseBetterHoeThanInventory()
	{
		for (Item item : getHoeCandidatesBestToWorst())
		{
			if (canUseHoe(item) && isBetterHoeThanInventory(item))
				return true;
		}

		return false;
	}

	private boolean isBetterHoeThanInventory(Item item)
	{
		return isBetterHoe(item, getBestUsableHoeStack().getItem());
	}

	private boolean trySwapHoeFromContainer(ServerWorld world, BlockPos containerPos, Item betterHoeItem)
	{
		if (!searchingForBetterHoe)
			return false;

		boolean swapped = trySwapInventoryItemFromContainer(world, containerPos, betterHoeItem, this::canUseHoe, FarmerEntity::isBetterHoe);
		if (swapped)
		{
			searchingForBetterHoe = canUseBetterHoeThanInventory();
			refreshHoeStatus();
		}

		return swapped;
	}

	private static boolean isBetterHoe(Item candidate, Item current)
	{
		int candidateSkill = getHoeRequiredSkill(candidate);
		int currentSkill = getHoeRequiredSkill(current);
		if (candidateSkill < 0)
			return false;
		if (currentSkill < 0)
			return true;
		if (candidateSkill != currentSkill)
			return candidateSkill > currentSkill;

		return getItemMaxDamage(candidate) > getItemMaxDamage(current);
	}

	private static Item[] getHoeCandidatesBestToWorst()
	{
		List<Item> hoes = new ArrayList<>();
		for (Item item : Registries.ITEM)
		{
			if (isHoe(item) && getHoeRequiredSkill(item) >= 0)
				hoes.add(item);
		}

		if (hoes.isEmpty())
			return HOES_BEST_TO_WORST;

		hoes.sort((first, second) -> isBetterHoe(first, second) ? -1 : isBetterHoe(second, first) ? 1 : 0);
		return hoes.toArray(new Item[0]);
	}

	private static boolean isHoe(Item item)
	{
		return item instanceof HoeItem;
	}

	private boolean canUseHoe(Item item)
	{
		int requiredSkill = getHoeRequiredSkill(item);
		return requiredSkill >= 0 && requiredSkill <= getSettlerSkill();
	}

	public int getWorkCooldownTicks()
	{
		return MathHelper.clamp(200 - (int) Math.round(getSettlerSkill() * 1.9D), 10, 200);
	}

	public boolean rollFarmWorkSuccess()
	{
		return getRandom().nextFloat() < getFarmWorkSuccessChance();
	}

	public float getFarmWorkSuccessChance()
	{
		return MathHelper.clamp(0.4F + getSettlerSkill() * 0.006F, 0.0F, 1.0F);
	}

	public int getSeedFetchTargetCount()
	{
		if (getSettlerSkill() >= 80)
			return 32;
		if (getSettlerSkill() <= 20)
			return MathHelper.clamp(8 + (int) Math.round(getSettlerSkill() * 0.4D), 8, 16);

		return MathHelper.clamp(16 + (int) Math.round((getSettlerSkill() - 20) * 16.0D / 60.0D), 16, 32);
	}

	public int getEffectiveFarmlandCapacity()
	{
		int skill = getSettlerSkill();
		if (skill <= 20)
			return interpolateBySkill(skill, 0, 20, 32, 48);
		if (skill <= 40)
			return interpolateBySkill(skill, 20, 40, 48, 64);
		if (skill <= 60)
			return interpolateBySkill(skill, 40, 60, 64, 96);

		return interpolateBySkill(skill, 60, 100, 96, 128);
	}

	public boolean shouldSaveSuccessfulHoeDurability()
	{
		return getRandom().nextFloat() < getSuccessfulHoeDurabilitySaveChance();
	}

	public float getSuccessfulHoeDurabilitySaveChance()
	{
		int skill = getSettlerSkill();
		if (skill < 40)
			return 0.0F;
		if (skill >= 80)
			return 0.35F;

		return 0.15F + (skill - 40) * 0.20F / 40.0F;
	}

	public boolean shouldGrantHarvestBonus()
	{
		return getRandom().nextFloat() < getHarvestBonusChance();
	}

	public float getHarvestBonusChance()
	{
		int skill = getSettlerSkill();
		if (skill < 60)
			return 0.0F;

		return MathHelper.clamp((skill - 60) * 0.20F / 40.0F, 0.0F, 0.20F);
	}

	public boolean canUseBoneMeal()
	{
		return getSettlerSkill() >= BONE_MEAL_SKILL;
	}

	public int getBoneMealTargetCount()
	{
		return getSettlerSkill() >= 80 ? BONE_MEAL_TARGET_COUNT_HIGH : BONE_MEAL_TARGET_COUNT_LOW;
	}

	public boolean hasBoneMeal()
	{
		return !getBoneMealStack().isEmpty();
	}

	public int getBoneMealCount()
	{
		int count = 0;
		for (int slot = 0; slot < getInventory().size(); slot++)
		{
			ItemStack stack = getInventory().getStack(slot);
			if (!stack.isEmpty() && stack.getItem() == Items.BONE_MEAL)
				count += stack.getCount();
		}

		return count;
	}

	public ItemStack getBoneMealStack()
	{
		for (int slot = 0; slot < getInventory().size(); slot++)
		{
			ItemStack stack = getInventory().getStack(slot);
			if (!stack.isEmpty() && stack.getItem() == Items.BONE_MEAL)
				return stack;
		}

		return ItemStack.EMPTY;
	}

	public boolean shouldTryAcquireBoneMeal()
	{
		return searchingForBoneMeal && canUseBoneMeal() && shouldWorkAtFarmPlot() && getBoneMealCount() < getBoneMealTargetCount();
	}

	public boolean hasInventoryCrops()
	{
		return hasDepositableFarmResources();
	}

	public boolean hasDepositableFarmResources()
	{
		for (int slot = 0; slot < getInventory().size(); slot++)
			if (getFarmResourceDepositCount(getInventory().getStack(slot)) > 0)
				return true;

		return false;
	}

	public BlockPos findCropDepositContainer(ServerWorld world)
	{
		return findCropDepositContainer(world, List.of());
	}

	public BlockPos findCropDepositContainer(ServerWorld world, List<BlockPos> excludedContainers)
	{
		BlockPos warehouseContainer = findDepositContainerInStructures(world, StructureType.WAREHOUSE, excludedContainers);
		if (warehouseContainer != null)
			return warehouseContainer;

		return findDepositContainerInStructures(world, StructureType.TOWNHALL, excludedContainers);
	}

	public StorageFetchResult tickDepositCropsToStorage(ServerWorld world, BlockPos containerPos, double speed)
	{
		return tickInventoryItemsDepositToContainer(world, containerPos, this::getFarmResourceDepositCount, speed, CROP_DEPOSIT_SOURCE_SLOTS_PER_TICK, CROP_DEPOSIT_ITEMS_PER_TICK, true);
	}

	private int getFarmResourceDepositCount(ItemStack stack)
	{
		if (stack == null || stack.isEmpty() || !isFarmResourceItem(stack.getItem()))
			return 0;

		if (!shouldKeepFarmResource(stack.getItem()))
			return stack.getCount();

		return Math.max(0, getInventoryItemCount(stack.getItem()) - getSeedFetchTargetCount());
	}

	private int getInventoryItemCount(Item item)
	{
		int count = 0;
		for (int slot = 0; slot < getInventory().size(); slot++)
		{
			ItemStack inventoryStack = getInventory().getStack(slot);
			if (!inventoryStack.isEmpty() && inventoryStack.getItem() == item)
				count += inventoryStack.getCount();
		}

		return count;
	}

	private static boolean shouldKeepFarmResource(Item item)
	{
		return item == Items.WHEAT_SEEDS
			|| item == Items.BEETROOT_SEEDS
			|| item == Items.MELON_SEEDS
			|| item == Items.PUMPKIN_SEEDS
			|| item == Items.CARROT
			|| item == Items.POTATO;
	}

	private static boolean isFarmResourceItem(Item item)
	{
		return item == Items.WHEAT
			|| item == Items.WHEAT_SEEDS
			|| item == Items.BEETROOT
			|| item == Items.BEETROOT_SEEDS
			|| item == Items.CARROT
			|| item == Items.POTATO
			|| item == Items.POISONOUS_POTATO
			|| item == Items.MELON_SLICE
			|| item == Items.MELON_SEEDS
			|| item == Items.PUMPKIN
			|| item == Items.PUMPKIN_SEEDS
			|| item == Items.SWEET_BERRIES
			|| item == Items.GLOW_BERRIES
			|| item == Items.NETHER_WART
			|| item == Items.COCOA_BEANS
			|| item instanceof BlockItem blockItem && blockItem.getBlock() instanceof PlantBlock;
	}

	private BlockPos findDepositContainerInStructures(ServerWorld world, StructureType structureType, List<BlockPos> excludedContainers)
	{
		Settlement settlement = getSettlement();
		if (world == null || settlement == null)
			return null;

		for (Structure structure : settlement.getStructures())
		{
			if (!structure.isConstructed() || structure.getType() != structureType)
				continue;

			List<BlockPos> containerPositions = getStorageContainerPositions(world, structure);
			for (BlockPos containerPos : containerPositions)
				if (excludedContainers == null || !excludedContainers.contains(containerPos))
					return containerPos;
		}

		return null;
	}

	public void setSearchingForBoneMeal(boolean searchingForBoneMeal)
	{
		this.searchingForBoneMeal = searchingForBoneMeal;
	}

	public boolean requestBoneMealIfAvailable(ServerWorld world)
	{
		searchingForBoneMeal = true;
		if (world != null && SettlerCraftingGoal.hasAvailableWork(this, BONE_MEAL_CRAFTING_REQUEST, world))
			return true;

		searchingForBoneMeal = false;
		return false;
	}

	private static int interpolateBySkill(int skill, int lowerSkill, int upperSkill, int lowerValue, int upperValue)
	{
		if (upperSkill <= lowerSkill)
			return upperValue;

		double progress = (skill - lowerSkill) / (double) (upperSkill - lowerSkill);
		return MathHelper.clamp((int) Math.round(lowerValue + progress * (upperValue - lowerValue)), lowerValue, upperValue);
	}

	public static int getHoeRequiredSkill(Item item)
	{
		if (!(item instanceof HoeItem))
			return -1;

		if (item == Items.GOLDEN_HOE)
			return WOOD_HOE_SKILL;

		int durability = getItemMaxDamage(item);
		if (durability <= getItemMaxDamage(Items.WOODEN_HOE))
			return WOOD_HOE_SKILL;
		if (durability <= getItemMaxDamage(Items.STONE_HOE))
			return interpolateHoeSkill(durability, getItemMaxDamage(Items.WOODEN_HOE), getItemMaxDamage(Items.STONE_HOE), WOOD_HOE_SKILL, STONE_HOE_SKILL);
		if (durability <= getItemMaxDamage(Items.IRON_HOE))
			return interpolateHoeSkill(durability, getItemMaxDamage(Items.STONE_HOE), getItemMaxDamage(Items.IRON_HOE), STONE_HOE_SKILL, IRON_HOE_SKILL);
		if (durability <= getItemMaxDamage(Items.DIAMOND_HOE))
			return interpolateHoeSkill(durability, getItemMaxDamage(Items.IRON_HOE), getItemMaxDamage(Items.DIAMOND_HOE), IRON_HOE_SKILL, DIAMOND_HOE_SKILL);
		if (durability <= getItemMaxDamage(Items.NETHERITE_HOE))
			return interpolateHoeSkill(durability, getItemMaxDamage(Items.DIAMOND_HOE), getItemMaxDamage(Items.NETHERITE_HOE), DIAMOND_HOE_SKILL, NETHERITE_HOE_SKILL);

		return MAX_HOE_SKILL;
	}

	private static int getItemMaxDamage(Item item)
	{
		return item.getDefaultStack().getMaxDamage();
	}

	private static int interpolateHoeSkill(int durability, int lowerDurability, int upperDurability, int lowerSkill, int upperSkill)
	{
		if (upperDurability <= lowerDurability)
			return upperSkill;

		double progress = (durability - lowerDurability) / (double) (upperDurability - lowerDurability);
		return MathHelper.clamp((int) Math.round(lowerSkill + progress * (upperSkill - lowerSkill)), lowerSkill, upperSkill);
	}
}
