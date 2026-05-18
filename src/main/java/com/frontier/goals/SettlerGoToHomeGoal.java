package com.frontier.goals;

import java.util.EnumSet;
import java.util.List;

import com.frontier.entities.settler.SettlerEntity;
import com.frontier.entities.util.SettlerDoorHandler;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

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
		if (!settler.shouldIdleInHome() || !(settler.getWorld() instanceof ServerWorld))
			return false;

		return targetPos != null && !settler.getNavigation().isIdle() && !isAtTarget();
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
		List<BlockPos> standingPositions = settler.getOwnedHouseStandingPositions(world);
		if (standingPositions.isEmpty())
			return null;

		Vec3d origin = getHomeTargetOrigin(world);
		BlockPos nearestTarget = null;
		double nearestDistance = Double.MAX_VALUE;

		for (BlockPos pos : standingPositions)
		{
			Path path = settler.getNavigation().findPathTo(pos, 0);
			if (path == null)
				continue;

			double distance = origin.squaredDistanceTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
			if (distance < nearestDistance)
			{
				nearestDistance = distance;
				nearestTarget = pos;
			}
		}

		return nearestTarget;
	}

	private Vec3d getHomeTargetOrigin(ServerWorld world)
	{
		BlockPos claimedBed = settler.getClaimedBed(world);
		if (claimedBed != null)
			return Vec3d.ofCenter(claimedBed);

		return settler.getPos();
	}

	private boolean isAtTarget()
	{
		return targetPos != null && settler.getPos().squaredDistanceTo(targetPos.getX() + 0.5D, targetPos.getY(), targetPos.getZ() + 0.5D) <= ARRIVAL_DISTANCE_SQUARED;
	}

}
