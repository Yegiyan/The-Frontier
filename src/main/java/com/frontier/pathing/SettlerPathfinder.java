package com.frontier.pathing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.Predicate;

import com.frontier.entities.settler.SettlerEntity;

import net.minecraft.block.BlockState;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

class SettlerPathfinder
{
	private static final int MIN_NODE_BUDGET = 6000;
	private static final int BASE_NODE_BUDGET = 4096;
	private static final int NODE_BUDGET_PER_MANHATTAN = 96;
	private static final int MAX_NODE_BUDGET = 24000;
	private static final int APPROACH_NODE_BUDGET = 512;
	private static final int MIN_UPHILL_APPROACH_RISE = 4;
	private static final int MIN_BOUNDS_PADDING = 64;
	private static final int BOUNDS_PADDING = 48;
	private static final int MAX_BOUNDS_PADDING = 224;
	private static final int MAX_TARGET_CANDIDATES = 32;
	private static final int TARGET_SCAN_RADIUS = 4;
	private static final int TARGET_SCAN_MIN_Y = -4;
	private static final int TARGET_SCAN_MAX_Y = 4;
	private static final int MAX_VERTICAL_RANGE = 32;
	private static final int MAX_SAFE_DROP = 3;
	private static final int[] VERTICAL_OFFSETS = new int[] { 0, 1, -1, -2, -MAX_SAFE_DROP };
	private static final double DIAGONAL_COST = Math.sqrt(2.0D);
	private static final double STEP_UP_COST = 1.35D;
	private static final double DROP_COST = 0.35D;
	private static final double BARRIER_COST = 4.0D;
	private static final double ROAD_COST_MULTIPLIER = 0.85D;
	private static final double UPHILL_APPROACH_WEIGHT = 2.0D;
	private static final double PARTIAL_TARGET_WEIGHT = 8.0D;

	Path findPath(SettlerEntity settler, World world, BlockPos rawTarget, int distance)
	{
		return findPath(settler, world, rawTarget, distance, true);
	}

	Path findPath(SettlerEntity settler, World world, BlockPos rawTarget, int distance, boolean useCache)
	{
		if (settler == null || world == null || rawTarget == null)
			return null;

		SettlerPathTerrain terrain = new SettlerPathTerrain(world, settler.getWidth(), settler.getHeight());
		BlockPos start = terrain.findNearestStandable(settler.getBlockPos(), settler.getBlockPos(), 2);
		if (start == null)
			return null;

		List<BlockPos> targets = resolveTargets(terrain, rawTarget, start);
		if (targets.isEmpty())
			return null;

		int normalizedDistance = Math.max(0, distance);
		Path bestPath = null;
		for (BlockPos target : targets)
		{
			if (useCache)
			{
				Path cachedPath = SettlerPathCache.get(world, settler, start, target, normalizedDistance, terrain);
				if (cachedPath != null)
				{
					if (cachedPath.reachesTarget())
						return cachedPath;

					if (isBetterPath(cachedPath, bestPath))
						bestPath = cachedPath;
					continue;
				}
			}

			Path directPath = findDirectPath(terrain, start, target, normalizedDistance);
			if (directPath != null)
			{
				SettlerPathCache.put(world, settler, start, target, normalizedDistance, directPath);
				return directPath;
			}

			Path path = searchWithRetry(terrain, start, target, normalizedDistance);
			SettlerPathCache.put(world, settler, start, target, normalizedDistance, path);
			if (path != null && path.reachesTarget())
				return path;

			if (isBetterPath(path, bestPath))
				bestPath = path;
		}

		return bestPath;
	}

	@Nullable
	Path findApproachPath(SettlerEntity settler, World world, BlockPos target, Approach approach)
	{
		SettlerPathTerrain terrain = new SettlerPathTerrain(world, settler.getWidth(), settler.getHeight());
		BlockPos start = terrain.findNearestStandable(settler.getBlockPos(), settler.getBlockPos(), 2);
		if (start == null)
			return null;

		// Search once from the worker. A partial path lets a long trip continue on a later tick.
		SettlerPathRequest request = new SettlerPathRequest(start, target, 0, APPROACH_NODE_BUDGET, MIN_BOUNDS_PADDING);
		return search(terrain, request, approach).path;
	}

	boolean isStandable(World world, BlockPos pos)
	{
		return world != null && pos != null && new SettlerPathTerrain(world).isStandable(pos);
	}

	boolean canMoveBetween(SettlerEntity settler, World world, BlockPos from, BlockPos to)
	{
		return settler != null
			&& world != null
			&& from != null
			&& to != null
			&& new SettlerPathTerrain(world, settler.getWidth(), settler.getHeight()).canMoveBetween(from, to);
	}

	private Path findDirectPath(SettlerPathTerrain terrain, BlockPos start, BlockPos target, int distance)
	{
		List<BlockPos> positions = new ArrayList<>();
		BlockPos current = start;
		positions.add(current);

		int maxSteps = start.getManhattanDistance(target) + BOUNDS_PADDING;
		for (int steps = 0; steps <= maxSteps; steps++)
		{
			if (isWithinTargetDistance(current, target, distance))
				return buildPath(positions, target, true);

			int dx = Integer.compare(target.getX(), current.getX());
			int dz = Integer.compare(target.getZ(), current.getZ());
			if (dx == 0 && dz == 0)
				return null;

			Step step = null;
			if (dx != 0 && dz != 0 && canMoveDiagonally(terrain, current, dx, dz))
				step = resolveMove(terrain, current, dx, dz);

			if (step == null && dx != 0)
				step = resolveMove(terrain, current, dx, 0);
			if (step == null && dz != 0)
				step = resolveMove(terrain, current, 0, dz);
			if (step == null)
				return null;
			if (!terrain.canMoveBetween(current, step.pos))
				return null;

			current = step.pos;
			positions.add(current);
		}

		return null;
	}

	private Path searchWithRetry(SettlerPathTerrain terrain, BlockPos start, BlockPos target, int distance)
	{
		int manhattanDistance = start.getManhattanDistance(target);
		int nodeBudget = clamp(BASE_NODE_BUDGET + manhattanDistance * NODE_BUDGET_PER_MANHATTAN, MIN_NODE_BUDGET, MAX_NODE_BUDGET);
		int boundsPadding = clamp(manhattanDistance + BOUNDS_PADDING, MIN_BOUNDS_PADDING, MAX_BOUNDS_PADDING);

		SearchResult result = search(terrain, new SettlerPathRequest(start, target, distance, nodeBudget, boundsPadding));
		if (result.path != null && result.path.reachesTarget())
			return result.path;

		int expandedPadding = Math.min(MAX_BOUNDS_PADDING, (int) Math.ceil(boundsPadding * 1.5D));
		if (result.touchedBounds && expandedPadding > boundsPadding)
		{
			SearchResult expandedResult = search(terrain, new SettlerPathRequest(start, target, distance, nodeBudget, expandedPadding));
			if (isBetterPath(expandedResult.path, result.path))
				return expandedResult.path;
		}

		return result.path;
	}

	private SearchResult search(SettlerPathTerrain terrain, SettlerPathRequest request)
	{
		return search(terrain, request, null);
	}

	private SearchResult search(SettlerPathTerrain terrain, SettlerPathRequest request, @Nullable Approach approach)
	{
		BlockPos climbTarget = approach == null ? null : approach.climbTarget(request.start());

		SearchBounds bounds = SearchBounds.create(request.start(), request.target(), request.boundsPadding());
		PriorityQueue<QueueEntry> openSet = new PriorityQueue<>(Comparator
			.comparingDouble(QueueEntry::score)
			.thenComparingInt(QueueEntry::order));
		Map<Long, SettlerPathNode> nodes = new HashMap<>();

		SettlerPathNode startNode = new SettlerPathNode(request.start(), null, 0.0D, getHeuristic(request.start(), request.target(), climbTarget), 0);
		nodes.put(request.start().asLong(), startNode);
		openSet.add(new QueueEntry(startNode, startNode.cost, startNode.score(), startNode.order));

		SettlerPathNode bestPartialNode = startNode;
		boolean touchedBounds = false;
		int visitedNodes = 0;
		int order = 1;

		while (!openSet.isEmpty() && visitedNodes < request.nodeBudget())
		{
			QueueEntry entry = openSet.poll();
			SettlerPathNode current = nodes.get(entry.node.pos.asLong());
			if (current != entry.node || current.closed || Double.compare(entry.cost, current.cost) != 0)
				continue;

			current.closed = true;
			visitedNodes++;

			if (approach != null && approach.inReach().test(current.pos))
				return new SearchResult(buildPath(current, current.pos, true), touchedBounds);

			if (approach == null && isWithinTargetDistance(current.pos, request.target(), request.distance()))
				return new SearchResult(buildPath(current, request.target(), true), touchedBounds);

			if (getPartialScore(current) < getPartialScore(bestPartialNode))
				bestPartialNode = current;

			if (bounds.isAtEdge(current.pos))
				touchedBounds = true;

			for (int dx = -1; dx <= 1; dx++)
			{
				for (int dz = -1; dz <= 1; dz++)
				{
					if (dx == 0 && dz == 0)
						continue;

					if (dx != 0 && dz != 0 && !canMoveDiagonally(terrain, current.pos, dx, dz))
						continue;

					Step step = resolveMove(terrain, current.pos, dx, dz);
					if (step == null)
						continue;
					if (!terrain.canMoveBetween(current.pos, step.pos))
						continue;

					if (!bounds.contains(step.pos))
					{
						touchedBounds = true;
						continue;
					}

					double nextCost = current.cost + getMoveCost(terrain, current.pos, step, dx, dz);
					long key = step.pos.asLong();
					SettlerPathNode nextNode = nodes.get(key);
					if (nextNode != null && nextCost >= nextNode.cost)
						continue;

					if (nextNode == null)
					{
						nextNode = new SettlerPathNode(step.pos, current, nextCost, getHeuristic(step.pos, request.target(), climbTarget), order++);
						nodes.put(key, nextNode);
					}
					else
					{
						nextNode.parent = current;
						nextNode.cost = nextCost;
						nextNode.closed = false;
					}

					openSet.add(new QueueEntry(nextNode, nextNode.cost, nextNode.score(), nextNode.order));
				}
			}
		}

		if (!bestPartialNode.pos.equals(request.start()))
			return new SearchResult(buildPath(bestPartialNode, approach == null ? request.target() : bestPartialNode.pos, false), touchedBounds);

		return new SearchResult(null, touchedBounds);
	}

	private Step resolveMove(SettlerPathTerrain terrain, BlockPos from, int dx, int dz)
	{
		int x = from.getX() + dx;
		int z = from.getZ() + dz;

		for (int yOffset : VERTICAL_OFFSETS)
		{
			BlockPos candidate = new BlockPos(x, from.getY() + yOffset, z);
			if (terrain.isStandable(candidate))
				return new Step(candidate, yOffset);
		}

		return null;
	}

	private boolean canMoveDiagonally(SettlerPathTerrain terrain, BlockPos current, int dx, int dz)
	{
		Step xStep = resolveMove(terrain, current, dx, 0);
		Step zStep = resolveMove(terrain, current, 0, dz);
		Step diagonalStep = resolveMove(terrain, current, dx, dz);
		if (xStep == null || zStep == null || diagonalStep == null)
			return false;

		return terrain.canMoveBetween(current, xStep.pos)
			&& terrain.canMoveBetween(current, zStep.pos)
			&& terrain.canMoveBetween(current, diagonalStep.pos)
			&& !terrain.hasBarrier(current)
			&& !terrain.hasBarrier(xStep.pos)
			&& !terrain.hasBarrier(zStep.pos)
			&& !terrain.hasBarrier(diagonalStep.pos);
	}

	private double getMoveCost(SettlerPathTerrain terrain, BlockPos from, Step step, int dx, int dz)
	{
		double cost = dx != 0 && dz != 0 ? DIAGONAL_COST : 1.0D;
		if (step.yOffset > 0)
			cost += STEP_UP_COST * step.yOffset;
		else if (step.yOffset < 0)
			cost += DROP_COST * -step.yOffset;

		if (terrain.hasBarrier(step.pos))
			cost += BARRIER_COST;

		if (terrain.isDirtPath(step.pos.down()) || terrain.isDirtPath(from.down()))
			cost *= ROAD_COST_MULTIPLIER;

		return cost;
	}

	private List<BlockPos> resolveTargets(SettlerPathTerrain terrain, BlockPos rawTarget, BlockPos start)
	{
		List<SettlerTargetCandidate> candidates = new ArrayList<>();
		Set<BlockPos> candidatePositions = new HashSet<>();

		BlockPos barrierPos = terrain.getBarrierRootPos(rawTarget);
		if (barrierPos != null)
		{
			for (Direction direction : getBarrierExitDirections(terrain.getBlockState(barrierPos), barrierPos, start))
				addNearbyNonBarrierCandidates(terrain, candidates, candidatePositions, rawTarget, start, barrierPos.offset(direction), 1);
		}
		else
		{
			for (int radius = 0; radius <= TARGET_SCAN_RADIUS; radius++)
			{
				for (int xOffset = -radius; xOffset <= radius; xOffset++)
				{
					for (int zOffset = -radius; zOffset <= radius; zOffset++)
					{
						if (Math.max(Math.abs(xOffset), Math.abs(zOffset)) != radius)
							continue;

						for (int yOffset = TARGET_SCAN_MIN_Y; yOffset <= TARGET_SCAN_MAX_Y; yOffset++)
						{
							BlockPos candidate = rawTarget.add(xOffset, yOffset, zOffset);
							if (terrain.isStandable(candidate))
								addTargetCandidate(candidates, candidatePositions, rawTarget, start, candidate);
						}
					}
				}
			}

			addAirColumnTarget(terrain, candidates, candidatePositions, rawTarget, start);
		}

		candidates.sort(Comparator.comparingDouble(SettlerTargetCandidate::score));
		List<BlockPos> targets = new ArrayList<>();
		for (SettlerTargetCandidate candidate : candidates)
		{
			targets.add(candidate.pos());
			if (targets.size() >= MAX_TARGET_CANDIDATES)
				break;
		}

		return targets;
	}

	private List<Direction> getBarrierExitDirections(BlockState barrierState, BlockPos barrierPos, BlockPos start)
	{
		List<Direction> directions = new ArrayList<>();
		Direction.Axis axis = null;
		if (barrierState.contains(Properties.HORIZONTAL_FACING))
			axis = barrierState.get(Properties.HORIZONTAL_FACING).getAxis();

		if (axis == Direction.Axis.X)
		{
			addPreferredDirections(directions, start.getX() <= barrierPos.getX() ? Direction.EAST : Direction.WEST);
			addPreferredDirections(directions, Direction.NORTH);
			addPreferredDirections(directions, Direction.SOUTH);
		}
		else if (axis == Direction.Axis.Z)
		{
			addPreferredDirections(directions, start.getZ() <= barrierPos.getZ() ? Direction.SOUTH : Direction.NORTH);
			addPreferredDirections(directions, Direction.EAST);
			addPreferredDirections(directions, Direction.WEST);
		}
		else
		{
			Direction primary = Math.abs(barrierPos.getX() - start.getX()) >= Math.abs(barrierPos.getZ() - start.getZ())
				? (start.getX() <= barrierPos.getX() ? Direction.EAST : Direction.WEST)
				: (start.getZ() <= barrierPos.getZ() ? Direction.SOUTH : Direction.NORTH);
			addPreferredDirections(directions, primary);
			addPreferredDirections(directions, Direction.NORTH);
			addPreferredDirections(directions, Direction.SOUTH);
			addPreferredDirections(directions, Direction.EAST);
			addPreferredDirections(directions, Direction.WEST);
		}

		return directions;
	}

	private void addPreferredDirections(List<Direction> directions, Direction direction)
	{
		if (!directions.contains(direction))
			directions.add(direction);

		Direction opposite = direction.getOpposite();
		if (!directions.contains(opposite))
			directions.add(opposite);
	}

	private void addNearbyNonBarrierCandidates(
		SettlerPathTerrain terrain,
		List<SettlerTargetCandidate> candidates,
		Set<BlockPos> candidatePositions,
		BlockPos rawTarget,
		BlockPos start,
		BlockPos origin,
		int radius)
	{
		for (int r = 0; r <= radius; r++)
		{
			for (int xOffset = -r; xOffset <= r; xOffset++)
			{
				for (int zOffset = -r; zOffset <= r; zOffset++)
				{
					if (Math.max(Math.abs(xOffset), Math.abs(zOffset)) != r)
						continue;

					for (int yOffset = -1; yOffset <= 1; yOffset++)
					{
						BlockPos candidate = origin.add(xOffset, yOffset, zOffset);
						if (terrain.isStandable(candidate) && !terrain.hasBarrier(candidate))
							addTargetCandidate(candidates, candidatePositions, rawTarget, start, candidate);
					}
				}
			}
		}
	}

	private void addAirColumnTarget(
		SettlerPathTerrain terrain,
		List<SettlerTargetCandidate> candidates,
		Set<BlockPos> candidatePositions,
		BlockPos rawTarget,
		BlockPos start)
	{
		if (!terrain.isLoaded(rawTarget) || !terrain.getBlockState(rawTarget).isAir())
			return;

		BlockPos scanPos = rawTarget.down();
		while (scanPos.getY() >= terrain.world().getBottomY() && terrain.isLoaded(scanPos) && terrain.getBlockState(scanPos).isAir())
			scanPos = scanPos.down();

		BlockPos standingPos = scanPos.up();
		if (terrain.isStandable(standingPos))
			addTargetCandidate(candidates, candidatePositions, rawTarget, start, standingPos);
	}

	private void addTargetCandidate(
		List<SettlerTargetCandidate> candidates,
		Set<BlockPos> candidatePositions,
		BlockPos rawTarget,
		BlockPos start,
		BlockPos candidate)
	{
		BlockPos immutableCandidate = candidate.toImmutable();
		if (candidatePositions.add(immutableCandidate))
			candidates.add(new SettlerTargetCandidate(immutableCandidate, getTargetCandidateScore(rawTarget, start, immutableCandidate)));
	}

	private double getTargetCandidateScore(BlockPos rawTarget, BlockPos start, BlockPos candidate)
	{
		double targetDistance = rawTarget.getSquaredDistance(candidate);
		double startTieBreaker = start.getSquaredDistance(candidate) * 0.001D;
		return targetDistance + startTieBreaker;
	}

	private boolean isWithinTargetDistance(BlockPos pos, BlockPos target, int distance)
	{
		if (distance <= 0)
			return pos.equals(target);

		return pos.isWithinDistance(target, distance + 0.5D);
	}

	private boolean isBetterPath(@Nullable Path candidate, @Nullable Path currentBest)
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

	private double getPartialScore(SettlerPathNode node)
	{
		return node.heuristic * PARTIAL_TARGET_WEIGHT + node.cost;
	}

	private double getHeuristic(BlockPos pos, BlockPos target, @Nullable BlockPos climbTarget)
	{
		int dx = Math.abs(pos.getX() - target.getX());
		int dz = Math.abs(pos.getZ() - target.getZ());
		int minHorizontal = Math.min(dx, dz);
		int maxHorizontal = Math.max(dx, dz);
		double octileDistance = maxHorizontal + (DIAGONAL_COST - 1.0D) * minHorizontal;
		double horizontal = octileDistance * ROAD_COST_MULTIPLIER;
		if (climbTarget == null)
			return horizontal;

		// A switchback can lead away from the trunk. Favor steps up toward its base
		// so a bounded search doesn't spend its budget directly below the tree.
		int ascent = Math.max(0, climbTarget.getY() - pos.getY());
		return UPHILL_APPROACH_WEIGHT * (horizontal + (1.0D + STEP_UP_COST) * ascent);
	}

	private Path buildPath(SettlerPathNode endNode, BlockPos target, boolean reachesTarget)
	{
		List<BlockPos> positions = new ArrayList<>();
		SettlerPathNode node = endNode;
		while (node != null)
		{
			positions.add(node.pos);
			node = node.parent;
		}

		Collections.reverse(positions);
		return buildPath(positions, target, reachesTarget);
	}

	private Path buildPath(List<BlockPos> positions, BlockPos target, boolean reachesTarget)
	{
		List<PathNode> pathNodes = new ArrayList<>();
		for (BlockPos pos : positions)
		{
			PathNode pathNode = new PathNode(pos.getX(), pos.getY(), pos.getZ());
			pathNode.type = PathNodeType.WALKABLE;
			pathNodes.add(pathNode);
		}

		return new Path(pathNodes, target, reachesTarget);
	}

	private int clamp(int value, int min, int max)
	{
		return Math.max(min, Math.min(max, value));
	}

	private static class Step
	{
		private final BlockPos pos;
		private final int yOffset;

		private Step(BlockPos pos, int yOffset)
		{
			this.pos = pos;
			this.yOffset = yOffset;
		}
	}

	record Approach(Predicate<BlockPos> inReach, @Nullable BlockPos groundTarget)
	{
		@Nullable
		BlockPos climbTarget(BlockPos start)
		{
			// Ignore small changes in grade and the height of logs or leaves above the ground.
			return groundTarget != null && groundTarget.getY() - start.getY() >= MIN_UPHILL_APPROACH_RISE ? groundTarget : null;
		}
	}

	private static record QueueEntry(SettlerPathNode node, double cost, double score, int order)
	{
	}

	private static record SearchResult(@Nullable Path path, boolean touchedBounds)
	{
	}

	private static class SearchBounds
	{
		private final int minX;
		private final int maxX;
		private final int minY;
		private final int maxY;
		private final int minZ;
		private final int maxZ;

		private SearchBounds(int minX, int maxX, int minY, int maxY, int minZ, int maxZ)
		{
			this.minX = minX;
			this.maxX = maxX;
			this.minY = minY;
			this.maxY = maxY;
			this.minZ = minZ;
			this.maxZ = maxZ;
		}

		private static SearchBounds create(BlockPos start, BlockPos target, int padding)
		{
			return new SearchBounds(
				Math.min(start.getX(), target.getX()) - padding,
				Math.max(start.getX(), target.getX()) + padding,
				Math.min(start.getY(), target.getY()) - MAX_VERTICAL_RANGE,
				Math.max(start.getY(), target.getY()) + MAX_VERTICAL_RANGE,
				Math.min(start.getZ(), target.getZ()) - padding,
				Math.max(start.getZ(), target.getZ()) + padding);
		}

		private boolean contains(BlockPos pos)
		{
			return pos.getX() >= minX
				&& pos.getX() <= maxX
				&& pos.getY() >= minY
				&& pos.getY() <= maxY
				&& pos.getZ() >= minZ
				&& pos.getZ() <= maxZ;
		}

		private boolean isAtEdge(BlockPos pos)
		{
			return pos.getX() == minX
				|| pos.getX() == maxX
				|| pos.getY() == minY
				|| pos.getY() == maxY
				|| pos.getZ() == minZ
				|| pos.getZ() == maxZ;
		}
	}
}
