package com.frontier.pathing;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.frontier.entities.settler.SettlerEntity;
import com.frontier.entities.util.SettlerDoorHandler;

import net.minecraft.entity.Entity;
import net.minecraft.entity.ai.pathing.MobNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

public class SettlerNavigation extends MobNavigation
{
	private static final int PATH_RECALCULATION_TICKS = 60;
	private static final int PATH_OBSTRUCTION_CHECK_TICKS = 10;
	private static final int PATH_OBSTRUCTION_LOOKAHEAD_NODES = 5;
	private static final int STEP_UP_JUMP_LOOKAHEAD_NODES = 3;
	private static final double MIN_STEP_UP_JUMP_HEIGHT = 0.5D;
	private static final double MAX_STEP_UP_JUMP_HEIGHT = 1.25D;
	private static final double STEP_UP_HORIZONTAL_DISTANCE_SQUARED = 2.35D;

	private final SettlerEntity settler;
	private final SettlerPathfinder pathfinder;
	private final SettlerDoorHandler doorHandler;
	private BlockPos targetPos;
	private BlockPos requestedMoveTargetPos;
	private int targetDistance;
	private int pathObstructionCheckCooldown;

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
		if (path != null)
		{
			targetPos = path.getTarget();
			if (requestedMoveTargetPos == null)
				requestedMoveTargetPos = path.getTarget();
		}

		return super.startMovingAlong(path, speed);
	}

	@Override
	public boolean startMovingTo(double x, double y, double z, double speed)
	{
		BlockPos requestedTarget = BlockPos.ofFloored(x, y, z);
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
	}

	@Override
	public void stop()
	{
		doorHandler.stop();
		requestedMoveTargetPos = null;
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
			currentPath = findCustomPath(targetPos, targetDistance, false);
			lastRecalculateTime = world.getTime();
			inRecalculationCooldown = false;
		}
		else
			inRecalculationCooldown = true;
	}

	private Path findCustomPath(BlockPos target, int distance, boolean updateTarget)
	{
		if (target == null)
			return null;

		Path path = pathfinder.findPath(settler, world, target, distance);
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
			Path refreshedPath = findCustomPath(targetPos, targetDistance, false);
			currentPath = refreshedPath;
			lastRecalculateTime = world.getTime();
			inRecalculationCooldown = false;
		}
	}

	private boolean isPathAheadStandable(Path path)
	{
		int startIndex = path.getCurrentNodeIndex();
		int endIndex = Math.min(path.getLength(), startIndex + PATH_OBSTRUCTION_LOOKAHEAD_NODES);
		for (int index = startIndex; index < endIndex; index++)
			if (!pathfinder.isStandable(world, path.getNodePos(index)))
				return false;

		return true;
	}

	private void jumpForNextStepUp()
	{
		if (currentPath == null || currentPath.isFinished() || !settler.isOnGround())
			return;

		int startIndex = currentPath.getCurrentNodeIndex();
		int endIndex = Math.min(currentPath.getLength(), startIndex + STEP_UP_JUMP_LOOKAHEAD_NODES);
		for (int index = startIndex; index < endIndex; index++)
		{
			BlockPos node = currentPath.getNodePos(index);
			double yOffset = node.getY() - settler.getY();
			if (yOffset < MIN_STEP_UP_JUMP_HEIGHT || yOffset > MAX_STEP_UP_JUMP_HEIGHT)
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
