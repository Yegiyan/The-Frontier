package com.frontier.goals.farmer;

import com.frontier.entities.settler.FarmerEntity;

import net.minecraft.item.Item;
import net.minecraft.server.world.ServerWorld;

class SeedGatheringTask
{
	private final SettlerFarmingGoal goal;

	SeedGatheringTask(SettlerFarmingGoal goal)
	{
		this.goal = goal;
	}

	void tick(ServerWorld world)
	{
		if (goal.farmer.isLingeringAfterStorageInteraction())
		{
			goal.farmer.getNavigation().stop();
			return;
		}

		if (goal.seedStorageTarget == null && goal.hasInventoryPlantingTarget())
			return;

		if (!hasUsableTarget() && !refreshTarget())
			return;

		FarmerEntity.StorageFetchResult fetchResult = goal.farmer.tickStorageItemsFetch(world, goal.seedStorageTarget, goal.speed);
		if (fetchResult == FarmerEntity.StorageFetchResult.TRANSFERRED)
		{
			goal.farmer.addSettlerSkillXp(SettlerFarmingGoal.SEED_FETCH_SKILL_XP);
			goal.seedStorageTarget = null;
			return;
		}

		if (fetchResult == FarmerEntity.StorageFetchResult.TARGET_MISSING || fetchResult == FarmerEntity.StorageFetchResult.TRANSFER_FAILED)
			refreshTarget();
	}

	boolean refreshTarget()
	{
		if (!(goal.farmer.getWorld() instanceof ServerWorld world))
		{
			goal.seedStorageTarget = null;
			return false;
		}

		goal.seedSlot = -1;
		goal.targetCropPos = null;
		goal.trackTarget(null);
		goal.seedStorageTarget = goal.findSeedStorageTarget(world);
		if (goal.seedStorageTarget != null)
			goal.farmer.resetStorageInteractionPathing();
		return goal.seedStorageTarget != null;
	}

	boolean hasUsableTarget()
	{
		if (!(goal.farmer.getWorld() instanceof ServerWorld world) || goal.seedStorageTarget == null)
			return false;

		Item targetItem = goal.getSingleSeedTargetItem(goal.seedStorageTarget);
		return targetItem != null
			&& goal.canAcceptItem(targetItem)
			&& goal.getSeedFetchRequestCount(targetItem) > 0
			&& goal.farmer.containerHasAnyRequestedItem(world, goal.seedStorageTarget.containerPos, goal.seedStorageTarget.items)
			&& goal.isNeededSeedItem(world, targetItem);
	}
}
