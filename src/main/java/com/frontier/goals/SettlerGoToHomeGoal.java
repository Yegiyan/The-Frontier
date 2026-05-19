package com.frontier.goals;

import java.util.EnumSet;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.entities.util.SettlerDoorHandler;
import com.frontier.structures.settlement.House;

import net.minecraft.entity.ai.goal.Goal;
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
		House ownedHouse = settler.getOwnedHouse(world);
		if (ownedHouse == null)
			return null;

		Vec3d origin = getHomeTargetOrigin(world);
		return settler.findStructureNavigationTarget(world, ownedHouse, origin);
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
