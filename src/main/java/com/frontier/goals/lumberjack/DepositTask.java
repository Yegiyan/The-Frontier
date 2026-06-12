package com.frontier.goals.lumberjack;

import com.frontier.entities.settler.SettlerEntity;

import net.minecraft.server.world.ServerWorld;

import static com.frontier.goals.lumberjack.SettlerLumberjackGoal.TREE_SEARCH_INTERVAL_TICKS;

class DepositTask
{
	private final SettlerLumberjackGoal goal;

	DepositTask(SettlerLumberjackGoal goal)
	{
		this.goal = goal;
	}

	boolean start(ServerWorld world)
	{
		if (!goal.lumberjack.hasInventoryLogs())
			return false;

		goal.depositContainerPos = goal.lumberjack.findLogDepositContainer(world, goal.skippedDepositContainers);
		if (goal.depositContainerPos == null)
		{
			goal.skippedDepositContainers.clear();
			goal.nextSearchAge = goal.lumberjack.age + TREE_SEARCH_INTERVAL_TICKS;
			return false;
		}

		goal.depositingLogs = true;
		goal.lumberjack.setDepositingLogsState();
		goal.lumberjack.resetStorageInteractionPathing();
		return true;
	}

	boolean shouldPrioritize()
	{
		if (!goal.lumberjack.hasInventoryLogs() || goal.lumberjack.shouldRestInHome())
			return false;

		if (goal.depositAfterTree || goal.lumberjack.getState() == LumberjackState.DEPOSIT_LOGS)
			return true;

		if (!goal.lumberjack.shouldWorkAsLumberjack())
			return true;

		return !goal.hasInventorySpaceForNextLog();
	}

	void tick(ServerWorld world)
	{
		if (goal.lumberjack.isLingeringAfterStorageInteraction())
		{
			goal.lumberjack.getNavigation().stop();
			return;
		}

		if (!goal.lumberjack.hasInventoryLogs())
		{
			finish(world);
			return;
		}

		if (goal.depositContainerPos == null && !start(world))
			return;

		SettlerEntity.StorageFetchResult depositResult = goal.lumberjack.tickDepositLogsToStorage(world, goal.depositContainerPos, goal.speed);
		if (depositResult == SettlerEntity.StorageFetchResult.PARTIAL_TRANSFER)
			return;
		if (depositResult == SettlerEntity.StorageFetchResult.TRANSFERRED)
		{
			goal.skippedDepositContainers.clear();
			if (!goal.lumberjack.hasInventoryLogs())
				finish(world);
			else
				goal.depositContainerPos = null;
		}
		else if (depositResult == SettlerEntity.StorageFetchResult.TARGET_MISSING || depositResult == SettlerEntity.StorageFetchResult.TRANSFER_FAILED)
		{
			if (goal.depositContainerPos != null && !goal.skippedDepositContainers.contains(goal.depositContainerPos))
				goal.skippedDepositContainers.add(goal.depositContainerPos);
			goal.depositContainerPos = null;
			if (!start(world))
				goal.nextSearchAge = goal.lumberjack.age + TREE_SEARCH_INTERVAL_TICKS;
		}
	}

	void finish(ServerWorld world)
	{
		goal.depositingLogs = false;
		goal.depositAfterTree = false;
		goal.depositContainerPos = null;
		goal.skippedDepositContainers.clear();
		goal.resetTreeDepositBatch();
	}
}
