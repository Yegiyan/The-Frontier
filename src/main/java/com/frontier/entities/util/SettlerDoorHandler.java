package com.frontier.entities.util;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import com.frontier.Frontier;
import com.frontier.entities.settler.SettlerEntity;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

public class SettlerDoorHandler
{
	private static final int PATH_LOOKAHEAD_NODES = 6;
	private static final int SEARCH_RADIUS_XZ = 2;
	private static final int SEARCH_RADIUS_Y = 1;
	private static final int CLOSE_DELAY_TICKS = 10;
	private static final double KEEP_OPEN_DISTANCE_SQUARED = 4.0D;
	private static final double PATH_OPEN_DISTANCE_SQUARED = 5.76D;
	private static final double PROXIMITY_OPEN_DISTANCE_SQUARED = 4.0D;
	private static final double IMMEDIATE_OPEN_DISTANCE_SQUARED = 1.44D;

	private final SettlerEntity settler;
	private final Map<BlockPos, TrackedBarrier> trackedBarriers = new HashMap<>();

	public SettlerDoorHandler(SettlerEntity settler)
	{
		this.settler = settler;
	}

	public void tick(BlockPos navigationTarget, double speed)
	{
		if (!(settler.getWorld() instanceof ServerWorld world))
			return;

		boolean openedBarrier = refreshRelevantBarriers(world);
		if (!openedBarrier && shouldTryOpeningBlockingBarrier(navigationTarget))
			openedBarrier = openBlockingBarrierTowardsTarget(world, navigationTarget);

		closeStaleBarriers(world);

		if (openedBarrier && navigationTarget != null)
			settler.getNavigation().startMovingTo(navigationTarget.getX() + 0.5D, navigationTarget.getY(), navigationTarget.getZ() + 0.5D, speed);
	}

	public void stop()
	{
		if (!(settler.getWorld() instanceof ServerWorld world))
		{
			trackedBarriers.clear();
			return;
		}

		for (Map.Entry<BlockPos, TrackedBarrier> entry : new HashMap<>(trackedBarriers).entrySet())
		{
			if (entry.getValue().openedBySettler)
				closeBarrier(world, entry.getKey());
		}

		trackedBarriers.clear();
	}

	private boolean refreshRelevantBarriers(ServerWorld world)
	{
		Set<BlockPos> relevantBarriers = new HashSet<>();
		Path path = settler.getNavigation().getCurrentPath();
		Vec3d moveDirection = getMoveDirection(path);

		collectPathBarriers(world, path, relevantBarriers);
		collectNearbyBarriers(world, moveDirection, relevantBarriers);

		boolean openedBarrier = false;
		for (BlockPos barrierPos : relevantBarriers)
		{
			BlockState state = world.getBlockState(barrierPos);
			if (!isBarrier(state))
				continue;

			TrackedBarrier tracked = trackedBarriers.computeIfAbsent(barrierPos, key -> new TrackedBarrier());
			tracked.lastRelevantTick = settler.age;

			if (!shouldOpenBarrierNow(barrierPos))
				continue;

			if (openBarrierIfNeeded(world, barrierPos))
			{
				tracked.openedBySettler = true;
				openedBarrier = true;
			}
		}

		return openedBarrier;
	}

	private boolean shouldOpenBarrierNow(BlockPos barrierPos)
	{
		double distanceSquared = settler.getPos().squaredDistanceTo(Vec3d.ofCenter(barrierPos));
		if (distanceSquared <= IMMEDIATE_OPEN_DISTANCE_SQUARED)
			return true;

		return distanceSquared <= PATH_OPEN_DISTANCE_SQUARED;
	}

	private boolean shouldTryOpeningBlockingBarrier(BlockPos navigationTarget)
	{
		if (navigationTarget == null)
			return false;

		Path path = settler.getNavigation().getCurrentPath();
		if (path != null && !path.isFinished())
			return false;

		return settler.getPos().squaredDistanceTo(Vec3d.ofCenter(navigationTarget)) > IMMEDIATE_OPEN_DISTANCE_SQUARED;
	}

	private boolean openBlockingBarrierTowardsTarget(ServerWorld world, BlockPos navigationTarget)
	{
		BlockPos entityPos = settler.getBlockPos();
		Vec3d targetVec = Vec3d.ofCenter(navigationTarget);
		Vec3d entityVec = settler.getPos();
		Vec3d toTarget = targetVec.subtract(entityVec);
		Vec3d horizontalToTarget = new Vec3d(toTarget.x, 0.0D, toTarget.z);
		if (horizontalToTarget.lengthSquared() < 1.0E-4D)
			return false;

		Vec3d targetDirection = horizontalToTarget.normalize();
		BlockPos bestBarrier = null;
		double bestScore = Double.MAX_VALUE;

		for (int xOffset = -SEARCH_RADIUS_XZ; xOffset <= SEARCH_RADIUS_XZ; xOffset++)
		{
			for (int yOffset = -1; yOffset <= SEARCH_RADIUS_Y; yOffset++)
			{
				for (int zOffset = -SEARCH_RADIUS_XZ; zOffset <= SEARCH_RADIUS_XZ; zOffset++)
				{
					BlockPos checkPos = entityPos.add(xOffset, yOffset, zOffset);
					BlockPos barrierPos = getBarrierRootPos(world, checkPos);
					if (barrierPos == null)
						continue;

					Vec3d barrierVec = Vec3d.ofCenter(barrierPos);
					Vec3d toBarrier = barrierVec.subtract(entityVec);
					Vec3d horizontalToBarrier = new Vec3d(toBarrier.x, 0.0D, toBarrier.z);
					double barrierDistanceSquared = horizontalToBarrier.lengthSquared();
					if (barrierDistanceSquared > PATH_OPEN_DISTANCE_SQUARED)
						continue;

					Vec3d barrierDirection = horizontalToBarrier.normalize();
					double forwardDot = targetDirection.dotProduct(barrierDirection);
					if (forwardDot < 0.75D)
						continue;

					double perpendicularDistance = Math.abs(targetDirection.x * horizontalToBarrier.z - targetDirection.z * horizontalToBarrier.x);
					if (perpendicularDistance > 1.15D)
						continue;

					double score = barrierDistanceSquared + (perpendicularDistance * 2.0D);
					if (score < bestScore)
					{
						bestScore = score;
						bestBarrier = barrierPos;
					}
				}
			}
		}

		if (bestBarrier == null)
			return false;

		TrackedBarrier tracked = trackedBarriers.computeIfAbsent(bestBarrier, key -> new TrackedBarrier());
		tracked.lastRelevantTick = settler.age;
		if (openBarrierIfNeeded(world, bestBarrier))
		{
			tracked.openedBySettler = true;
			return true;
		}

		return false;
	}

	private void collectPathBarriers(ServerWorld world, Path path, Set<BlockPos> relevantBarriers)
	{
		if (path == null || path.isFinished())
			return;

		int endIndex = Math.min(path.getLength(), path.getCurrentNodeIndex() + PATH_LOOKAHEAD_NODES);
		for (int i = path.getCurrentNodeIndex(); i < endIndex; i++)
		{
			BlockPos nodePos = path.getNodePos(i);
			for (int xOffset = -1; xOffset <= 1; xOffset++)
			{
				for (int yOffset = -1; yOffset <= 1; yOffset++)
				{
					for (int zOffset = -1; zOffset <= 1; zOffset++)
					{
						addBarrierIfPresent(world, nodePos.add(xOffset, yOffset, zOffset), relevantBarriers);
					}
				}
			}
		}
	}

	private void collectNearbyBarriers(ServerWorld world, Vec3d moveDirection, Set<BlockPos> relevantBarriers)
	{
		BlockPos entityPos = settler.getBlockPos();
		for (int xOffset = -SEARCH_RADIUS_XZ; xOffset <= SEARCH_RADIUS_XZ; xOffset++)
		{
			for (int yOffset = -1; yOffset <= SEARCH_RADIUS_Y; yOffset++)
			{
				for (int zOffset = -SEARCH_RADIUS_XZ; zOffset <= SEARCH_RADIUS_XZ; zOffset++)
				{
					BlockPos checkPos = entityPos.add(xOffset, yOffset, zOffset);
					BlockPos barrierPos = getBarrierRootPos(world, checkPos);
					if (barrierPos == null)
						continue;

					Vec3d toBarrier = Vec3d.ofCenter(barrierPos).subtract(settler.getPos());
					double distanceSquared = toBarrier.lengthSquared();
					if (distanceSquared > PROXIMITY_OPEN_DISTANCE_SQUARED)
						continue;

					Vec3d horizontalDirection = new Vec3d(toBarrier.x, 0.0D, toBarrier.z);
					double dot = 0.0D;
					if (horizontalDirection.lengthSquared() > 1.0E-6D && moveDirection.lengthSquared() > 1.0E-6D)
						dot = moveDirection.normalize().dotProduct(horizontalDirection.normalize());

					if (distanceSquared <= IMMEDIATE_OPEN_DISTANCE_SQUARED || dot >= -0.15D)
						relevantBarriers.add(barrierPos);
				}
			}
		}
	}

	private void addBarrierIfPresent(ServerWorld world, BlockPos pos, Set<BlockPos> relevantBarriers)
	{
		BlockPos barrierPos = getBarrierRootPos(world, pos);
		if (barrierPos != null)
			relevantBarriers.add(barrierPos);
	}

	private BlockPos getBarrierRootPos(ServerWorld world, BlockPos pos)
	{
		BlockState state = world.getBlockState(pos);
		if (state.getBlock() instanceof DoorBlock)
		{
			if (state.contains(Properties.DOUBLE_BLOCK_HALF) && state.get(Properties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER)
				return pos.down();
			return pos;
		}

		if (state.getBlock() instanceof FenceGateBlock)
			return pos;

		return null;
	}

	private boolean isBarrier(BlockState state)
	{
		return state.getBlock() instanceof DoorBlock || state.getBlock() instanceof FenceGateBlock;
	}

	private boolean openBarrierIfNeeded(ServerWorld world, BlockPos barrierPos)
	{
		BlockState state = world.getBlockState(barrierPos);

		try
		{
			if (state.getBlock() instanceof DoorBlock)
			{
				if (state.get(Properties.OPEN))
					return false;

				world.setBlockState(barrierPos, state.with(Properties.OPEN, true), 10);
				BlockState upperState = world.getBlockState(barrierPos.up());
				if (upperState.getBlock() instanceof DoorBlock)
					world.setBlockState(barrierPos.up(), upperState.with(Properties.OPEN, true), 10);

				world.syncWorldEvent(null, 1005, barrierPos, Block.getRawIdFromState(state));
				world.playSound(null, barrierPos, SoundEvents.BLOCK_WOODEN_DOOR_OPEN, SoundCategory.BLOCKS, 1.0F, world.random.nextFloat() * 0.1F + 0.9F);
				settler.triggerWorkSwing();
				return true;
			}

			if (state.getBlock() instanceof FenceGateBlock)
			{
				if (state.get(FenceGateBlock.OPEN))
					return false;

				world.setBlockState(barrierPos, state.with(FenceGateBlock.OPEN, true), 10);
				world.syncWorldEvent(null, 1008, barrierPos, Block.getRawIdFromState(state));
				world.playSound(null, barrierPos, SoundEvents.BLOCK_FENCE_GATE_OPEN, SoundCategory.BLOCKS, 1.0F, world.random.nextFloat() * 0.1F + 0.9F);
				settler.triggerWorkSwing();
				return true;
			}
		}
		catch (Exception e)
		{
			Frontier.LOGGER.error("Error opening settler barrier at " + barrierPos + ": " + e.getMessage());
		}

		return false;
	}

	private void closeStaleBarriers(ServerWorld world)
	{
		Path path = settler.getNavigation().getCurrentPath();

		for (Map.Entry<BlockPos, TrackedBarrier> entry : new HashMap<>(trackedBarriers).entrySet())
		{
			BlockPos barrierPos = entry.getKey();
			TrackedBarrier trackedBarrier = entry.getValue();
			BlockState state = world.getBlockState(barrierPos);

			if (!isBarrier(state))
			{
				trackedBarriers.remove(barrierPos);
				continue;
			}

			if (settler.age - trackedBarrier.lastRelevantTick < CLOSE_DELAY_TICKS)
				continue;

			if (settler.getPos().squaredDistanceTo(Vec3d.ofCenter(barrierPos)) <= KEEP_OPEN_DISTANCE_SQUARED)
				continue;

			if (isBarrierStillRelevant(barrierPos, path))
				continue;

			if (trackedBarrier.openedBySettler)
				closeBarrier(world, barrierPos);

			trackedBarriers.remove(barrierPos);
		}
	}

	private boolean isBarrierStillRelevant(BlockPos barrierPos, Path path)
	{
		if (path == null || path.isFinished())
			return false;

		int endIndex = Math.min(path.getLength(), path.getCurrentNodeIndex() + PATH_LOOKAHEAD_NODES);
		for (int i = path.getCurrentNodeIndex(); i < endIndex; i++)
		{
			if (path.getNodePos(i).getManhattanDistance(barrierPos) <= 1)
				return true;
		}

		return false;
	}

	private void closeBarrier(ServerWorld world, BlockPos barrierPos)
	{
		BlockState state = world.getBlockState(barrierPos);

		try
		{
			if (state.getBlock() instanceof DoorBlock)
			{
				if (!state.get(Properties.OPEN))
					return;

				world.setBlockState(barrierPos, state.with(Properties.OPEN, false), 10);
				BlockState upperState = world.getBlockState(barrierPos.up());
				if (upperState.getBlock() instanceof DoorBlock)
					world.setBlockState(barrierPos.up(), upperState.with(Properties.OPEN, false), 10);

				world.syncWorldEvent(null, 1006, barrierPos, Block.getRawIdFromState(state));
				world.playSound(null, barrierPos, SoundEvents.BLOCK_WOODEN_DOOR_CLOSE, SoundCategory.BLOCKS, 1.0F, world.random.nextFloat() * 0.1F + 0.9F);
				settler.triggerWorkSwing();
				return;
			}

			if (state.getBlock() instanceof FenceGateBlock)
			{
				if (!state.get(FenceGateBlock.OPEN))
					return;

				world.setBlockState(barrierPos, state.with(FenceGateBlock.OPEN, false), 10);
				world.syncWorldEvent(null, 1014, barrierPos, Block.getRawIdFromState(state));
				world.playSound(null, barrierPos, SoundEvents.BLOCK_FENCE_GATE_CLOSE, SoundCategory.BLOCKS, 1.0F, world.random.nextFloat() * 0.1F + 0.9F);
				settler.triggerWorkSwing();
			}
		}
		catch (Exception e)
		{
			Frontier.LOGGER.error("Error closing settler barrier at " + barrierPos + ": " + e.getMessage());
		}
	}

	private Vec3d getMoveDirection(Path path)
	{
		Vec3d velocity = settler.getVelocity();
		Vec3d horizontalVelocity = new Vec3d(velocity.x, 0.0D, velocity.z);
		if (horizontalVelocity.lengthSquared() > 1.0E-4D)
			return horizontalVelocity.normalize();

		if (path != null && !path.isFinished())
		{
			BlockPos nextNode = path.getNodePos(path.getCurrentNodeIndex());
			Vec3d toNode = Vec3d.ofCenter(nextNode).subtract(settler.getPos());
			Vec3d horizontalToNode = new Vec3d(toNode.x, 0.0D, toNode.z);
			if (horizontalToNode.lengthSquared() > 1.0E-4D)
				return horizontalToNode.normalize();
		}

		if (settler.getNavigation().getTargetPos() != null)
		{
			BlockPos targetPos = settler.getNavigation().getTargetPos();
			Vec3d toTarget = Vec3d.ofCenter(targetPos).subtract(settler.getPos());
			Vec3d horizontalToTarget = new Vec3d(toTarget.x, 0.0D, toTarget.z);
			if (horizontalToTarget.lengthSquared() > 1.0E-4D)
				return horizontalToTarget.normalize();
		}

		Vec3d lookDirection = settler.getRotationVector();
		return new Vec3d(lookDirection.x, 0.0D, lookDirection.z);
	}

	private static class TrackedBarrier
	{
		private int lastRelevantTick;
		private boolean openedBySettler;
	}
}
