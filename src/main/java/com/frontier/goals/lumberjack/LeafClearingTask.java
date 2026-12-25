package com.frontier.goals.lumberjack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;

import static com.frontier.goals.lumberjack.SettlerLumberjackGoal.AXE_EQUIP_LINGER_TICKS;
import static com.frontier.goals.lumberjack.SettlerLumberjackGoal.BREAK_UPDATE_DEPTH;
import static com.frontier.goals.lumberjack.SettlerLumberjackGoal.WORK_COOLDOWN_TICKS;

class LeafClearingTask
{
	private static final Map<Block, Item> LEAF_SAPLINGS = Map.of(
		Blocks.OAK_LEAVES, Items.OAK_SAPLING,
		Blocks.SPRUCE_LEAVES, Items.SPRUCE_SAPLING,
		Blocks.BIRCH_LEAVES, Items.BIRCH_SAPLING,
		Blocks.JUNGLE_LEAVES, Items.JUNGLE_SAPLING,
		Blocks.ACACIA_LEAVES, Items.ACACIA_SAPLING,
		Blocks.DARK_OAK_LEAVES, Items.DARK_OAK_SAPLING,
		Blocks.CHERRY_LEAVES, Items.CHERRY_SAPLING,
		Blocks.MANGROVE_LEAVES, Items.MANGROVE_PROPAGULE,
		Blocks.AZALEA_LEAVES, Items.AZALEA,
		Blocks.FLOWERING_AZALEA_LEAVES, Items.FLOWERING_AZALEA);

	private final SettlerLumberjackGoal goal;

	LeafClearingTask(SettlerLumberjackGoal goal)
	{
		this.goal = goal;
	}

	void tickTreeClearing(ServerWorld world)
	{
		tickClearing(world, false);
	}

	void tickHandClearing(ServerWorld world)
	{
		tickClearing(world, true);
	}

	private void tickClearing(ServerWorld world, boolean byHand)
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
		ItemStack shearsStack = byHand ? ItemStack.EMPTY : goal.lumberjack.getUsableShearsStack();
		boolean useShears = !shearsStack.isEmpty();
		ItemStack toolStack = byHand || useShears ? shearsStack : goal.lumberjack.getBestUsableAxeStack();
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
			tryRecoverSapling(leafState, drops);
			goal.collectDrops(world, goal.targetLeafPos, drops);
			if (useShears)
			{
				shearsStack.damage(1, goal.lumberjack, EquipmentSlot.MAINHAND);
				if (!shearsStack.isEmpty())
					goal.lumberjack.updateDisplayedLumberjackTool(shearsStack);
				else
					goal.lumberjack.clearLumberjackAxeEquipment();
			}
			else if (byHand)
				goal.lumberjack.clearLumberjackAxeEquipment();

			goal.lumberjack.triggerWorkSwing();
			goal.playBreakSound(world, goal.targetLeafPos, leafState);
			goal.lumberjack.syncInventory();
			goal.lumberjack.markDirty();
			goal.nextWorkAge = goal.lumberjack.age + goal.lumberjack.getLeafClearingCooldownTicks(WORK_COOLDOWN_TICKS);
			goal.lumberjack.addSettlerSkillXp(SettlerLumberjackGoal.LEAF_CLEAR_SKILL_XP);
			goal.leavesClearedForTree++;
		}

		goal.targetLeafPos = null;
	}

	private void tryRecoverSapling(BlockState leafState, List<ItemStack> drops)
	{
		if (leafState.contains(Properties.PERSISTENT) && leafState.get(Properties.PERSISTENT))
			return;

		Item sapling = LEAF_SAPLINGS.get(leafState.getBlock());
		if (sapling == null)
			return;

		for (ItemStack drop : drops)
			if (drop.isOf(sapling))
				return;

		if (goal.lumberjack.shouldRecoverSapling())
			drops.add(new ItemStack(sapling));
	}
}
