package com.frontier.entities.settler;

import java.util.ArrayList;
import java.util.List;

import com.frontier.entities.util.SettlerCraftingRequest;
import com.frontier.goals.SelfDefenseGoal;
import com.frontier.goals.SettlerCraftingGoal;
import com.frontier.goals.SettlerDepositExcessItemsGoal;
import com.frontier.goals.lumberjack.LumberjackState;
import com.frontier.goals.lumberjack.SettlerLumberjackGoal;
import com.frontier.settlements.Settlement;
import com.frontier.structures.Structure;
import com.frontier.structures.StructureType;

import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.item.AxeItem;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

public class LumberjackEntity extends SettlerEntity
{
	private static final TrackedData<Integer> AXE_STATUS = DataTracker.registerData(LumberjackEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Integer> LUMBERJACK_STATE = DataTracker.registerData(LumberjackEntity.class, TrackedDataHandlerRegistry.INTEGER);

	public static final Identifier[] LUMBERJACK_TEXTURES_MALE = new Identifier[] {
		Identifier.of("frontier", "textures/entity/lumberjack/lumberjack_male_0.png"),
		Identifier.of("frontier", "textures/entity/lumberjack/lumberjack_male_1.png"),
	};

	public static final Identifier[] LUMBERJACK_TEXTURES_FEMALE = new Identifier[] {
		Identifier.of("frontier", "textures/entity/lumberjack/lumberjack_female_0.png"),
		Identifier.of("frontier", "textures/entity/lumberjack/lumberjack_female_1.png"),
	};

	private static final int AXE_STATUS_READY = 0;
	private static final int AXE_STATUS_MISSING = 1;
	private static final int AXE_STATUS_TOO_ADVANCED = 2;
	private static final int AXE_CHECK_INTERVAL_TICKS = 20;
	private static final int AXE_UPGRADE_CHECK_INTERVAL_TICKS = 200;
	private static final double AXE_FETCH_SPEED = 0.45D;
	private static final double LUMBERJACK_WORK_SPEED = 0.45D;
	private static final double FORESTRY_WORK_RATE = 0.65D;
	private static final int LOG_DEPOSIT_SOURCE_SLOTS_PER_TICK = 1;
	private static final int LOG_DEPOSIT_ITEMS_PER_TICK = 64;
	private static final int FORESTRY_DROP_KEEP_COUNT = 16;

	private static final int WOOD_AXE_SKILL = 0;
	private static final int STONE_AXE_SKILL = 20;
	private static final int IRON_AXE_SKILL = 40;
	private static final int DIAMOND_AXE_SKILL = 60;
	private static final int NETHERITE_AXE_SKILL = 80;
	private static final int MAX_AXE_SKILL = 100;
	private static final int NOVICE_CHOPPING_DELAY_TICKS = 40;
	public static final int SHEARS_LEAF_COLLECT_SKILL = 30;
	public static final int BONE_MEAL_SKILL = 50;
	public static final int BONE_MEAL_TARGET_COUNT = 16;

	private static final Item[] AXES_BEST_TO_WORST = new Item[]
	{
		Items.NETHERITE_AXE,
		Items.DIAMOND_AXE,
		Items.IRON_AXE,
		Items.GOLDEN_AXE,
		Items.STONE_AXE,
		Items.WOODEN_AXE
	};

	private static final SettlerCraftingRequest AXE_CRAFTING_REQUEST = new SettlerCraftingRequest()
	{
		@Override
		public Item[] getOutputCandidatesBestToWorst()
		{
			return getAxeCandidatesBestToWorst();
		}

		@Override
		public boolean canUseOutput(SettlerEntity settler, Item item)
		{
			int requiredSkill = getAxeRequiredSkill(item);
			if (requiredSkill < 0 || requiredSkill > settler.getSettlerSkill())
				return false;

			if (settler instanceof LumberjackEntity lumberjack && lumberjack.isSearchingForBetterAxe())
				return lumberjack.isBetterAxeThanInventory(item);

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
			return settler instanceof LumberjackEntity lumberjack && lumberjack.trySwapAxeFromContainer(world, containerPos, item);
		}

		@Override
		public boolean isSatisfied(SettlerEntity settler)
		{
			if (settler.shouldRestInHome())
				return true;

			if (settler instanceof LumberjackEntity lumberjack)
			{
				if (lumberjack.isSearchingForBetterAxe())
					return !lumberjack.canUseBetterAxeThanInventory();

				return lumberjack.hasUsableAxe();
			}

			return SettlerCraftingRequest.super.isSatisfied(settler);
		}

		@Override
		public void afterInventoryChanged(SettlerEntity settler)
		{
			if (settler instanceof LumberjackEntity lumberjack)
			{
				lumberjack.refreshAxeStatus();
				if (!lumberjack.canUseBetterAxeThanInventory())
					lumberjack.setSearchingForBetterAxe(false);
			}
		}
	};

	private static final SettlerCraftingRequest SHEARS_CRAFTING_REQUEST = new SettlerCraftingRequest()
	{
		@Override
		public Item[] getOutputCandidatesBestToWorst()
		{
			return new Item[] { Items.SHEARS };
		}

		@Override
		public boolean canUseOutput(SettlerEntity settler, Item item)
		{
			return item == Items.SHEARS
				&& settler instanceof LumberjackEntity lumberjack
				&& lumberjack.canUseShears();
		}

		@Override
		public net.minecraft.block.Block getWorkstationBlock()
		{
			return Blocks.CRAFTING_TABLE;
		}

		@Override
		public boolean isSatisfied(SettlerEntity settler)
		{
			if (settler.shouldRestInHome())
				return true;

			if (!(settler instanceof LumberjackEntity lumberjack))
				return true;

			return !lumberjack.shouldTryAcquireShears();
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
				&& settler instanceof LumberjackEntity lumberjack
				&& lumberjack.canUseBoneMeal();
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

			if (!(settler instanceof LumberjackEntity lumberjack))
				return true;

			return !lumberjack.shouldTryAcquireBoneMeal();
		}

		@Override
		public void afterInventoryChanged(SettlerEntity settler)
		{
			if (settler instanceof LumberjackEntity lumberjack && lumberjack.getBoneMealCount() >= BONE_MEAL_TARGET_COUNT)
				lumberjack.setSearchingForBoneMeal(false);
		}
	};

	private LumberjackState currentState = LumberjackState.IDLE;
	private boolean searchingForBetterAxe;
	private boolean searchingForBoneMeal;
	private boolean readingCustomData;
	private ItemStack previousLumberjackMainHandStack = ItemStack.EMPTY;
	private ItemStack displayedLumberjackAxeStack = ItemStack.EMPTY;
	private boolean lumberjackAxeDisplayActive;
	private int lumberjackAxeEquippedUntilAge;

	public LumberjackEntity(EntityType<? extends PathAwareEntity> entityType, World world)
	{
		super(entityType, world);
	}

	@Override
	protected void initDataTracker(DataTracker.Builder builder)
	{
		super.initDataTracker(builder);
		builder.add(AXE_STATUS, AXE_STATUS_MISSING);
		builder.add(LUMBERJACK_STATE, LumberjackState.IDLE.ordinal());
	}

	@Override
	protected void initGoals()
	{
		super.initGoals();
		this.goalSelector.add(1, new SelfDefenseGoal(this));
		this.goalSelector.add(2, new SettlerCraftingGoal(this, AXE_CRAFTING_REQUEST, AXE_FETCH_SPEED));
		this.goalSelector.add(3, new SettlerDepositExcessItemsGoal(this, AXE_FETCH_SPEED, LumberjackEntity::isAxe, this::canUseAxe, LumberjackEntity::isBetterAxe, settler ->
		{
			if (settler instanceof LumberjackEntity lumberjack)
				lumberjack.refreshAxeStatus();
		}));
		this.goalSelector.add(4, new SettlerCraftingGoal(this, SHEARS_CRAFTING_REQUEST, AXE_FETCH_SPEED));
		this.goalSelector.add(5, new SettlerCraftingGoal(this, BONE_MEAL_CRAFTING_REQUEST, AXE_FETCH_SPEED));
		this.goalSelector.add(6, new SettlerLumberjackGoal(this, LUMBERJACK_WORK_SPEED));
	}

	@Override
	public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason spawnReason, EntityData entityData)
	{
		entityData = super.initialize(world, difficulty, spawnReason, entityData);
		refreshAxeStatus();
		refreshPassiveState();
		return entityData;
	}

	@Override
	public Identifier[] getTextures(boolean isMale)
	{
		return isMale ? LUMBERJACK_TEXTURES_MALE : LUMBERJACK_TEXTURES_FEMALE;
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

		if (nbt.contains("LumberjackState"))
		{
			try
			{
				this.currentState = LumberjackState.valueOf(nbt.getString("LumberjackState"));
			}
			catch (IllegalArgumentException e)
			{
				this.currentState = LumberjackState.IDLE;
			}
		}

		this.dataTracker.set(LUMBERJACK_STATE, this.currentState.ordinal());
		refreshAxeStatus();
		clearLoadedTransientMainHandEquipment();
	}

	@Override
	public void writeCustomDataToNbt(NbtCompound nbt)
	{
		super.writeCustomDataToNbt(nbt);
		nbt.putString("LumberjackState", this.currentState.name());
	}

	public LumberjackState getState()
	{
		int stateIndex = this.dataTracker.get(LUMBERJACK_STATE);
		if (stateIndex >= 0 && stateIndex < LumberjackState.values().length)
			this.currentState = LumberjackState.values()[stateIndex];

		return this.currentState;
	}

	public void setState(LumberjackState state)
	{
		if (state == null || this.currentState == state)
			return;

		this.currentState = state;
		this.dataTracker.set(LUMBERJACK_STATE, state.ordinal());
	}

	@Override
	public boolean shouldIdleInTownHall()
	{
		if (needsClaimedBed())
			return super.shouldIdleInTownHall();

		if (shouldWorkAsLumberjack() || hasInventoryLogs())
			return false;

		if (!super.shouldIdleInTownHall() || isLingeringAfterStorageInteraction())
			return false;

		if (getWorld() instanceof ServerWorld world && hasExcessInventoryItem(LumberjackEntity::isAxe, this::canUseAxe, LumberjackEntity::isBetterAxe) && findOwnedHouseContainerClosestToClaimedBed(world) != null)
			return false;

		if (!needsUsableAxe())
			return true;

		if (!(getWorld() instanceof ServerWorld world))
			return true;

		return !SettlerCraftingGoal.hasAvailableWork(this, AXE_CRAFTING_REQUEST, world);
	}

	@Override
	public boolean shouldIdleInHome()
	{
		return !shouldWorkAsLumberjack() && !hasInventoryLogs() && super.shouldIdleInHome();
	}

	@Override
	public void mobTick()
	{
		super.mobTick();
		if (!getWorld().isClient)
		{
			if (this.age % AXE_CHECK_INTERVAL_TICKS == 0)
				refreshAxeStatus();
			if (this.age % AXE_UPGRADE_CHECK_INTERVAL_TICKS == 0 && getWorld() instanceof ServerWorld world)
				refreshAxeUpgradeSearch(world);
			if (this.age % AXE_CHECK_INTERVAL_TICKS == 0)
				refreshPassiveState();
			tickLumberjackAxeEquipment();
		}
	}

	public boolean shouldWorkAsLumberjack()
	{
		if (isMovementPausedForInteraction() || needsUsableAxe() || !hasClaimedBed())
			return false;

		return getWorld() instanceof ServerWorld world && world.isDay();
	}

	public void setCuttingState()
	{
		setState(LumberjackState.CUTTING_TREE);
	}

	public void setSearchingTreesState()
	{
		setState(LumberjackState.SEARCHING_TREES);
	}

	public void setTendingSaplingsState()
	{
		setState(LumberjackState.TENDING_SAPLINGS);
	}

	public void setDepositingLogsState()
	{
		setState(LumberjackState.DEPOSIT_LOGS);
	}

	public void equipLumberjackAxe(ItemStack axeStack, int lingerTicks)
	{
		equipLumberjackTool(axeStack, lingerTicks);
	}

	public void equipLumberjackTool(ItemStack toolStack, int lingerTicks)
	{
		if (toolStack == null || toolStack.isEmpty())
			return;

		if (!lumberjackAxeDisplayActive)
			previousLumberjackMainHandStack = getEquippedStack(EquipmentSlot.MAINHAND).copy();

		ItemStack displayStack = toolStack.copy();
		displayStack.setCount(1);
		displayedLumberjackAxeStack = displayStack;
		lumberjackAxeDisplayActive = true;
		lumberjackAxeEquippedUntilAge = this.age + Math.max(0, lingerTicks);
		equipStack(EquipmentSlot.MAINHAND, displayStack);
	}

	public void updateDisplayedLumberjackAxe(ItemStack axeStack)
	{
		updateDisplayedLumberjackTool(axeStack);
	}

	public void updateDisplayedLumberjackTool(ItemStack toolStack)
	{
		if (!lumberjackAxeDisplayActive)
			return;

		if (toolStack == null || toolStack.isEmpty())
		{
			clearLumberjackAxeEquipment();
			return;
		}

		ItemStack displayStack = toolStack.copy();
		displayStack.setCount(1);
		displayedLumberjackAxeStack = displayStack;
		equipStack(EquipmentSlot.MAINHAND, displayStack);
	}

	public void clearLumberjackAxeEquipment()
	{
		if (!lumberjackAxeDisplayActive)
			return;

		ItemStack equippedStack = getEquippedStack(EquipmentSlot.MAINHAND);
		if (equippedStack == displayedLumberjackAxeStack || ItemStack.areEqual(equippedStack, displayedLumberjackAxeStack))
			equipStack(EquipmentSlot.MAINHAND, previousLumberjackMainHandStack.copy());

		previousLumberjackMainHandStack = ItemStack.EMPTY;
		displayedLumberjackAxeStack = ItemStack.EMPTY;
		lumberjackAxeDisplayActive = false;
		lumberjackAxeEquippedUntilAge = 0;
	}

	public void clearMissingLumberjackAxeEquipment()
	{
		ItemStack equippedStack = getEquippedStack(EquipmentSlot.MAINHAND);
		if (isAxe(equippedStack.getItem()))
			equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);

		previousLumberjackMainHandStack = ItemStack.EMPTY;
		displayedLumberjackAxeStack = ItemStack.EMPTY;
		lumberjackAxeDisplayActive = false;
		lumberjackAxeEquippedUntilAge = 0;
	}

	@Override
	protected void afterNearbyItemPickedUp()
	{
		refreshAxeStatus();
	}

	@Override
	public void setSettlerSkill(int skill)
	{
		super.setSettlerSkill(skill);
		refreshAxeStatus();
	}

	@Override
	public void setStack(int slot, ItemStack stack)
	{
		super.setStack(slot, stack);
		refreshAxeStatus();
	}

	@Override
	public ItemStack removeStack(int slot, int amount)
	{
		ItemStack removedStack = super.removeStack(slot, amount);
		refreshAxeStatus();
		return removedStack;
	}

	@Override
	public ItemStack removeStack(int slot)
	{
		ItemStack removedStack = super.removeStack(slot);
		refreshAxeStatus();
		return removedStack;
	}

	@Override
	public void setClientInventory(net.minecraft.util.collection.DefaultedList<ItemStack> inventory)
	{
		super.setClientInventory(inventory);
		refreshAxeStatus();
	}

	public boolean hasUsableAxe()
	{
		return getAxeStatus() == AXE_STATUS_READY;
	}

	public boolean needsUsableAxe()
	{
		return getAxeStatus() != AXE_STATUS_READY;
	}

	public String getAxeNeedTooltip()
	{
		return getAxeStatus() == AXE_STATUS_TOO_ADVANCED
			? "Axe requires higher laboring skill"
			: "Needs an axe";
	}

	public ItemStack getBestUsableAxeStack()
	{
		return getBestInventoryItemStack(this::canUseAxe, LumberjackEntity::isBetterAxe);
	}

	public boolean hasInventoryLogs()
	{
		return hasDepositableForestryDrops();
	}

	public boolean hasInventoryForestryDrops()
	{
		for (int slot = 0; slot < getInventory().size(); slot++)
		{
			ItemStack stack = getInventory().getStack(slot);
			if (!stack.isEmpty() && isForestryDropItem(stack.getItem()))
				return true;
		}

		return false;
	}

	public boolean hasDepositableForestryDrops()
	{
		for (int slot = 0; slot < getInventory().size(); slot++)
			if (getForestryDropDepositCount(getInventory().getStack(slot)) > 0)
				return true;

		return false;
	}

	public BlockPos findLogDepositContainer(ServerWorld world)
	{
		return findLogDepositContainer(world, List.of());
	}

	public BlockPos findLogDepositContainer(ServerWorld world, List<BlockPos> excludedContainers)
	{
		BlockPos warehouseContainer = findDepositContainerInStructures(world, StructureType.WAREHOUSE, excludedContainers);
		if (warehouseContainer != null)
			return warehouseContainer;

		return findDepositContainerInStructures(world, StructureType.TOWNHALL, excludedContainers);
	}

	public StorageFetchResult tickDepositLogsToStorage(ServerWorld world, BlockPos containerPos, double speed)
	{
		return tickInventoryItemsDepositToContainer(world, containerPos, this::getForestryDropDepositCount, speed, LOG_DEPOSIT_SOURCE_SLOTS_PER_TICK, LOG_DEPOSIT_ITEMS_PER_TICK, true);
	}

	public StorageItemsTarget findSaplingStorageTarget(ServerWorld world)
	{
		return findStorageItemsTarget(world, getConstructedOwnedWarehouseTownHallStorageStructures(), this::getSaplingFetchRequestCount);
	}

	public boolean isSaplingEnabled(Item sapling)
	{
		WorkTask task = WorkTask.replant(sapling);
		// Azaleas are collected, but have no matching log for automatic replanting.
		return task != null ? isTaskEnabled(task) : sapling == Items.AZALEA || sapling == Items.FLOWERING_AZALEA;
	}

	private int getSaplingFetchRequestCount(ItemStack stack)
	{
		if (stack == null || stack.isEmpty() || !isSaplingEnabled(stack.getItem()))
			return 0;

		return Math.max(0, FORESTRY_DROP_KEEP_COUNT - getInventoryItemCount(stack.getItem()));
	}

	private int getForestryDropDepositCount(ItemStack stack)
	{
		if (stack == null || stack.isEmpty() || !isForestryDropItem(stack.getItem()))
			return 0;

		if (!shouldKeepForestryDrop(stack.getItem()))
			return stack.getCount();

		return Math.max(0, getInventoryItemCount(stack.getItem()) - FORESTRY_DROP_KEEP_COUNT);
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

	private static boolean shouldKeepForestryDrop(Item item)
	{
		return item == Items.APPLE || isSaplingItem(item);
	}

	public List<ChunkPos> getSettlementTerritoryChunks()
	{
		Settlement settlement = getSettlement();
		if (settlement == null)
			return List.of();

		return new ArrayList<>(settlement.getTerritory());
	}

	public boolean isInsideSettlementStructureBounds(ServerWorld world, BlockPos pos)
	{
		Settlement settlement = getSettlement();
		if (world == null || pos == null || settlement == null)
			return false;

		for (Structure structure : settlement.getStructures())
		{
			if (!structure.isConstructed())
				continue;

			Box bounds = getStructureBounds(structure);
			if (bounds != null && bounds.contains(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D))
				return true;
		}

		return false;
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

	private void refreshAxeStatus()
	{
		if (readingCustomData)
			return;

		int status = determineAxeStatus();
		this.dataTracker.set(AXE_STATUS, status);
		if (status != AXE_STATUS_READY)
			clearMissingLumberjackAxeEquipment();
	}

	private void refreshPassiveState()
	{
		if (isMovementPausedForInteraction())
			return;

		if (shouldRestInHome())
		{
			if (getWorld() instanceof ServerWorld world && isInsideOwnedHouse(world))
				setState(LumberjackState.IDLE_IN_HOME);
			else
				setState(LumberjackState.GOING_HOME);
			return;
		}

		if ((getState() == LumberjackState.CUTTING_TREE || getState() == LumberjackState.TENDING_SAPLINGS) && shouldWorkAsLumberjack())
			return;

		if (getState() == LumberjackState.DEPOSIT_LOGS && hasInventoryLogs())
			return;

		if ((needsUsableAxe() || isSearchingForBetterAxe()) && getWorld() instanceof ServerWorld world && SettlerCraftingGoal.hasAvailableWork(this, AXE_CRAFTING_REQUEST, world))
		{
			setState(LumberjackState.GATHER_TOOLS);
			return;
		}

		if (shouldTryAcquireBoneMeal() && getWorld() instanceof ServerWorld world && SettlerCraftingGoal.hasAvailableWork(this, BONE_MEAL_CRAFTING_REQUEST, world))
		{
			setState(LumberjackState.GATHER_TOOLS);
			return;
		}

		if (hasInventoryLogs() && getWorld() instanceof ServerWorld world && findLogDepositContainer(world) != null)
		{
			setState(LumberjackState.DEPOSIT_LOGS);
			return;
		}

		if (shouldWorkAsLumberjack())
		{
			setState(LumberjackState.SEARCHING_TREES);
			return;
		}

		if (shouldIdleInTownHall())
		{
			setState(getNavigation().isIdle() ? LumberjackState.IDLE_IN_TOWNHALL : LumberjackState.GOING_TO_TOWNHALL);
			return;
		}

		if (shouldIdleInHome() && getWorld() instanceof ServerWorld world && isInsideOwnedHouse(world))
		{
			setState(LumberjackState.IDLE_IN_HOME);
			return;
		}

		if (shouldIdleInHome())
		{
			setState(LumberjackState.GOING_HOME);
			return;
		}

		setState(LumberjackState.IDLE);
	}

	private void tickLumberjackAxeEquipment()
	{
		if (!lumberjackAxeDisplayActive || isEatingFood() || this.age < lumberjackAxeEquippedUntilAge)
			return;

		clearLumberjackAxeEquipment();
	}

	private void clearLoadedTransientMainHandEquipment()
	{
		equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		setEatingFood(false);
		previousLumberjackMainHandStack = ItemStack.EMPTY;
		displayedLumberjackAxeStack = ItemStack.EMPTY;
		lumberjackAxeDisplayActive = false;
		lumberjackAxeEquippedUntilAge = 0;
	}

	private int determineAxeStatus()
	{
		boolean hasAnyAxe = false;

		for (int slot = 0; slot < getInventory().size(); slot++)
		{
			ItemStack stack = getInventory().getStack(slot);
			int requiredSkill = getAxeRequiredSkill(stack.getItem());
			if (requiredSkill < 0)
				continue;

			hasAnyAxe = true;
			if (requiredSkill <= getSettlerSkill())
				return AXE_STATUS_READY;
		}

		return hasAnyAxe ? AXE_STATUS_TOO_ADVANCED : AXE_STATUS_MISSING;
	}

	private int getAxeStatus()
	{
		return this.dataTracker.get(AXE_STATUS);
	}

	private boolean isSearchingForBetterAxe()
	{
		return searchingForBetterAxe;
	}

	private void setSearchingForBetterAxe(boolean searchingForBetterAxe)
	{
		this.searchingForBetterAxe = searchingForBetterAxe;
	}

	private void refreshAxeUpgradeSearch(ServerWorld world)
	{
		if (needsUsableAxe() || !canUseBetterAxeThanInventory())
		{
			searchingForBetterAxe = false;
			return;
		}

		searchingForBetterAxe = true;
		if (!SettlerCraftingGoal.hasAvailableWork(this, AXE_CRAFTING_REQUEST, world))
			searchingForBetterAxe = false;
	}

	private boolean canUseBetterAxeThanInventory()
	{
		for (Item item : getAxeCandidatesBestToWorst())
		{
			if (canUseAxe(item) && isBetterAxeThanInventory(item))
				return true;
		}

		return false;
	}

	private boolean isBetterAxeThanInventory(Item item)
	{
		return isBetterAxe(item, getBestUsableAxeStack().getItem());
	}

	private boolean trySwapAxeFromContainer(ServerWorld world, BlockPos containerPos, Item betterAxeItem)
	{
		if (!searchingForBetterAxe)
			return false;

		boolean swapped = trySwapInventoryItemFromContainer(world, containerPos, betterAxeItem, this::canUseAxe, LumberjackEntity::isBetterAxe);
		if (swapped)
		{
			searchingForBetterAxe = canUseBetterAxeThanInventory();
			refreshAxeStatus();
		}

		return swapped;
	}

	private static boolean isBetterAxe(Item candidate, Item current)
	{
		int candidateSkill = getAxeRequiredSkill(candidate);
		int currentSkill = getAxeRequiredSkill(current);
		if (candidateSkill < 0)
			return false;
		if (currentSkill < 0)
			return true;
		if (candidateSkill != currentSkill)
			return candidateSkill > currentSkill;

		return getItemMaxDamage(candidate) > getItemMaxDamage(current);
	}

	private static Item[] getAxeCandidatesBestToWorst()
	{
		List<Item> axes = new ArrayList<>();
		for (Item item : Registries.ITEM)
		{
			if (isAxe(item) && getAxeRequiredSkill(item) >= 0)
				axes.add(item);
		}

		if (axes.isEmpty())
			return AXES_BEST_TO_WORST;

		axes.sort((first, second) -> isBetterAxe(first, second) ? -1 : isBetterAxe(second, first) ? 1 : 0);
		return axes.toArray(new Item[0]);
	}

	private static boolean isAxe(Item item)
	{
		return item instanceof AxeItem;
	}

	private boolean canUseAxe(Item item)
	{
		int requiredSkill = getAxeRequiredSkill(item);
		return requiredSkill >= 0 && requiredSkill <= getSettlerSkill();
	}

	public static int getAxeRequiredSkill(Item item)
	{
		if (!(item instanceof AxeItem))
			return -1;

		if (item == Items.GOLDEN_AXE)
			return WOOD_AXE_SKILL;

		int durability = getItemMaxDamage(item);
		if (durability <= getItemMaxDamage(Items.WOODEN_AXE))
			return WOOD_AXE_SKILL;
		if (durability <= getItemMaxDamage(Items.STONE_AXE))
			return interpolateAxeSkill(durability, getItemMaxDamage(Items.WOODEN_AXE), getItemMaxDamage(Items.STONE_AXE), WOOD_AXE_SKILL, STONE_AXE_SKILL);
		if (durability <= getItemMaxDamage(Items.IRON_AXE))
			return interpolateAxeSkill(durability, getItemMaxDamage(Items.STONE_AXE), getItemMaxDamage(Items.IRON_AXE), STONE_AXE_SKILL, IRON_AXE_SKILL);
		if (durability <= getItemMaxDamage(Items.DIAMOND_AXE))
			return interpolateAxeSkill(durability, getItemMaxDamage(Items.IRON_AXE), getItemMaxDamage(Items.DIAMOND_AXE), IRON_AXE_SKILL, DIAMOND_AXE_SKILL);
		if (durability <= getItemMaxDamage(Items.NETHERITE_AXE))
			return interpolateAxeSkill(durability, getItemMaxDamage(Items.DIAMOND_AXE), getItemMaxDamage(Items.NETHERITE_AXE), DIAMOND_AXE_SKILL, NETHERITE_AXE_SKILL);

		return MAX_AXE_SKILL;
	}

	private static int getItemMaxDamage(Item item)
	{
		return item.getDefaultStack().getMaxDamage();
	}

	private static int interpolateAxeSkill(int durability, int lowerDurability, int upperDurability, int lowerSkill, int upperSkill)
	{
		if (upperDurability <= lowerDurability)
			return upperSkill;

		double progress = (durability - lowerDurability) / (double) (upperDurability - lowerDurability);
		return MathHelper.clamp((int) Math.round(lowerSkill + progress * (upperSkill - lowerSkill)), lowerSkill, upperSkill);
	}

	public static int scaleForestryWorkTicks(int ticks)
	{
		return Math.max(1, (int) Math.round(ticks / FORESTRY_WORK_RATE));
	}

	public int getChoppingCooldownTicks(int baseTicks)
	{
		int skill = getSettlerSkill();
		// A flat delay keeps even a golden axe manageable for a novice. Lose one tick per skill point.
		int noviceDelay = Math.max(0, NOVICE_CHOPPING_DELAY_TICKS - skill);
		int toolTicks = (int) Math.round(baseTicks * (1.0D - 0.40D * skill / 100.0D));
		return scaleForestryWorkTicks(Math.max(1, toolTicks) + noviceDelay);
	}

	public int getLeafClearingCooldownTicks(int baseTicks)
	{
		int skillTicks = (int) Math.round(baseTicks * (1.0D - 0.60D * getSettlerSkill() / 100.0D));
		return scaleForestryWorkTicks(skillTicks);
	}

	public static float getAxeDurabilitySaveChance(int skill)
	{
		if (skill < 40)
			return 0.0F;

		return Math.min(0.35F, 0.15F + (skill - 40) * 0.20F / 40.0F);
	}

	public static float getLogBonusChance(int skill)
	{
		return Math.max(0, skill - 60) * 0.20F / 40.0F;
	}

	public static float getSaplingRecoveryChance(int skill)
	{
		return skill * 0.05F / 100.0F;
	}

	public static float getBoneMealSaveChance(int skill)
	{
		return Math.max(0, skill - BONE_MEAL_SKILL) * 0.25F / (100 - BONE_MEAL_SKILL);
	}

	private boolean rollForestryBonus(float chance)
	{
		return chance > 0.0F && getRandom().nextFloat() < chance;
	}

	public boolean shouldSaveAxeDurability()
	{
		return rollForestryBonus(getAxeDurabilitySaveChance(getSettlerSkill()));
	}

	public boolean shouldGrantLogBonus()
	{
		return rollForestryBonus(getLogBonusChance(getSettlerSkill()));
	}

	public boolean shouldRecoverSapling()
	{
		return rollForestryBonus(getSaplingRecoveryChance(getSettlerSkill()));
	}

	public boolean shouldSaveBoneMeal()
	{
		return rollForestryBonus(getBoneMealSaveChance(getSettlerSkill()));
	}

	public static boolean isLogItem(Item item)
	{
		if (!(item instanceof BlockItem blockItem))
			return false;

		return blockItem.getBlock().getDefaultState().isIn(BlockTags.LOGS);
	}

	public static boolean isForestryDropItem(Item item)
	{
		if (isLogItem(item))
			return true;

		if (item == Items.STICK || item == Items.APPLE)
			return true;

		if (isSaplingItem(item))
			return true;

		if (!(item instanceof BlockItem blockItem))
			return false;

		return blockItem.getBlock().getDefaultState().isIn(BlockTags.LEAVES);
	}

	public static boolean isSaplingItem(Item item)
	{
		return WorkTask.replant(item) != null
			|| item == Items.AZALEA
			|| item == Items.FLOWERING_AZALEA;
	}

	public boolean canCollectLeafBlocks()
	{
		return canUseShears() && !getUsableShearsStack().isEmpty();
	}

	public boolean shouldTryAcquireShears()
	{
		return canUseShears() && hasInventoryForestryDrops() && getUsableShearsStack().isEmpty();
	}

	public boolean shouldTryAcquireBoneMeal()
	{
		return searchingForBoneMeal && canUseBoneMeal() && shouldWorkAsLumberjack() && getBoneMealCount() < BONE_MEAL_TARGET_COUNT;
	}

	public void setSearchingForBoneMeal(boolean searchingForBoneMeal)
	{
		this.searchingForBoneMeal = searchingForBoneMeal;
	}

	public boolean requestBoneMealIfAvailable(ServerWorld world)
	{
		searchingForBoneMeal = true;
		if (hasAvailableBoneMealWork(world))
			return true;

		searchingForBoneMeal = false;
		return false;
	}

	public boolean hasAvailableBoneMealWork(ServerWorld world)
	{
		return world != null && SettlerCraftingGoal.hasAvailableWork(this, BONE_MEAL_CRAFTING_REQUEST, world);
	}

	public boolean hasBoneMeal()
	{
		return !getBoneMealStack().isEmpty();
	}

	public boolean canUseBoneMeal()
	{
		return getSettlerSkill() >= BONE_MEAL_SKILL;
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

	private boolean canUseShears()
	{
		return getSettlerSkill() >= SHEARS_LEAF_COLLECT_SKILL;
	}

	public ItemStack getUsableShearsStack()
	{
		if (!canUseShears())
			return ItemStack.EMPTY;

		for (int slot = 0; slot < getInventory().size(); slot++)
		{
			ItemStack stack = getInventory().getStack(slot);
			if (!stack.isEmpty() && stack.getItem() == Items.SHEARS)
				return stack;
		}

		return ItemStack.EMPTY;
	}
}
