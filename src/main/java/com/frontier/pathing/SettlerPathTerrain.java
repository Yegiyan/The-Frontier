package com.frontier.pathing;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.ai.pathing.NavigationType;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkStatus;

class SettlerPathTerrain
{
	private static final double DEFAULT_ENTITY_WIDTH = 0.6D;
	private static final double DEFAULT_ENTITY_HEIGHT = 1.95D;
	private static final double BOX_EPSILON = 1.0E-7D;

	private final World world;
	private final double entityWidth;
	private final double entityHeight;
	private final Map<Long, BlockState> blockStates = new HashMap<>();
	private final Map<Long, Boolean> loadedPositions = new HashMap<>();
	private final Map<Long, Boolean> standablePositions = new HashMap<>();
	private final Map<Long, Boolean> barrierPositions = new HashMap<>();

	SettlerPathTerrain(World world)
	{
		this(world, DEFAULT_ENTITY_WIDTH, DEFAULT_ENTITY_HEIGHT);
	}

	SettlerPathTerrain(World world, double entityWidth, double entityHeight)
	{
		this.world = world;
		this.entityWidth = entityWidth;
		this.entityHeight = entityHeight;
	}

	World world()
	{
		return world;
	}

	BlockState getBlockState(BlockPos pos)
	{
		return blockStates.computeIfAbsent(pos.asLong(), key -> world.getBlockState(pos));
	}

	boolean isLoaded(BlockPos pos)
	{
		return loadedPositions.computeIfAbsent(pos.asLong(), key ->
			pos.getY() >= world.getBottomY()
				&& pos.getY() < world.getTopY()
				&& world.getChunk(ChunkSectionPos.getSectionCoord(pos.getX()), ChunkSectionPos.getSectionCoord(pos.getZ()), ChunkStatus.FULL, false) != null);
	}

	boolean isStandable(BlockPos pos)
	{
		return standablePositions.computeIfAbsent(pos.asLong(), key ->
		{
			BlockPos headPos = pos.up();
			BlockPos floorPos = pos.down();
			if (!isLoaded(pos) || !isLoaded(headPos) || !isLoaded(floorPos))
				return false;

			BlockState feetState = getBlockState(pos);
			BlockState headState = getBlockState(headPos);
			BlockState floorState = getBlockState(floorPos);

			return isClearancePassable(pos, feetState)
				&& isClearancePassable(headPos, headState)
				&& isSafeFloor(floorPos, floorState);
		});
	}

	boolean canMoveBetween(BlockPos from, BlockPos to)
	{
		return isTransitionClear(getBodyBox(from).union(getBodyBox(to)), from.down(), to.down());
	}

	boolean hasBarrier(BlockPos pos)
	{
		return barrierPositions.computeIfAbsent(pos.asLong(), key ->
		{
			BlockPos headPos = pos.up();
			return isLoaded(pos)
				&& isLoaded(headPos)
				&& (isBarrier(getBlockState(pos)) || isBarrier(getBlockState(headPos)));
		});
	}

	BlockPos getBarrierRootPos(BlockPos pos)
	{
		if (!isLoaded(pos))
			return null;

		BlockState state = getBlockState(pos);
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

	boolean isDirtPath(BlockPos pos)
	{
		return isLoaded(pos) && getBlockState(pos).isOf(Blocks.DIRT_PATH);
	}

	boolean isBarrier(BlockState state)
	{
		return state.getBlock() instanceof DoorBlock || state.getBlock() instanceof FenceGateBlock;
	}

	BlockPos findNearestStandable(BlockPos origin, BlockPos reference, int radius)
	{
		if (isStandable(origin))
			return origin.toImmutable();

		BlockPos nearest = null;
		double nearestDistance = Double.MAX_VALUE;
		BlockPos distanceReference = reference != null ? reference : origin;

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
						if (!isStandable(candidate))
							continue;

						double distance = candidate.getSquaredDistance(distanceReference);
						if (distance < nearestDistance)
						{
							nearestDistance = distance;
							nearest = candidate.toImmutable();
						}
					}
				}
			}

			if (nearest != null)
				return nearest;
		}

		return null;
	}

	boolean isPathValid(Iterable<BlockPos> nodes)
	{
		for (BlockPos node : nodes)
			if (!isStandable(node))
				return false;

		return true;
	}

	private Box getBodyBox(BlockPos pos)
	{
		double halfWidth = entityWidth / 2.0D;
		double centerX = pos.getX() + 0.5D;
		double centerZ = pos.getZ() + 0.5D;
		return new Box(centerX - halfWidth, pos.getY(), centerZ - halfWidth, centerX + halfWidth, pos.getY() + entityHeight, centerZ + halfWidth);
	}

	private boolean isTransitionClear(Box box, BlockPos fromFloor, BlockPos toFloor)
	{
		int minX = MathHelper.floor(box.minX);
		int minY = MathHelper.floor(box.minY);
		int minZ = MathHelper.floor(box.minZ);
		int maxX = MathHelper.floor(box.maxX - BOX_EPSILON);
		int maxY = MathHelper.floor(box.maxY - BOX_EPSILON);
		int maxZ = MathHelper.floor(box.maxZ - BOX_EPSILON);

		for (int x = minX; x <= maxX; x++)
		{
			for (int y = minY; y <= maxY; y++)
			{
				for (int z = minZ; z <= maxZ; z++)
				{
					BlockPos checkPos = new BlockPos(x, y, z);
					if (checkPos.equals(fromFloor) || checkPos.equals(toFloor))
						continue;

					if (!isLoaded(checkPos))
						return false;

					BlockState state = getBlockState(checkPos);
					if (isBarrier(state) || isTransitionPassable(checkPos, state))
						continue;

					VoxelShape collisionShape = state.getCollisionShape(world, checkPos);
					if (collisionShape.isEmpty())
						continue;

					for (Box collisionBox : collisionShape.getBoundingBoxes())
						if (collisionBox.offset(checkPos).intersects(box))
							return false;
				}
			}
		}

		return true;
	}

	private boolean isTransitionPassable(BlockPos pos, BlockState state)
	{
		if (isHazardous(state) || !state.getFluidState().isEmpty())
			return false;

		if (state.canPathfindThrough(NavigationType.LAND))
			return true;

		VoxelShape collisionShape = state.getCollisionShape(world, pos);
		return collisionShape.isEmpty() || collisionShape.getMax(Direction.Axis.Y) <= 0.125D;
	}

	private boolean isClearancePassable(BlockPos pos, BlockState state)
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

	private boolean isSafeFloor(BlockPos pos, BlockState state)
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
}
