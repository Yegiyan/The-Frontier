package com.frontier.goals.farmer;

import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import static com.frontier.goals.farmer.SettlerFarmingGoal.WORK_COOLDOWN_TICKS;
import static com.frontier.goals.farmer.SettlerFarmingGoal.WORK_DISTANCE_SQUARED;

class PlantingTask
{
	private final SettlerFarmingGoal goal;

	PlantingTask(SettlerFarmingGoal goal)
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

		if (goal.plantSeed(world))
			goal.nextWorkAge = goal.farmer.age + WORK_COOLDOWN_TICKS;
		else
			refreshTarget();
	}

	boolean refreshTarget()
	{
		if (!(goal.farmer.getWorld() instanceof ServerWorld world))
			return false;

		SettlerFarmingGoal.PlantingTarget plantingTarget = goal.findPlantingTarget(world);
		if (plantingTarget == null)
		{
			goal.seedSlot = -1;
			goal.targetCropPos = null;
			return false;
		}

		goal.seedSlot = plantingTarget.seedSlot();
		goal.targetCropPos = plantingTarget.cropPos();
		goal.trackTarget(goal.targetCropPos);
		return true;
	}

	boolean hasUsableTarget()
	{
		if (!(goal.farmer.getWorld() instanceof ServerWorld world) || goal.seedSlot < 0 || goal.targetCropPos == null)
			return false;

		ItemStack stack = goal.farmer.getInventory().getStack(goal.seedSlot);
		if (!goal.isPlantableSeed(stack, world, goal.targetCropPos))
			return false;

		BlockPos farmlandPos = goal.targetCropPos.down();
		return goal.isAssignedFarmland(farmlandPos)
			&& goal.isEmptyFarmlandCropPos(world, farmlandPos)
			&& goal.isAllowedPlantingPosition(world, farmlandPos)
			&& goal.seedMatchesLocalCropMajority(world, goal.seedSlot, goal.targetCropPos);
	}
}
