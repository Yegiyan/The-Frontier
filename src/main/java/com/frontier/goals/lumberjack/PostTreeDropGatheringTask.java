package com.frontier.goals.lumberjack;

import net.minecraft.entity.ItemEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

import static com.frontier.goals.lumberjack.SettlerLumberjackGoal.POST_TREE_DROP_GATHER_TICKS;
import static com.frontier.goals.lumberjack.SettlerLumberjackGoal.POST_TREE_DROP_PICKUP_DISTANCE_SQUARED;

class PostTreeDropGatheringTask
{
	private final SettlerLumberjackGoal goal;

	PostTreeDropGatheringTask(SettlerLumberjackGoal goal)
	{
		this.goal = goal;
	}

	void begin(ServerWorld world, SettlerLumberjackGoal.TreeTarget completedTree)
	{
		if (completedTree == null)
		{
			goal.continueAfterFinishedTree(world);
			return;
		}

		goal.postTreeDropGatherCenter = completedTree.base;
		goal.postTreeDropSaplingItem = goal.getMatchingSaplingItem(completedTree.baseLogState);
		goal.postTreeDropGatherUntilAge = goal.lumberjack.age + POST_TREE_DROP_GATHER_TICKS;
		goal.lumberjack.getNavigation().stop();
		goal.lumberjack.getLookControl().lookAt(completedTree.base.getX() + 0.5D, completedTree.base.getY() + 0.5D, completedTree.base.getZ() + 0.5D);
	}

	void tick(ServerWorld world)
	{
		if (!goal.isGatheringPostTreeDrops())
		{
			goal.finishPostTreeDropGathering(world);
			return;
		}

		ItemEntity drop = goal.findNearestPostTreeDrop(world);
		if (drop == null)
		{
			if ((goal.targetLeafPos != null && goal.isLeaf(world, goal.targetLeafPos)) || goal.refreshPostTreeLeafTarget(world))
			{
				goal.tickHandLeafClearing(world);
				return;
			}

			goal.lumberjack.getNavigation().stop();
			goal.lumberjack.getLookControl().lookAt(goal.postTreeDropGatherCenter.getX() + 0.5D, goal.postTreeDropGatherCenter.getY() + 0.5D, goal.postTreeDropGatherCenter.getZ() + 0.5D);
			return;
		}

		double distanceSquared = goal.lumberjack.squaredDistanceTo(drop);
		goal.lumberjack.getLookControl().lookAt(drop, 30.0F, 30.0F);
		if (distanceSquared <= POST_TREE_DROP_PICKUP_DISTANCE_SQUARED)
		{
			goal.lumberjack.getNavigation().stop();
			goal.collectPostTreeDrop(drop);
			return;
		}

		if (tryClearLeafSupportingDrop(world, drop))
			return;

		goal.lumberjack.getNavigation().startMovingTo(drop, goal.speed);
	}

	boolean tryClearLeafSupportingDrop(ServerWorld world, ItemEntity drop)
	{
		BlockPos leafPos = goal.findLowestLeafSupportingDrop(world, drop);
		if (leafPos == null)
			return false;

		goal.targetLeafPos = leafPos;
		goal.tickHandLeafClearing(world);
		return true;
	}

	boolean finish(ServerWorld world)
	{
		goal.clearPostTreeDropGathering();
		return goal.continueAfterFinishedTree(world);
	}
}
