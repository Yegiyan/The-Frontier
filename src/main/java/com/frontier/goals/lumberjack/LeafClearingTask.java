package com.frontier.goals.lumberjack;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;

import static com.frontier.goals.lumberjack.SettlerLumberjackGoal.AXE_EQUIP_LINGER_TICKS;
import static com.frontier.goals.lumberjack.SettlerLumberjackGoal.BREAK_UPDATE_DEPTH;
import static com.frontier.goals.lumberjack.SettlerLumberjackGoal.WORK_COOLDOWN_TICKS;

class LeafClearingTask
{
	private final SettlerLumberjackGoal goal;

	LeafClearingTask(SettlerLumberjackGoal goal)
	{
		this.goal = goal;
	}

	void tickTreeClearing(ServerWorld world)
	{
		if (goal.targetLeafPos == null || !goal.isLeaf(world, goal.targetLeafPos))
		{
			goal.targetLeafPos = null;
			return;
		}
		goal.trackTarget(goal.targetLeafPos);

		goal.lumberjack.getLookControl().lookAt(goal.targetLeafPos.getX() + 0.5D, goal.targetLeafPos.getY() + 0.5D, goal.targetLeafPos.getZ() + 0.5D);
		if (!goal.canReachWorkPos(goal.targetLeafPos))
		{
			if (goal.isTargetStuck(goal.targetLeafPos))
			{
				goal.skippedLeafTargets.add(goal.targetLeafPos);
				goal.targetLeafPos = null;
				return;
			}

			if (!goal.moveCloser(goal.targetLeafPos))
				goal.targetLeafPos = null;
			return;
		}

		goal.lumberjack.getNavigation().stop();
		if (goal.lumberjack.age < goal.nextWorkAge)
			return;

		BlockState leafState = world.getBlockState(goal.targetLeafPos);
		BlockEntity blockEntity = world.getBlockEntity(goal.targetLeafPos);
		ItemStack shearsStack = goal.lumberjack.getUsableShearsStack();
		boolean useShears = goal.lumberjack.canCollectLeafBlocks() && !shearsStack.isEmpty();
		ItemStack toolStack = useShears ? shearsStack : goal.lumberjack.getBestUsableAxeStack();
		List<ItemStack> drops = new ArrayList<>(Block.getDroppedStacks(leafState, world, goal.targetLeafPos, blockEntity, goal.lumberjack, toolStack));
		if (useShears)
		{
			ItemStack leafStack = leafState.getBlock().getPickStack(world, goal.targetLeafPos, leafState);
			if (!leafStack.isEmpty() && !goal.containsDrop(drops, leafStack))
				drops.add(leafStack);
		}
		if (!toolStack.isEmpty())
			goal.lumberjack.equipLumberjackTool(toolStack, AXE_EQUIP_LINGER_TICKS);

		if (world.breakBlock(goal.targetLeafPos, false, goal.lumberjack, BREAK_UPDATE_DEPTH))
		{
			goal.rollLumberjackWorkHungerDrain();
			goal.collectDrops(world, goal.targetLeafPos, drops);
			if (useShears)
			{
				shearsStack.damage(1, goal.lumberjack, EquipmentSlot.MAINHAND);
				if (!shearsStack.isEmpty())
					goal.lumberjack.updateDisplayedLumberjackTool(shearsStack);
				else
					goal.lumberjack.clearLumberjackAxeEquipment();
			}
			goal.lumberjack.triggerWorkSwing();
			goal.playBreakSound(world, goal.targetLeafPos, leafState);
			goal.lumberjack.syncInventory();
			goal.lumberjack.markDirty();
			goal.lumberjack.addSettlerSkillXp(SettlerLumberjackGoal.LEAF_CLEAR_SKILL_XP);
			goal.leavesClearedForTree++;
			goal.nextWorkAge = goal.lumberjack.age + WORK_COOLDOWN_TICKS;
		}

		goal.targetLeafPos = null;
	}

	void tickHandClearing(ServerWorld world)
	{
		if (goal.targetLeafPos == null || !goal.isLeaf(world, goal.targetLeafPos))
		{
			goal.targetLeafPos = null;
			return;
		}
		goal.trackTarget(goal.targetLeafPos);

		goal.lumberjack.getLookControl().lookAt(goal.targetLeafPos.getX() + 0.5D, goal.targetLeafPos.getY() + 0.5D, goal.targetLeafPos.getZ() + 0.5D);
		if (!goal.canReachWorkPos(goal.targetLeafPos))
		{
			if (goal.isTargetStuck(goal.targetLeafPos))
			{
				goal.skippedLeafTargets.add(goal.targetLeafPos);
				goal.targetLeafPos = null;
				return;
			}

			if (!goal.moveCloser(goal.targetLeafPos))
				goal.targetLeafPos = null;
			return;
		}

		goal.lumberjack.getNavigation().stop();
		if (goal.lumberjack.age < goal.nextWorkAge)
			return;

		BlockState leafState = world.getBlockState(goal.targetLeafPos);
		BlockEntity blockEntity = world.getBlockEntity(goal.targetLeafPos);
		List<ItemStack> drops = new ArrayList<>(Block.getDroppedStacks(leafState, world, goal.targetLeafPos, blockEntity, goal.lumberjack, ItemStack.EMPTY));
		if (world.breakBlock(goal.targetLeafPos, false, goal.lumberjack, BREAK_UPDATE_DEPTH))
		{
			goal.rollLumberjackWorkHungerDrain();
			goal.collectDrops(world, goal.targetLeafPos, drops);
			goal.lumberjack.clearLumberjackAxeEquipment();
			goal.lumberjack.triggerWorkSwing();
			goal.playBreakSound(world, goal.targetLeafPos, leafState);
			goal.lumberjack.syncInventory();
			goal.lumberjack.markDirty();
			goal.lumberjack.addSettlerSkillXp(SettlerLumberjackGoal.LEAF_CLEAR_SKILL_XP);
			goal.leavesClearedForTree++;
			goal.nextWorkAge = goal.lumberjack.age + WORK_COOLDOWN_TICKS;
		}

		goal.targetLeafPos = null;
	}
}
