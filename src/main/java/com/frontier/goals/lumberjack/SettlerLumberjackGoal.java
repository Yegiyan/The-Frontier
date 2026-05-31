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
import com.frontier.entities.util.SettlerDoorHandler;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

public class SettlerLumberjackGoal extends Goal
{
	private static final double WORK_HORIZONTAL_DISTANCE_SQUARED = 9.0D;
	private static final int WORK_VERTICAL_REACH = 8;
	private static final int WORK_COOLDOWN_TICKS = 20;
	private static final int REPATH_COOLDOWN_TICKS = 20;
	private static final int TARGET_STUCK_TIMEOUT_TICKS = 120;
	private static final int TREE_RETRY_COOLDOWN_TICKS = 20 * 20;
	private static final int TREE_SEARCH_INTERVAL_TICKS = 20 * 5;
	private static final int TREE_SEARCH_CHUNK_LIMIT = 128;
	private static final int TREE_COLUMN_SCAN_DEPTH = 32;
	private static final int MAX_TREE_LOGS = 96;
	private static final int LEAF_SEARCH_RADIUS = 2;
	private static final int MAX_TREE_LEAVES = 160;
	private static final int NATURAL_LEAF_RADIUS = 5;
	private static final int AXE_EQUIP_LINGER_TICKS = 100;

	private final LumberjackEntity lumberjack;
	private final double speed;
	private final SettlerDoorHandler doorHandler;
	private final Map<BlockPos, Integer> skippedTreeBases = new HashMap<>();
	private final List<BlockPos> skippedDepositContainers = new ArrayList<>();

	private TreeTarget treeTarget;
	private BlockPos targetLogPos;
	private BlockPos targetLeafPos;
	private BlockPos depositContainerPos;
	private boolean depositingLogs;
	private boolean depositAfterTree;
	private int leavesClearedForTree;
	private int nextWorkAge;
	private int nextSearchAge;
	private int repathCooldown;
	private BlockPos trackedTargetPos;
	private int trackedTargetStartAge;
	private int trackedTargetLastProgressAge;
	private double trackedTargetBestDistanceSquared;

	public SettlerLumberjackGoal(LumberjackEntity lumberjack, double speed)
	{
		this.lumberjack = lumberjack;
		this.speed = speed;
		this.doorHandler = new SettlerDoorHandler(lumberjack);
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

		if (!lumberjack.shouldWorkAsLumberjack())
			return false;

		if (treeTarget != null)
		{
			if (findNextLogTarget(world) == null)
				return finishCurrentTreeAndContinue(world);

			if (hasUsableTreeTarget(world))
				return true;

			clearWorkTargets();
		}

		if (lumberjack.age < nextSearchAge)
			return false;

		nextSearchAge = lumberjack.age + TREE_SEARCH_INTERVAL_TICKS;
		if (refreshTreeTarget(world))
			return true;

		if (lumberjack.hasInventoryLogs())
			return startDepositing(world);

		lumberjack.setSearchingTreesState();
		return false;
	}

	@Override
	public void start()
	{
		nextWorkAge = lumberjack.age;
		repathCooldown = 0;
		if (depositingLogs)
			lumberjack.setDepositingLogsState();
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

		if (treeTarget != null && findNextLogTarget(world) == null)
			return finishCurrentTreeAndContinue(world);

		if (depositAfterTree || !hasInventorySpaceForNextLog())
			return lumberjack.hasInventoryLogs() && startDepositing(world);

		return hasUsableTreeTarget(world) || refreshTreeTarget(world);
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
		else
			tickCutting(world);
	}

	@Override
	public void stop()
	{
		boolean pausedForInteraction = lumberjack.isMovementPausedForInteraction();
		doorHandler.stop();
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
		if (lumberjack.shouldWorkAsLumberjack())
			refreshTreeTarget(world);
	}

	private void tickCutting(ServerWorld world)
	{
		if (treeTarget == null && !refreshTreeTarget(world))
		{
			lumberjack.setSearchingTreesState();
			return;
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

		if (refreshLeafTarget(world, targetLogPos))
		{
			tickLeafClearing(world);
			return;
		}

		if (!canReachWorkPos(targetLogPos))
		{
			if (isTargetStuck() && refreshLeafTarget(world, targetLogPos))
			{
				tickLeafClearing(world);
				return;
			}

			if (!moveCloser(targetLogPos))
			{
				if (refreshLeafTarget(world, targetLogPos))
					tickLeafClearing(world);
				else
					skipTreeTarget();
			}
			return;
		}

		lumberjack.getNavigation().stop();
		if (lumberjack.age < nextWorkAge)
			return;

		if (breakLog(world, targetLogPos))
		{
			nextWorkAge = lumberjack.age + WORK_COOLDOWN_TICKS;
			targetLogPos = null;
			targetLeafPos = null;
			if (findNextLogTarget(world) == null)
				finishCurrentTreeAndContinue(world);
		}
		else
			skipTreeTarget();
	}

	private boolean finishCurrentTreeAndContinue(ServerWorld world)
	{
		clearWorkTargets();
		if (lumberjack.hasInventoryLogs())
		{
			depositAfterTree = true;
			return startDepositing(world);
		}

		depositAfterTree = false;
		return refreshTreeTarget(world);
	}

	private void tickLeafClearing(ServerWorld world)
	{
		if (targetLeafPos == null || !isLeaf(world, targetLeafPos))
		{
			targetLeafPos = null;
			return;
		}

		lumberjack.getLookControl().lookAt(targetLeafPos.getX() + 0.5D, targetLeafPos.getY() + 0.5D, targetLeafPos.getZ() + 0.5D);
		if (!canReachWorkPos(targetLeafPos))
		{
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

		if (world.breakBlock(targetLeafPos, false, lumberjack, World.MAX_UPDATE_DEPTH))
		{
			collectDrops(world, targetLeafPos, drops);
			if (useShears)
			{
				shearsStack.damage(1, lumberjack, brokenLumberjack -> brokenLumberjack.sendEquipmentBreakStatus(EquipmentSlot.MAINHAND));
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
			if (ItemStack.canCombine(drop, stack))
				return true;

		return false;
	}

	private boolean refreshTreeTarget(ServerWorld world)
	{
		clearWorkTargets();
		treeTarget = findTreeTarget(world);
		if (treeTarget == null)
			return false;

		leavesClearedForTree = 0;
		targetLogPos = findNextLogTarget(world);
		trackTarget(targetLogPos);
		return targetLogPos != null;
	}

	private TreeTarget findTreeTarget(ServerWorld world)
	{
		List<ChunkPos> chunks = lumberjack.getSettlementTerritoryChunks();
		if (chunks.isEmpty())
			return null;

		BlockPos lumberjackPos = lumberjack.getBlockPos();
		chunks.sort(Comparator.comparingDouble(chunk -> chunk.getCenterAtY(lumberjackPos.getY()).getSquaredDistance(lumberjackPos)));

		Set<BlockPos> consideredBases = new HashSet<>();
		int checkedChunks = 0;
		for (ChunkPos chunk : chunks)
		{
			if (checkedChunks++ >= TREE_SEARCH_CHUNK_LIMIT)
				break;
			if (!world.isChunkLoaded(chunk.x, chunk.z))
				continue;

			TreeTarget target = findTreeTargetInChunk(world, chunk, consideredBases);
			if (target != null)
				return target;
		}

		return null;
	}

	private TreeTarget findTreeTargetInChunk(ServerWorld world, ChunkPos chunk, Set<BlockPos> consideredBases)
	{
		int startX = chunk.x << 4;
		int startZ = chunk.z << 4;

		for (int x = startX; x < startX + 16; x++)
		{
			for (int z = startZ; z < startZ + 16; z++)
			{
				int topY = world.getTopY(Heightmap.Type.WORLD_SURFACE, x, z);
				int bottomY = Math.max(world.getBottomY(), topY - TREE_COLUMN_SCAN_DEPTH);
				for (int y = topY; y >= bottomY; y--)
				{
					BlockPos pos = new BlockPos(x, y, z);
					if (!isLog(world, pos))
						continue;

					BlockPos base = findBaseLog(world, pos);
					if (!consideredBases.add(base))
						continue;

					TreeTarget target = buildTreeTarget(world, base);
					if (target != null)
						return target;
				}
			}
		}

		return null;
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
		return new TreeTarget(base, logs);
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

		for (BlockPos logPos : treeTarget.logs)
			if (isLog(world, logPos))
				return logPos;

		return null;
	}

	private boolean hasUsableTreeTarget(ServerWorld world)
	{
		return treeTarget != null
			&& !isSkippedTreeBase(treeTarget.base)
			&& findNextLogTarget(world) != null
			&& !world.getBlockState(treeTarget.base.down()).isOf(Blocks.COBBLESTONE);
	}

	private boolean breakLog(ServerWorld world, BlockPos logPos)
	{
		if (!isLog(world, logPos) || !hasInventorySpaceForLog(world, logPos))
			return false;

		ItemStack axeStack = lumberjack.getBestUsableAxeStack();
		if (axeStack.isEmpty() || !axeStack.isDamageable())
			return false;

		BlockState logState = world.getBlockState(logPos);
		BlockEntity blockEntity = world.getBlockEntity(logPos);
		List<ItemStack> drops = Block.getDroppedStacks(logState, world, logPos, blockEntity, lumberjack, axeStack);
		lumberjack.equipLumberjackAxe(axeStack, AXE_EQUIP_LINGER_TICKS);
		if (!world.breakBlock(logPos, false, lumberjack, World.MAX_UPDATE_DEPTH))
			return false;

		collectDrops(world, logPos, drops);
		axeStack.damage(1, lumberjack, brokenLumberjack -> brokenLumberjack.sendEquipmentBreakStatus(EquipmentSlot.MAINHAND));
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
			if (ItemStack.canCombine(inventoryStack, stack) && inventoryStack.getCount() < Math.min(inventoryStack.getMaxCount(), lumberjack.getInventory().getMaxCountPerStack()))
				return true;
		}

		return false;
	}

	private boolean refreshLeafTarget(ServerWorld world, BlockPos logPos)
	{
		targetLeafPos = findReachableLeafNear(world, logPos);
		return targetLeafPos != null;
	}

	private BlockPos findReachableLeafNear(ServerWorld world, BlockPos logPos)
	{
		if (leavesClearedForTree >= MAX_TREE_LEAVES)
			return null;

		BlockPos bestLeaf = null;
		double bestDistance = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.iterate(logPos.add(-LEAF_SEARCH_RADIUS, -LEAF_SEARCH_RADIUS, -LEAF_SEARCH_RADIUS), logPos.add(LEAF_SEARCH_RADIUS, LEAF_SEARCH_RADIUS, LEAF_SEARCH_RADIUS)))
		{
			BlockPos leafPos = pos.toImmutable();
			if (!isLeaf(world, leafPos) || lumberjack.isInsideSettlementStructureBounds(world, leafPos))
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
		doorHandler.tick(navigationTarget, speed);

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

	private boolean isTargetStuck()
	{
		if (targetLogPos == null || trackedTargetPos == null || !targetLogPos.equals(trackedTargetPos))
			return false;

		double distanceSquared = lumberjack.getPos().squaredDistanceTo(Vec3d.ofCenter(targetLogPos));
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

	private void skipTreeTarget()
	{
		if (treeTarget != null)
			skippedTreeBases.put(treeTarget.base, lumberjack.age + TREE_RETRY_COOLDOWN_TICKS);

		doorHandler.stop();
		lumberjack.getNavigation().stop();
		clearWorkTargets();
	}

	private void clearWorkTargets()
	{
		treeTarget = null;
		targetLogPos = null;
		targetLeafPos = null;
		trackedTargetPos = null;
		leavesClearedForTree = 0;
	}

	private void playBreakSound(ServerWorld world, BlockPos pos, BlockState state)
	{
		BlockSoundGroup soundGroup = state.getSoundGroup();
		world.playSound(null, pos, soundGroup.getBreakSound(), SoundCategory.BLOCKS, (soundGroup.getVolume() + 1.0F) / 2.0F, soundGroup.getPitch() * 0.8F);
	}

	private static class TreeTarget
	{
		private final BlockPos base;
		private final List<BlockPos> logs;

		private TreeTarget(BlockPos base, List<BlockPos> logs)
		{
			this.base = base;
			this.logs = logs;
		}
	}
}
