package com.frontier.goals;

import java.util.EnumSet;
import java.util.List;

import com.frontier.entities.settler.FarmerEntity;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.entities.util.SettlerDoorHandler;
import com.frontier.goals.farmer.FarmerState;
import com.frontier.structures.settlement.House;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

public class SettlerGoToHomeGoal extends Goal
{
	private static final double ARRIVAL_DISTANCE_SQUARED = 0.75D;
	private static final int RETRY_COOLDOWN_TICKS = 40;

	private final SettlerEntity settler;
	private final double speed;
	private final SettlerDoorHandler doorHandler;
	private House ownedHouse;
	private BlockPos interiorTargetPos;
	private BlockPos targetPos;
	private int nextAttemptAge;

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
		if (settler.age < nextAttemptAge)
			return false;

		if (!settler.shouldIdleInHome() || !(settler.getWorld() instanceof ServerWorld world) || settler.isInsideOwnedHouse(world))
			return false;

		ownedHouse = settler.getOwnedHouse(world);
		interiorTargetPos = findHomeTarget(world);
		if (ownedHouse == null || interiorTargetPos == null)
			return false;

		targetPos = interiorTargetPos;
		return targetPos != null && !isAtInteriorTarget();
	}

	@Override
	public void start()
	{
		nextAttemptAge = settler.age + RETRY_COOLDOWN_TICKS;
		if (settler instanceof FarmerEntity farmer)
			farmer.setState(FarmerState.GOING_HOME);
		navigateToTarget();
	}

	@Override
	public boolean shouldContinue()
	{
		if (!settler.shouldIdleInHome() || !(settler.getWorld() instanceof ServerWorld world))
			return false;

		return interiorTargetPos != null && (!settler.isInsideOwnedHouse(world) || !isAtInteriorTarget());
	}

	@Override
	public void tick()
	{
		targetPos = interiorTargetPos;
		doorHandler.tick(targetPos, speed);

		if (targetPos != null && settler.getNavigation().isIdle() && !isAtInteriorTarget())
			navigateToTarget();
	}

	@Override
	public void stop()
	{
		doorHandler.stop();
		settler.getNavigation().stop();
		ownedHouse = null;
		interiorTargetPos = null;
		targetPos = null;
	}

	private BlockPos findHomeTarget(ServerWorld world)
	{
		if (ownedHouse == null)
			return null;

		BlockPos nearestStandingPos = findNearestStandingPos(world, settler.getBlockPos());
		if (nearestStandingPos != null)
			return nearestStandingPos;

		BlockPos centerPos = ownedHouse.getCenterGroundBlockPos();
		if (centerPos != null && settler.isValidOwnedHouseStandingPos(world, centerPos))
			return centerPos;

		BlockPos structurePos = ownedHouse.getPosition();
		return settler.isValidOwnedHouseStandingPos(world, structurePos) ? structurePos : null;
	}

	private BlockPos findNearestStandingPos(ServerWorld world, BlockPos origin)
	{
		List<BlockPos> standingPositions = settler.getOwnedHouseStandingPositions(world);
		if (standingPositions.isEmpty())
			return null;

		BlockPos reference = origin != null ? origin : settler.getBlockPos();
		BlockPos nearestPos = null;
		double nearestDistance = Double.MAX_VALUE;

		for (BlockPos standingPos : standingPositions)
		{
			double distance = getSquaredDistance(standingPos, reference);
			if (distance < nearestDistance)
			{
				nearestDistance = distance;
				nearestPos = standingPos;
			}
		}

		return nearestPos;
	}

	private double getSquaredDistance(BlockPos first, BlockPos second)
	{
		double x = first.getX() - second.getX();
		double y = first.getY() - second.getY();
		double z = first.getZ() - second.getZ();
		return x * x + y * y + z * z;
	}

	private void navigateToTarget()
	{
		targetPos = interiorTargetPos;
		if (targetPos == null)
			return;

		settler.getNavigation().startMovingTo(targetPos.getX() + 0.5D, targetPos.getY(), targetPos.getZ() + 0.5D, speed);
	}

	private boolean isAtInteriorTarget()
	{
		return interiorTargetPos != null && settler.getPos().squaredDistanceTo(interiorTargetPos.getX() + 0.5D, interiorTargetPos.getY(), interiorTargetPos.getZ() + 0.5D) <= ARRIVAL_DISTANCE_SQUARED;
	}

}
