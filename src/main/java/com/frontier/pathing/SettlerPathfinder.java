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

import com.frontier.entities.settler.SettlerEntity;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.entity.ai.pathing.NavigationType;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkStatus;

class SettlerPathfinder
{
	private static final int MAX_VISITED_NODES = 14000;
	private static final int MIN_HORIZONTAL_RANGE = 48;
	private static final int MAX_HORIZONTAL_RANGE = 192;
	private static final int HORIZONTAL_PADDING = 32;
	private static final int MAX_VERTICAL_RANGE = 32;
	private static final int MAX_SAFE_DROP = 3;
	private static final int[] VERTICAL_OFFSETS = new int[] { 0, 1, -1, -2, -MAX_SAFE_DROP };
	private static final double DIAGONAL_COST = Math.sqrt(2.0D);
	private static final double STEP_UP_COST = 1.35D;
	private static final double DROP_COST = 0.35D;
	private static final double BARRIER_COST = 4.0D;
	private static final double ROAD_COST_MULTIPLIER = 0.75D;
	private static final double PARTIAL_TARGET_WEIGHT = 8.0D;

	Path findPath(SettlerEntity settler, World world, BlockPos rawTarget, int distance)
	{
		if (settler == null || world == null || rawTarget == null)
			return null;

		BlockPos start = findNearestStandable(world, settler.getBlockPos(), settler.getBlockPos(), 2);
		if (start == null)
			return null;

		BlockPos target = resolveTarget(world, rawTarget, start);
		if (target == null)
			return null;

		Path cachedPath = SettlerPathCache.get(world, settler, start, target, distance);
		if (cachedPath != null)
			return cachedPath;

		Path path = search(world, start, target, Math.max(0, distance));
		SettlerPathCache.put(world, settler, start, target, distance, path);
		return path;
	}

	private Path search(World world, BlockPos start, BlockPos target, int distance)
	{
		int horizontalRange = Math.min(MAX_HORIZONTAL_RANGE, Math.max(MIN_HORIZONTAL_RANGE, start.getManhattanDistance(target) + HORIZONTAL_PADDING));
		PriorityQueue<SearchNode> openSet = new PriorityQueue<>(Comparator.comparingDouble(SearchNode::getScore).thenComparingInt(SearchNode::getOrder));
		Map<Long, SearchNode> knownNodes = new HashMap<>();
		Set<Long> closedNodes = new HashSet<>();

		SearchNode startNode = new SearchNode(start, null, 0.0D, getHeuristic(start, target), 0);
		knownNodes.put(start.asLong(), startNode);
		openSet.add(startNode);

		SearchNode bestPartialNode = startNode;
		int visitedNodes = 0;
		int order = 1;

		while (!openSet.isEmpty() && visitedNodes < MAX_VISITED_NODES)
		{
			SearchNode current = openSet.poll();
			if (closedNodes.contains(current.pos.asLong()))
				continue;

			closedNodes.add(current.pos.asLong());
			visitedNodes++;

			if (isWithinTargetDistance(current.pos, target, distance))
				return buildPath(current, target, true);

			if (isBetterPartial(current, bestPartialNode, target))
				bestPartialNode = current;

			for (int dx = -1; dx <= 1; dx++)
			{
				for (int dz = -1; dz <= 1; dz++)
				{
					if (dx == 0 && dz == 0)
						continue;

					if (!isInsideSearchBounds(start, current.pos, dx, dz, horizontalRange))
						continue;

					if (dx != 0 && dz != 0 && !canMoveDiagonally(world, current.pos, dx, dz))
						continue;

					Step step = resolveMove(world, current.pos, dx, dz);
					if (step == null || closedNodes.contains(step.pos.asLong()))
						continue;

					if (dx != 0 && dz != 0 && (hasBarrier(world, current.pos) || hasBarrier(world, step.pos)))
						continue;

					double nextCost = current.cost + getMoveCost(world, current.pos, step, dx, dz);
					SearchNode knownNode = knownNodes.get(step.pos.asLong());
					if (knownNode != null && nextCost >= knownNode.cost)
						continue;

					SearchNode nextNode = new SearchNode(step.pos, current, nextCost, getHeuristic(step.pos, target), order++);
					knownNodes.put(step.pos.asLong(), nextNode);
					openSet.add(nextNode);
				}
			}
		}

		if (!bestPartialNode.pos.equals(start))
			return buildPath(bestPartialNode, target, false);

		return null;
	}

	private boolean isInsideSearchBounds(BlockPos start, BlockPos current, int dx, int dz, int horizontalRange)
	{
		int nextX = current.getX() + dx;
		int nextZ = current.getZ() + dz;
		return Math.abs(nextX - start.getX()) <= horizontalRange
			&& Math.abs(nextZ - start.getZ()) <= horizontalRange
			&& Math.abs(current.getY() - start.getY()) <= MAX_VERTICAL_RANGE;
	}

	private boolean canMoveDiagonally(World world, BlockPos current, int dx, int dz)
	{
		return resolveMove(world, current, dx, 0) != null && resolveMove(world, current, 0, dz) != null;
	}

	private Step resolveMove(World world, BlockPos from, int dx, int dz)
	{
		int x = from.getX() + dx;
		int z = from.getZ() + dz;

		for (int yOffset : VERTICAL_OFFSETS)
		{
			BlockPos candidate = new BlockPos(x, from.getY() + yOffset, z);
			if (isStandable(world, candidate))
				return new Step(candidate, yOffset);
		}

		return null;
	}

	private double getMoveCost(World world, BlockPos from, Step step, int dx, int dz)
	{
		double cost = dx != 0 && dz != 0 ? DIAGONAL_COST : 1.0D;
		if (step.yOffset > 0)
			cost += STEP_UP_COST * step.yOffset;
		else if (step.yOffset < 0)
			cost += DROP_COST * -step.yOffset;

		if (hasBarrier(world, step.pos))
			cost += BARRIER_COST;

		BlockState floorState = world.getBlockState(step.pos.down());
		if (floorState.isOf(Blocks.DIRT_PATH))
			cost *= ROAD_COST_MULTIPLIER;

		if (world.getBlockState(from.down()).isOf(Blocks.DIRT_PATH) && floorState.isOf(Blocks.DIRT_PATH))
			cost *= ROAD_COST_MULTIPLIER;

		return cost;
	}

	private BlockPos resolveTarget(World world, BlockPos rawTarget, BlockPos start)
	{
		BlockPos barrierTarget = resolveBarrierTarget(world, rawTarget, start);
		if (barrierTarget != null)
			return barrierTarget;

		BlockPos nearest = null;
		double nearestScore = Double.MAX_VALUE;

		for (int radius = 0; radius <= 2; radius++)
		{
			for (int xOffset = -radius; xOffset <= radius; xOffset++)
			{
				for (int zOffset = -radius; zOffset <= radius; zOffset++)
				{
					if (Math.max(Math.abs(xOffset), Math.abs(zOffset)) != radius)
						continue;

					for (int yOffset = -3; yOffset <= 4; yOffset++)
					{
						BlockPos candidate = rawTarget.add(xOffset, yOffset, zOffset);
						if (!isStandable(world, candidate))
							continue;

						double score = getTargetCandidateScore(rawTarget, start, candidate);
						if (score < nearestScore)
						{
							nearestScore = score;
							nearest = candidate;
						}
					}
				}
			}

			if (nearest != null)
				return nearest;
		}

		if (isLoaded(world, rawTarget) && world.getBlockState(rawTarget).isAir())
		{
			BlockPos scanPos = rawTarget.down();
			while (scanPos.getY() >= world.getBottomY() && isLoaded(world, scanPos) && world.getBlockState(scanPos).isAir())
				scanPos = scanPos.down();

			BlockPos standingPos = scanPos.up();
			if (isStandable(world, standingPos))
				return standingPos;
		}

		return null;
	}

	private BlockPos resolveBarrierTarget(World world, BlockPos rawTarget, BlockPos start)
	{
		BlockPos barrierPos = getBarrierRootPos(world, rawTarget);
		if (barrierPos == null)
			return null;

		BlockState barrierState = world.getBlockState(barrierPos);
		Direction primaryDirection = getBarrierExitDirection(barrierState, barrierPos, start);
		if (primaryDirection == null)
			return null;

		BlockPos target = findNearbyNonBarrierStandable(world, barrierPos.offset(primaryDirection), 1);
		if (target != null)
			return target;

		return findNearbyNonBarrierStandable(world, barrierPos.offset(primaryDirection.getOpposite()), 1);
	}

	private Direction getBarrierExitDirection(BlockState barrierState, BlockPos barrierPos, BlockPos start)
	{
		Direction.Axis axis = null;
		if (barrierState.contains(Properties.HORIZONTAL_FACING))
			axis = barrierState.get(Properties.HORIZONTAL_FACING).getAxis();

		if (axis == null)
		{
			int xDistance = Math.abs(barrierPos.getX() - start.getX());
			int zDistance = Math.abs(barrierPos.getZ() - start.getZ());
			axis = xDistance >= zDistance ? Direction.Axis.X : Direction.Axis.Z;
		}

		if (axis == Direction.Axis.X)
			return start.getX() <= barrierPos.getX() ? Direction.EAST : Direction.WEST;

		if (axis == Direction.Axis.Z)
			return start.getZ() <= barrierPos.getZ() ? Direction.SOUTH : Direction.NORTH;

		return null;
	}

	private BlockPos findNearbyNonBarrierStandable(World world, BlockPos origin, int radius)
	{
		if (isNonBarrierStandable(world, origin))
			return origin;

		BlockPos nearest = null;
		double nearestDistance = Double.MAX_VALUE;

		for (int r = 1; r <= radius; r++)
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
						if (!isNonBarrierStandable(world, candidate))
							continue;

						double distance = candidate.getSquaredDistance(origin);
						if (distance < nearestDistance)
						{
							nearestDistance = distance;
							nearest = candidate;
						}
					}
				}
			}

			if (nearest != null)
				return nearest;
		}

		return null;
	}

	private boolean isNonBarrierStandable(World world, BlockPos pos)
	{
		return isStandable(world, pos) && !hasBarrier(world, pos);
	}

	private double getTargetCandidateScore(BlockPos rawTarget, BlockPos start, BlockPos candidate)
	{
		double horizontalDistance = Math.abs(candidate.getX() - rawTarget.getX()) + Math.abs(candidate.getZ() - rawTarget.getZ());
		double verticalDistance = Math.abs(candidate.getY() - rawTarget.getY());
		double startTieBreaker = candidate.getSquaredDistance(start) * 0.001D;
		return horizontalDistance + verticalDistance * 2.0D + startTieBreaker;
	}

	private BlockPos findNearestStandable(World world, BlockPos origin, BlockPos fallback, int radius)
	{
		if (isStandable(world, origin))
			return origin;

		BlockPos reference = fallback != null ? fallback : origin;
		BlockPos nearest = null;
		double nearestDistance = Double.MAX_VALUE;

		for (int r = 0; r <= radius; r++)
		{
			for (int xOffset = -r; xOffset <= r; xOffset++)
			{
				for (int zOffset = -r; zOffset <= r; zOffset++)
				{
					if (Math.max(Math.abs(xOffset), Math.abs(zOffset)) != r)
						continue;

					for (int yOffset = -2; yOffset <= 2; yOffset++)
					{
						BlockPos candidate = origin.add(xOffset, yOffset, zOffset);
						if (!isStandable(world, candidate))
							continue;

						double distance = candidate.getSquaredDistance(reference);
						if (distance < nearestDistance)
						{
							nearestDistance = distance;
							nearest = candidate;
						}
					}
				}
			}

			if (nearest != null)
				return nearest;
		}

		return null;
	}

	private boolean isStandable(World world, BlockPos pos)
	{
		if (!isLoaded(world, pos) || !isLoaded(world, pos.up()) || !isLoaded(world, pos.down()))
			return false;

		BlockState feetState = world.getBlockState(pos);
		BlockState headState = world.getBlockState(pos.up());
		BlockState floorState = world.getBlockState(pos.down());

		return isClearancePassable(world, pos, feetState)
			&& isClearancePassable(world, pos.up(), headState)
			&& isSafeFloor(world, pos.down(), floorState);
	}

	private boolean isClearancePassable(World world, BlockPos pos, BlockState state)
	{
		if (isBarrier(state))
			return true;

		if (isHazardous(state) || !state.getFluidState().isEmpty())
			return false;

		if (state.canPathfindThrough(NavigationType.LAND))
			return true;

		VoxelShape collisionShape = state.getCollisionShape(world, pos);
		return collisionShape.isEmpty() || collisionShape.getMax(Direction.Axis.Y) <= 0.125D;
	}

	private boolean isSafeFloor(World world, BlockPos pos, BlockState state)
	{
		if (isHazardous(state) || !state.getFluidState().isEmpty())
			return false;

		if (state.isIn(BlockTags.FENCES) || state.isIn(BlockTags.WALLS))
			return false;

		VoxelShape collisionShape = state.getCollisionShape(world, pos);
		if (collisionShape.isEmpty())
			return false;

		double floorHeight = collisionShape.getMax(Direction.Axis.Y);
		return floorHeight >= 0.5D && floorHeight <= 1.0D;
	}

	private boolean isLoaded(World world, BlockPos pos)
	{
		return pos.getY() >= world.getBottomY()
			&& pos.getY() < world.getTopY()
			&& world.getChunk(ChunkSectionPos.getSectionCoord(pos.getX()), ChunkSectionPos.getSectionCoord(pos.getZ()), ChunkStatus.FULL, false) != null;
	}

	private boolean isHazardous(BlockState state)
	{
		if (state.isIn(BlockTags.FIRE)
			|| state.isOf(Blocks.CACTUS)
			|| state.isOf(Blocks.MAGMA_BLOCK)
			|| state.isOf(Blocks.SWEET_BERRY_BUSH)
			|| state.isOf(Blocks.WITHER_ROSE)
			|| state.isOf(Blocks.POWDER_SNOW))
			return true;

		return state.isIn(BlockTags.CAMPFIRES)
			&& state.contains(Properties.LIT)
			&& state.get(Properties.LIT);
	}

	private boolean hasBarrier(World world, BlockPos pos)
	{
		return isBarrier(world.getBlockState(pos)) || isBarrier(world.getBlockState(pos.up()));
	}

	private BlockPos getBarrierRootPos(World world, BlockPos pos)
	{
		if (!isLoaded(world, pos))
			return null;

		BlockState state = world.getBlockState(pos);
		if (state.getBlock() instanceof DoorBlock)
		{
			if (state.contains(Properties.DOUBLE_BLOCK_HALF) && state.get(Properties.DOUBLE_BLOCK_HALF) == net.minecraft.block.enums.DoubleBlockHalf.UPPER)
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

	private boolean isWithinTargetDistance(BlockPos pos, BlockPos target, int distance)
	{
		if (distance <= 0)
			return pos.equals(target);

		return pos.isWithinDistance(target, distance + 0.5D);
	}

	private boolean isBetterPartial(SearchNode candidate, SearchNode currentBest, BlockPos target)
	{
		double candidateScore = getPartialScore(candidate, target);
		double bestScore = getPartialScore(currentBest, target);
		return candidateScore < bestScore;
	}

	private double getPartialScore(SearchNode node, BlockPos target)
	{
		return getHeuristic(node.pos, target) * PARTIAL_TARGET_WEIGHT + node.cost;
	}

	private double getHeuristic(BlockPos pos, BlockPos target)
	{
		double dx = pos.getX() - target.getX();
		double dy = pos.getY() - target.getY();
		double dz = pos.getZ() - target.getZ();
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	private Path buildPath(SearchNode endNode, BlockPos target, boolean reachesTarget)
	{
		List<BlockPos> positions = new ArrayList<>();
		SearchNode node = endNode;
		while (node != null)
		{
			positions.add(node.pos);
			node = node.parent;
		}

		Collections.reverse(positions);
		List<PathNode> pathNodes = new ArrayList<>();
		for (BlockPos pos : positions)
		{
			PathNode pathNode = new PathNode(pos.getX(), pos.getY(), pos.getZ());
			pathNode.type = PathNodeType.WALKABLE;
			pathNodes.add(pathNode);
		}

		return new Path(pathNodes, target, reachesTarget);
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

	private static class SearchNode
	{
		private final BlockPos pos;
		private final SearchNode parent;
		private final double cost;
		private final double heuristic;
		private final int order;

		private SearchNode(BlockPos pos, SearchNode parent, double cost, double heuristic, int order)
		{
			this.pos = pos;
			this.parent = parent;
			this.cost = cost;
			this.heuristic = heuristic;
			this.order = order;
		}

		private double getScore()
		{
			return cost + heuristic;
		}

		private int getOrder()
		{
			return order;
		}
	}
}
