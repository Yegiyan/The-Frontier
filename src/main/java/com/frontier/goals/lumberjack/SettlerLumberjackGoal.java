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
import com.frontier.settlements.SettlementTreeIndex;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.item.BoneMealItem;
import net.minecraft.item.BlockItem;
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
	private static final double WORK_HORIZONTAL_DISTANCE_SQUARED = 9.0D;
	private static final int WORK_VERTICAL_REACH = 12;
	private static final int WORK_COOLDOWN_TICKS = 10;
	private static final int MIN_LOG_CUT_COOLDOWN_TICKS = 1;
	private static final int UNSUITABLE_TOOL_BREAK_DIVISOR = 100;
	private static final int SUITABLE_TOOL_BREAK_DIVISOR = 30;
	private static final int REPATH_COOLDOWN_TICKS = 20;
	private static final int TARGET_STUCK_TIMEOUT_TICKS = 120;
	private static final int TREE_RETRY_COOLDOWN_TICKS = 20 * 20;
	private static final int TREE_SEARCH_INTERVAL_TICKS = 20 * 5;
	private static final int SAPLING_INSPECTION_MIN_TICKS = 20;
	private static final int SAPLING_INSPECTION_RANDOM_TICKS = 40;
	private static final int SAPLING_INSPECTION_COOLDOWN_TICKS = 20 * 8;
	private static final int MAX_TREE_LOGS = 96;
	private static final int BREAK_UPDATE_DEPTH = 1;
	private static final int LEAF_SEARCH_RADIUS = 2;
	private static final int BLOCKING_LEAF_SEARCH_RADIUS = 2;
	private static final double BLOCKING_LEAF_HORIZONTAL_CLEARANCE = 0.35D;
	private static final double BLOCKING_LEAF_VERTICAL_CLEARANCE = 0.15D;
	private static final int MAX_TREE_LEAVES = 160;
	private static final int NATURAL_LEAF_RADIUS = 5;
	private static final int AXE_EQUIP_LINGER_TICKS = 100;
	private static final int REPLANT_DELAY_TICKS = 20;
	private static final int POST_TREE_DROP_GATHER_TICKS = 20 * 8;
	private static final int POST_TREE_DROP_PICKUP_EXTENSION_TICKS = 20 * 2;
	private static final double POST_TREE_DROP_SEARCH_RADIUS = 7.0D;
	private static final double POST_TREE_DROP_SEARCH_HEIGHT = 6.0D;
	private static final double POST_TREE_DROP_PICKUP_DISTANCE_SQUARED = 6.25D;
	private static final double SAPLING_DROP_SEARCH_RADIUS = 5.0D;
	private static final double SAPLING_DROP_SEARCH_HEIGHT = 6.0D;
	private static final double SAPLING_INSPECTION_DISTANCE_SQUARED = 16.0D;
	private static final int SAPLING_GROWN_TREE_SEARCH_RADIUS = 2;
	private static final int SAPLING_GROWN_TREE_SEARCH_HEIGHT = 12;

	private final LumberjackEntity lumberjack;
	private final double speed;
	private final Map<BlockPos, Integer> skippedTreeBases = new HashMap<>();
	private final Map<BlockPos, Integer> inspectedSaplings = new HashMap<>();
	private final List<BlockPos> skippedDepositContainers = new ArrayList<>();
	private final Set<BlockPos> skippedLeafTargets = new HashSet<>();

	private TreeTarget treeTarget;
	private TreeTarget pendingReplantTree;
	private BlockPos saplingTargetPos;
	private SettlerEntity.StorageItemsTarget saplingStorageTarget;
	private BlockPos targetLogPos;
	private BlockPos targetLeafPos;
	private BlockPos depositContainerPos;
	private BlockPos postTreeDropGatherCenter;
	private Item postTreeDropSaplingItem;
	private boolean depositingLogs;
	private boolean depositAfterTree;
	private int leavesClearedForTree;
	private int postTreeDropGatherUntilAge;
	private int nextWorkAge;
	private int nextSearchAge;
	private int nextSaplingInspectionAge;
	private int repathCooldown;
	private BlockPos trackedTargetPos;
	private int trackedTargetStartAge;
	private int trackedTargetLastProgressAge;
	private double trackedTargetBestDistanceSquared;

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
			tickDepositing(world);
		else if (saplingStorageTarget != null)
			tickSaplingGathering(world);
		else if (pendingReplantTree != null)
			tickPendingReplant(world);
		else if (isGatheringPostTreeDrops())
			tickPostTreeDropGathering(world);
		else if (saplingTargetPos != null && treeTarget == null)
			tickSaplingInspection(world);
		else
			tickCutting(world);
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

	private boolean startDepositing(ServerWorld world)
	{
		if (!lumberjack.hasInventoryLogs())
			return false;

		depositContainerPos = lumberjack.findLogDepositContainer(world, skippedDepositContainers);
		if (depositContainerPos == null)
		{
			skippedDepositContainers.clear();
			nextSearchAge = lumberjack.age + TREE_SEARCH_INTERVAL_TICKS;
			return false;
		}

		depositingLogs = true;
		lumberjack.setDepositingLogsState();
		lumberjack.resetStorageInteractionPathing();
		return true;
	}

	private boolean shouldPrioritizeDeposit()
	{
		if (!lumberjack.hasInventoryLogs() || lumberjack.shouldRestInHome())
			return false;

		if (depositAfterTree || lumberjack.getState() == LumberjackState.DEPOSIT_LOGS)
			return true;

		if (!lumberjack.shouldWorkAsLumberjack())
			return true;

		return !hasInventorySpaceForNextLog();
	}

	private boolean shouldYieldForBoneMealWork(ServerWorld world)
	{
		if (lumberjack.hasAvailableBoneMealWork(world))
			return true;

		lumberjack.setSearchingForBoneMeal(false);
		return false;
	}

	private void tickDepositing(ServerWorld world)
	{
		if (lumberjack.isLingeringAfterStorageInteraction())
		{
			lumberjack.getNavigation().stop();
			return;
		}

		if (!lumberjack.hasInventoryLogs())
		{
			finishDeposit(world);
			return;
		}

		if (depositContainerPos == null && !startDepositing(world))
			return;

		SettlerEntity.StorageFetchResult depositResult = lumberjack.tickDepositLogsToStorage(world, depositContainerPos, speed);
		if (depositResult == SettlerEntity.StorageFetchResult.PARTIAL_TRANSFER)
			return;
		if (depositResult == SettlerEntity.StorageFetchResult.TRANSFERRED)
		{
			skippedDepositContainers.clear();
			if (!lumberjack.hasInventoryLogs())
				finishDeposit(world);
			else
				depositContainerPos = null;
		}
		else if (depositResult == SettlerEntity.StorageFetchResult.TARGET_MISSING || depositResult == SettlerEntity.StorageFetchResult.TRANSFER_FAILED)
		{
			if (depositContainerPos != null && !skippedDepositContainers.contains(depositContainerPos))
				skippedDepositContainers.add(depositContainerPos);
			depositContainerPos = null;
			if (!startDepositing(world))
				nextSearchAge = lumberjack.age + TREE_SEARCH_INTERVAL_TICKS;
		}
	}

	private void finishDeposit(ServerWorld world)
	{
		depositingLogs = false;
		depositAfterTree = false;
		depositContainerPos = null;
		skippedDepositContainers.clear();
	}

	private void tickCutting(ServerWorld world)
	{
		if (treeTarget == null)
		{
			if (!refreshTreeTarget(world))
			{
				if (refreshSaplingStorageTarget(world))
				{
					tickSaplingGathering(world);
					return;
				}

				if (refreshSaplingTarget(world))
				{
					tickSaplingInspection(world);
					return;
				}
			}

			if (treeTarget == null)
			{
				setSearchingTreesStateWhenIndexReady();
				return;
			}
		}

		if (!hasInventorySpaceForNextLog())
		{
			startDepositing(world);
			return;
		}

		targetLogPos = findNextLogTarget(world);
		if (targetLogPos == null)
		{
			finishCurrentTreeAndContinue(world);
			return;
		}
		trackTarget(targetLogPos);

		lumberjack.setCuttingState();
		lumberjack.getLookControl().lookAt(targetLogPos.getX() + 0.5D, targetLogPos.getY() + 0.5D, targetLogPos.getZ() + 0.5D);

		if (!canReachWorkPos(targetLogPos))
		{
			if (isTargetStuck(targetLogPos))
			{
				if (refreshLeafTarget(world, targetLogPos))
					tickLeafClearing(world);
				else
					skipTreeTarget(world);
				return;
			}

			if (!moveCloser(targetLogPos))
			{
				if (refreshLeafTarget(world, targetLogPos))
					tickLeafClearing(world);
				else
					skipTreeTarget(world);
			}
			return;
		}

		lumberjack.getNavigation().stop();
		if (lumberjack.age < nextWorkAge)
			return;

		if (refreshBlockingLeafTarget(world, targetLogPos))
		{
			tickLeafClearing(world);
			return;
		}

		ItemStack axeStack = lumberjack.getBestUsableAxeStack();
		int logCutCooldownTicks = getLogCutCooldownTicks(world, targetLogPos, axeStack);
		if (breakLog(world, targetLogPos, axeStack))
		{
			nextWorkAge = lumberjack.age + logCutCooldownTicks;
			targetLogPos = null;
			targetLeafPos = null;
			if (findNextLogTarget(world) == null)
				finishCurrentTreeAndContinue(world);
		}
		else
			skipTreeTarget(world);
	}

	private boolean finishCurrentTreeAndContinue(ServerWorld world)
	{
		TreeTarget completedTree = treeTarget;
		clearWorkTargets();
		SettlementTreeIndex treeIndex = getTreeIndex();
		if (treeIndex != null && completedTree != null)
			treeIndex.removeTree(completedTree.base);

		if (beginPendingReplant(world, completedTree))
			return true;

		beginPostTreeDropGathering(world, completedTree);
		return true;
	}

	private boolean beginPendingReplant(ServerWorld world, TreeTarget completedTree)
	{
		if (!canPlantReplacementSapling(world, completedTree))
			return false;

		pendingReplantTree = completedTree;
		nextWorkAge = lumberjack.age + REPLANT_DELAY_TICKS;
		lumberjack.getNavigation().stop();
		lumberjack.getLookControl().lookAt(completedTree.base.getX() + 0.5D, completedTree.base.getY() + 0.5D, completedTree.base.getZ() + 0.5D);
		return true;
	}

	private void tickPendingReplant(ServerWorld world)
	{
		TreeTarget completedTree = pendingReplantTree;
		if (completedTree == null)
			return;

		lumberjack.getNavigation().stop();
		lumberjack.getLookControl().lookAt(completedTree.base.getX() + 0.5D, completedTree.base.getY() + 0.5D, completedTree.base.getZ() + 0.5D);
		if (lumberjack.age < nextWorkAge)
			return;

		clearPendingReplant();
		tryPlantReplacementSapling(world, completedTree);
		beginPostTreeDropGathering(world, completedTree);
	}

	private void beginPostTreeDropGathering(ServerWorld world, TreeTarget completedTree)
	{
		if (completedTree == null)
		{
			continueAfterFinishedTree(world);
			return;
		}

		postTreeDropGatherCenter = completedTree.base;
		postTreeDropSaplingItem = getMatchingSaplingItem(completedTree.baseLogState);
		postTreeDropGatherUntilAge = lumberjack.age + POST_TREE_DROP_GATHER_TICKS;
		lumberjack.getNavigation().stop();
		lumberjack.getLookControl().lookAt(completedTree.base.getX() + 0.5D, completedTree.base.getY() + 0.5D, completedTree.base.getZ() + 0.5D);
	}

	private boolean hasPostTreeDropGathering()
	{
		return postTreeDropGatherCenter != null;
	}

	private boolean isGatheringPostTreeDrops()
	{
		return postTreeDropGatherCenter != null && lumberjack.age < postTreeDropGatherUntilAge;
	}

	private void tickPostTreeDropGathering(ServerWorld world)
	{
		if (!isGatheringPostTreeDrops())
		{
			finishPostTreeDropGathering(world);
			return;
		}

		ItemEntity drop = findNearestPostTreeDrop(world);
		if (drop == null)
		{
			lumberjack.getNavigation().stop();
			lumberjack.getLookControl().lookAt(postTreeDropGatherCenter.getX() + 0.5D, postTreeDropGatherCenter.getY() + 0.5D, postTreeDropGatherCenter.getZ() + 0.5D);
			return;
		}

		double distanceSquared = lumberjack.squaredDistanceTo(drop);
		lumberjack.getLookControl().lookAt(drop, 30.0F, 30.0F);
		if (distanceSquared <= POST_TREE_DROP_PICKUP_DISTANCE_SQUARED)
		{
			lumberjack.getNavigation().stop();
			collectPostTreeDrop(drop);
			return;
		}

		if (tryClearLeafSupportingDrop(world, drop))
			return;

		lumberjack.getNavigation().startMovingTo(drop, speed);
	}

	private ItemEntity findNearestPostTreeDrop(ServerWorld world)
	{
		if (postTreeDropGatherCenter == null)
			return null;

		Box searchBox = Box.of(Vec3d.ofCenter(postTreeDropGatherCenter), POST_TREE_DROP_SEARCH_RADIUS * 2.0D, POST_TREE_DROP_SEARCH_HEIGHT * 2.0D, POST_TREE_DROP_SEARCH_RADIUS * 2.0D);
		List<ItemEntity> drops = world.getEntitiesByClass(ItemEntity.class, searchBox, itemEntity -> !itemEntity.cannotPickup() && isPostTreeDrop(itemEntity.getStack()));
		return drops.stream()
			.min(Comparator.comparingDouble(drop -> drop.squaredDistanceTo(lumberjack)))
			.orElse(null);
	}

	private boolean isPostTreeDrop(ItemStack stack)
	{
		if (stack.isEmpty())
			return false;

		Item item = stack.getItem();
		return item == Items.STICK
			|| item == Items.APPLE
			|| item == postTreeDropSaplingItem;
	}

	private boolean tryGatherSaplingTendingDrop(ServerWorld world)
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

		lumberjack.getNavigation().startMovingTo(drop, speed);
		return true;
	}

	private ItemEntity findNearestSaplingTendingDrop(ServerWorld world)
	{
		if (saplingTargetPos == null)
			return null;

		Box searchBox = Box.of(Vec3d.ofCenter(saplingTargetPos), SAPLING_DROP_SEARCH_RADIUS * 2.0D, SAPLING_DROP_SEARCH_HEIGHT * 2.0D, SAPLING_DROP_SEARCH_RADIUS * 2.0D);
		List<ItemEntity> drops = world.getEntitiesByClass(ItemEntity.class, searchBox, itemEntity -> !itemEntity.cannotPickup() && isSaplingTendingDrop(itemEntity.getStack()));
		return drops.stream()
			.min(Comparator.comparingDouble(drop -> drop.squaredDistanceTo(lumberjack)))
			.orElse(null);
	}

	private boolean isSaplingTendingDrop(ItemStack stack)
	{
		if (stack.isEmpty())
			return false;

		Item item = stack.getItem();
		return item == Items.STICK
			|| item == Items.APPLE
			|| isSaplingDropItem(item);
	}

	private boolean isSaplingDropItem(Item item)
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

	private void collectPostTreeDrop(ItemEntity drop)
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

		lumberjack.syncInventory();
		lumberjack.markDirty();
	}

	private boolean tryClearLeafSupportingDrop(ServerWorld world, ItemEntity drop)
	{
		BlockPos leafPos = findLowestLeafSupportingDrop(world, drop);
		if (leafPos == null)
			return false;

		targetLeafPos = leafPos;
		tickHandLeafClearing(world);
		return true;
	}

	private BlockPos findLowestLeafSupportingDrop(ServerWorld world, ItemEntity drop)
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

	private List<BlockPos> findDropSupportLeaves(ServerWorld world, ItemEntity drop)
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

	private void tickHandLeafClearing(ServerWorld world)
	{
		if (targetLeafPos == null || !isLeaf(world, targetLeafPos))
		{
			targetLeafPos = null;
			return;
		}
		trackTarget(targetLeafPos);

		lumberjack.getLookControl().lookAt(targetLeafPos.getX() + 0.5D, targetLeafPos.getY() + 0.5D, targetLeafPos.getZ() + 0.5D);
		if (!canReachWorkPos(targetLeafPos))
		{
			if (isTargetStuck(targetLeafPos))
			{
				targetLeafPos = null;
				return;
			}

			if (!moveCloser(targetLeafPos))
				targetLeafPos = null;
			return;
		}

		lumberjack.getNavigation().stop();
		if (lumberjack.age < nextWorkAge)
			return;

		BlockState leafState = world.getBlockState(targetLeafPos);
		BlockEntity blockEntity = world.getBlockEntity(targetLeafPos);
		List<ItemStack> drops = new ArrayList<>(Block.getDroppedStacks(leafState, world, targetLeafPos, blockEntity, lumberjack, ItemStack.EMPTY));
		if (world.breakBlock(targetLeafPos, false, lumberjack, BREAK_UPDATE_DEPTH))
		{
			collectDrops(world, targetLeafPos, drops);
			lumberjack.clearLumberjackAxeEquipment();
			lumberjack.triggerWorkSwing();
			playBreakSound(world, targetLeafPos, leafState);
			lumberjack.syncInventory();
			lumberjack.markDirty();
			nextWorkAge = lumberjack.age + WORK_COOLDOWN_TICKS;
		}

		targetLeafPos = null;
	}

	private boolean finishPostTreeDropGathering(ServerWorld world)
	{
		clearPostTreeDropGathering();
		return continueAfterFinishedTree(world);
	}

	private boolean continueAfterFinishedTree(ServerWorld world)
	{
		if (lumberjack.hasInventoryLogs())
		{
			depositAfterTree = true;
			return startDepositing(world);
		}

		depositAfterTree = false;
		return refreshTreeTarget(world);
	}

	private boolean canPlantReplacementSapling(ServerWorld world, TreeTarget completedTree)
	{
		if (completedTree == null)
			return false;

		Item saplingItem = getMatchingSaplingItem(completedTree.baseLogState);
		if (saplingItem == null || !(saplingItem instanceof BlockItem saplingBlockItem))
			return false;

		if (findInventorySlot(saplingItem) < 0)
			return false;

		BlockPos plantPos = completedTree.base;
		if (!world.getBlockState(plantPos).isAir() || lumberjack.isInsideSettlementStructureBounds(world, plantPos))
			return false;

		return saplingBlockItem.getBlock().getDefaultState().canPlaceAt(world, plantPos);
	}

	private void tryPlantReplacementSapling(ServerWorld world, TreeTarget completedTree)
	{
		if (completedTree == null)
			return;

		Item saplingItem = getMatchingSaplingItem(completedTree.baseLogState);
		if (saplingItem == null || !(saplingItem instanceof BlockItem saplingBlockItem))
			return;

		int saplingSlot = findInventorySlot(saplingItem);
		if (saplingSlot < 0)
			return;

		BlockPos plantPos = completedTree.base;
		if (!world.getBlockState(plantPos).isAir() || lumberjack.isInsideSettlementStructureBounds(world, plantPos))
			return;

		BlockState saplingState = saplingBlockItem.getBlock().getDefaultState();
		if (!saplingState.canPlaceAt(world, plantPos))
			return;

		if (!world.setBlockState(plantPos, saplingState, Block.NOTIFY_ALL))
			return;

		ItemStack saplingStack = lumberjack.getInventory().getStack(saplingSlot);
		saplingStack.decrement(1);
		lumberjack.triggerWorkSwing();
		playPlaceSound(world, plantPos, saplingState);
		lumberjack.syncInventory();
		lumberjack.markDirty();
		SettlementTreeIndex treeIndex = getTreeIndex();
		if (treeIndex != null)
			treeIndex.addOrValidateSapling(world, plantPos);
	}

	private int findInventorySlot(Item item)
	{
		for (int slot = 0; slot < lumberjack.getInventory().size(); slot++)
		{
			ItemStack stack = lumberjack.getInventory().getStack(slot);
			if (!stack.isEmpty() && stack.getItem() == item)
				return slot;
		}

		return -1;
	}

	private Item getMatchingSaplingItem(BlockState logState)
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

	private void tickSaplingInspection(ServerWorld world)
	{
		if (refreshSaplingStorageTarget(world))
		{
			tickSaplingGathering(world);
			return;
		}

		if (trySwitchSaplingWorkToTree(world))
		{
			tickCutting(world);
			return;
		}

		if (!hasUsableSaplingTarget(world))
		{
			clearSaplingTarget();
			if (refreshTreeTarget(world))
				return;

			if (!refreshSaplingTarget(world))
			{
				setSearchingTreesStateWhenIndexReady();
				return;
			}
		}

		lumberjack.setTendingSaplingsState();
		lumberjack.getLookControl().lookAt(saplingTargetPos.getX() + 0.5D, saplingTargetPos.getY() + 0.5D, saplingTargetPos.getZ() + 0.5D);
		if (!isWithinSaplingInspectionDistance(saplingTargetPos))
		{
			if (!moveCloser(saplingTargetPos))
				clearSaplingTarget();
			return;
		}

		lumberjack.getNavigation().stop();
		if (tryGatherSaplingTendingDrop(world))
			return;

		if (lumberjack.age >= nextSaplingInspectionAge)
		{
			markSaplingInspected(world, saplingTargetPos);
			if (refreshTreeTarget(world))
			{
				tickCutting(world);
				return;
			}

			refreshSaplingTarget(world);
			return;
		}

		if (!lumberjack.canUseBoneMeal() || !lumberjack.hasBoneMeal())
		{
			if (lumberjack.age < nextWorkAge)
				return;

			if (lumberjack.canUseBoneMeal() && lumberjack.requestBoneMealIfAvailable(world))
				clearSaplingTarget();
			else
				nextWorkAge = lumberjack.age + TREE_SEARCH_INTERVAL_TICKS;
			return;
		}

		if (lumberjack.age < nextWorkAge)
			return;

		ItemStack boneMealStack = lumberjack.getBoneMealStack();
		if (boneMealStack.isEmpty())
			return;

		lumberjack.equipLumberjackTool(boneMealStack, AXE_EQUIP_LINGER_TICKS);
		lumberjack.triggerWorkSwing();
		if (BoneMealItem.useOnFertilizable(boneMealStack, world, saplingTargetPos))
		{
			world.syncWorldEvent(1505, saplingTargetPos, 0);
			lumberjack.setSearchingForBoneMeal(false);
			lumberjack.syncInventory();
			lumberjack.markDirty();
			if (!hasUsableSaplingTarget(world))
				clearSaplingTarget();
		}
		else
			clearSaplingTarget();

		nextWorkAge = lumberjack.age + WORK_COOLDOWN_TICKS;
	}

	private boolean refreshSaplingStorageTarget(ServerWorld world)
	{
		if (!lumberjack.shouldWorkAsLumberjack())
			return false;

		saplingStorageTarget = lumberjack.findSaplingStorageTarget(world);
		if (saplingStorageTarget != null)
		{
			lumberjack.resetStorageInteractionPathing();
			lumberjack.setTendingSaplingsState();
		}

		return saplingStorageTarget != null;
	}

	private boolean hasUsableSaplingStorageTarget(ServerWorld world)
	{
		return saplingStorageTarget != null
			&& lumberjack.containerHasAnyRequestedItem(world, saplingStorageTarget.containerPos, saplingStorageTarget.items);
	}

	private void tickSaplingGathering(ServerWorld world)
	{
		if (lumberjack.isLingeringAfterStorageInteraction())
		{
			lumberjack.getNavigation().stop();
			return;
		}

		if (!hasUsableSaplingStorageTarget(world) && !refreshSaplingStorageTarget(world))
		{
			saplingStorageTarget = null;
			return;
		}

		lumberjack.setTendingSaplingsState();
		SettlerEntity.StorageFetchResult fetchResult = lumberjack.tickStorageItemsFetch(world, saplingStorageTarget, speed);
		if (fetchResult == SettlerEntity.StorageFetchResult.TRANSFERRED)
		{
			saplingStorageTarget = null;
			return;
		}

		if (fetchResult == SettlerEntity.StorageFetchResult.TARGET_MISSING || fetchResult == SettlerEntity.StorageFetchResult.TRANSFER_FAILED)
			refreshSaplingStorageTarget(world);
	}

	private boolean trySwitchSaplingWorkToTree(ServerWorld world)
	{
		if (saplingTargetPos == null)
			return false;

		if (isSapling(world, saplingTargetPos) && lumberjack.age < nextSearchAge)
			return false;

		nextSearchAge = lumberjack.age + TREE_SEARCH_INTERVAL_TICKS;
		TreeTarget grownTree = findTreeTargetNearSapling(world, saplingTargetPos);
		if (grownTree == null)
			return refreshTreeTarget(world);

		SettlementTreeIndex treeIndex = getTreeIndex();
		if (treeIndex != null)
		{
			treeIndex.removeSapling(saplingTargetPos);
			treeIndex.addOrValidateTree(world, grownTree.base);
		}

		clearWorkTargets();
		clearSaplingTarget();
		if (treeIndex != null)
			treeIndex.claimTree(grownTree.base, lumberjack.getUuid());
		return activateTreeTarget(world, grownTree);
	}

	private TreeTarget findTreeTargetNearSapling(ServerWorld world, BlockPos saplingPos)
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

	private boolean refreshSaplingTarget(ServerWorld world)
	{
		clearSaplingTarget();
		SettlementTreeIndex treeIndex = getTreeIndex();
		if (treeIndex == null)
			return false;

		saplingTargetPos = treeIndex.findNearestSapling(world, lumberjack.getBlockPos(), getActiveInspectedSaplings());
		if (saplingTargetPos == null)
			saplingTargetPos = treeIndex.findNearestSapling(world, lumberjack.getBlockPos());
		if (saplingTargetPos != null)
			nextSaplingInspectionAge = lumberjack.age + SAPLING_INSPECTION_MIN_TICKS + world.getRandom().nextInt(SAPLING_INSPECTION_RANDOM_TICKS);

		return saplingTargetPos != null;
	}

	private void tickLeafClearing(ServerWorld world)
	{
		if (targetLeafPos == null || !isLeaf(world, targetLeafPos))
		{
			targetLeafPos = null;
			return;
		}
		trackTarget(targetLeafPos);

		lumberjack.getLookControl().lookAt(targetLeafPos.getX() + 0.5D, targetLeafPos.getY() + 0.5D, targetLeafPos.getZ() + 0.5D);
		if (!canReachWorkPos(targetLeafPos))
		{
			if (isTargetStuck(targetLeafPos))
			{
				skippedLeafTargets.add(targetLeafPos);
				targetLeafPos = null;
				return;
			}

			if (!moveCloser(targetLeafPos))
				targetLeafPos = null;
			return;
		}

		lumberjack.getNavigation().stop();
		if (lumberjack.age < nextWorkAge)
			return;

		BlockState leafState = world.getBlockState(targetLeafPos);
		BlockEntity blockEntity = world.getBlockEntity(targetLeafPos);
		ItemStack shearsStack = lumberjack.getUsableShearsStack();
		boolean useShears = lumberjack.canCollectLeafBlocks() && !shearsStack.isEmpty();
		ItemStack toolStack = useShears ? shearsStack : lumberjack.getBestUsableAxeStack();
		List<ItemStack> drops = new ArrayList<>(Block.getDroppedStacks(leafState, world, targetLeafPos, blockEntity, lumberjack, toolStack));
		if (useShears)
		{
			ItemStack leafStack = leafState.getBlock().getPickStack(world, targetLeafPos, leafState);
			if (!leafStack.isEmpty() && !containsDrop(drops, leafStack))
				drops.add(leafStack);
		}
		if (!toolStack.isEmpty())
			lumberjack.equipLumberjackTool(toolStack, AXE_EQUIP_LINGER_TICKS);

		if (world.breakBlock(targetLeafPos, false, lumberjack, BREAK_UPDATE_DEPTH))
		{
			collectDrops(world, targetLeafPos, drops);
			if (useShears)
			{
				shearsStack.damage(1, lumberjack, EquipmentSlot.MAINHAND);
				if (!shearsStack.isEmpty())
					lumberjack.updateDisplayedLumberjackTool(shearsStack);
				else
					lumberjack.clearLumberjackAxeEquipment();
			}
			lumberjack.triggerWorkSwing();
			playBreakSound(world, targetLeafPos, leafState);
			lumberjack.syncInventory();
			lumberjack.markDirty();
			leavesClearedForTree++;
			nextWorkAge = lumberjack.age + WORK_COOLDOWN_TICKS;
		}

		targetLeafPos = null;
	}

	private boolean containsDrop(List<ItemStack> drops, ItemStack stack)
	{
		for (ItemStack drop : drops)
			if (ItemStack.areItemsAndComponentsEqual(drop, stack))
				return true;

		return false;
	}

	private boolean refreshTreeTarget(ServerWorld world)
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

	private SettlementTreeIndex getTreeIndex()
	{
		return lumberjack.getSettlement() != null ? lumberjack.getSettlement().getTreeIndex() : null;
	}

	private void setSearchingTreesStateWhenIndexReady()
	{
		SettlementTreeIndex treeIndex = getTreeIndex();
		if (treeIndex == null || !treeIndex.isRebuilding())
			lumberjack.setSearchingTreesState();
	}

	private boolean activateTreeTarget(ServerWorld world, TreeTarget target)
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

	private TreeTarget buildTreeTarget(ServerWorld world, BlockPos base)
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

	private BlockPos findBaseLog(ServerWorld world, BlockPos pos)
	{
		BlockPos base = pos.toImmutable();
		while (base.getY() > world.getBottomY() && isLog(world, base.down()))
			base = base.down();

		return base;
	}

	private List<BlockPos> collectConnectedTreeLogs(ServerWorld world, BlockPos base)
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

	private BlockPos findNextLogTarget(ServerWorld world)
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

	private boolean hasUsableTreeTarget(ServerWorld world)
	{
		return treeTarget != null
			&& !isSkippedTreeBase(treeTarget.base)
			&& findNextLogTarget(world) != null
			&& !world.getBlockState(treeTarget.base.down()).isOf(Blocks.COBBLESTONE);
	}

	private boolean hasUsableSaplingTarget(ServerWorld world)
	{
		return saplingTargetPos != null
			&& isSapling(world, saplingTargetPos);
	}

	private boolean breakLog(ServerWorld world, BlockPos logPos, ItemStack axeStack)
	{
		if (!isLog(world, logPos) || !hasInventorySpaceForLog(world, logPos))
			return false;

		if (axeStack.isEmpty() || !axeStack.isDamageable())
			return false;

		BlockState logState = world.getBlockState(logPos);
		List<ItemStack> drops = getLogDrops(logState);
		lumberjack.equipLumberjackAxe(axeStack, AXE_EQUIP_LINGER_TICKS);
		if (!world.breakBlock(logPos, false, lumberjack, BREAK_UPDATE_DEPTH))
			return false;

		collectDrops(world, logPos, drops);
		axeStack.damage(1, lumberjack, EquipmentSlot.MAINHAND);
		if (!axeStack.isEmpty())
			lumberjack.updateDisplayedLumberjackAxe(axeStack);
		else
			lumberjack.clearMissingLumberjackAxeEquipment();

		lumberjack.triggerWorkSwing();
		playBreakSound(world, logPos, logState);
		lumberjack.syncInventory();
		lumberjack.markDirty();
		return true;
	}

	private int getLogCutCooldownTicks(ServerWorld world, BlockPos logPos, ItemStack axeStack)
	{
		if (axeStack.isEmpty())
			return WORK_COOLDOWN_TICKS;

		BlockState logState = world.getBlockState(logPos);
		float hardness = logState.getHardness(world, logPos);
		float miningSpeed = axeStack.getMiningSpeedMultiplier(logState);
		if (hardness <= 0.0F || miningSpeed <= 0.0F)
			return WORK_COOLDOWN_TICKS;

		int breakDivisor = axeStack.isSuitableFor(logState) ? SUITABLE_TOOL_BREAK_DIVISOR : UNSUITABLE_TOOL_BREAK_DIVISOR;
		return Math.max(MIN_LOG_CUT_COOLDOWN_TICKS, (int)Math.ceil(hardness * breakDivisor / miningSpeed));
	}

	private List<ItemStack> getLogDrops(BlockState logState)
	{
		ItemStack logStack = logState.getBlock().asItem().getDefaultStack();
		return logStack.isEmpty() ? List.of() : List.of(logStack);
	}

	private void collectDrops(ServerWorld world, BlockPos pos, List<ItemStack> drops)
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

	private boolean hasInventorySpaceForNextLog()
	{
		if (!(lumberjack.getWorld() instanceof ServerWorld world) || treeTarget == null)
			return true;

		BlockPos nextLog = findNextLogTarget(world);
		return nextLog == null || hasInventorySpaceForLog(world, nextLog);
	}

	private boolean hasInventorySpaceForLog(ServerWorld world, BlockPos logPos)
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

	private boolean refreshLeafTarget(ServerWorld world, BlockPos logPos)
	{
		targetLeafPos = findReachableLeafNear(world, logPos);
		return targetLeafPos != null;
	}

	private boolean refreshBlockingLeafTarget(ServerWorld world, BlockPos logPos)
	{
		targetLeafPos = findLeafNear(world, logPos, BLOCKING_LEAF_SEARCH_RADIUS, true);
		return targetLeafPos != null;
	}

	private BlockPos findReachableLeafNear(ServerWorld world, BlockPos logPos)
	{
		return findLeafNear(world, logPos, LEAF_SEARCH_RADIUS, false);
	}

	private BlockPos findLeafNear(ServerWorld world, BlockPos logPos, int searchRadius, boolean onlyBlockingWorkLine)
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

	private boolean isLeafBlockingWorkLine(BlockPos leafPos, BlockPos logPos)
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

	private boolean hasNearbyLeaves(ServerWorld world, BlockPos base)
	{
		for (BlockPos pos : BlockPos.iterate(base.add(-NATURAL_LEAF_RADIUS, -1, -NATURAL_LEAF_RADIUS), base.add(NATURAL_LEAF_RADIUS, 10, NATURAL_LEAF_RADIUS)))
			if (isLeaf(world, pos))
				return true;

		return false;
	}

	private boolean isLog(ServerWorld world, BlockPos pos)
	{
		return world.getBlockState(pos).isIn(BlockTags.LOGS);
	}

	private boolean isLeaf(ServerWorld world, BlockPos pos)
	{
		return world.getBlockState(pos).isIn(BlockTags.LEAVES);
	}

	private boolean isSapling(ServerWorld world, BlockPos pos)
	{
		return world.getBlockState(pos).isIn(BlockTags.SAPLINGS);
	}

	private boolean isWithinSaplingInspectionDistance(BlockPos saplingPos)
	{
		return lumberjack.getPos().squaredDistanceTo(Vec3d.ofCenter(saplingPos)) <= SAPLING_INSPECTION_DISTANCE_SQUARED;
	}

	private boolean canReachWorkPos(BlockPos workPos)
	{
		Vec3d workCenter = Vec3d.ofCenter(workPos);
		double xDistance = lumberjack.getX() - workCenter.x;
		double zDistance = lumberjack.getZ() - workCenter.z;
		double yDistance = Math.abs(lumberjack.getY() + lumberjack.getStandingEyeHeight() - workCenter.y);

		return xDistance * xDistance + zDistance * zDistance <= WORK_HORIZONTAL_DISTANCE_SQUARED
			&& yDistance <= WORK_VERTICAL_REACH;
	}

	private boolean moveCloser(BlockPos workPos)
	{
		BlockPos navigationTarget = getNavigationTarget(workPos);
		if (repathCooldown > 0 && !lumberjack.getNavigation().isIdle())
		{
			repathCooldown--;
			return true;
		}

		repathCooldown = REPATH_COOLDOWN_TICKS;
		return lumberjack.getNavigation().startMovingTo(navigationTarget.getX() + 0.5D, navigationTarget.getY(), navigationTarget.getZ() + 0.5D, speed);
	}

	private BlockPos getNavigationTarget(BlockPos workPos)
	{
		if (treeTarget == null)
			return workPos;

		return new BlockPos(workPos.getX(), Math.min(workPos.getY(), treeTarget.base.getY() + 1), workPos.getZ());
	}

	private void trackTarget(BlockPos targetPos)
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

	private boolean isTargetStuck(BlockPos targetPos)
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

	private boolean isSkippedTreeBase(BlockPos base)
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

	private Set<BlockPos> getActiveSkippedTreeBases()
	{
		skippedTreeBases.entrySet().removeIf(entry -> lumberjack.age >= entry.getValue());
		return skippedTreeBases.keySet();
	}

	private Set<BlockPos> getActiveInspectedSaplings()
	{
		inspectedSaplings.entrySet().removeIf(entry -> lumberjack.age >= entry.getValue());
		return inspectedSaplings.keySet();
	}

	private void markSaplingInspected(ServerWorld world, BlockPos saplingPos)
	{
		if (saplingPos == null)
			return;

		inspectedSaplings.put(saplingPos.toImmutable(), lumberjack.age + SAPLING_INSPECTION_COOLDOWN_TICKS);
		nextWorkAge = lumberjack.age + WORK_COOLDOWN_TICKS;

		SettlementTreeIndex treeIndex = getTreeIndex();
		if (treeIndex != null)
			treeIndex.addOrValidateSapling(world, saplingPos);
	}

	private void skipTreeTarget(ServerWorld world)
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

	private void clearWorkTargets()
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

	private void clearPendingReplant()
	{
		pendingReplantTree = null;
	}

	private void clearPostTreeDropGathering()
	{
		postTreeDropGatherCenter = null;
		postTreeDropSaplingItem = null;
		postTreeDropGatherUntilAge = 0;
	}

	private void clearSaplingTarget()
	{
		saplingTargetPos = null;
		nextSaplingInspectionAge = 0;
	}

	private void playBreakSound(ServerWorld world, BlockPos pos, BlockState state)
	{
		BlockSoundGroup soundGroup = state.getSoundGroup();
		world.playSound(null, pos, soundGroup.getBreakSound(), SoundCategory.BLOCKS, (soundGroup.getVolume() + 1.0F) / 2.0F, soundGroup.getPitch() * 0.8F);
	}

	private void playPlaceSound(ServerWorld world, BlockPos pos, BlockState state)
	{
		BlockSoundGroup soundGroup = state.getSoundGroup();
		world.playSound(null, pos, soundGroup.getPlaceSound(), SoundCategory.BLOCKS, (soundGroup.getVolume() + 1.0F) / 2.0F, soundGroup.getPitch() * 0.8F);
	}

	private static class TreeTarget
	{
		private final BlockPos base;
		private final BlockState baseLogState;
		private final List<BlockPos> logs;
		private int nextLogIndex;

		private TreeTarget(BlockPos base, BlockState baseLogState, List<BlockPos> logs)
		{
			this.base = base;
			this.baseLogState = baseLogState;
			this.logs = logs;
			this.nextLogIndex = 0;
		}
	}
}
