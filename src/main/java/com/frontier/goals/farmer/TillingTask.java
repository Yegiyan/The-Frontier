package com.frontier.goals.farmer;

import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;

import static com.frontier.goals.farmer.SettlerFarmingGoal.WORK_COOLDOWN_TICKS;
import static com.frontier.goals.farmer.SettlerFarmingGoal.WORK_DISTANCE_SQUARED;

class TillingTask
{
	private final SettlerFarmingGoal goal;

	TillingTask(SettlerFarmingGoal goal)
	{
		this.goal = goal;
	}

	void tick(ServerWorld world)
	{
		if (!hasUsableTarget() && !refreshTarget())
			return;

		goal.farmer.getLookControl().lookAt(goal.targetCropPos.getX() + 0.5D, goal.targetCropPos.getY() + 0.5D, goal.targetCropPos.getZ() + 0.5D);
		if (goal.farmer.getPos().squaredDistanceTo(Vec3d.ofCenter(goal.targetCropPos)) > WORK_DISTANCE_SQUARED)
		{
			if (goal.isTargetStuck() || !goal.moveCloser(goal.targetCropPos))
			{
				goal.skipCurrentWorkTarget();
				refreshTarget();
			}
			return;
		}

		goal.farmer.getNavigation().stop();
		if (goal.farmer.age < goal.nextWorkAge)
			return;

		if (goal.tillDirt(world))
			goal.nextWorkAge = goal.farmer.age + WORK_COOLDOWN_TICKS;
		else
			refreshTarget();
	}

	boolean refreshTarget()
	{
		if (!(goal.farmer.getWorld() instanceof ServerWorld world))
			return false;

		goal.seedSlot = -1;
		goal.targetCropPos = goal.findTillingTarget(world);
		goal.trackTarget(goal.targetCropPos);
		return goal.targetCropPos != null;
	}

	boolean hasUsableTarget()
	{
		if (!(goal.farmer.getWorld() instanceof ServerWorld world) || goal.targetCropPos == null)
			return false;

		return goal.isTillableDirt(world, goal.targetCropPos)
			&& goal.isAdjacentToConnectedFarmland(world, goal.targetCropPos)
			&& goal.hasWaterForFarmland(world, goal.targetCropPos);
	}
}
