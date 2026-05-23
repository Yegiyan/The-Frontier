package com.frontier.goals.farmer;

import java.util.EnumSet;

import com.frontier.entities.settler.FarmerEntity;
import com.frontier.entities.util.SettlerDoorHandler;
import com.frontier.settlements.FarmPlot;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

public class GoToFarmPlotGoal extends Goal
{
	private static final int FARM_TARGET_REFRESH_TICKS = 20;

	private final FarmerEntity farmer;
	private final double speed;
	private final SettlerDoorHandler doorHandler;

	private BlockPos farmTargetPos;
	private BlockPos targetPos;
	private int nextFarmTargetRefreshAge;

	public GoToFarmPlotGoal(FarmerEntity farmer, double speed)
	{
		this.farmer = farmer;
		this.speed = speed;
		this.doorHandler = new SettlerDoorHandler(farmer);
		this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
	}

	@Override
	public boolean canStart()
	{
		if (!farmer.shouldWorkAtFarmPlot() || farmer.isWithinAssignedFarmPlotRange())
			return false;

		farmTargetPos = findNearestFarmTarget();
		if (farmTargetPos == null)
			return false;

		targetPos = farmTargetPos;
		return targetPos != null;
	}

	@Override
	public void start()
	{
		farmer.setState(FarmerState.GOING_TO_FARM);
		nextFarmTargetRefreshAge = farmer.age + FARM_TARGET_REFRESH_TICKS;
		navigateToTarget();
	}

	@Override
	public boolean shouldContinue()
	{
		if (!farmer.shouldWorkAtFarmPlot())
			return false;

		if (farmer.isWithinAssignedFarmPlotRange())
		{
			farmer.setState(FarmerState.IDLE);
			return false;
		}

		return targetPos != null;
	}

	@Override
	public void tick()
	{
		if (farmTargetPos == null || farmer.age >= nextFarmTargetRefreshAge)
		{
			nextFarmTargetRefreshAge = farmer.age + FARM_TARGET_REFRESH_TICKS;
			BlockPos nearestTarget = findNearestFarmTarget();
			if (nearestTarget == null)
			{
				farmTargetPos = null;
				targetPos = null;
				return;
			}

			if (!nearestTarget.equals(farmTargetPos))
			{
				farmTargetPos = nearestTarget;
				navigateToTarget();
			}
		}

		targetPos = farmTargetPos;
		farmer.getLookControl().lookAt(targetPos.getX() + 0.5D, targetPos.getY(), targetPos.getZ() + 0.5D);
		doorHandler.tick(targetPos, speed);

		if (farmer.getNavigation().isIdle() && !farmer.isWithinAssignedFarmPlotRange())
			navigateToTarget();
	}

	@Override
	public void stop()
	{
		doorHandler.stop();
		farmer.getNavigation().stop();
		farmTargetPos = null;
		targetPos = null;
		nextFarmTargetRefreshAge = 0;
	}

	private BlockPos findNearestFarmTarget()
	{
		BlockPos nearestTarget = null;
		double nearestDistance = Double.MAX_VALUE;

		for (FarmPlot plot : farmer.getAssignedFarmPlots())
		{
			for (BlockPos farmlandBlock : plot.getFarmlandBlocks())
			{
				BlockPos target = farmlandBlock.up();
				double distance = farmer.getPos().squaredDistanceTo(Vec3d.ofCenter(target));
				if (distance < nearestDistance)
				{
					nearestDistance = distance;
					nearestTarget = target;
				}
			}
		}

		return nearestTarget;
	}

	private void navigateToTarget()
	{
		targetPos = farmTargetPos;
		if (targetPos == null)
			return;

		farmer.getNavigation().startMovingTo(targetPos.getX() + 0.5D, targetPos.getY(), targetPos.getZ() + 0.5D, speed);
	}
}
