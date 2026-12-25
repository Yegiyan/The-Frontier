package com.frontier.goals.lumberjack;

import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;

class CuttingTask
{
	private final SettlerLumberjackGoal goal;

	CuttingTask(SettlerLumberjackGoal goal)
	{
		this.goal = goal;
	}

	void tick(ServerWorld world)
	{
		if (goal.treeTarget == null)
		{
			if (!goal.refreshTreeTarget(world))
			{
				if (goal.refreshSaplingStorageTarget(world))
				{
					goal.tickSaplingGathering(world);
					return;
				}

				if (goal.refreshSaplingTarget(world))
				{
					goal.tickSaplingInspection(world);
					return;
				}
			}

			if (goal.treeTarget == null)
			{
				goal.setSearchingTreesStateWhenIndexReady();
				return;
			}
		}

		if (!goal.hasInventorySpaceForNextLog())
		{
			goal.startDepositing(world);
			return;
		}

		goal.targetLogPos = goal.findNextLogTarget(world);
		if (goal.targetLogPos == null)
		{
			finishCurrentTreeAndContinue(world);
			return;
		}
		goal.trackTarget(goal.targetLogPos);

		goal.lumberjack.setCuttingState();
		goal.lumberjack.getLookControl().lookAt(goal.targetLogPos.getX() + 0.5D, goal.targetLogPos.getY() + 0.5D, goal.targetLogPos.getZ() + 0.5D);

		if (!goal.canReachWorkPos(goal.targetLogPos))
		{
			if (goal.isTargetStuck(goal.targetLogPos))
			{
				if (goal.refreshLeafTarget(world, goal.targetLogPos))
					goal.tickLeafClearing(world);
				else
					goal.skipTreeTarget(world);
				return;
			}

			if (!goal.moveCloser(goal.targetLogPos))
			{
				if (goal.refreshLeafTarget(world, goal.targetLogPos))
					goal.tickLeafClearing(world);
				else
					goal.skipTreeTarget(world);
			}
			return;
		}

		goal.lumberjack.getNavigation().stop();
		if (goal.lumberjack.age < goal.nextWorkAge)
			return;

		if (goal.refreshBlockingLeafTarget(world, goal.targetLogPos))
		{
			goal.tickLeafClearing(world);
			return;
		}

		ItemStack axeStack = goal.lumberjack.getBestUsableAxeStack();
		int logCutCooldownTicks = goal.getLogCutCooldownTicks(world, goal.targetLogPos, axeStack);
		if (goal.breakLog(world, goal.targetLogPos, axeStack))
		{
			goal.nextWorkAge = goal.lumberjack.age + logCutCooldownTicks;
			goal.targetLogPos = null;
			goal.targetLeafPos = null;
			if (goal.findNextLogTarget(world) == null)
				finishCurrentTreeAndContinue(world);
		}
		else
			goal.skipTreeTarget(world);
	}

	boolean finishCurrentTreeAndContinue(ServerWorld world)
	{
		SettlerLumberjackGoal.TreeTarget completedTree = goal.treeTarget;
		goal.clearWorkTargets();
		// The player may have disabled this species while the worker was paused.
		if (completedTree != null && !goal.canChop(completedTree.baseLogState))
			return goal.refreshTreeTarget(world);

		var treeIndex = goal.getTreeIndex();
		if (treeIndex != null && completedTree != null)
			treeIndex.removeTree(completedTree.base);
		if (completedTree != null)
			goal.markTreeCutForDepositBatch();

		if (goal.beginPendingReplant(world, completedTree))
			return true;

		goal.beginPostTreeDropGathering(world, completedTree);
		return true;
	}

	boolean continueAfterFinishedTree(ServerWorld world)
	{
		if (goal.shouldDepositAfterFinishedTree())
		{
			goal.depositAfterTree = true;
			return goal.startDepositing(world);
		}

		goal.depositAfterTree = false;
		return goal.refreshTreeTarget(world);
	}
}
