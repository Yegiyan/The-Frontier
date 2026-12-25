package com.frontier.goals.lumberjack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.frontier.entities.settler.LumberjackEntity;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.pathing.SettlerNavigation;
import com.frontier.settlements.SettlementTreeIndex;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

public class SettlerLumberjackGoal extends Goal
{
	static final double WORK_HORIZONTAL_DISTANCE_SQUARED = 9.0D;
	private static final double WORK_APPROACH_DISTANCE_SQUARED = 4.0D;
	static final int WORK_VERTICAL_REACH = 12;
	public static final int WORK_COOLDOWN_TICKS = 10;
	static final int UNSUITABLE_TOOL_BREAK_DIVISOR = 100;
	static final int SUITABLE_TOOL_BREAK_DIVISOR = 30;
	static final int REPATH_COOLDOWN_TICKS = 20;
	static final int TARGET_STUCK_TIMEOUT_TICKS = 100;
	static final int TREE_RETRY_COOLDOWN_TICKS = 20 * 20;
	static final int TREE_SEARCH_INTERVAL_TICKS = 20 * 5;
	static final int SAPLING_INSPECTION_MIN_TICKS = 20;
	static final int SAPLING_INSPECTION_RANDOM_TICKS = 180;
	static final int SAPLING_INSPECTION_COOLDOWN_TICKS = 20 * 8;
	static final int MAX_TREE_LOGS = 96;
	static final int BREAK_UPDATE_DEPTH = 1;
	static final int LEAF_SEARCH_RADIUS = 2;
	static final int BLOCKING_LEAF_SEARCH_RADIUS = 2;
	static final double BLOCKING_LEAF_HORIZONTAL_CLEARANCE = 0.35D;
	static final double BLOCKING_LEAF_VERTICAL_CLEARANCE = 0.15D;
	static final int MAX_TREE_LEAVES = 160;
	static final int NATURAL_LEAF_RADIUS = 5;
	static final int AXE_EQUIP_LINGER_TICKS = 100;
	static final int REPLANT_DELAY_TICKS = LumberjackEntity.scaleForestryWorkTicks(20);
	static final int POST_TREE_DROP_GATHER_TICKS = LumberjackEntity.scaleForestryWorkTicks(20 * 8);
	static final int POST_TREE_DROP_PICKUP_EXTENSION_TICKS = LumberjackEntity.scaleForestryWorkTicks(20 * 2);
	static final double POST_TREE_DROP_SEARCH_RADIUS = 7.0D;
	static final double POST_TREE_DROP_SEARCH_HEIGHT = 6.0D;
	static final double POST_TREE_DROP_PICKUP_DISTANCE_SQUARED = 6.25D;
	static final int POST_TREE_LEAF_CLEAR_RADIUS = 5;
	static final int POST_TREE_LEAF_CLEAR_HEIGHT = 8;
	static final double SAPLING_DROP_SEARCH_RADIUS = 5.0D;
	static final double SAPLING_DROP_SEARCH_HEIGHT = 6.0D;
	static final double SAPLING_INSPECTION_DISTANCE_SQUARED = 4.0D;
	static final int SAPLING_GROWN_TREE_SEARCH_RADIUS = 2;
	static final int SAPLING_GROWN_TREE_SEARCH_HEIGHT = 12;
	static final int NOVICE_TREE_DEPOSIT_BATCH_SIZE = 5;
	static final int APPRENTICE_TREE_DEPOSIT_BATCH_SIZE = 10;
	static final int JOURNEYMAN_TREE_DEPOSIT_BATCH_SIZE = 15;
	static final int EXPERT_TREE_DEPOSIT_BATCH_SIZE = 20;
	static final int MASTER_TREE_DEPOSIT_BATCH_SIZE = 25;
	public static final int APPRENTICE_DEPOSIT_SKILL = 25;
	public static final int EXPERT_DEPOSIT_SKILL = 75;
	public static final int LOG_CUT_SKILL_XP = 3;
	public static final int LEAF_CLEAR_SKILL_XP = 1;
	public static final int SAPLING_INSPECTION_SKILL_XP = 1;
	public static final int SAPLING_REPLANT_SKILL_XP = 2;
	public static final int SAPLING_FETCH_SKILL_XP = 1;
	public static final int BONE_MEAL_SKILL_XP = 2;
	public static final int POST_TREE_DROP_GATHER_SKILL_XP = 1;
	static final float LUMBERJACK_WORK_HUNGER_DRAIN_CHANCE = 0.05F;

	final LumberjackEntity lumberjack;
	final double speed;
	private final DepositTask depositTask = new DepositTask(this);
	private final CuttingTask cuttingTask = new CuttingTask(this);
	private final ReplantTask replantTask = new ReplantTask(this);
	private final PostTreeDropGatheringTask postTreeDropGatheringTask = new PostTreeDropGatheringTask(this);
	private final SaplingTendingTask saplingTendingTask = new SaplingTendingTask(this);
	private final LeafClearingTask leafClearingTask = new LeafClearingTask(this);
	final Map<BlockPos, Integer> skippedTreeBases = new HashMap<>();
	final Map<BlockPos, Integer> inspectedSaplings = new HashMap<>();
	final List<BlockPos> skippedDepositContainers = new ArrayList<>();
	final Set<BlockPos> skippedLeafTargets = new HashSet<>();

	TreeTarget treeTarget;
	TreeTarget pendingReplantTree;
	BlockPos saplingTargetPos;
	SettlerEntity.StorageItemsTarget saplingStorageTarget;
	BlockPos targetLogPos;
	BlockPos targetLeafPos;
	BlockPos depositContainerPos;
	BlockPos postTreeDropGatherCenter;
	Item postTreeDropSaplingItem;
	boolean depositingLogs;
	boolean depositAfterTree;
	int leavesClearedForTree;
	int postTreeDropGatherUntilAge;
	int nextWorkAge;
	int nextSearchAge;
	int nextSaplingInspectionAge;
	int repathCooldown;
	int treesCutSinceDeposit;
	BlockPos trackedTargetPos;
	int trackedTargetStartAge;
	int trackedTargetLastProgressAge;
	double trackedTargetBestDistanceSquared;

	public SettlerLumberjackGoal(LumberjackEntity lumberjack, double speed)
	{
		this.lumberjack = lumberjack;
		this.speed = speed;
		this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
	}

	@Override
	public boolean canStart()
	{
		if (lumberjack.isMovementPausedForInteraction() || !(lumberjack.getWorld() instanceof ServerWorld world))
			return false;

		if (lumberjack.hasInventoryLogs() && shouldPrioritizeDeposit())
		{
			if (lumberjack.age < nextSearchAge)
				return false;
			return startDepositing(world);
		}

		if (lumberjack.shouldTryAcquireBoneMeal() && shouldYieldForBoneMealWork(world))
			return false;

		if (!lumberjack.shouldWorkAsLumberjack())
			return false;

		if (hasPostTreeDropGathering())
			return isGatheringPostTreeDrops() || finishPostTreeDropGathering(world);

		if (pendingReplantTree != null)
			return true;

		if (treeTarget != null)
		{
			if (findNextLogTarget(world) == null)
				return finishCurrentTreeAndContinue(world);

			if (hasUsableTreeTarget(world))
				return true;

			clearWorkTargets();
		}

		if (saplingTargetPos != null)
		{
			if (hasUsableSaplingTarget(world))
			{
				if (trySwitchSaplingWorkToTree(world))
					return true;

				return true;
			}

			clearSaplingTarget();
		}

		if (lumberjack.age < nextSearchAge)
			return false;

		if (refreshTreeTarget(world))
			return true;

		if (refreshSaplingStorageTarget(world))
			return true;

		if (refreshSaplingTarget(world))
			return true;

		if (lumberjack.hasInventoryLogs())
			return startDepositing(world);

		nextSearchAge = lumberjack.age + TREE_SEARCH_INTERVAL_TICKS;
		setSearchingTreesStateWhenIndexReady();
		return false;
	}

	@Override
	public void start()
	{
		if (pendingReplantTree == null)
			nextWorkAge = lumberjack.age;
		repathCooldown = 0;
		if (depositingLogs)
			lumberjack.setDepositingLogsState();
		else if (saplingStorageTarget != null || saplingTargetPos != null)
			lumberjack.setTendingSaplingsState();
		else
			lumberjack.setCuttingState();
	}

	@Override
	public boolean shouldContinue()
	{
		if (lumberjack.isMovementPausedForInteraction() || !(lumberjack.getWorld() instanceof ServerWorld world))
			return false;

		if (depositingLogs)
			return lumberjack.isLingeringAfterStorageInteraction()
				|| (lumberjack.hasInventoryLogs() && depositContainerPos != null);

		if (!lumberjack.shouldWorkAsLumberjack())
			return false;

		if (pendingReplantTree != null)
			return true;

		if (lumberjack.shouldTryAcquireBoneMeal() && shouldYieldForBoneMealWork(world))
			return false;

		if (hasPostTreeDropGathering())
			return isGatheringPostTreeDrops() || finishPostTreeDropGathering(world);

		if (saplingStorageTarget != null)
		{
			if (lumberjack.isLingeringAfterStorageInteraction() || hasUsableSaplingStorageTarget(world))
				return true;

			saplingStorageTarget = null;
			return refreshTreeTarget(world)
				|| refreshSaplingStorageTarget(world)
				|| refreshSaplingTarget(world);
		}

		if (treeTarget != null && findNextLogTarget(world) == null)
			return finishCurrentTreeAndContinue(world);

		if (depositAfterTree || !hasInventorySpaceForNextLog())
			return lumberjack.hasInventoryLogs() && startDepositing(world);

		if (saplingTargetPos != null)
		{
			if (trySwitchSaplingWorkToTree(world))
				return true;

			if (hasUsableSaplingTarget(world))
				return true;

			clearSaplingTarget();
			return refreshTreeTarget(world) || refreshSaplingStorageTarget(world) || refreshSaplingTarget(world);
		}

		if (hasUsableTreeTarget(world))
			return true;

		return refreshTreeTarget(world) || refreshSaplingStorageTarget(world) || refreshSaplingTarget(world);
	}

	@Override
	public boolean canStop()
	{
		return !lumberjack.isLingeringAfterStorageInteraction();
	}

	@Override
	public void tick()
	{
		if (!(lumberjack.getWorld() instanceof ServerWorld world))
			return;

		if (depositingLogs)
			depositTask.tick(world);
		else if (saplingStorageTarget != null)
			saplingTendingTask.tickGathering(world);
		else if (pendingReplantTree != null)
			replantTask.tickPending(world);
		else if (isGatheringPostTreeDrops())
			postTreeDropGatheringTask.tick(world);
		else if (saplingTargetPos != null && treeTarget == null)
			saplingTendingTask.tickInspection(world);
		else
			cuttingTask.tick(world);
	}

	@Override
	public void stop()
	{
		boolean pausedForInteraction = lumberjack.isMovementPausedForInteraction();
		lumberjack.getNavigation().stop();
		if (!lumberjack.isLingeringAfterStorageInteraction())
			lumberjack.clearStorageInteractionState();

		if (pausedForInteraction)
		{
			repathCooldown = 0;
			trackedTargetPos = null;
			return;
		}

		clearWorkTargets();
		depositContainerPos = null;
		depositingLogs = false;
		saplingStorageTarget = null;
		clearPendingReplant();
		clearPostTreeDropGathering();
		clearSaplingTarget();
		repathCooldown = 0;
		trackedTargetPos = null;
	}

	boolean startDepositing(ServerWorld world)
	{
		return depositTask.start(world);
	}

	boolean shouldPrioritizeDeposit()
	{
		return depositTask.shouldPrioritize();
	}

	boolean shouldYieldForBoneMealWork(ServerWorld world)
	{
		if (lumberjack.hasAvailableBoneMealWork(world))
			return true;

		lumberjack.setSearchingForBoneMeal(false);
		return false;
	}

	void tickDepositing(ServerWorld world)
	{
		depositTask.tick(world);
	}

	void finishDeposit(ServerWorld world)
	{
		depositTask.finish(world);
	}

	void markTreeCutForDepositBatch()
	{
		treesCutSinceDeposit++;
	}

	void resetTreeDepositBatch()
	{
		treesCutSinceDeposit = 0;
	}

	boolean shouldDepositAfterFinishedTree()
	{
		return lumberjack.hasInventoryLogs()
			&& (!lumberjack.shouldWorkAsLumberjack()
				|| treesCutSinceDeposit >= getTreeDepositBatchSize(lumberjack.getSettlerSkill()));
	}

	public static int getTreeDepositBatchSize(int skill)
	{
		if (skill >= 100)
			return MASTER_TREE_DEPOSIT_BATCH_SIZE;
		if (skill >= EXPERT_DEPOSIT_SKILL)
			return EXPERT_TREE_DEPOSIT_BATCH_SIZE;
		if (skill >= 50)
			return JOURNEYMAN_TREE_DEPOSIT_BATCH_SIZE;
		if (skill >= APPRENTICE_DEPOSIT_SKILL)
			return APPRENTICE_TREE_DEPOSIT_BATCH_SIZE;

		return NOVICE_TREE_DEPOSIT_BATCH_SIZE;
	}

	void rollLumberjackWorkHungerDrain()
	{
		if (lumberjack.getRandom().nextFloat() < LUMBERJACK_WORK_HUNGER_DRAIN_CHANCE)
			lumberjack.decreaseSettlerHunger(1);
	}

	void tickCutting(ServerWorld world)
	{
		cuttingTask.tick(world);
	}

	boolean finishCurrentTreeAndContinue(ServerWorld world)
	{
		return cuttingTask.finishCurrentTreeAndContinue(world);
	}

	boolean beginPendingReplant(ServerWorld world, TreeTarget completedTree)
	{
		return replantTask.beginPending(world, completedTree);
	}

	void tickPendingReplant(ServerWorld world)
	{
		replantTask.tickPending(world);
	}

	void beginPostTreeDropGathering(ServerWorld world, TreeTarget completedTree)
	{
		postTreeDropGatheringTask.begin(world, completedTree);
	}

	boolean hasPostTreeDropGathering()
	{
		return postTreeDropGatherCenter != null;
	}

	boolean isGatheringPostTreeDrops()
	{
		return postTreeDropGatherCenter != null && lumberjack.age < postTreeDropGatherUntilAge;
	}

	void tickPostTreeDropGathering(ServerWorld world)
	{
		postTreeDropGatheringTask.tick(world);
	}

	ItemEntity findNearestPostTreeDrop(ServerWorld world)
	{
		if (postTreeDropGatherCenter == null)
			return null;

		Box searchBox = Box.of(Vec3d.ofCenter(postTreeDropGatherCenter), POST_TREE_DROP_SEARCH_RADIUS * 2.0D, POST_TREE_DROP_SEARCH_HEIGHT * 2.0D, POST_TREE_DROP_SEARCH_RADIUS * 2.0D);
		List<ItemEntity> drops = world.getEntitiesByClass(ItemEntity.class, searchBox, itemEntity -> !itemEntity.cannotPickup() && isPostTreeDrop(itemEntity.getStack()));
		return drops.stream()
			.min(Comparator.comparingDouble(drop -> drop.squaredDistanceTo(lumberjack)))
			.orElse(null);
	}

	boolean isPostTreeDrop(ItemStack stack)
	{
		if (stack.isEmpty())
			return false;

		Item item = stack.getItem();
		return item == Items.STICK
			|| item == Items.APPLE
			|| item == postTreeDropSaplingItem;
	}

	boolean tryGatherSaplingTendingDrop(ServerWorld world)
	{
		ItemEntity drop = findNearestSaplingTendingDrop(world);
		if (drop == null)
			return false;

		double distanceSquared = lumberjack.squaredDistanceTo(drop);
		lumberjack.getLookControl().lookAt(drop, 30.0F, 30.0F);
		if (distanceSquared <= POST_TREE_DROP_PICKUP_DISTANCE_SQUARED)
		{
			collectPostTreeDrop(drop);
			return true;
		}

		if (tryClearLeafSupportingDrop(world, drop))
			return true;

		moveToDrop(drop);
		return true;
	}

	void moveToDrop(ItemEntity drop)
	{
		// Wait for high drops to fall instead of routing to each block of air on the way down.
		if (!drop.isOnGround() && drop.getY() - lumberjack.getY() > Math.sqrt(POST_TREE_DROP_PICKUP_DISTANCE_SQUARED))
			return;

		if (lumberjack.getNavigation() instanceof SettlerNavigation navigation)
			navigation.startMovingWithinDistance(drop.getPos(), speed, POST_TREE_DROP_PICKUP_DISTANCE_SQUARED);
		else
			lumberjack.getNavigation().startMovingTo(drop, speed);
	}

	ItemEntity findNearestSaplingTendingDrop(ServerWorld world)
	{
		if (saplingTargetPos == null)
			return null;

		Box searchBox = Box.of(Vec3d.ofCenter(saplingTargetPos), SAPLING_DROP_SEARCH_RADIUS * 2.0D, SAPLING_DROP_SEARCH_HEIGHT * 2.0D, SAPLING_DROP_SEARCH_RADIUS * 2.0D);
		List<ItemEntity> drops = world.getEntitiesByClass(ItemEntity.class, searchBox, itemEntity -> !itemEntity.cannotPickup() && isSaplingTendingDrop(itemEntity.getStack()));
		return drops.stream()
			.min(Comparator.comparingDouble(drop -> drop.squaredDistanceTo(lumberjack)))
			.orElse(null);
	}

	boolean isSaplingTendingDrop(ItemStack stack)
	{
		if (stack.isEmpty())
			return false;

		Item item = stack.getItem();
		return item == Items.STICK
			|| item == Items.APPLE
			|| isSaplingDropItem(item);
	}

	boolean isSaplingDropItem(Item item)
	{
		return item == Items.OAK_SAPLING
			|| item == Items.SPRUCE_SAPLING
			|| item == Items.BIRCH_SAPLING
			|| item == Items.JUNGLE_SAPLING
			|| item == Items.ACACIA_SAPLING
			|| item == Items.DARK_OAK_SAPLING
			|| item == Items.CHERRY_SAPLING
			|| item == Items.MANGROVE_PROPAGULE
			|| item == Items.AZALEA
			|| item == Items.FLOWERING_AZALEA;
	}

	void collectPostTreeDrop(ItemEntity drop)
	{
		int originalCount = drop.getStack().getCount();
		ItemStack remainder = lumberjack.getInventory().addStack(drop.getStack());
		int remainingCount = remainder.isEmpty() ? 0 : remainder.getCount();
		boolean collectedAny = remainingCount < originalCount;
		if (remainder.isEmpty())
			drop.discard();
		else
			drop.setStack(remainder);

		if (collectedAny && hasPostTreeDropGathering())
			postTreeDropGatherUntilAge += POST_TREE_DROP_PICKUP_EXTENSION_TICKS;

		if (collectedAny)
			lumberjack.addSettlerSkillXp(POST_TREE_DROP_GATHER_SKILL_XP);

		lumberjack.syncInventory();
		lumberjack.markDirty();
	}

	boolean tryClearLeafSupportingDrop(ServerWorld world, ItemEntity drop)
	{
		return postTreeDropGatheringTask.tryClearLeafSupportingDrop(world, drop);
	}

	BlockPos findLowestLeafSupportingDrop(ServerWorld world, ItemEntity drop)
	{
		List<BlockPos> supportLeaves = findDropSupportLeaves(world, drop);
		if (supportLeaves.isEmpty())
			return null;

		int bottomY = Math.max(world.getBottomY(), lumberjack.getBlockY() + 1);
		BlockPos bestLeaf = null;
		double bestDistance = Double.MAX_VALUE;
		for (BlockPos supportLeaf : supportLeaves)
		{
			if (supportLeaf.getY() <= lumberjack.getBlockY())
				continue;

			for (int y = bottomY; y <= supportLeaf.getY(); y++)
			{
				BlockPos leafPos = new BlockPos(supportLeaf.getX(), y, supportLeaf.getZ());
				if (!isLeaf(world, leafPos) || lumberjack.isInsideSettlementStructureBounds(world, leafPos))
					continue;

				double distance = leafPos.getSquaredDistance(lumberjack.getBlockPos());
				if (bestLeaf == null || leafPos.getY() < bestLeaf.getY() || leafPos.getY() == bestLeaf.getY() && distance < bestDistance)
				{
					bestLeaf = leafPos;
					bestDistance = distance;
				}
				break;
			}
		}

		return bestLeaf;
	}

	List<BlockPos> findDropSupportLeaves(ServerWorld world, ItemEntity drop)
	{
		List<BlockPos> supportLeaves = new ArrayList<>();
		Box box = drop.getBoundingBox().expand(0.08D, 0.0D, 0.08D);
		int minX = (int)Math.floor(box.minX);
		int maxX = (int)Math.floor(box.maxX);
		int minZ = (int)Math.floor(box.minZ);
		int maxZ = (int)Math.floor(box.maxZ);
		int minY = drop.getBlockY() - 1;
		int maxY = drop.getBlockY();

		for (int y = maxY; y >= minY; y--)
		{
			for (int x = minX; x <= maxX; x++)
			{
				for (int z = minZ; z <= maxZ; z++)
				{
					BlockPos pos = new BlockPos(x, y, z);
					if (isLeaf(world, pos) && !supportLeaves.contains(pos))
						supportLeaves.add(pos.toImmutable());
				}
			}
		}

		return supportLeaves;
	}

	void tickHandLeafClearing(ServerWorld world)
	{
		leafClearingTask.tickHandClearing(world);
	}

	boolean refreshPostTreeLeafTarget(ServerWorld world)
	{
		if (postTreeDropGatherCenter == null || leavesClearedForTree >= MAX_TREE_LEAVES)
			return false;

		BlockPos bestLeaf = null;
		double bestDistance = Double.MAX_VALUE;
		BlockPos min = postTreeDropGatherCenter.add(-POST_TREE_LEAF_CLEAR_RADIUS, 0, -POST_TREE_LEAF_CLEAR_RADIUS);
		BlockPos max = postTreeDropGatherCenter.add(POST_TREE_LEAF_CLEAR_RADIUS, POST_TREE_LEAF_CLEAR_HEIGHT, POST_TREE_LEAF_CLEAR_RADIUS);
		for (BlockPos scannedPos : BlockPos.iterate(min, max))
		{
			BlockPos leafPos = scannedPos.toImmutable();
			if (skippedLeafTargets.contains(leafPos)
				|| !isLeaf(world, leafPos)
				|| lumberjack.isInsideSettlementStructureBounds(world, leafPos))
				continue;

			double distance = leafPos.getSquaredDistance(lumberjack.getBlockPos());
			if (distance < bestDistance)
			{
				bestDistance = distance;
				bestLeaf = leafPos;
			}
		}

		targetLeafPos = bestLeaf;
		return targetLeafPos != null;
	}

	boolean finishPostTreeDropGathering(ServerWorld world)
	{
		return postTreeDropGatheringTask.finish(world);
	}

	boolean continueAfterFinishedTree(ServerWorld world)
	{
		return cuttingTask.continueAfterFinishedTree(world);
	}

	boolean canPlantReplacementSapling(ServerWorld world, TreeTarget completedTree)
	{
		return replantTask.canPlantReplacementSapling(world, completedTree);
	}

	void tryPlantReplacementSapling(ServerWorld world, TreeTarget completedTree)
	{
		replantTask.tryPlantReplacementSapling(world, completedTree);
	}

	int findInventorySlot(Item item)
	{
		for (int slot = 0; slot < lumberjack.getInventory().size(); slot++)
		{
			ItemStack stack = lumberjack.getInventory().getStack(slot);
			if (!stack.isEmpty() && stack.getItem() == item)
				return slot;
		}

		return -1;
	}

	Item getMatchingSaplingItem(BlockState logState)
	{
		if (logState.isOf(Blocks.OAK_LOG) || logState.isOf(Blocks.OAK_WOOD) || logState.isOf(Blocks.STRIPPED_OAK_LOG) || logState.isOf(Blocks.STRIPPED_OAK_WOOD))
			return Items.OAK_SAPLING;
		if (logState.isOf(Blocks.SPRUCE_LOG) || logState.isOf(Blocks.SPRUCE_WOOD) || logState.isOf(Blocks.STRIPPED_SPRUCE_LOG) || logState.isOf(Blocks.STRIPPED_SPRUCE_WOOD))
			return Items.SPRUCE_SAPLING;
		if (logState.isOf(Blocks.BIRCH_LOG) || logState.isOf(Blocks.BIRCH_WOOD) || logState.isOf(Blocks.STRIPPED_BIRCH_LOG) || logState.isOf(Blocks.STRIPPED_BIRCH_WOOD))
			return Items.BIRCH_SAPLING;
		if (logState.isOf(Blocks.JUNGLE_LOG) || logState.isOf(Blocks.JUNGLE_WOOD) || logState.isOf(Blocks.STRIPPED_JUNGLE_LOG) || logState.isOf(Blocks.STRIPPED_JUNGLE_WOOD))
			return Items.JUNGLE_SAPLING;
		if (logState.isOf(Blocks.ACACIA_LOG) || logState.isOf(Blocks.ACACIA_WOOD) || logState.isOf(Blocks.STRIPPED_ACACIA_LOG) || logState.isOf(Blocks.STRIPPED_ACACIA_WOOD))
			return Items.ACACIA_SAPLING;
		if (logState.isOf(Blocks.DARK_OAK_LOG) || logState.isOf(Blocks.DARK_OAK_WOOD) || logState.isOf(Blocks.STRIPPED_DARK_OAK_LOG) || logState.isOf(Blocks.STRIPPED_DARK_OAK_WOOD))
			return Items.DARK_OAK_SAPLING;
		if (logState.isOf(Blocks.MANGROVE_LOG) || logState.isOf(Blocks.MANGROVE_WOOD) || logState.isOf(Blocks.STRIPPED_MANGROVE_LOG) || logState.isOf(Blocks.STRIPPED_MANGROVE_WOOD))
			return Items.MANGROVE_PROPAGULE;
		if (logState.isOf(Blocks.CHERRY_LOG) || logState.isOf(Blocks.CHERRY_WOOD) || logState.isOf(Blocks.STRIPPED_CHERRY_LOG) || logState.isOf(Blocks.STRIPPED_CHERRY_WOOD))
			return Items.CHERRY_SAPLING;

		return null;
	}

	void tickSaplingInspection(ServerWorld world)
	{
		saplingTendingTask.tickInspection(world);
	}

	boolean refreshSaplingStorageTarget(ServerWorld world)
	{
		return saplingTendingTask.refreshStorageTarget(world);
	}

	boolean hasUsableSaplingStorageTarget(ServerWorld world)
	{
		return saplingTendingTask.hasUsableStorageTarget(world);
	}

	void tickSaplingGathering(ServerWorld world)
	{
		saplingTendingTask.tickGathering(world);
	}

	boolean trySwitchSaplingWorkToTree(ServerWorld world)
	{
		return saplingTendingTask.trySwitchWorkToTree(world);
	}

	TreeTarget findTreeTargetNearSapling(ServerWorld world, BlockPos saplingPos)
	{
		if (isLog(world, saplingPos))
			return buildTreeTarget(world, findBaseLog(world, saplingPos));

		TreeTarget bestTarget = null;
		double bestDistance = Double.MAX_VALUE;
		Set<BlockPos> consideredBases = new HashSet<>();
		BlockPos min = saplingPos.add(-SAPLING_GROWN_TREE_SEARCH_RADIUS, -1, -SAPLING_GROWN_TREE_SEARCH_RADIUS);
		BlockPos max = saplingPos.add(SAPLING_GROWN_TREE_SEARCH_RADIUS, SAPLING_GROWN_TREE_SEARCH_HEIGHT, SAPLING_GROWN_TREE_SEARCH_RADIUS);
		for (BlockPos scannedPos : BlockPos.iterate(min, max))
		{
			BlockPos pos = scannedPos.toImmutable();
			if (!isLog(world, pos))
				continue;

			BlockPos base = findBaseLog(world, pos);
			if (!consideredBases.add(base))
				continue;

			TreeTarget target = buildTreeTarget(world, base);
			if (target == null)
				continue;

			double distance = target.base.getSquaredDistance(saplingPos);
			if (distance < bestDistance)
			{
				bestDistance = distance;
				bestTarget = target;
			}
		}

		return bestTarget;
	}

	boolean refreshSaplingTarget(ServerWorld world)
	{
		return saplingTendingTask.refreshTarget(world);
	}

	void tickLeafClearing(ServerWorld world)
	{
		leafClearingTask.tickTreeClearing(world);
	}

	boolean containsDrop(List<ItemStack> drops, ItemStack stack)
	{
		for (ItemStack drop : drops)
			if (ItemStack.areItemsAndComponentsEqual(drop, stack))
				return true;

		return false;
	}

	boolean refreshTreeTarget(ServerWorld world)
	{
		clearWorkTargets();
		clearSaplingTarget();
		SettlementTreeIndex treeIndex = getTreeIndex();
		if (treeIndex == null)
			return false;

		BlockPos base = treeIndex.findNearestTree(world, lumberjack.getBlockPos(), lumberjack.getUuid(), getActiveSkippedTreeBases());
		if (base == null)
			return false;

		TreeTarget target = buildTreeTarget(world, base);
		if (target == null)
		{
			treeIndex.removeTree(base);
			treeIndex.releaseClaim(lumberjack.getUuid());
			return false;
		}

		return activateTreeTarget(world, target);
	}

	SettlementTreeIndex getTreeIndex()
	{
		return lumberjack.getSettlement() != null ? lumberjack.getSettlement().getTreeIndex() : null;
	}

	void setSearchingTreesStateWhenIndexReady()
	{
		SettlementTreeIndex treeIndex = getTreeIndex();
		if (treeIndex == null || !treeIndex.isRebuilding())
			lumberjack.setSearchingTreesState();
	}

	boolean activateTreeTarget(ServerWorld world, TreeTarget target)
	{
		treeTarget = target;
		if (treeTarget == null)
			return false;

		leavesClearedForTree = 0;
		targetLogPos = findNextLogTarget(world);
		trackTarget(targetLogPos);
		if (targetLogPos == null)
		{
			clearWorkTargets();
			return false;
		}

		return true;
	}

	TreeTarget buildTreeTarget(ServerWorld world, BlockPos base)
	{
		if (base == null
			|| isSkippedTreeBase(base)
			|| !isLog(world, base))
			return null;

		if (world.getBlockState(base.down()).isOf(Blocks.COBBLESTONE))
			return null;

		if (lumberjack.isInsideSettlementStructureBounds(world, base) || !hasNearbyLeaves(world, base))
			return null;

		List<BlockPos> logs = collectConnectedTreeLogs(world, base);
		if (logs.isEmpty() || logs.size() > MAX_TREE_LOGS)
			return null;

		logs.sort(Comparator.comparingInt(BlockPos::getY).thenComparingDouble(pos -> pos.getSquaredDistance(lumberjack.getBlockPos())));
		return new TreeTarget(base, world.getBlockState(base), logs);
	}

	BlockPos findBaseLog(ServerWorld world, BlockPos pos)
	{
		BlockPos base = pos.toImmutable();
		while (base.getY() > world.getBottomY() && isLog(world, base.down()))
			base = base.down();

		return base;
	}

	List<BlockPos> collectConnectedTreeLogs(ServerWorld world, BlockPos base)
	{
		List<BlockPos> logs = new ArrayList<>();
		Set<BlockPos> visited = new HashSet<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		queue.add(base);
		visited.add(base);

		while (!queue.isEmpty() && logs.size() <= MAX_TREE_LOGS)
		{
			BlockPos current = queue.removeFirst();
			if (!isLog(world, current) || lumberjack.isInsideSettlementStructureBounds(world, current))
				continue;

			logs.add(current);
			for (int dx = -1; dx <= 1; dx++)
			{
				for (int dy = -1; dy <= 1; dy++)
				{
					for (int dz = -1; dz <= 1; dz++)
					{
						if (dx == 0 && dy == 0 && dz == 0)
							continue;

						BlockPos neighbor = current.add(dx, dy, dz);
						if (visited.add(neighbor) && isLog(world, neighbor))
							queue.add(neighbor);
					}
				}
			}
		}

		return logs.size() > MAX_TREE_LOGS ? List.of() : logs;
	}

	BlockPos findNextLogTarget(ServerWorld world)
	{
		if (treeTarget == null)
			return null;

		if (targetLogPos != null && isLog(world, targetLogPos))
			return targetLogPos;

		while (treeTarget.nextLogIndex < treeTarget.logs.size())
		{
			BlockPos logPos = treeTarget.logs.get(treeTarget.nextLogIndex);
			if (isLog(world, logPos))
				return logPos;

			treeTarget.nextLogIndex++;
		}

		return null;
	}

	boolean hasUsableTreeTarget(ServerWorld world)
	{
		return treeTarget != null
			&& !isSkippedTreeBase(treeTarget.base)
			&& findNextLogTarget(world) != null
			&& !world.getBlockState(treeTarget.base.down()).isOf(Blocks.COBBLESTONE);
	}

	boolean hasUsableSaplingTarget(ServerWorld world)
	{
		return saplingTargetPos != null
			&& isSapling(world, saplingTargetPos);
	}

	boolean breakLog(ServerWorld world, BlockPos logPos, ItemStack axeStack)
	{
		if (!isLog(world, logPos) || !hasInventorySpaceForLog(world, logPos))
			return false;

		if (axeStack.isEmpty() || !axeStack.isDamageable())
			return false;

		BlockState logState = world.getBlockState(logPos);
		lumberjack.equipLumberjackAxe(axeStack, AXE_EQUIP_LINGER_TICKS);
		if (!world.breakBlock(logPos, false, lumberjack, BREAK_UPDATE_DEPTH))
			return false;

		rollLumberjackWorkHungerDrain();
		collectDrops(world, logPos, getLogDrops(logState));
		if (!lumberjack.shouldSaveAxeDurability())
			axeStack.damage(1, lumberjack, EquipmentSlot.MAINHAND);
		if (!axeStack.isEmpty())
			lumberjack.updateDisplayedLumberjackAxe(axeStack);
		else
			lumberjack.clearMissingLumberjackAxeEquipment();

		lumberjack.triggerWorkSwing();
		playBreakSound(world, logPos, logState);
		lumberjack.addSettlerSkillXp(LOG_CUT_SKILL_XP);
		lumberjack.syncInventory();
		lumberjack.markDirty();
		return true;
	}

	int getLogCutCooldownTicks(ServerWorld world, BlockPos logPos, ItemStack axeStack)
	{
		if (axeStack.isEmpty())
			return WORK_COOLDOWN_TICKS;

		BlockState logState = world.getBlockState(logPos);
		return getLogCutCooldownTicks(lumberjack, axeStack, logState, logState.getHardness(world, logPos));
	}

	public static int getLogCutCooldownTicks(LumberjackEntity lumberjack, ItemStack axeStack, BlockState logState, float hardness)
	{
		float miningSpeed = axeStack.getMiningSpeedMultiplier(logState);
		if (hardness <= 0.0F || miningSpeed <= 0.0F)
			return lumberjack.getChoppingCooldownTicks(WORK_COOLDOWN_TICKS);

		int breakDivisor = axeStack.isSuitableFor(logState) ? SUITABLE_TOOL_BREAK_DIVISOR : UNSUITABLE_TOOL_BREAK_DIVISOR;
		int baseTicks = (int)Math.ceil(hardness * breakDivisor / miningSpeed);
		return lumberjack.getChoppingCooldownTicks(baseTicks);
	}

	private List<ItemStack> getLogDrops(BlockState logState)
	{
		ItemStack logStack = logState.getBlock().asItem().getDefaultStack();
		if (logStack.isEmpty())
			return List.of();

		if (lumberjack.shouldGrantLogBonus())
			logStack.increment(1);
		return List.of(logStack);
	}

	void collectDrops(ServerWorld world, BlockPos pos, List<ItemStack> drops)
	{
		for (ItemStack drop : drops)
		{
			if (drop.isEmpty())
				continue;

			ItemStack remainder = lumberjack.getInventory().addStack(drop.copy());
			if (!remainder.isEmpty())
				Block.dropStack(world, pos, remainder);
		}
	}

	boolean hasInventorySpaceForNextLog()
	{
		if (!(lumberjack.getWorld() instanceof ServerWorld world) || treeTarget == null)
			return true;

		BlockPos nextLog = findNextLogTarget(world);
		return nextLog == null || hasInventorySpaceForLog(world, nextLog);
	}

	boolean hasInventorySpaceForLog(ServerWorld world, BlockPos logPos)
	{
		ItemStack stack = world.getBlockState(logPos).getBlock().asItem().getDefaultStack();
		if (stack.isEmpty())
			return true;

		for (int slot = 0; slot < lumberjack.getInventory().size(); slot++)
		{
			ItemStack inventoryStack = lumberjack.getInventory().getStack(slot);
			if (inventoryStack.isEmpty())
				return true;
			if (ItemStack.areItemsAndComponentsEqual(inventoryStack, stack) && inventoryStack.getCount() < Math.min(inventoryStack.getMaxCount(), lumberjack.getInventory().getMaxCountPerStack()))
				return true;
		}

		return false;
	}

	boolean refreshLeafTarget(ServerWorld world, BlockPos logPos)
	{
		targetLeafPos = findReachableLeafNear(world, logPos);
		return targetLeafPos != null;
	}

	boolean refreshBlockingLeafTarget(ServerWorld world, BlockPos logPos)
	{
		targetLeafPos = findLeafNear(world, logPos, BLOCKING_LEAF_SEARCH_RADIUS, true);
		return targetLeafPos != null;
	}

	BlockPos findReachableLeafNear(ServerWorld world, BlockPos logPos)
	{
		return findLeafNear(world, logPos, LEAF_SEARCH_RADIUS, false);
	}

	BlockPos findLeafNear(ServerWorld world, BlockPos logPos, int searchRadius, boolean onlyBlockingWorkLine)
	{
		if (leavesClearedForTree >= MAX_TREE_LEAVES)
			return null;

		BlockPos bestLeaf = null;
		double bestDistance = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.iterate(logPos.add(-searchRadius, -searchRadius, -searchRadius), logPos.add(searchRadius, searchRadius, searchRadius)))
		{
			BlockPos leafPos = pos.toImmutable();
			if (skippedLeafTargets.contains(leafPos)
				|| !isLeaf(world, leafPos)
				|| onlyBlockingWorkLine && !isLeafBlockingWorkLine(leafPos, logPos))
				continue;

			if (lumberjack.isInsideSettlementStructureBounds(world, leafPos))
				continue;

			double distance = leafPos.getSquaredDistance(lumberjack.getBlockPos());
			if (distance < bestDistance)
			{
				bestDistance = distance;
				bestLeaf = leafPos;
			}
		}

		return bestLeaf;
	}

	boolean isLeafBlockingWorkLine(BlockPos leafPos, BlockPos logPos)
	{
		Vec3d workerPos = lumberjack.getPos().add(0.0D, lumberjack.getStandingEyeHeight() * 0.5D, 0.0D);
		Vec3d logCenter = Vec3d.ofCenter(logPos);
		Vec3d workLine = logCenter.subtract(workerPos);
		if (workLine.lengthSquared() <= 0.0001D)
			return false;

		double minX = leafPos.getX() - BLOCKING_LEAF_HORIZONTAL_CLEARANCE;
		double minY = leafPos.getY() - BLOCKING_LEAF_VERTICAL_CLEARANCE;
		double minZ = leafPos.getZ() - BLOCKING_LEAF_HORIZONTAL_CLEARANCE;
		double maxX = leafPos.getX() + 1.0D + BLOCKING_LEAF_HORIZONTAL_CLEARANCE;
		double maxY = leafPos.getY() + 1.0D + BLOCKING_LEAF_VERTICAL_CLEARANCE;
		double maxZ = leafPos.getZ() + 1.0D + BLOCKING_LEAF_HORIZONTAL_CLEARANCE;

		double tMin = 0.0D;
		double tMax = 1.0D;
		double[] start = { workerPos.x, workerPos.y, workerPos.z };
		double[] delta = { workLine.x, workLine.y, workLine.z };
		double[] min = { minX, minY, minZ };
		double[] max = { maxX, maxY, maxZ };
		for (int axis = 0; axis < 3; axis++)
		{
			if (Math.abs(delta[axis]) < 0.0001D)
			{
				if (start[axis] < min[axis] || start[axis] > max[axis])
					return false;
				continue;
			}

			double invDelta = 1.0D / delta[axis];
			double entry = (min[axis] - start[axis]) * invDelta;
			double exit = (max[axis] - start[axis]) * invDelta;
			if (entry > exit)
			{
				double swap = entry;
				entry = exit;
				exit = swap;
			}

			tMin = Math.max(tMin, entry);
			tMax = Math.min(tMax, exit);
			if (tMin > tMax)
				return false;
		}

		if (tMax <= 0.0D || tMin >= 1.0D)
			return false;

		return true;
	}

	boolean hasNearbyLeaves(ServerWorld world, BlockPos base)
	{
		for (BlockPos pos : BlockPos.iterate(base.add(-NATURAL_LEAF_RADIUS, -1, -NATURAL_LEAF_RADIUS), base.add(NATURAL_LEAF_RADIUS, 10, NATURAL_LEAF_RADIUS)))
			if (isLeaf(world, pos))
				return true;

		return false;
	}

	boolean isLog(ServerWorld world, BlockPos pos)
	{
		return world.getBlockState(pos).isIn(BlockTags.LOGS);
	}

	boolean isLeaf(ServerWorld world, BlockPos pos)
	{
		return world.getBlockState(pos).isIn(BlockTags.LEAVES);
	}

	boolean isSapling(ServerWorld world, BlockPos pos)
	{
		return world.getBlockState(pos).isIn(BlockTags.SAPLINGS);
	}

	boolean isWithinSaplingInspectionDistance(BlockPos saplingPos)
	{
		return lumberjack.getPos().squaredDistanceTo(Vec3d.ofCenter(saplingPos)) <= SAPLING_INSPECTION_DISTANCE_SQUARED;
	}

	boolean canReachWorkPos(BlockPos workPos)
	{
		Vec3d workCenter = Vec3d.ofCenter(workPos);
		double xDistance = lumberjack.getX() - workCenter.x;
		double zDistance = lumberjack.getZ() - workCenter.z;
		double yDistance = Math.abs(lumberjack.getY() + lumberjack.getStandingEyeHeight() - workCenter.y);

		return xDistance * xDistance + zDistance * zDistance <= WORK_HORIZONTAL_DISTANCE_SQUARED
			&& yDistance <= WORK_VERTICAL_REACH;
	}

	boolean moveCloser(BlockPos workPos)
	{
		if (repathCooldown > 0 && !lumberjack.getNavigation().isIdle())
		{
			repathCooldown--;
			return true;
		}

		repathCooldown = REPATH_COOLDOWN_TICKS;
		if (lumberjack.getNavigation() instanceof SettlerNavigation navigation)
		{
			if (workPos.equals(targetLogPos) || workPos.equals(targetLeafPos))
				return navigation.startMovingWithinReach(workPos, speed, pos -> canWorkFrom(pos, workPos));

			return navigation.startMovingWithinDistance(Vec3d.ofCenter(workPos), speed, SAPLING_INSPECTION_DISTANCE_SQUARED);
		}

		return lumberjack.getNavigation().startMovingTo(workPos.getX() + 0.5D, workPos.getY(), workPos.getZ() + 0.5D, speed);
	}

	private boolean canWorkFrom(BlockPos feet, BlockPos workPos)
	{
		// Leave a little room for navigation to stop short of the block center.
		int dx = feet.getX() - workPos.getX();
		int dz = feet.getZ() - workPos.getZ();
		return dx * dx + dz * dz <= WORK_APPROACH_DISTANCE_SQUARED
			&& Math.abs(feet.getY() + lumberjack.getStandingEyeHeight() - (workPos.getY() + 0.5D)) <= WORK_VERTICAL_REACH;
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
			trackedTargetStartAge = lumberjack.age;
			trackedTargetLastProgressAge = lumberjack.age;
			trackedTargetBestDistanceSquared = lumberjack.getPos().squaredDistanceTo(Vec3d.ofCenter(targetPos));
		}
	}

	boolean isTargetStuck(BlockPos targetPos)
	{
		if (targetPos == null || trackedTargetPos == null || !targetPos.equals(trackedTargetPos))
			return false;

		double distanceSquared = lumberjack.getPos().squaredDistanceTo(Vec3d.ofCenter(targetPos));
		if (distanceSquared < trackedTargetBestDistanceSquared - 0.25D)
		{
			trackedTargetBestDistanceSquared = distanceSquared;
			trackedTargetLastProgressAge = lumberjack.age;
			return false;
		}

		return lumberjack.age - trackedTargetLastProgressAge >= TARGET_STUCK_TIMEOUT_TICKS
			|| lumberjack.getNavigation().isIdle() && lumberjack.age - trackedTargetStartAge >= TARGET_STUCK_TIMEOUT_TICKS;
	}

	boolean isSkippedTreeBase(BlockPos base)
	{
		Integer skippedUntilAge = skippedTreeBases.get(base);
		if (skippedUntilAge == null)
			return false;

		if (lumberjack.age >= skippedUntilAge)
		{
			skippedTreeBases.remove(base);
			return false;
		}

		return true;
	}

	Set<BlockPos> getActiveSkippedTreeBases()
	{
		skippedTreeBases.entrySet().removeIf(entry -> lumberjack.age >= entry.getValue());
		return skippedTreeBases.keySet();
	}

	Set<BlockPos> getActiveInspectedSaplings()
	{
		inspectedSaplings.entrySet().removeIf(entry -> lumberjack.age >= entry.getValue());
		return inspectedSaplings.keySet();
	}

	void markSaplingInspected(ServerWorld world, BlockPos saplingPos)
	{
		if (saplingPos == null)
			return;

		inspectedSaplings.put(saplingPos.toImmutable(), lumberjack.age + SAPLING_INSPECTION_COOLDOWN_TICKS);
		lumberjack.addSettlerSkillXp(SAPLING_INSPECTION_SKILL_XP);
		nextWorkAge = lumberjack.age + WORK_COOLDOWN_TICKS;

		SettlementTreeIndex treeIndex = getTreeIndex();
		if (treeIndex != null)
			treeIndex.addOrValidateSapling(world, saplingPos);
	}

	void skipTreeTarget(ServerWorld world)
	{
		if (treeTarget != null)
		{
			skippedTreeBases.put(treeTarget.base, lumberjack.age + TREE_RETRY_COOLDOWN_TICKS);
			if (findNextLogTarget(world) == null)
			{
				SettlementTreeIndex treeIndex = getTreeIndex();
				if (treeIndex != null)
					treeIndex.removeTree(treeTarget.base);
			}
		}

		lumberjack.getNavigation().stop();
		clearWorkTargets();
	}

	void clearWorkTargets()
	{
		SettlementTreeIndex treeIndex = getTreeIndex();
		if (treeIndex != null)
			treeIndex.releaseClaim(lumberjack.getUuid());

		treeTarget = null;
		targetLogPos = null;
		targetLeafPos = null;
		trackedTargetPos = null;
		skippedLeafTargets.clear();
		leavesClearedForTree = 0;
	}

	void clearPendingReplant()
	{
		pendingReplantTree = null;
	}

	void clearPostTreeDropGathering()
	{
		postTreeDropGatherCenter = null;
		postTreeDropSaplingItem = null;
		postTreeDropGatherUntilAge = 0;
	}

	void clearSaplingTarget()
	{
		saplingTargetPos = null;
		nextSaplingInspectionAge = 0;
	}

	void playBreakSound(ServerWorld world, BlockPos pos, BlockState state)
	{
		BlockSoundGroup soundGroup = state.getSoundGroup();
		world.playSound(null, pos, soundGroup.getBreakSound(), SoundCategory.BLOCKS, (soundGroup.getVolume() + 1.0F) / 2.0F, soundGroup.getPitch() * 0.8F);
	}

	void playPlaceSound(ServerWorld world, BlockPos pos, BlockState state)
	{
		BlockSoundGroup soundGroup = state.getSoundGroup();
		world.playSound(null, pos, soundGroup.getPlaceSound(), SoundCategory.BLOCKS, (soundGroup.getVolume() + 1.0F) / 2.0F, soundGroup.getPitch() * 0.8F);
	}

	static class TreeTarget
	{
		final BlockPos base;
		final BlockState baseLogState;
		final List<BlockPos> logs;
		int nextLogIndex;

		TreeTarget(BlockPos base, BlockState baseLogState, List<BlockPos> logs)
		{
			this.base = base;
			this.baseLogState = baseLogState;
			this.logs = logs;
			this.nextLogIndex = 0;
		}
	}
}
