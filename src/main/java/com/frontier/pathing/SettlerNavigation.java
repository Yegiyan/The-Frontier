package com.frontier.pathing;

import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.frontier.entities.settler.SettlerEntity;
import com.frontier.entities.util.SettlerDoorHandler;
import com.frontier.pathing.SettlerPathfinder.Approach;

import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ai.pathing.MobNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

public class SettlerNavigation extends MobNavigation
{
	private static final int PATH_RECALCULATION_TICKS = 60;
	private static final int PATH_OBSTRUCTION_CHECK_TICKS = 10;
	private static final int PATH_OBSTRUCTION_LOOKAHEAD_NODES = 5;
	private static final int PATH_STALL_RECOVERY_TICKS = 30;
	private static final int FAILED_APPROACH_RETRY_TICKS = 10;
	private static final double APPROACH_STOP_MARGIN = 0.5D;
	private static final int STEP_UP_JUMP_LOOKAHEAD_NODES = 3;
	private static final int MAX_STEP_UP_JUMP_HEIGHT = 1;
	private static final double STEP_UP_HORIZONTAL_DISTANCE_SQUARED = 2.35D;
	private static final double PATH_PROGRESS_EPSILON_SQUARED = 0.04D;
	private static final double PATH_MOVEMENT_EPSILON_SQUARED = 0.0025D;

	private final SettlerEntity settler;
	private final SettlerPathfinder pathfinder;
	private final SettlerDoorHandler doorHandler;
	private BlockPos targetPos;
	private BlockPos requestedMoveTargetPos;
	private Approach currentApproach;
	private BlockPos failedApproachTarget;
	private BlockPos failedApproachStart;
	private int failedApproachRetryAge;
	private int targetDistance;
	private int pathObstructionCheckCooldown;
	private int pathStallTicks;
	private int trackedPathNodeIndex = -1;
	private double trackedNodeBestDistanceSquared = Double.MAX_VALUE;
	private Vec3d lastTrackedPosition;

	public SettlerNavigation(SettlerEntity settler, World world)
	{
		super(settler, world);
		this.settler = settler;
		this.pathfinder = new SettlerPathfinder();
		this.doorHandler = new SettlerDoorHandler(settler);
	}

	@Override
	@Nullable
	public BlockPos getTargetPos()
	{
		return targetPos;
	}

	@Override
	@Nullable
	public Path findPathTo(BlockPos target, int distance)
	{
		return findCustomPath(target, distance, true);
	}

	@Override
	@Nullable
	public Path findPathTo(Entity entity, int distance)
	{
		return findCustomPath(entity.getBlockPos(), distance, true);
	}

	@Override
	@Nullable
	public Path findPathTo(Set<BlockPos> positions, int distance)
	{
		if (positions == null || positions.isEmpty())
			return null;

		Path bestPath = null;
		for (BlockPos pos : positions)
		{
			Path path = findCustomPath(pos, distance, false);
			if (isBetterPath(path, bestPath))
				bestPath = path;
		}

		if (bestPath != null)
		{
			targetPos = bestPath.getTarget();
			targetDistance = distance;
		}

		return bestPath;
	}

	@Override
	@Nullable
	public Path findPathToAny(Stream<BlockPos> positions, int distance)
	{
		if (positions == null)
			return null;

		return findPathTo(positions.collect(Collectors.toSet()), distance);
	}

	@Override
	public boolean startMovingAlong(@Nullable Path path, double speed)
	{
		currentApproach = null;
		if (path != null)
		{
			targetPos = path.getTarget();
			if (requestedMoveTargetPos == null)
				requestedMoveTargetPos = path.getTarget();
			resetPathProgressTracking();
		}

		return super.startMovingAlong(path, speed);
	}

	public boolean startMovingWithinDistance(Vec3d target, double speed, double distanceSquared)
	{
		// Navigation can finish slightly short of the last node's center.
		double radius = Math.max(0.0D, Math.sqrt(distanceSquared) - APPROACH_STOP_MARGIN);
		return startMovingWithinReach(BlockPos.ofFloored(target), speed,
			pos -> Vec3d.ofBottomCenter(pos).squaredDistanceTo(target) <= radius * radius);
	}

	public boolean startMovingWithinReach(BlockPos target, double speed, Predicate<BlockPos> inReach)
	{
		return startMovingWithinReach(target, speed, inReach, null);
	}

	public boolean startMovingWithinReach(BlockPos target, double speed, Predicate<BlockPos> inReach, @Nullable BlockPos groundTarget)
	{
		return startApproach(target, speed, new Approach(inReach, groundTarget));
	}

	private boolean startApproach(BlockPos target, double speed, Approach approach)
	{
		if (currentApproach != null && target.equals(requestedMoveTargetPos) && !isIdle()
			&& (!currentPath.reachesTarget() || approach.inReach().test(currentPath.getTarget())))
		{
			currentApproach = approach;
			setSpeed(speed);
			return true;
		}

		// An unreachable drop or chest can otherwise trigger another full search every tick.
		if (settler.age < failedApproachRetryAge && target.equals(failedApproachTarget)
			&& settler.getBlockPos().equals(failedApproachStart))
			return false;

		Path path = pathfinder.findApproachPath(settler, world, target, approach);
		if (path == null)
		{
			failedApproachTarget = target.toImmutable();
			failedApproachStart = settler.getBlockPos();
			failedApproachRetryAge = settler.age + FAILED_APPROACH_RETRY_TICKS;
			return false;
		}

		requestedMoveTargetPos = target.toImmutable();
		targetDistance = 0;
		if (!startMovingAlong(path, speed))
			return false;

		currentApproach = approach;
		return true;
	}

	@Override
	public boolean startMovingTo(double x, double y, double z, double speed)
	{
		BlockPos requestedTarget = BlockPos.ofFloored(x, y, z);
		// Opening a door reissues movement to the same target.
		if (currentApproach != null && requestedTarget.equals(requestedMoveTargetPos))
			return startApproach(requestedTarget, speed, currentApproach);

		if (requestedMoveTargetPos != null
			&& requestedMoveTargetPos.equals(requestedTarget)
			&& currentPath != null
			&& !currentPath.isFinished()
			&& !isIdle())
		{
			setSpeed(speed);
			return true;
		}

		requestedMoveTargetPos = requestedTarget;
		currentApproach = null;
		resetPathProgressTracking();
		return super.startMovingTo(x, y, z, speed);
	}

	@Override
	public void tick()
	{
		refreshPathIfObstructed();
		jumpForNextStepUp();
		BlockPos barrierTarget = requestedMoveTargetPos != null ? requestedMoveTargetPos : targetPos;
		if (barrierTarget != null)
			doorHandler.tick(barrierTarget, speed);

		super.tick();
		recoverIfPathStalled();
	}

	@Override
	public void stop()
	{
		doorHandler.stop();
		requestedMoveTargetPos = null;
		currentApproach = null;
		resetPathProgressTracking();
		super.stop();
	}

	@Override
	public void recalculatePath()
	{
		if (targetPos == null)
			return;

		if (world.getTime() - lastRecalculateTime > PATH_RECALCULATION_TICKS + Math.floorMod(settler.getId(), 20))
		{
			currentPath = null;
			currentPath = refreshPath(true);
			if (currentPath != null)
				targetPos = currentPath.getTarget();
			resetPathProgressTracking();
			lastRecalculateTime = world.getTime();
			inRecalculationCooldown = false;
		}
		else
			inRecalculationCooldown = true;
	}

	private Path findCustomPath(BlockPos target, int distance, boolean updateTarget)
	{
		return findCustomPath(target, distance, updateTarget, true);
	}

	private Path findCustomPath(BlockPos target, int distance, boolean updateTarget, boolean useCache)
	{
		if (target == null)
			return null;

		Path path = pathfinder.findPath(settler, world, target, distance, useCache);
		if (updateTarget)
		{
			targetPos = path != null ? path.getTarget() : target;
			targetDistance = distance;
		}

		return path;
	}

	private void refreshPathIfObstructed()
	{
		if (targetPos == null || currentPath == null || currentPath.isFinished())
			return;

		if (pathObstructionCheckCooldown > 0)
		{
			pathObstructionCheckCooldown--;
			return;
		}

		pathObstructionCheckCooldown = PATH_OBSTRUCTION_CHECK_TICKS;
		if (!isPathAheadStandable(currentPath))
		{
			Path refreshedPath = refreshPath(false);
			currentPath = refreshedPath;
			if (refreshedPath != null)
				targetPos = refreshedPath.getTarget();
			resetPathProgressTracking();
			lastRecalculateTime = world.getTime();
			inRecalculationCooldown = false;
		}
	}

	private boolean isPathAheadStandable(Path path)
	{
		int startIndex = path.getCurrentNodeIndex();
		int endIndex = Math.min(path.getLength(), startIndex + PATH_OBSTRUCTION_LOOKAHEAD_NODES);
		for (int index = startIndex; index < endIndex; index++)
		{
			if (!pathfinder.isStandable(world, path.getNodePos(index)))
				return false;

			if (index > startIndex && !pathfinder.canMoveBetween(settler, world, path.getNodePos(index - 1), path.getNodePos(index)))
				return false;
		}

		return true;
	}

	private void jumpForNextStepUp()
	{
		if (currentPath == null || currentPath.isFinished() || !settler.isOnGround())
			return;

		int startIndex = currentPath.getCurrentNodeIndex();
		int endIndex = Math.min(currentPath.getLength(), startIndex + STEP_UP_JUMP_LOOKAHEAD_NODES);
		int currentBlockY = getCurrentPathingBlockY();
		for (int index = startIndex; index < endIndex; index++)
		{
			BlockPos node = currentPath.getNodePos(index);
			int yOffset = node.getY() - currentBlockY;
			if (yOffset <= 0 || yOffset > MAX_STEP_UP_JUMP_HEIGHT)
				continue;

			double dx = node.getX() + 0.5D - settler.getX();
			double dz = node.getZ() + 0.5D - settler.getZ();
			if (dx * dx + dz * dz <= STEP_UP_HORIZONTAL_DISTANCE_SQUARED)
			{
				settler.getJumpControl().setActive();
				return;
			}
		}
	}

	private int getCurrentPathingBlockY()
	{
		BlockPos floorPos = settler.getBlockPos();
		if (isNormalHeightPathingFloor(floorPos))
			return floorPos.getY() + 1;

		return settler.getBlockY();
	}

	private boolean isNormalHeightPathingFloor(BlockPos floorPos)
	{
		return world.getBlockState(floorPos).isOf(Blocks.DIRT_PATH)
			|| world.getBlockState(floorPos).isOf(Blocks.FARMLAND);
	}

	private void recoverIfPathStalled()
	{
		if (currentPath == null || currentPath.isFinished())
		{
			resetPathProgressTracking();
			return;
		}

		int nodeIndex = Math.min(currentPath.getCurrentNodeIndex(), currentPath.getLength() - 1);
		if (nodeIndex < 0)
			return;

		BlockPos node = currentPath.getNodePos(nodeIndex);
		Vec3d currentPosition = settler.getPos();
		double nodeDistanceSquared = currentPosition.squaredDistanceTo(node.getX() + 0.5D, node.getY(), node.getZ() + 0.5D);
		if (nodeIndex != trackedPathNodeIndex)
		{
			trackedPathNodeIndex = nodeIndex;
			trackedNodeBestDistanceSquared = nodeDistanceSquared;
			lastTrackedPosition = currentPosition;
			pathStallTicks = 0;
			return;
		}

		double movementSquared = lastTrackedPosition == null ? Double.MAX_VALUE : currentPosition.squaredDistanceTo(lastTrackedPosition);
		if (nodeDistanceSquared < trackedNodeBestDistanceSquared - PATH_PROGRESS_EPSILON_SQUARED || movementSquared > PATH_MOVEMENT_EPSILON_SQUARED)
		{
			trackedNodeBestDistanceSquared = Math.min(trackedNodeBestDistanceSquared, nodeDistanceSquared);
			lastTrackedPosition = currentPosition;
			pathStallTicks = 0;
			return;
		}

		lastTrackedPosition = currentPosition;
		if (++pathStallTicks < PATH_STALL_RECOVERY_TICKS)
			return;

		pathStallTicks = 0;
		refreshPathAfterStall();
	}

	private void refreshPathAfterStall()
	{
		Path refreshedPath = refreshPath(false);
		currentPath = refreshedPath;
		if (refreshedPath != null)
			targetPos = refreshedPath.getTarget();

		lastRecalculateTime = world.getTime();
		inRecalculationCooldown = false;
		resetPathProgressTracking();
	}

	private Path refreshPath(boolean useCache)
	{
		BlockPos target = requestedMoveTargetPos != null ? requestedMoveTargetPos : targetPos;
		// Keep the same search limit when a block update or a stall invalidates the route.
		if (currentApproach != null)
			return pathfinder.findApproachPath(settler, world, target, currentApproach);

		return findCustomPath(target, targetDistance, false, useCache);
	}

	private void resetPathProgressTracking()
	{
		pathStallTicks = 0;
		trackedPathNodeIndex = -1;
		trackedNodeBestDistanceSquared = Double.MAX_VALUE;
		lastTrackedPosition = null;
	}

	private boolean isBetterPath(Path candidate, Path currentBest)
	{
		if (candidate == null)
			return false;

		if (currentBest == null)
			return true;

		if (candidate.reachesTarget() != currentBest.reachesTarget())
			return candidate.reachesTarget();

		int distanceCompare = Float.compare(candidate.getManhattanDistanceFromTarget(), currentBest.getManhattanDistanceFromTarget());
		if (distanceCompare != 0)
			return distanceCompare < 0;

		return candidate.getLength() < currentBest.getLength();
	}
}
