package com.frontier.goals.farmer;

import java.util.EnumSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.frontier.entities.settler.FarmerEntity;
import com.frontier.entities.settler.WorkTask;
import com.frontier.pathing.SettlerNavigation;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CaveVines;
import net.minecraft.block.CropBlock;
import net.minecraft.block.PlantBlock;
import net.minecraft.block.SweetBerryBushBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.item.BlockItem;
import net.minecraft.item.BoneMealItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.property.IntProperty;
import net.minecraft.state.property.Property;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.event.GameEvent;

public class SettlerFarmingGoal extends Goal
{
	static final double WORK_DISTANCE_SQUARED = 4.0D;
	private static final double WORK_APPROACH_DISTANCE_SQUARED = 2.0D;
	static final int REPATH_COOLDOWN_TICKS = 20;
	static final int HOE_EQUIP_LINGER_TICKS = 100;
	static final int TARGET_STUCK_TIMEOUT_TICKS = 100;
	static final int SKIPPED_TARGET_COOLDOWN_TICKS = 200;
	static final int CROP_INSPECTION_MIN_TICKS = 60;
	static final int CROP_INSPECTION_RANDOM_TICKS = 80;
	static final int CROP_INSPECTION_HARVEST_CHECK_TICKS = 100;
	static final int CROP_INSPECTION_SUPPORT_CHECK_TICKS = 200;
	static final int FARMLAND_WATER_RADIUS = 4;
	static final int FARM_BLOCK_SCAN_CACHE_TICKS = 20;
	public static final int TILL_ATTEMPT_SKILL_XP = 3;
	public static final int TILL_SUCCESS_SKILL_XP = 2;
	public static final int PLANT_ATTEMPT_SKILL_XP = 3;
	public static final int PLANT_SUCCESS_SKILL_XP = 2;
	public static final int HARVEST_ATTEMPT_SKILL_XP = 4;
	public static final int HARVEST_SUCCESS_SKILL_XP = 3;
	public static final int SEED_FETCH_SKILL_XP = 3;
	public static final int CROP_INSPECTION_SKILL_XP = 1;
	public static final int BONE_MEAL_SKILL_XP = 2;
	static final float FARM_WORK_HUNGER_DRAIN_CHANCE = 0.05F;

	static final Direction[] CARDINAL_DIRECTIONS = new Direction[]
	{
		Direction.NORTH,
		Direction.SOUTH,
		Direction.EAST,
		Direction.WEST
	};
	
	static final int[][] PLANTING_NEIGHBOR_OFFSETS = new int[][]
	{
		{ -1, -1 },
		{ -1, 0 },
		{ -1, 1 },
		{ 0, -1 },
		{ 0, 1 },
		{ 1, -1 },
		{ 1, 0 },
		{ 1, 1 }
	};

	final FarmerEntity farmer;
	final double speed;
	private final HarvestingTask harvestingTask = new HarvestingTask(this);
	private final PlantingTask plantingTask = new PlantingTask(this);
	private final TillingTask tillingTask = new TillingTask(this);
	private final SeedGatheringTask seedGatheringTask = new SeedGatheringTask(this);
	private final CropInspectionTask cropInspectionTask = new CropInspectionTask(this);
	FarmingMode mode = FarmingMode.PLANTING_SEEDS;
	BlockPos targetCropPos;
	BlockPos depositContainerPos;
	FarmerEntity.StorageItemsTarget seedStorageTarget;
	int seedSlot = -1;
	int repathCooldown;
	int nextWorkAge;
	int nextCropInspectionAge;
	int nextCropInspectionHarvestCheckAge;
	int nextCropInspectionSupportCheckAge;
	BlockPos trackedTargetPos;
	int trackedTargetStartAge;
	int trackedTargetLastProgressAge;
	double trackedTargetBestDistanceSquared;
	final Map<BlockPos, Integer> skippedWorkTargets = new HashMap<>();
	final List<BlockPos> skippedDepositContainers = new ArrayList<>();
	Set<BlockPos> plantedCropPositionsCache = Collections.emptySet();
	int plantedCropPositionsCacheAge = Integer.MIN_VALUE;
	Set<BlockPos> connectedFarmlandCache = Collections.emptySet();
	int connectedFarmlandCacheAge = Integer.MIN_VALUE;
	Set<BlockPos> harvestCandidatePositionsCache = Collections.emptySet();
	int harvestCandidatePositionsCacheAge = Integer.MIN_VALUE;

	public SettlerFarmingGoal(FarmerEntity farmer, double speed)
	{
		this.farmer = farmer;
		this.speed = speed;
		this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
	}

	@Override
	public boolean canStart()
	{
		if (farmer.isMovementPausedForInteraction() || !(farmer.getWorld() instanceof ServerWorld))
			return false;

		if (farmer.hasInventoryCrops() && farmer.shouldDepositCropsBeforeHome())
		{
			mode = FarmingMode.DEPOSITING_CROPS;
			return refreshTargetForMode();
		}

		if (!canWorkToday())
			return false;

		mode = chooseMode();
		return refreshTargetForMode();
	}

	@Override
	public void start()
	{
		setFarmerStateForMode();
		repathCooldown = 0;
		int pauseTicks = farmer.consumeFarmWorkPauseTicks();
		if (pauseTicks > 0 && nextWorkAge > 0)
			nextWorkAge += pauseTicks;
		nextWorkAge = Math.max(nextWorkAge, farmer.age);
		scheduleCropInspectionPriorityChecks();
	}

	@Override
	public boolean shouldContinue()
	{
		if (mode == FarmingMode.DEPOSITING_CROPS)
			return !farmer.isMovementPausedForInteraction()
				&& farmer.getWorld() instanceof ServerWorld
				&& (farmer.isLingeringAfterStorageInteraction() || farmer.hasInventoryCrops() && depositContainerPos != null);

		if (!canWorkToday())
			return false;

		if (mode == FarmingMode.GATHERING_SEEDS)
			return farmer.isLingeringAfterStorageInteraction()
				|| hasUsableSeedStorageTarget()
				|| (seedStorageTarget == null && !hasInventoryPlantingTarget() && refreshSeedStorageTarget());

		if (mode == FarmingMode.TILLING_LAND)
			return hasUsableTillingTarget();
		if (mode == FarmingMode.INSPECTING_CROPS)
			return hasUsableInspectingTarget()
				|| farmer.getWorld() instanceof ServerWorld world && hasInspectionWork(world);

		return hasUsableTargetForMode() || refreshTargetForMode();
	}

	@Override
	public boolean canStop()
	{
		return (mode != FarmingMode.GATHERING_SEEDS && mode != FarmingMode.DEPOSITING_CROPS)
			|| !farmer.isLingeringAfterStorageInteraction();
	}

	@Override
	public void tick()
	{
		if (!(farmer.getWorld() instanceof ServerWorld world))
			return;

		if (mode == FarmingMode.DEPOSITING_CROPS)
		{
			tickCropDepositing(world);
			return;
		}

		switchToHigherPriorityMode(world);

		if (mode == FarmingMode.HARVESTING_CROPS)
			tickHarvesting(world);
		else if (mode == FarmingMode.PLANTING_SEEDS)
			tickPlanting(world);
		else if (mode == FarmingMode.TILLING_LAND)
			tickTilling(world);
		else if (mode == FarmingMode.GATHERING_SEEDS)
			tickSeedGathering(world);
		else if (mode == FarmingMode.INSPECTING_CROPS)
			tickInspectingCrops(world);
	}

	@Override
	public void stop()
	{
		farmer.getNavigation().stop();
		targetCropPos = null;
		depositContainerPos = null;
		seedStorageTarget = null;
		seedSlot = -1;
		repathCooldown = 0;
		trackedTargetPos = null;
	}

	boolean canWorkToday()
	{
		return farmer.shouldWorkAtFarmPlot()
			&& farmer.getWorld() instanceof ServerWorld;
	}

	FarmingMode chooseMode()
	{
		if (farmer.getWorld() instanceof ServerWorld world)
		{
			FarmingMode persistedMode = getPersistedMode();
			if (persistedMode != null && hasAvailableWorkForMode(world, persistedMode))
				return persistedMode;

			if (findHarvestingTarget(world) != null)
				return FarmingMode.HARVESTING_CROPS;

			if (findPlantingTarget(world) != null)
				return FarmingMode.PLANTING_SEEDS;

			if (findSeedStorageTarget(world) != null)
				return FarmingMode.GATHERING_SEEDS;

			if (findTillingTarget(world) != null)
				return FarmingMode.TILLING_LAND;

			if (findInspectingCropTarget(world) != null)
				return FarmingMode.INSPECTING_CROPS;
		}

		return FarmingMode.PLANTING_SEEDS;
	}

	FarmingMode getPersistedMode()
	{
		FarmerState persistedState = farmer.getFarmingActivityState();
		if (persistedState == FarmerState.HARVEST_CROPS)
			return FarmingMode.HARVESTING_CROPS;
		if (persistedState == FarmerState.PLANT_CROPS)
			return FarmingMode.PLANTING_SEEDS;
		if (persistedState == FarmerState.TILL_SOIL)
			return FarmingMode.TILLING_LAND;
		if (persistedState == FarmerState.GATHER_SEEDS)
			return FarmingMode.GATHERING_SEEDS;
		if (persistedState == FarmerState.INSPECT_CROPS)
			return FarmingMode.INSPECTING_CROPS;

		return null;
	}

	boolean hasAvailableWorkForMode(ServerWorld world, FarmingMode farmingMode)
	{
		if (farmingMode == FarmingMode.HARVESTING_CROPS)
			return findHarvestingTarget(world) != null;
		if (farmingMode == FarmingMode.PLANTING_SEEDS)
			return findPlantingTarget(world) != null;
		if (farmingMode == FarmingMode.TILLING_LAND)
			return findTillingTarget(world) != null;
		if (farmingMode == FarmingMode.GATHERING_SEEDS)
			return findSeedStorageTarget(world) != null;
		if (farmingMode == FarmingMode.INSPECTING_CROPS)
			return hasInspectionWork(world);

		return false;
	}

	boolean refreshTargetForMode()
	{
		if (mode == FarmingMode.HARVESTING_CROPS)
			return refreshHarvestingTarget();
		if (mode == FarmingMode.PLANTING_SEEDS)
			return refreshPlantingTarget();
		if (mode == FarmingMode.TILLING_LAND)
			return refreshTillingTarget();
		if (mode == FarmingMode.GATHERING_SEEDS)
			return refreshSeedStorageTarget();
		if (mode == FarmingMode.INSPECTING_CROPS)
			return refreshInspectingTarget();
		if (mode == FarmingMode.DEPOSITING_CROPS)
			return refreshDepositTarget();

		return false;
	}

	boolean switchToHigherPriorityMode(ServerWorld world)
	{
		if (mode == FarmingMode.GATHERING_SEEDS)
			return false;

		if (mode == FarmingMode.INSPECTING_CROPS)
		{
			if (targetCropPos != null && isHarvestableTarget(world, targetCropPos))
				return switchMode(FarmingMode.HARVESTING_CROPS);

			if (farmer.age >= nextCropInspectionHarvestCheckAge)
			{
				nextCropInspectionHarvestCheckAge = farmer.age + CROP_INSPECTION_HARVEST_CHECK_TICKS;
				if (findHarvestingTarget(world) != null)
					return switchMode(FarmingMode.HARVESTING_CROPS);
			}

			if (farmer.age < nextCropInspectionSupportCheckAge)
				return false;

			nextCropInspectionSupportCheckAge = farmer.age + CROP_INSPECTION_SUPPORT_CHECK_TICKS;
			return switchToAvailableSupportMode(world);
		}

		if (mode != FarmingMode.HARVESTING_CROPS && findHarvestingTarget(world) != null)
			return switchMode(FarmingMode.HARVESTING_CROPS);

		if (mode == FarmingMode.TILLING_LAND && findPlantingTarget(world) != null)
			return switchMode(FarmingMode.PLANTING_SEEDS);
		return false;
	}

	boolean switchToAvailableSupportMode(ServerWorld world)
	{
		if (findPlantingTarget(world) != null)
			return switchMode(FarmingMode.PLANTING_SEEDS);
		if (findSeedStorageTarget(world) != null)
			return switchMode(FarmingMode.GATHERING_SEEDS);
		if (findTillingTarget(world) != null)
			return switchMode(FarmingMode.TILLING_LAND);

		return false;
	}

	boolean switchMode(FarmingMode newMode)
	{
		if (mode == newMode)
			return false;

		mode = newMode;
		targetCropPos = null;
		seedStorageTarget = null;
		seedSlot = -1;
		repathCooldown = 0;
		nextWorkAge = farmer.age;
		scheduleCropInspectionPriorityChecks();
		setFarmerStateForMode();
		return refreshTargetForMode();
	}

	void scheduleCropInspectionPriorityChecks()
	{
		int stagger = Math.floorMod(farmer.getId(), 20);
		nextCropInspectionHarvestCheckAge = farmer.age + CROP_INSPECTION_HARVEST_CHECK_TICKS + stagger;
		nextCropInspectionSupportCheckAge = farmer.age + CROP_INSPECTION_SUPPORT_CHECK_TICKS + stagger;
	}

	void setFarmerStateForMode()
	{
		if (mode == FarmingMode.HARVESTING_CROPS)
			farmer.setState(FarmerState.HARVEST_CROPS);
		else if (mode == FarmingMode.PLANTING_SEEDS)
			farmer.setState(FarmerState.PLANT_CROPS);
		else if (mode == FarmingMode.TILLING_LAND)
			farmer.setState(FarmerState.TILL_SOIL);
		else if (mode == FarmingMode.GATHERING_SEEDS)
			farmer.setState(FarmerState.GATHER_SEEDS);
		else if (mode == FarmingMode.INSPECTING_CROPS)
			farmer.setState(FarmerState.INSPECT_CROPS);
		else if (mode == FarmingMode.DEPOSITING_CROPS)
			farmer.setState(FarmerState.DEPOSIT_CROPS);
	}

	boolean hasUsableTargetForMode()
	{
		if (mode == FarmingMode.HARVESTING_CROPS)
			return hasUsableHarvestTarget();
		if (mode == FarmingMode.PLANTING_SEEDS)
			return hasUsablePlantingTarget();
		if (mode == FarmingMode.TILLING_LAND)
			return hasUsableTillingTarget();
		if (mode == FarmingMode.INSPECTING_CROPS)
			return hasUsableInspectingTarget();

		return false;
	}

	void tickHarvesting(ServerWorld world)
	{
		harvestingTask.tick(world);
	}

	void tickPlanting(ServerWorld world)
	{
		plantingTask.tick(world);
	}

	void tickTilling(ServerWorld world)
	{
		tillingTask.tick(world);
	}

	void tickSeedGathering(ServerWorld world)
	{
		seedGatheringTask.tick(world);
	}

	void tickInspectingCrops(ServerWorld world)
	{
		cropInspectionTask.tick(world);
	}

	void tickCropDepositing(ServerWorld world)
	{
		if (depositContainerPos == null && !refreshDepositTarget())
			return;

		FarmerEntity.StorageFetchResult depositResult = farmer.tickDepositCropsToStorage(world, depositContainerPos, speed);
		if (depositResult == FarmerEntity.StorageFetchResult.PARTIAL_TRANSFER)
			return;

		if (depositResult == FarmerEntity.StorageFetchResult.TRANSFERRED)
		{
			skippedDepositContainers.clear();
			if (farmer.hasInventoryCrops())
				depositContainerPos = null;
		}
		else if (depositResult == FarmerEntity.StorageFetchResult.TARGET_MISSING || depositResult == FarmerEntity.StorageFetchResult.TRANSFER_FAILED)
		{
			if (depositContainerPos != null && !skippedDepositContainers.contains(depositContainerPos))
				skippedDepositContainers.add(depositContainerPos);
			depositContainerPos = null;
		}
	}

	boolean refreshDepositTarget()
	{
		if (!(farmer.getWorld() instanceof ServerWorld world))
			return false;

		depositContainerPos = farmer.findCropDepositContainer(world, skippedDepositContainers);
		if (depositContainerPos == null)
		{
			skippedDepositContainers.clear();
			depositContainerPos = farmer.findCropDepositContainer(world, skippedDepositContainers);
		}

		return depositContainerPos != null;
	}

	boolean refreshHarvestingTarget()
	{
		return harvestingTask.refreshTarget();
	}

	boolean refreshPlantingTarget()
	{
		return plantingTask.refreshTarget();
	}

	boolean refreshTillingTarget()
	{
		return tillingTask.refreshTarget();
	}

	boolean refreshInspectingTarget()
	{
		return cropInspectionTask.refreshTarget();
	}

	boolean refreshSeedStorageTarget()
	{
		return seedGatheringTask.refreshTarget();
	}

	boolean hasUsableHarvestTarget()
	{
		return harvestingTask.hasUsableTarget();
	}

	boolean hasUsablePlantingTarget()
	{
		return plantingTask.hasUsableTarget();
	}

	boolean hasUsableTillingTarget()
	{
		return tillingTask.hasUsableTarget();
	}

	boolean hasUsableSeedStorageTarget()
	{
		return seedGatheringTask.hasUsableTarget();
	}

	boolean hasInspectionWork(ServerWorld world)
	{
		return findHarvestingTarget(world) == null
			&& findPlantingTarget(world) == null
			&& findSeedStorageTarget(world) == null
			&& findTillingTarget(world) == null
			&& findInspectingCropTarget(world) != null;
	}

	boolean hasUsableInspectingTarget()
	{
		return cropInspectionTask.hasUsableTarget();
	}

	void inspectCrop(ServerWorld world)
	{
		if (targetCropPos == null || !isPlantedCrop(world, targetCropPos) || !needsInspection(world, targetCropPos))
			return;

		farmer.addSettlerSkillXp(CROP_INSPECTION_SKILL_XP);
		if (!farmer.canUseBoneMeal())
			return;

		ItemStack boneMealStack = farmer.getBoneMealStack();
		if (boneMealStack.isEmpty())
		{
			farmer.requestBoneMealIfAvailable(world);
			return;
		}

		if (BoneMealItem.useOnFertilizable(boneMealStack, world, targetCropPos))
		{
			world.syncWorldEvent(1505, targetCropPos, 0);
			farmer.equipFarmingHoe(boneMealStack, HOE_EQUIP_LINGER_TICKS);
			farmer.triggerWorkSwing();
			farmer.addSettlerSkillXp(BONE_MEAL_SKILL_XP);
			farmer.syncInventory();
			farmer.markDirty();
			invalidateFarmBlockScanCaches();
		}
	}

	boolean harvestCrop(ServerWorld world)
	{
		if (targetCropPos == null || !isHarvestableTarget(world, targetCropPos))
			return false;

		rollFarmWorkHungerDrain();
		farmer.addSettlerSkillXp(HARVEST_ATTEMPT_SKILL_XP);
		if (!farmer.rollFarmWorkSuccess())
		{
			damageHoeForFailedWork();
			farmer.triggerWorkSwing();
			farmer.syncInventory();
			farmer.markDirty();
			return true;
		}

		BlockState cropState = world.getBlockState(targetCropPos);
		if (harvestPersistentBlock(world, targetCropPos, cropState))
			return true;

		BlockEntity blockEntity = world.getBlockEntity(targetCropPos);
		List<ItemStack> drops = Block.getDroppedStacks(cropState, world, targetCropPos, blockEntity, farmer, farmer.getBestUsableHoeStack());
		addHarvestBonus(cropState, drops);
		if (!world.breakBlock(targetCropPos, false, farmer, World.MAX_UPDATE_DEPTH))
			return false;

		collectDrops(world, targetCropPos, drops);

		farmer.triggerWorkSwing();
		playBreakSound(world, targetCropPos, cropState);
		farmer.addSettlerSkillXp(HARVEST_SUCCESS_SKILL_XP);
		farmer.syncInventory();
		farmer.markDirty();
		invalidateFarmBlockScanCaches();
		targetCropPos = null;
		return true;
	}

	boolean harvestPersistentBlock(ServerWorld world, BlockPos pos, BlockState state)
	{
		if (state.getBlock() instanceof SweetBerryBushBlock && state.get(SweetBerryBushBlock.AGE) > 1)
		{
			int age = state.get(SweetBerryBushBlock.AGE);
			int berryCount = 1 + world.getRandom().nextInt(2) + (age == SweetBerryBushBlock.MAX_AGE ? 1 : 0);
			if (farmer.shouldGrantHarvestBonus())
				berryCount++;
			collectDrop(world, pos, new ItemStack(Items.SWEET_BERRIES, berryCount));
			BlockState harvestedState = state.with(SweetBerryBushBlock.AGE, 1);
			world.setBlockState(pos, harvestedState, Block.NOTIFY_LISTENERS);
			world.emitGameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Emitter.of(farmer, harvestedState));
			playSweetBerryHarvestSound(world, pos);
			finishPersistentHarvest();
			return true;
		}

		if (CaveVines.hasBerries(state))
		{
			collectDrop(world, pos, new ItemStack(Items.GLOW_BERRIES, farmer.shouldGrantHarvestBonus() ? 2 : 1));
			BlockState harvestedState = state.with(CaveVines.BERRIES, false);
			world.setBlockState(pos, harvestedState, Block.NOTIFY_LISTENERS);
			world.emitGameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Emitter.of(farmer, harvestedState));
			playCaveVinesHarvestSound(world, pos);
			finishPersistentHarvest();
			return true;
		}

		IntProperty ageProperty = getAgeProperty(state);
		if (ageProperty != null && isGenericPersistentHarvestable(world, pos, state, ageProperty))
		{
			List<ItemStack> harvestDrops = getGenericPersistentHarvestDrops(world, pos, state);
			if (harvestDrops.isEmpty())
				return false;

			addHarvestBonus(state, harvestDrops);
			collectDrops(world, pos, harvestDrops);
			BlockState harvestedState = state.with(ageProperty, getMinAge(ageProperty));
			world.setBlockState(pos, harvestedState, Block.NOTIFY_LISTENERS);
			world.emitGameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Emitter.of(farmer, harvestedState));
			playPlantSound(world, pos, state);
			finishPersistentHarvest();
			return true;
		}

		return false;
	}

	void finishPersistentHarvest()
	{
		farmer.triggerWorkSwing();
		farmer.addSettlerSkillXp(HARVEST_SUCCESS_SKILL_XP);
		farmer.syncInventory();
		farmer.markDirty();
		invalidateFarmBlockScanCaches();
		targetCropPos = null;
	}

	void collectDrops(ServerWorld world, BlockPos pos, List<ItemStack> drops)
	{
		for (ItemStack drop : drops)
			collectDrop(world, pos, drop.copy());
	}

	void collectDrop(ServerWorld world, BlockPos pos, ItemStack stack)
	{
		if (stack.isEmpty())
			return;

		ItemStack remainder = farmer.getInventory().addStack(stack);
		if (!remainder.isEmpty())
			Block.dropStack(world, pos, remainder);
	}

	void addHarvestBonus(BlockState cropState, List<ItemStack> drops)
	{
		if (!farmer.shouldGrantHarvestBonus() || drops.isEmpty())
			return;

		for (ItemStack drop : drops)
		{
			if (!drop.isEmpty() && !isPlantingItemForBlock(drop, cropState.getBlock()))
			{
				drop.increment(1);
				return;
			}
		}

		for (ItemStack drop : drops)
		{
			if (!drop.isEmpty())
			{
				drop.increment(1);
				return;
			}
		}
	}

	void damageHoeForFailedWork()
	{
		ItemStack hoeStack = farmer.getBestUsableHoeStack();
		if (!hoeStack.isEmpty() && hoeStack.isDamageable())
		{
			farmer.equipFarmingHoe(hoeStack, HOE_EQUIP_LINGER_TICKS);
			damageHoeStack(hoeStack);
		}
	}

	void damageHoeStack(ItemStack hoeStack)
	{
		if (hoeStack == null || hoeStack.isEmpty() || !hoeStack.isDamageable())
			return;

		hoeStack.damage(1, farmer, EquipmentSlot.MAINHAND);
		if (!hoeStack.isEmpty())
			farmer.updateDisplayedFarmingHoe(hoeStack);
		else
			farmer.clearMissingFarmingHoeEquipment();
	}

	boolean plantSeed(ServerWorld world)
	{
		if (seedSlot < 0 || targetCropPos == null)
			return false;

		ItemStack stack = farmer.getInventory().getStack(seedSlot);
		if (!isPlantableSeed(stack, world, targetCropPos))
			return false;

		rollFarmWorkHungerDrain();
		farmer.addSettlerSkillXp(PLANT_ATTEMPT_SKILL_XP);
		if (!farmer.rollFarmWorkSuccess())
		{
			stack.decrement(1);
			if (stack.isEmpty())
			{
				farmer.getInventory().setStack(seedSlot, ItemStack.EMPTY);
				seedSlot = -1;
				targetCropPos = null;
			}

			farmer.triggerWorkSwing();
			farmer.syncInventory();
			farmer.markDirty();
			return true;
		}

		Block block = ((BlockItem) stack.getItem()).getBlock();
		BlockState cropState = block.getDefaultState();
		if (!world.setBlockState(targetCropPos, cropState))
			return false;

		stack.decrement(1);
		if (stack.isEmpty())
			farmer.getInventory().setStack(seedSlot, ItemStack.EMPTY);

		farmer.triggerWorkSwing();
		playPlantSound(world, targetCropPos, cropState);
		farmer.addSettlerSkillXp(PLANT_SUCCESS_SKILL_XP);
		farmer.syncInventory();
		farmer.markDirty();
		invalidateFarmBlockScanCaches();
		targetCropPos = null;
		seedSlot = -1;
		return true;
	}

	boolean tillDirt(ServerWorld world)
	{
		if (targetCropPos == null || !hasUsableTillingTarget())
			return false;

		ItemStack hoeStack = farmer.getBestUsableHoeStack();
		if (hoeStack.isEmpty() || !hoeStack.isDamageable())
			return false;

		farmer.equipFarmingHoe(hoeStack, HOE_EQUIP_LINGER_TICKS);
		rollFarmWorkHungerDrain();
		farmer.addSettlerSkillXp(TILL_ATTEMPT_SKILL_XP);
		if (!farmer.rollFarmWorkSuccess())
		{
			damageHoeStack(hoeStack);
			farmer.triggerWorkSwing();
			playTillSound(world, targetCropPos);
			farmer.syncInventory();
			farmer.markDirty();
			return true;
		}

		if (!world.setBlockState(targetCropPos, Blocks.FARMLAND.getDefaultState()))
			return false;

		if (!farmer.shouldSaveSuccessfulHoeDurability())
			hoeStack.damage(1, farmer, EquipmentSlot.MAINHAND);
		if (!hoeStack.isEmpty())
			farmer.updateDisplayedFarmingHoe(hoeStack);
		else
			farmer.clearMissingFarmingHoeEquipment();

		farmer.triggerWorkSwing();
		playTillSound(world, targetCropPos);
		farmer.addSettlerSkillXp(TILL_SUCCESS_SKILL_XP);
		farmer.syncInventory();
		farmer.markDirty();
		invalidateFarmBlockScanCaches();
		targetCropPos = null;
		return true;
	}

	void rollFarmWorkHungerDrain()
	{
		if (farmer.getRandom().nextFloat() < FARM_WORK_HUNGER_DRAIN_CHANCE)
			farmer.decreaseSettlerHunger(1);
	}

	PlantingTarget findPlantingTarget(ServerWorld world)
	{
		Set<BlockPos> plantedCrops = findPlantedCropPositions(world);
		if (plantedCrops.isEmpty())
			return findStarterPlantingTarget(world);

		return findAdjacentPlantingTarget(world, plantedCrops);
	}

	boolean hasInventoryPlantingTarget()
	{
		return farmer.getWorld() instanceof ServerWorld world && findPlantingTarget(world) != null;
	}

	PlantingTarget findStarterPlantingTarget(ServerWorld world)
	{
		for (BlockPos farmlandPos : farmer.getAssignedFarmlandBlocks())
		{
			BlockPos cropPos = farmlandPos.up();
			if (isSkippedWorkTarget(cropPos))
				continue;

			int slot = findPlantableSeedSlot(world, cropPos);
			if (slot >= 0)
				return new PlantingTarget(cropPos, slot);
		}

		return null;
	}

	PlantingTarget findStarterPlantingTarget(ServerWorld world, ItemStack seedStack)
	{
		for (BlockPos farmlandPos : farmer.getAssignedFarmlandBlocks())
		{
			BlockPos cropPos = farmlandPos.up();
			if (!isSkippedWorkTarget(cropPos) && isPlantableSeed(seedStack, world, cropPos))
				return new PlantingTarget(cropPos, -1);
		}

		return null;
	}

	PlantingTarget findAdjacentPlantingTarget(ServerWorld world, Set<BlockPos> plantedCrops)
	{
		for (BlockPos plantedCropPos : plantedCrops)
		{
			for (int[] offset : PLANTING_NEIGHBOR_OFFSETS)
			{
				BlockPos candidateFarmlandPos = plantedCropPos.down().add(offset[0], 0, offset[1]);
				if (!farmer.hasAssignedFarmland(candidateFarmlandPos))
					continue;

				BlockPos candidateCropPos = candidateFarmlandPos.up();
				if (isSkippedWorkTarget(candidateCropPos))
					continue;

				Block localCropBlock = findMostCommonSurroundingCropBlock(world, candidateCropPos);
				int slot = findPreferredPlantableSeedSlot(world, candidateCropPos, localCropBlock);
				if (slot >= 0)
					return new PlantingTarget(candidateCropPos, slot);
			}
		}

		return null;
	}

	PlantingTarget findAdjacentPlantingTarget(ServerWorld world, Set<BlockPos> plantedCrops, ItemStack seedStack)
	{
		for (BlockPos plantedCropPos : plantedCrops)
		{
			for (int[] offset : PLANTING_NEIGHBOR_OFFSETS)
			{
				BlockPos candidateFarmlandPos = plantedCropPos.down().add(offset[0], 0, offset[1]);
				if (!farmer.hasAssignedFarmland(candidateFarmlandPos))
					continue;

				BlockPos candidateCropPos = candidateFarmlandPos.up();
				if (isSkippedWorkTarget(candidateCropPos))
					continue;

				Block localCropBlock = findMostCommonSurroundingCropBlock(world, candidateCropPos);
				if (localCropBlock != null
					&& !seedStackMatchesCropBlock(seedStack, localCropBlock))
					continue;

				if (isPlantableSeed(seedStack, world, candidateCropPos))
					return new PlantingTarget(candidateCropPos, -1);
			}
		}

		return null;
	}

	Block findMostCommonSurroundingCropBlock(ServerWorld world, BlockPos cropPos)
	{
		Map<Block, Integer> cropCounts = new HashMap<>();
		Block mostCommonCrop = null;
		int mostCommonCount = 0;

		for (int[] offset : PLANTING_NEIGHBOR_OFFSETS)
		{
			BlockPos neighborPos = cropPos.add(offset[0], 0, offset[1]);
			BlockState neighborState = world.getBlockState(neighborPos);
			if (!isPlantedCrop(world, neighborPos))
				continue;

			Block cropBlock = neighborState.getBlock();
			int count = cropCounts.getOrDefault(cropBlock, 0) + 1;
			cropCounts.put(cropBlock, count);
			if (count > mostCommonCount)
			{
				mostCommonCrop = cropBlock;
				mostCommonCount = count;
			}
		}

		return mostCommonCrop;
	}

	boolean seedMatchesLocalCropMajority(ServerWorld world, int slot, BlockPos cropPos)
	{
		Block mostCommonCropBlock = findMostCommonSurroundingCropBlock(world, cropPos);
		if (mostCommonCropBlock == null)
			return true;

		return seedSlotMatchesCropBlock(slot, mostCommonCropBlock);
	}

	Set<BlockPos> findPlantedCropPositions(ServerWorld world)
	{
		if (isFarmBlockScanCacheValid(plantedCropPositionsCacheAge))
			return plantedCropPositionsCache;

		Set<BlockPos> crops = new HashSet<>();
		for (BlockPos farmlandPos : farmer.getAssignedFarmlandBlocks())
		{
			BlockPos cropPos = farmlandPos.up();
			if (isPlantedCrop(world, cropPos))
				crops.add(cropPos);
		}

		plantedCropPositionsCache = crops;
		plantedCropPositionsCacheAge = farmer.age;
		return crops;
	}

	BlockPos findHarvestingTarget(ServerWorld world)
	{
		BlockPos nearestTarget = null;
		double nearestDistance = Double.MAX_VALUE;

		for (BlockPos cropPos : getHarvestCandidatePositions(world))
		{
			if (!isHarvestableTarget(world, cropPos) || isSkippedWorkTarget(cropPos))
				continue;

			double distance = farmer.getPos().squaredDistanceTo(Vec3d.ofCenter(cropPos));
			if (distance < nearestDistance)
			{
				nearestDistance = distance;
				nearestTarget = cropPos;
			}
		}

		return nearestTarget;
	}

	BlockPos findInspectingCropTarget(ServerWorld world)
	{
		List<BlockPos> cropPositions = new ArrayList<>();
		for (BlockPos cropPos : findPlantedCropPositions(world))
			if (!cropPos.equals(targetCropPos) && needsInspection(world, cropPos))
				cropPositions.add(cropPos);

		if (cropPositions.isEmpty() && targetCropPos != null && isPlantedCrop(world, targetCropPos) && needsInspection(world, targetCropPos))
			return targetCropPos;
		if (cropPositions.isEmpty())
			return null;

		return cropPositions.get(world.getRandom().nextInt(cropPositions.size()));
	}

	Set<BlockPos> getHarvestCandidatePositions(ServerWorld world)
	{
		if (isFarmBlockScanCacheValid(harvestCandidatePositionsCacheAge))
			return harvestCandidatePositionsCache;

		Set<BlockPos> candidates = new HashSet<>();
		for (BlockPos farmlandPos : farmer.getAssignedFarmlandBlocks())
		{
			candidates.add(farmlandPos.up());
			for (Direction direction : CARDINAL_DIRECTIONS)
				candidates.add(farmlandPos.offset(direction).up());
		}

		harvestCandidatePositionsCache = candidates;
		harvestCandidatePositionsCacheAge = farmer.age;
		return candidates;
	}

	BlockPos findTillingTarget(ServerWorld world)
	{
		BlockPos nearestTarget = null;
		double nearestDistance = Double.MAX_VALUE;
		Set<BlockPos> connectedFarmland = getConnectedFarmlandPositions(world);
		Set<BlockPos> checkedDirt = new HashSet<>();

		for (BlockPos farmlandPos : connectedFarmland)
		{
			for (Direction direction : CARDINAL_DIRECTIONS)
			{
				BlockPos dirtPos = farmlandPos.offset(direction);
				if (!checkedDirt.add(dirtPos)
					|| isSkippedWorkTarget(dirtPos)
					|| !isTillableDirt(world, dirtPos)
					|| !hasWaterForFarmland(world, dirtPos))
					continue;

				double distance = farmer.getPos().squaredDistanceTo(Vec3d.ofCenter(dirtPos));
				if (distance < nearestDistance)
				{
					nearestDistance = distance;
					nearestTarget = dirtPos;
				}
			}
		}

		return nearestTarget;
	}

	FarmerEntity.StorageItemsTarget findSeedStorageTarget(ServerWorld world)
	{
		return farmer.findStorageItemsTarget(world, farmer.getConstructedOwnedWarehouseTownHallStorageStructures(), stack -> getSeedFetchRequestCount(world, stack));
	}

	Item getSingleSeedTargetItem(FarmerEntity.StorageItemsTarget storageTarget)
	{
		if (storageTarget == null || storageTarget.items == null || storageTarget.items.size() != 1)
			return null;

		return storageTarget.items.keySet().iterator().next();
	}

	int getSeedFetchRequestCount(ServerWorld world, ItemStack seedStack)
	{
		if (seedStack.isEmpty() || !canAcceptItem(seedStack.getItem()) || !isNeededSeedStack(world, seedStack))
			return 0;

		return getSeedFetchRequestCount(seedStack.getItem());
	}

	int getSeedFetchRequestCount(Item seedItem)
	{
		if (seedItem == null)
			return 0;

		int inventoryCount = 0;
		for (int slot = 0; slot < farmer.getInventory().size(); slot++)
		{
			ItemStack stack = farmer.getInventory().getStack(slot);
			if (!stack.isEmpty() && stack.getItem() == seedItem)
				inventoryCount += stack.getCount();
		}

		return Math.max(0, farmer.getSeedFetchTargetCount() - inventoryCount);
	}

	boolean isAllowedPlantingPosition(ServerWorld world, BlockPos farmlandPos)
	{
		Set<BlockPos> plantedCrops = findPlantedCropPositions(world);
		if (plantedCrops.isEmpty())
			return true;

		for (int[] offset : PLANTING_NEIGHBOR_OFFSETS)
			if (plantedCrops.contains(farmlandPos.up().add(offset[0], 0, offset[1])))
				return true;

		return false;
	}

	boolean isAssignedFarmland(BlockPos farmlandPos)
	{
		return farmer.hasAssignedFarmland(farmlandPos);
	}

	Set<BlockPos> getConnectedFarmlandPositions(ServerWorld world)
	{
		if (isFarmBlockScanCacheValid(connectedFarmlandCacheAge))
			return connectedFarmlandCache;

		Set<BlockPos> connectedFarmland = new HashSet<>();
		Set<BlockPos> frontier = new HashSet<>();

		for (BlockPos farmlandPos : farmer.getAssignedFarmlandBlocks())
			if (world.getBlockState(farmlandPos).isOf(Blocks.FARMLAND) && connectedFarmland.add(farmlandPos))
				frontier.add(farmlandPos);

		while (!frontier.isEmpty())
		{
			Set<BlockPos> nextFrontier = new HashSet<>();
			for (BlockPos farmlandPos : frontier)
			{
				for (Direction direction : CARDINAL_DIRECTIONS)
				{
					BlockPos neighbor = farmlandPos.offset(direction);
					if (world.getBlockState(neighbor).isOf(Blocks.FARMLAND) && connectedFarmland.add(neighbor))
						nextFrontier.add(neighbor);
				}
			}

			frontier = nextFrontier;
		}

		connectedFarmlandCache = connectedFarmland;
		connectedFarmlandCacheAge = farmer.age;
		return connectedFarmland;
	}

	@SuppressWarnings("unused")
	BlockPos findSampleEmptyFarmlandCropPos(ServerWorld world)
	{
		for (BlockPos farmlandPos : farmer.getAssignedFarmlandBlocks())
			if (isEmptyFarmlandCropPos(world, farmlandPos))
				return farmlandPos.up();
		return null;
	}

	boolean isFarmBlockScanCacheValid(int cacheAge)
	{
		return cacheAge != Integer.MIN_VALUE
			&& farmer.age - cacheAge < FARM_BLOCK_SCAN_CACHE_TICKS;
	}

	void invalidateFarmBlockScanCaches()
	{
		plantedCropPositionsCacheAge = Integer.MIN_VALUE;
		connectedFarmlandCacheAge = Integer.MIN_VALUE;
		harvestCandidatePositionsCacheAge = Integer.MIN_VALUE;
	}

	int findPlantableSeedSlot(ServerWorld world, BlockPos cropPos)
	{
		for (int slot = 0; slot < farmer.getInventory().size(); slot++)
		{
			ItemStack stack = farmer.getInventory().getStack(slot);
			if (isPlantableSeed(stack, world, cropPos))
				return slot;
		}

		return -1;
	}

	int findPlantableSeedSlotForCropBlock(ServerWorld world, BlockPos cropPos, Block cropBlock)
	{
		for (int slot = 0; slot < farmer.getInventory().size(); slot++)
		{
			ItemStack stack = farmer.getInventory().getStack(slot);
			if (seedStackMatchesCropBlock(stack, cropBlock) && isPlantableSeed(stack, world, cropPos))
				return slot;
		}

		return -1;
	}

	int findPreferredPlantableSeedSlot(ServerWorld world, BlockPos cropPos, Block localCropBlock)
	{
		if (localCropBlock != null)
			return findPlantableSeedSlotForCropBlock(world, cropPos, localCropBlock);

		return findPlantableSeedSlot(world, cropPos);
	}

	boolean seedSlotMatchesCropBlock(int slot, Block cropBlock)
	{
		if (slot < 0 || slot >= farmer.getInventory().size())
			return false;

		return seedStackMatchesCropBlock(farmer.getInventory().getStack(slot), cropBlock);
	}

	boolean seedStackMatchesCropBlock(ItemStack stack, Block cropBlock)
	{
		Block seedCropBlock = getCropBlockFromStack(stack);
		if (seedCropBlock == null || cropBlock == null)
			return false;

		if (seedCropBlock == cropBlock)
			return true;

		return registryNamesMatchCrop(stack, seedCropBlock, cropBlock);
	}

	boolean registryNamesMatchCrop(ItemStack stack, Block seedCropBlock, Block cropBlock)
	{
		net.minecraft.util.Identifier cropId = Registries.BLOCK.getId(cropBlock);
		if (cropId == null)
			return false;

		net.minecraft.util.Identifier seedItemId = Registries.ITEM.getId(stack.getItem());
		if (seedItemId != null && registryNamesMatchCrop(seedItemId, cropId))
			return true;

		net.minecraft.util.Identifier seedBlockId = Registries.BLOCK.getId(seedCropBlock);
		return seedBlockId != null && registryNamesMatchCrop(seedBlockId, cropId);
	}

	boolean registryNamesMatchCrop(net.minecraft.util.Identifier seedId, net.minecraft.util.Identifier cropId)
	{
		if (!seedId.getNamespace().equals(cropId.getNamespace()))
			return false;

		String seedName = normalizeCropRegistryPath(seedId.getPath());
		String cropName = normalizeCropRegistryPath(cropId.getPath());
		return seedName.equals(cropName)
			|| seedName.startsWith(cropName + "_")
			|| cropName.startsWith(seedName + "_");
	}

	String normalizeCropRegistryPath(String path)
	{
		String normalized = path.toLowerCase(Locale.ROOT);
		for (String suffix : new String[] { "_seeds", "_seed", "_crops", "_crop", "_plants", "_plant", "_bush", "_stem" })
			if (normalized.endsWith(suffix))
			{
				normalized = normalized.substring(0, normalized.length() - suffix.length());
				break;
			}

		if (normalized.endsWith("ies"))
			return normalized.substring(0, normalized.length() - 3) + "y";
		if (normalized.endsWith("oes"))
			return normalized.substring(0, normalized.length() - 2);
		if (normalized.endsWith("s") && normalized.length() > 1)
			return normalized.substring(0, normalized.length() - 1);

		return normalized;
	}

	Block getCropBlockFromStack(ItemStack stack)
	{
		if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem blockItem))
			return null;

		return blockItem.getBlock();
	}

	boolean canPlantCropAt(ServerWorld world, Block cropBlock, BlockPos cropPos)
	{
		if (!(cropBlock instanceof PlantBlock) || !farmer.isTaskEnabled(WorkTask.plant(cropBlock)))
			return false;

		return isEmptyFarmlandCropPos(world, cropPos.down())
			&& cropBlock.getDefaultState().canPlaceAt(world, cropPos);
	}

	boolean isPlantableSeed(ItemStack stack, ServerWorld world, BlockPos cropPos)
	{
		if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem blockItem))
			return false;

		return canPlantCropAt(world, blockItem.getBlock(), cropPos);
	}

	boolean isNeededSeedItem(ServerWorld world, Item item)
	{
		return isNeededSeedStack(world, new ItemStack(item));
	}

	boolean isNeededSeedStack(ServerWorld world, ItemStack seedStack)
	{
		if (seedStack.isEmpty() || !(seedStack.getItem() instanceof BlockItem seed)
			|| !(seed.getBlock() instanceof PlantBlock) || !farmer.isTaskEnabled(WorkTask.plant(seed.getBlock())))
			return false;

		Set<BlockPos> plantedCrops = findPlantedCropPositions(world);
		if (plantedCrops.isEmpty())
			return findStarterPlantingTarget(world, seedStack) != null;

		return findAdjacentPlantingTarget(world, plantedCrops, seedStack) != null;
	}

	boolean canAcceptItem(Item item)
	{
		for (int slot = 0; slot < farmer.getInventory().size(); slot++)
		{
			ItemStack stack = farmer.getInventory().getStack(slot);
			if (stack.isEmpty())
				return true;

			if (stack.getItem() == item && stack.getCount() < Math.min(stack.getMaxCount(), farmer.getInventory().getMaxCountPerStack()))
				return true;
		}

		return false;
	}

	boolean isMatureCrop(ServerWorld world, BlockPos cropPos)
	{
		BlockState state = world.getBlockState(cropPos);
		if (!(state.getBlock() instanceof CropBlock cropBlock))
			return false;

		return world.getBlockState(cropPos.down()).isOf(Blocks.FARMLAND)
			&& cropBlock.isMature(state);
	}

	boolean isHarvestableTarget(ServerWorld world, BlockPos pos)
	{
		BlockState state = world.getBlockState(pos);
		return !state.isAir() && farmer.isTaskEnabled(WorkTask.harvest(state.getBlock())) && isReadyToHarvest(world, pos, state);
	}

	boolean needsInspection(ServerWorld world, BlockPos pos)
	{
		// Leaving ripe crops unharvested must not turn them into bone meal targets.
		BlockState state = world.getBlockState(pos);
		return (farmer.isTaskEnabled(WorkTask.plant(state.getBlock())) || farmer.isTaskEnabled(WorkTask.harvest(state.getBlock())))
			&& !isReadyToHarvest(world, pos, state);
	}

	private boolean isReadyToHarvest(ServerWorld world, BlockPos pos, BlockState state)
	{
		if (isPersistentHarvestable(world, pos, state))
			return true;

		if (state.getBlock() instanceof CropBlock)
			return isAssignedFarmland(pos.down()) && isMatureCrop(world, pos);

		return false;
	}

	boolean isPersistentHarvestable(ServerWorld world, BlockPos pos, BlockState state)
	{
		if (state.getBlock() instanceof SweetBerryBushBlock)
			return state.get(SweetBerryBushBlock.AGE) > 1;

		if (CaveVines.hasBerries(state))
			return true;

		IntProperty ageProperty = getAgeProperty(state);
		return ageProperty != null && isGenericPersistentHarvestable(world, pos, state, ageProperty);
	}

	boolean isGenericPersistentHarvestable(ServerWorld world, BlockPos pos, BlockState state, IntProperty ageProperty)
	{
		if (!(state.getBlock() instanceof PlantBlock) || state.get(ageProperty) != getMaxAge(ageProperty))
			return false;

		if (state.getBlock() instanceof CropBlock && !isModdedCropBlock(state))
			return false;

		return !getGenericPersistentHarvestDrops(world, pos, state).isEmpty();
	}

	boolean isModdedCropBlock(BlockState state)
	{
		return state.getBlock() instanceof CropBlock
			&& !"minecraft".equals(Registries.BLOCK.getId(state.getBlock()).getNamespace());
	}

	List<ItemStack> getGenericPersistentHarvestDrops(ServerWorld world, BlockPos pos, BlockState state)
	{
		List<ItemStack> harvestDrops = new ArrayList<>();
		BlockEntity blockEntity = world.getBlockEntity(pos);
		List<ItemStack> drops = Block.getDroppedStacks(state, world, pos, blockEntity, farmer, farmer.getBestUsableHoeStack());

		for (ItemStack drop : drops)
			if (!drop.isEmpty() && !isPlantingItemForBlock(drop, state.getBlock()))
				harvestDrops.add(drop.copy());

		if (harvestDrops.isEmpty() && !(state.getBlock() instanceof CropBlock))
		{
			ItemStack pickStack = state.getBlock().getPickStack(world, pos, state);
			if (!pickStack.isEmpty())
				harvestDrops.add(pickStack);
		}

		return harvestDrops;
	}

	boolean isPlantingItemForBlock(ItemStack stack, Block cropBlock)
	{
		return stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() == cropBlock;
	}

	IntProperty getAgeProperty(BlockState state)
	{
		for (Property<?> property : state.getProperties())
			if (property instanceof IntProperty intProperty && "age".equals(property.getName()))
				return intProperty;

		return null;
	}

	int getMinAge(IntProperty ageProperty)
	{
		return ageProperty.getValues().stream().mapToInt(Integer::intValue).min().orElse(0);
	}

	int getMaxAge(IntProperty ageProperty)
	{
		return ageProperty.getValues().stream().mapToInt(Integer::intValue).max().orElse(0);
	}

	boolean isPlantedCrop(ServerWorld world, BlockPos cropPos)
	{
		BlockState state = world.getBlockState(cropPos);
		return !state.isAir()
			&& world.getBlockState(cropPos.down()).isOf(Blocks.FARMLAND)
			&& (state.getBlock() instanceof PlantBlock || getAgeProperty(state) != null);
	}

	boolean isEmptyFarmlandCropPos(ServerWorld world, BlockPos farmlandPos)
	{
		return world.getBlockState(farmlandPos).isOf(Blocks.FARMLAND)
			&& world.getBlockState(farmlandPos.up()).isAir();
	}

	boolean isAdjacentToConnectedFarmland(ServerWorld world, BlockPos dirtPos)
	{
		Set<BlockPos> connectedFarmland = getConnectedFarmlandPositions(world);
		for (Direction direction : CARDINAL_DIRECTIONS)
			if (connectedFarmland.contains(dirtPos.offset(direction)))
				return true;

		return false;
	}

	boolean isTillableDirt(ServerWorld world, BlockPos pos)
	{
		BlockState state = world.getBlockState(pos);
		return (state.isOf(Blocks.DIRT) || state.isOf(Blocks.GRASS_BLOCK))
			&& world.getBlockState(pos.up()).isAir();
	}

	boolean hasWaterForFarmland(ServerWorld world, BlockPos farmlandPos)
	{
		for (BlockPos waterPos : BlockPos.iterate(
			farmlandPos.add(-FARMLAND_WATER_RADIUS, 0, -FARMLAND_WATER_RADIUS),
			farmlandPos.add(FARMLAND_WATER_RADIUS, 1, FARMLAND_WATER_RADIUS)))
			if (world.getFluidState(waterPos).isIn(FluidTags.WATER))
				return true;

		return false;
	}

	boolean moveCloser(BlockPos cropPos)
	{
		if (repathCooldown > 0 && !farmer.getNavigation().isIdle())
		{
			repathCooldown--;
			return true;
		}

		repathCooldown = REPATH_COOLDOWN_TICKS;
		Vec3d center = Vec3d.ofCenter(cropPos);
		if (farmer.getNavigation() instanceof SettlerNavigation navigation)
		{
			// Stopping short of a diagonal approach can leave the crop just outside work range.
			return navigation.startMovingWithinReach(cropPos, speed,
				pos -> Vec3d.ofBottomCenter(pos).squaredDistanceTo(center) <= WORK_APPROACH_DISTANCE_SQUARED);
		}

		return farmer.getNavigation().startMovingTo(center.x, cropPos.getY(), center.z, speed);
	}

	void trackTarget(BlockPos targetPos)
	{
		if (targetPos == null)
		{
			trackedTargetPos = null;
			return;
		}

		if (!targetPos.equals(trackedTargetPos))
		{
			trackedTargetPos = targetPos;
			trackedTargetStartAge = farmer.age;
			trackedTargetLastProgressAge = farmer.age;
			trackedTargetBestDistanceSquared = farmer.getPos().squaredDistanceTo(Vec3d.ofCenter(targetPos));
		}
	}

	boolean isTargetStuck()
	{
		if (targetCropPos == null || trackedTargetPos == null || !targetCropPos.equals(trackedTargetPos))
			return false;

		double distanceSquared = farmer.getPos().squaredDistanceTo(Vec3d.ofCenter(targetCropPos));
		if (distanceSquared < trackedTargetBestDistanceSquared - 0.25D)
		{
			trackedTargetBestDistanceSquared = distanceSquared;
			trackedTargetLastProgressAge = farmer.age;
			return false;
		}

		return farmer.age - trackedTargetLastProgressAge >= TARGET_STUCK_TIMEOUT_TICKS
			|| farmer.getNavigation().isIdle() && farmer.age - trackedTargetStartAge >= TARGET_STUCK_TIMEOUT_TICKS;
	}

	void skipCurrentWorkTarget()
	{
		if (targetCropPos != null)
			skippedWorkTargets.put(targetCropPos.toImmutable(), farmer.age + SKIPPED_TARGET_COOLDOWN_TICKS);

		farmer.getNavigation().stop();
		targetCropPos = null;
		seedSlot = -1;
		repathCooldown = 0;
		trackedTargetPos = null;
	}

	boolean isSkippedWorkTarget(BlockPos targetPos)
	{
		Integer skippedUntilAge = skippedWorkTargets.get(targetPos);
		if (skippedUntilAge == null)
			return false;

		if (farmer.age >= skippedUntilAge)
		{
			skippedWorkTargets.remove(targetPos);
			return false;
		}

		return true;
	}

	void playPlantSound(ServerWorld world, BlockPos cropPos, BlockState cropState)
	{
		BlockSoundGroup soundGroup = cropState.getSoundGroup();
		world.playSound(null, cropPos, soundGroup.getPlaceSound(), SoundCategory.BLOCKS, (soundGroup.getVolume() + 1.0F) / 2.0F, soundGroup.getPitch() * 0.8F);
	}

	void playBreakSound(ServerWorld world, BlockPos cropPos, BlockState cropState)
	{
		BlockSoundGroup soundGroup = cropState.getSoundGroup();
		world.playSound(null, cropPos, soundGroup.getBreakSound(), SoundCategory.BLOCKS, (soundGroup.getVolume() + 1.0F) / 2.0F, soundGroup.getPitch() * 0.8F);
	}

	void playTillSound(ServerWorld world, BlockPos dirtPos)
	{
		world.playSound(null, dirtPos, SoundEvents.ITEM_HOE_TILL, SoundCategory.BLOCKS, 1.0F, 1.0F);
	}

	void playSweetBerryHarvestSound(ServerWorld world, BlockPos pos)
	{
		world.playSound(null, pos, SoundEvents.BLOCK_SWEET_BERRY_BUSH_PICK_BERRIES, SoundCategory.BLOCKS, 1.0F, 0.8F + world.getRandom().nextFloat() * 0.4F);
	}

	void playCaveVinesHarvestSound(ServerWorld world, BlockPos pos)
	{
		world.playSound(null, pos, SoundEvents.BLOCK_CAVE_VINES_PICK_BERRIES, SoundCategory.BLOCKS, 1.0F, 0.8F + world.getRandom().nextFloat() * 0.4F);
	}

	enum FarmingMode
	{
		PLANTING_SEEDS,
		HARVESTING_CROPS,
		TILLING_LAND,
		GATHERING_SEEDS,
		INSPECTING_CROPS,
		DEPOSITING_CROPS
	}

	record PlantingTarget(BlockPos cropPos, int seedSlot) {}
}
