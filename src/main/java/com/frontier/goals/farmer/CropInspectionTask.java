package com.frontier.goals.farmer;

import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;

import static com.frontier.goals.farmer.SettlerFarmingGoal.CROP_INSPECTION_MIN_TICKS;
import static com.frontier.goals.farmer.SettlerFarmingGoal.CROP_INSPECTION_RANDOM_TICKS;
import static com.frontier.goals.farmer.SettlerFarmingGoal.WORK_DISTANCE_SQUARED;

class CropInspectionTask
{
	private final SettlerFarmingGoal goal;

	CropInspectionTask(SettlerFarmingGoal goal)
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
			if (!goal.moveCloser(goal.targetCropPos))
				refreshTarget();
			return;
		}

		goal.farmer.getNavigation().stop();
		if (goal.farmer.age >= goal.nextCropInspectionAge)
		{
			goal.inspectCrop(world);
			refreshTarget();
		}
	}

	boolean refreshTarget()
	{
		if (!(goal.farmer.getWorld() instanceof ServerWorld world))
			return false;

		goal.seedSlot = -1;
		goal.targetCropPos = goal.findInspectingCropTarget(world);
		goal.nextCropInspectionAge = goal.farmer.age + CROP_INSPECTION_MIN_TICKS + world.getRandom().nextInt(CROP_INSPECTION_RANDOM_TICKS);
		goal.trackTarget(goal.targetCropPos);
		return goal.targetCropPos != null;
	}

	boolean hasUsableTarget()
	{
		if (!(goal.farmer.getWorld() instanceof ServerWorld world) || goal.targetCropPos == null)
			return false;

		return goal.isPlantedCrop(world, goal.targetCropPos) && !goal.isHarvestableTarget(world, goal.targetCropPos);
	}
}
