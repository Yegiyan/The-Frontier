package com.frontier.goals.lumberjack;

import com.frontier.entities.settler.SettlerEntity;
import com.frontier.settlements.SettlementTreeIndex;

import net.minecraft.item.BoneMealItem;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;

import static com.frontier.goals.lumberjack.SettlerLumberjackGoal.AXE_EQUIP_LINGER_TICKS;
import static com.frontier.goals.lumberjack.SettlerLumberjackGoal.SAPLING_INSPECTION_MIN_TICKS;
import static com.frontier.goals.lumberjack.SettlerLumberjackGoal.SAPLING_INSPECTION_RANDOM_TICKS;
import static com.frontier.goals.lumberjack.SettlerLumberjackGoal.TREE_SEARCH_INTERVAL_TICKS;
import static com.frontier.goals.lumberjack.SettlerLumberjackGoal.WORK_COOLDOWN_TICKS;

class SaplingTendingTask
{
	private final SettlerLumberjackGoal goal;

	SaplingTendingTask(SettlerLumberjackGoal goal)
	{
		this.goal = goal;
	}

	void tickInspection(ServerWorld world)
	{
		if (goal.refreshSaplingStorageTarget(world))
		{
			tickGathering(world);
			return;
		}

		if (trySwitchWorkToTree(world))
		{
			goal.tickCutting(world);
			return;
		}

		if (!goal.hasUsableSaplingTarget(world))
		{
			goal.clearSaplingTarget();
			if (goal.refreshTreeTarget(world))
				return;

			if (!refreshTarget(world))
			{
				goal.setSearchingTreesStateWhenIndexReady();
				return;
			}
		}

		goal.lumberjack.setTendingSaplingsState();
		goal.lumberjack.getLookControl().lookAt(goal.saplingTargetPos.getX() + 0.5D, goal.saplingTargetPos.getY() + 0.5D, goal.saplingTargetPos.getZ() + 0.5D);
		if (!goal.isWithinSaplingInspectionDistance(goal.saplingTargetPos))
		{
			if (!goal.moveCloser(goal.saplingTargetPos))
				goal.clearSaplingTarget();
			return;
		}

		goal.lumberjack.getNavigation().stop();
		if (goal.tryGatherSaplingTendingDrop(world))
			return;

		if (goal.lumberjack.age >= goal.nextSaplingInspectionAge)
		{
			goal.markSaplingInspected(world, goal.saplingTargetPos);
			if (goal.refreshTreeTarget(world))
			{
				goal.tickCutting(world);
				return;
			}

			refreshTarget(world);
			return;
		}

		if (!goal.lumberjack.canUseBoneMeal() || !goal.lumberjack.hasBoneMeal())
		{
			if (goal.lumberjack.age < goal.nextWorkAge)
				return;

			if (goal.lumberjack.canUseBoneMeal() && goal.lumberjack.requestBoneMealIfAvailable(world))
				goal.clearSaplingTarget();
			else
				goal.nextWorkAge = goal.lumberjack.age + TREE_SEARCH_INTERVAL_TICKS;
			return;
		}

		if (goal.lumberjack.age < goal.nextWorkAge)
			return;

		ItemStack boneMealStack = goal.lumberjack.getBoneMealStack();
		if (boneMealStack.isEmpty())
			return;

		goal.lumberjack.equipLumberjackTool(boneMealStack, AXE_EQUIP_LINGER_TICKS);
		goal.lumberjack.triggerWorkSwing();
		// Vanilla consumes the supplied stack, even when the sapling doesn't grow.
		ItemStack application = goal.lumberjack.shouldSaveBoneMeal() ? boneMealStack.copyWithCount(1) : boneMealStack;
		if (BoneMealItem.useOnFertilizable(application, world, goal.saplingTargetPos))
		{
			world.syncWorldEvent(1505, goal.saplingTargetPos, 0);
			goal.lumberjack.setSearchingForBoneMeal(false);
			goal.lumberjack.addSettlerSkillXp(SettlerLumberjackGoal.BONE_MEAL_SKILL_XP);
			goal.lumberjack.syncInventory();
			goal.lumberjack.markDirty();
			if (!goal.hasUsableSaplingTarget(world))
				goal.clearSaplingTarget();
		}
		else
			goal.clearSaplingTarget();

		goal.nextWorkAge = goal.lumberjack.age + WORK_COOLDOWN_TICKS;
	}

	boolean refreshStorageTarget(ServerWorld world)
	{
		if (!goal.lumberjack.shouldWorkAsLumberjack())
			return false;

		goal.saplingStorageTarget = goal.lumberjack.findSaplingStorageTarget(world);
		if (goal.saplingStorageTarget != null)
		{
			goal.lumberjack.resetStorageInteractionPathing();
			goal.lumberjack.setTendingSaplingsState();
		}

		return goal.saplingStorageTarget != null;
	}

	boolean hasUsableStorageTarget(ServerWorld world)
	{
		return goal.saplingStorageTarget != null
			&& goal.saplingStorageTarget.items.keySet().stream().allMatch(goal.lumberjack::isSaplingEnabled)
			&& goal.lumberjack.containerHasAnyRequestedItem(world, goal.saplingStorageTarget.containerPos, goal.saplingStorageTarget.items);
	}

	void tickGathering(ServerWorld world)
	{
		if (goal.lumberjack.isLingeringAfterStorageInteraction())
		{
			goal.lumberjack.getNavigation().stop();
			return;
		}

		if (!hasUsableStorageTarget(world) && !refreshStorageTarget(world))
		{
			goal.saplingStorageTarget = null;
			return;
		}

		goal.lumberjack.setTendingSaplingsState();
		SettlerEntity.StorageFetchResult fetchResult = goal.lumberjack.tickStorageItemsFetch(world, goal.saplingStorageTarget, goal.speed);
		if (fetchResult == SettlerEntity.StorageFetchResult.TRANSFERRED)
		{
			goal.lumberjack.addSettlerSkillXp(SettlerLumberjackGoal.SAPLING_FETCH_SKILL_XP);
			goal.saplingStorageTarget = null;
			return;
		}

		if (fetchResult == SettlerEntity.StorageFetchResult.TARGET_MISSING || fetchResult == SettlerEntity.StorageFetchResult.TRANSFER_FAILED)
			refreshStorageTarget(world);
	}

	boolean trySwitchWorkToTree(ServerWorld world)
	{
		if (goal.saplingTargetPos == null)
			return false;

		if (goal.isSapling(world, goal.saplingTargetPos) && goal.lumberjack.age < goal.nextSearchAge)
			return false;

		goal.nextSearchAge = goal.lumberjack.age + TREE_SEARCH_INTERVAL_TICKS;
		SettlerLumberjackGoal.TreeTarget grownTree = goal.findTreeTargetNearSapling(world, goal.saplingTargetPos);
		if (grownTree == null)
			return goal.refreshTreeTarget(world);

		SettlementTreeIndex treeIndex = goal.getTreeIndex();
		if (treeIndex != null)
		{
			treeIndex.removeSapling(goal.saplingTargetPos);
			treeIndex.addOrValidateTree(world, grownTree.base);
		}

		goal.clearWorkTargets();
		goal.clearSaplingTarget();
		if (treeIndex != null)
			treeIndex.claimTree(grownTree.base, goal.lumberjack.getUuid());
		return goal.activateTreeTarget(world, grownTree);
	}

	boolean refreshTarget(ServerWorld world)
	{
		goal.clearSaplingTarget();
		SettlementTreeIndex treeIndex = goal.getTreeIndex();
		if (treeIndex == null)
			return false;

		goal.saplingTargetPos = treeIndex.findNearestSapling(world, goal.lumberjack.getBlockPos(), goal.getActiveInspectedSaplings());
		if (goal.saplingTargetPos == null)
			goal.saplingTargetPos = treeIndex.findNearestSapling(world, goal.lumberjack.getBlockPos());
		if (goal.saplingTargetPos != null)
			goal.nextSaplingInspectionAge = goal.lumberjack.age + SAPLING_INSPECTION_MIN_TICKS + world.getRandom().nextInt(SAPLING_INSPECTION_RANDOM_TICKS);

		return goal.saplingTargetPos != null;
	}
}
