package com.frontier.goals;

import java.util.EnumSet;

import com.frontier.entities.settler.SettlerEntity;
import com.frontier.entities.util.SettlerDoorHandler;
import com.frontier.structures.settlement.House;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

public class SettlerGoToHomeGoal extends Goal
{
	private static final double ARRIVAL_DISTANCE_SQUARED = 4.0D;

	private final SettlerEntity settler;
	private final double speed;
	private final SettlerDoorHandler doorHandler;
	private BlockPos targetPos;

	public SettlerGoToHomeGoal(SettlerEntity settler, double speed)
	{
		this.settler = settler;
		this.speed = speed;
		this.doorHandler = new SettlerDoorHandler(settler);
		this.setControls(EnumSet.of(Goal.Control.MOVE));
	}

	@Override
	public boolean canStart()
	{
		if (!settler.shouldIdleInHome() || !(settler.getWorld() instanceof ServerWorld world) || settler.isInsideOwnedHouse(world))
			return false;

		targetPos = findHomeTarget(world);
		return targetPos != null && !isAtTarget();
	}

	@Override
	public void start()
	{
		settler.getNavigation().startMovingTo(targetPos.getX() + 0.5D, targetPos.getY(), targetPos.getZ() + 0.5D, speed);
	}

	@Override
	public boolean shouldContinue()
	{
		if (!settler.shouldIdleInHome() || !(settler.getWorld() instanceof ServerWorld world))
			return false;

		return targetPos != null && !settler.isInsideOwnedHouse(world) && !settler.getNavigation().isIdle() && !isAtTarget();
	}

	@Override
	public void tick()
	{
		doorHandler.tick(targetPos, speed);
	}

	@Override
	public void stop()
	{
		doorHandler.stop();
		settler.getNavigation().stop();
		targetPos = null;
	}

	private BlockPos findHomeTarget(ServerWorld world)
	{
		BlockPos claimedBed = settler.getClaimedBed(world);
		BlockPos bedApproachPos = findStandableNear(world, claimedBed);
		if (bedApproachPos != null)
			return bedApproachPos;

		House ownedHouse = settler.getOwnedHouse(world);
		if (ownedHouse == null)
			return null;

		BlockPos centerPos = ownedHouse.getCenterGroundBlockPos();
		if (isStandable(world, centerPos))
			return centerPos;

		return findStandableNear(world, centerPos);
	}

	private BlockPos findStandableNear(ServerWorld world, BlockPos origin)
	{
		if (origin == null)
			return null;

		int[][] offsets = new int[][]
		{
			{ 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 },
			{ 1, 1 }, { 1, -1 }, { -1, 1 }, { -1, -1 },
			{ 2, 0 }, { -2, 0 }, { 0, 2 }, { 0, -2 }
		};

		for (int[] offset : offsets)
		{
			BlockPos candidate = origin.add(offset[0], 0, offset[1]);
			if (isStandable(world, candidate) && settler.getNavigation().findPathTo(candidate, 0) != null)
				return candidate;
		}

		return null;
	}

	private boolean isAtTarget()
	{
		return targetPos != null && settler.getPos().squaredDistanceTo(targetPos.getX() + 0.5D, targetPos.getY(), targetPos.getZ() + 0.5D) <= ARRIVAL_DISTANCE_SQUARED;
	}

	private boolean isStandable(ServerWorld world, BlockPos pos)
	{
		return pos != null
			&& world.getBlockState(pos.down()).isSolidBlock(world, pos.down())
			&& world.getBlockState(pos).getCollisionShape(world, pos).isEmpty()
			&& world.getBlockState(pos.up()).getCollisionShape(world, pos.up()).isEmpty();
	}
}
