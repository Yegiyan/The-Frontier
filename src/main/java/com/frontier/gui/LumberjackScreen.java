package com.frontier.gui;

import java.util.List;
import java.util.Locale;

import com.frontier.entities.settler.LumberjackEntity;
import com.frontier.goals.lumberjack.SettlerLumberjackGoal;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.EmptyBlockView;

public class LumberjackScreen extends ProfessionScreen<LumberjackEntity>
{
	private static final List<Milestone> MILESTONES = createMilestones();

	public LumberjackScreen(LumberjackEntity lumberjack)
	{
		super(lumberjack, "Forestry", Items.OAK_LOG, MILESTONES, List.of(
			xpLine("Cut a log", SettlerLumberjackGoal.LOG_CUT_SKILL_XP, 0),
			xpLine("Replant a sapling", SettlerLumberjackGoal.SAPLING_REPLANT_SKILL_XP, 0),
			xpLine("Use bone meal", SettlerLumberjackGoal.BONE_MEAL_SKILL_XP, 0),
			xpLine("Clear leaves", SettlerLumberjackGoal.LEAF_CLEAR_SKILL_XP, 0),
			xpLine("Inspect a sapling", SettlerLumberjackGoal.SAPLING_INSPECTION_SKILL_XP, 0),
			xpLine("Fetch saplings", SettlerLumberjackGoal.SAPLING_FETCH_SKILL_XP, 0),
			xpLine("Collect drops", SettlerLumberjackGoal.POST_TREE_DROP_GATHER_SKILL_XP, 0)));
	}

	private static List<Milestone> createMilestones()
	{
		int wood = LumberjackEntity.getAxeRequiredSkill(Items.WOODEN_AXE);
		int stone = LumberjackEntity.getAxeRequiredSkill(Items.STONE_AXE);
		int iron = LumberjackEntity.getAxeRequiredSkill(Items.IRON_AXE);
		int diamond = LumberjackEntity.getAxeRequiredSkill(Items.DIAMOND_AXE);
		int netherite = LumberjackEntity.getAxeRequiredSkill(Items.NETHERITE_AXE);
		int meal = LumberjackEntity.BONE_MEAL_SKILL;
		return List.of(
			new Milestone(wood, Items.WOODEN_AXE.getDefaultStack(), "Wooden & Golden Axes",
				"Cuts trees and replants saplings. Returns to storage after " + SettlerLumberjackGoal.getTreeDepositBatchSize(wood) + " trees."),
			new Milestone(stone, Items.STONE_AXE.getDefaultStack(), "Stone Axe",
				"Can use stone axes. Skill shortens the delay between cuts."),
			depositMilestone(SettlerLumberjackGoal.APPRENTICE_DEPOSIT_SKILL),
			new Milestone(LumberjackEntity.SHEARS_LEAF_COLLECT_SKILL, Items.SHEARS.getDefaultStack(), "Shears",
				"Can use shears to collect leaf blocks while cutting trees."),
			new Milestone(iron, Items.IRON_AXE.getDefaultStack(), "Iron Axe",
				"Each log cut has a " + percent(LumberjackEntity.getAxeDurabilitySaveChance(iron)) + " chance to save a point of axe durability."),
			new Milestone(meal, Items.BONE_MEAL.getDefaultStack(), "Bone Meal",
				"Uses bone meal on saplings. Returns to storage after " + SettlerLumberjackGoal.getTreeDepositBatchSize(meal) + " trees."),
			new Milestone(diamond, Items.DIAMOND_AXE.getDefaultStack(), "Diamond Axe",
				"Each skill point above " + diamond + " adds " + percent(LumberjackEntity.getLogBonusChance(diamond + 1)) + " to the chance of an extra log."),
			depositMilestone(SettlerLumberjackGoal.EXPERT_DEPOSIT_SKILL),
			new Milestone(netherite, Items.NETHERITE_AXE.getDefaultStack(), "Netherite Axe",
				"Can use netherite axes. The chance to avoid axe wear reaches " + percent(LumberjackEntity.getAxeDurabilitySaveChance(netherite)) + "."),
			new Milestone(MAX_SKILL, Items.OAK_WOOD.getDefaultStack(), "Master Lumberjack",
				percent(LumberjackEntity.getLogBonusChance(MAX_SKILL)) + " chance of an extra log. Returns to storage after " + SettlerLumberjackGoal.getTreeDepositBatchSize(MAX_SKILL) + " trees."));
	}

	private static Milestone depositMilestone(int skill)
	{
		return new Milestone(skill, Items.BARREL.getDefaultStack(), "Storage Trips",
			"Cuts up to " + SettlerLumberjackGoal.getTreeDepositBatchSize(skill) + " trees per trip to storage. Returns sooner when full.");
	}

	@Override
	protected List<Stat> createStats(int skill)
	{
		int leafTicks = settler.getLeafClearingCooldownTicks(SettlerLumberjackGoal.WORK_COOLDOWN_TICKS);
		String saplingChance = String.format(Locale.ROOT, "%.2f%%", LumberjackEntity.getSaplingRecoveryChance(skill) * 100);
		return List.of(
			choppingStat(),
			new Stat("Leaf delay", seconds(leafTicks), "Time between clearing leaf blocks."),
			new Stat("Trees per trip", String.valueOf(SettlerLumberjackGoal.getTreeDepositBatchSize(skill)), "Trees cut per storage trip. A full inventory triggers an earlier trip."),
			new Stat("Bone meal", settler.canUseBoneMeal() ? String.valueOf(LumberjackEntity.BONE_MEAL_TARGET_COUNT) : "-",
				settler.canUseBoneMeal() ? "Bone meal to keep on hand." : "Unlocks at skill " + LumberjackEntity.BONE_MEAL_SKILL + "."),
			new Stat("Avoid wear", percent(LumberjackEntity.getAxeDurabilitySaveChance(skill)), "Chance to save axe durability when cutting a log."),
			new Stat("Bonus log", percent(LumberjackEntity.getLogBonusChance(skill)), "Chance for one extra log per cut."),
			new Stat("Sapling bonus", saplingChance, "Extra chance to recover a sapling when natural leaves drop none."),
			new Stat("Save meal", percent(LumberjackEntity.getBoneMealSaveChance(skill)), "Chance to keep bone meal after use. Improves above skill " + LumberjackEntity.BONE_MEAL_SKILL + "."));
	}

	private Stat choppingStat()
	{
		ItemStack axe = settler.getBestUsableAxeStack();
		if (axe.isEmpty())
			return new Stat("Chop delay", "-", "Needs a usable axe.");

		BlockState oak = Blocks.OAK_LOG.getDefaultState();
		float hardness = oak.getHardness(EmptyBlockView.INSTANCE, BlockPos.ORIGIN);
		int ticks = SettlerLumberjackGoal.getLogCutCooldownTicks(settler, axe, oak, hardness);
		return new Stat("Chop delay", seconds(ticks), "Time between oak logs with the current " + axe.getName().getString() + ".");
	}
}
