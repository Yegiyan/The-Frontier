package com.frontier.goals.lumberjack;

import com.frontier.settlements.SettlementTreeIndex;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

import static com.frontier.goals.lumberjack.SettlerLumberjackGoal.REPLANT_DELAY_TICKS;

class ReplantTask
{
	private final SettlerLumberjackGoal goal;

	ReplantTask(SettlerLumberjackGoal goal)
	{
		this.goal = goal;
	}

	boolean beginPending(ServerWorld world, SettlerLumberjackGoal.TreeTarget completedTree)
	{
		if (!canPlantReplacementSapling(world, completedTree))
			return false;

		goal.pendingReplantTree = completedTree;
		goal.nextWorkAge = goal.lumberjack.age + REPLANT_DELAY_TICKS;
		goal.lumberjack.getNavigation().stop();
		goal.lumberjack.getLookControl().lookAt(completedTree.base.getX() + 0.5D, completedTree.base.getY() + 0.5D, completedTree.base.getZ() + 0.5D);
		return true;
	}

	void tickPending(ServerWorld world)
	{
		SettlerLumberjackGoal.TreeTarget completedTree = goal.pendingReplantTree;
		if (completedTree == null)
			return;

		goal.lumberjack.getNavigation().stop();
		goal.lumberjack.getLookControl().lookAt(completedTree.base.getX() + 0.5D, completedTree.base.getY() + 0.5D, completedTree.base.getZ() + 0.5D);
		if (goal.lumberjack.age < goal.nextWorkAge)
			return;

		goal.clearPendingReplant();
		tryPlantReplacementSapling(world, completedTree);
		goal.beginPostTreeDropGathering(world, completedTree);
	}

	boolean canPlantReplacementSapling(ServerWorld world, SettlerLumberjackGoal.TreeTarget completedTree)
	{
		if (completedTree == null)
			return false;

		Item saplingItem = goal.getMatchingSaplingItem(completedTree.baseLogState);
		if (!(saplingItem instanceof BlockItem saplingBlockItem) || !goal.lumberjack.isSaplingEnabled(saplingItem))
			return false;

		if (goal.findInventorySlot(saplingItem) < 0)
			return false;

		BlockPos plantPos = completedTree.base;
		if (!world.getBlockState(plantPos).isAir() || goal.lumberjack.isInsideSettlementStructureBounds(world, plantPos))
			return false;

		return saplingBlockItem.getBlock().getDefaultState().canPlaceAt(world, plantPos);
	}

	void tryPlantReplacementSapling(ServerWorld world, SettlerLumberjackGoal.TreeTarget completedTree)
	{
		if (completedTree == null)
			return;

		Item saplingItem = goal.getMatchingSaplingItem(completedTree.baseLogState);
		if (!(saplingItem instanceof BlockItem saplingBlockItem) || !goal.lumberjack.isSaplingEnabled(saplingItem))
			return;

		int saplingSlot = goal.findInventorySlot(saplingItem);
		if (saplingSlot < 0)
			return;

		BlockPos plantPos = completedTree.base;
		if (!world.getBlockState(plantPos).isAir() || goal.lumberjack.isInsideSettlementStructureBounds(world, plantPos))
			return;

		BlockState saplingState = saplingBlockItem.getBlock().getDefaultState();
		if (!saplingState.canPlaceAt(world, plantPos))
			return;

		if (!world.setBlockState(plantPos, saplingState, Block.NOTIFY_ALL))
			return;

		goal.rollLumberjackWorkHungerDrain();
		ItemStack saplingStack = goal.lumberjack.getInventory().getStack(saplingSlot);
		saplingStack.decrement(1);
		goal.lumberjack.triggerWorkSwing();
		goal.playPlaceSound(world, plantPos, saplingState);
		goal.lumberjack.addSettlerSkillXp(SettlerLumberjackGoal.SAPLING_REPLANT_SKILL_XP);
		goal.lumberjack.syncInventory();
		goal.lumberjack.markDirty();
		SettlementTreeIndex treeIndex = goal.getTreeIndex();
		if (treeIndex != null)
			treeIndex.addOrValidateSapling(world, plantPos);
	}
}
