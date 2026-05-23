package com.frontier.pathing;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.frontier.entities.settler.SettlerEntity;

import net.minecraft.entity.Entity;
import net.minecraft.entity.ai.pathing.MobNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

public class SettlerNavigation extends MobNavigation
{
	private final SettlerEntity settler;
	private final SettlerPathfinder pathfinder;
	private BlockPos targetPos;
	private int targetDistance;

	public SettlerNavigation(SettlerEntity settler, World world)
	{
		super(settler, world);
		this.settler = settler;
		this.pathfinder = new SettlerPathfinder();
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
			targetPos = path.getTarget();

		return super.startMovingAlong(path, speed);
	}

	@Override
	public void recalculatePath()
	{
		if (targetPos == null)
			return;

		if (world.getTime() - lastRecalculateTime > 20L)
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
