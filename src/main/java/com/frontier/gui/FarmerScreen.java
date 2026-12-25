package com.frontier.gui;

import java.util.List;

import com.frontier.entities.settler.FarmerEntity;
import com.frontier.goals.farmer.SettlerFarmingGoal;

import net.minecraft.item.Items;

public class FarmerScreen extends ProfessionScreen<FarmerEntity>
{
	private static final List<Milestone> MILESTONES = createMilestones();

	public FarmerScreen(FarmerEntity farmer)
	{
		super(farmer, "Farming", Items.WHEAT, MILESTONES, List.of(
			xpLine("Till", SettlerFarmingGoal.TILL_ATTEMPT_SKILL_XP, SettlerFarmingGoal.TILL_SUCCESS_SKILL_XP),
			xpLine("Plant", SettlerFarmingGoal.PLANT_ATTEMPT_SKILL_XP, SettlerFarmingGoal.PLANT_SUCCESS_SKILL_XP),
			xpLine("Harvest", SettlerFarmingGoal.HARVEST_ATTEMPT_SKILL_XP, SettlerFarmingGoal.HARVEST_SUCCESS_SKILL_XP),
			xpLine("Fetch seeds", SettlerFarmingGoal.SEED_FETCH_SKILL_XP, 0),
			xpLine("Use bone meal", SettlerFarmingGoal.BONE_MEAL_SKILL_XP, 0),
			xpLine("Inspect crops", SettlerFarmingGoal.CROP_INSPECTION_SKILL_XP, 0)));
	}

	private static List<Milestone> createMilestones()
	{
		int wood = FarmerEntity.getHoeRequiredSkill(Items.WOODEN_HOE);
		int stone = FarmerEntity.getHoeRequiredSkill(Items.STONE_HOE);
		int iron = FarmerEntity.getHoeRequiredSkill(Items.IRON_HOE);
		int diamond = FarmerEntity.getHoeRequiredSkill(Items.DIAMOND_HOE);
		int netherite = FarmerEntity.getHoeRequiredSkill(Items.NETHERITE_HOE);
		int meal = FarmerEntity.BONE_MEAL_SKILL;
		return List.of(
			new Milestone(wood, Items.WOODEN_HOE.getDefaultStack(), "Wooden & Golden Hoes",
				"Starts with a target of " + FarmerEntity.getSeedFetchTargetCount(wood) + " seeds per crop. Skill improves speed and success."),
			new Milestone(stone, Items.STONE_HOE.getDefaultStack(), "Stone Hoe",
				"Can use stone hoes and fetch up to " + FarmerEntity.getSeedFetchTargetCount(stone) + " seeds per crop."),
			new Milestone(iron, Items.IRON_HOE.getDefaultStack(), "Iron Hoe",
				"Successful tilling has a " + percent(FarmerEntity.getSuccessfulHoeDurabilitySaveChance(iron)) + " chance to save a point of hoe durability."),
			new Milestone(meal, Items.BONE_MEAL.getDefaultStack(), "Bone Meal",
				"Uses bone meal to speed up crop growth. Restocks up to " + FarmerEntity.getBoneMealTargetCount(meal) + "."),
			new Milestone(diamond, Items.DIAMOND_HOE.getDefaultStack(), "Diamond Hoe",
				"Each skill point above " + diamond + " adds " + percent(FarmerEntity.getHarvestBonusChance(diamond + 1)) + " to the chance of an extra harvest drop."),
			new Milestone(netherite, Items.NETHERITE_HOE.getDefaultStack(), "Netherite Hoe",
				percent(FarmerEntity.getSuccessfulHoeDurabilitySaveChance(netherite)) + " chance to avoid hoe wear. Restocks up to " + FarmerEntity.getSeedFetchTargetCount(netherite) + " seeds and " + FarmerEntity.getBoneMealTargetCount(netherite) + " bone meal."),
			new Milestone(MAX_SKILL, Items.HAY_BLOCK.getDefaultStack(), "Master Farmer",
				"Farm work always succeeds. Harvests have a " + percent(FarmerEntity.getHarvestBonusChance(MAX_SKILL)) + " chance of an extra drop."));
	}

	@Override
	protected List<Stat> createStats(int skill)
	{
		return List.of(
			new Stat("Success", percent(settler.getFarmWorkSuccessChance()), "Chance to till, plant or harvest successfully."),
			new Stat("Work delay", seconds(settler.getWorkCooldownTicks()), "Time between farming attempts."),
			new Stat("Seed target", String.valueOf(settler.getSeedFetchTargetCount()), "Seeds to keep on hand per crop."),
			new Stat("Avoid wear", percent(settler.getSuccessfulHoeDurabilitySaveChance()), "Chance to save hoe durability when tilling succeeds."),
			new Stat("Bonus drop", percent(settler.getHarvestBonusChance()), "Chance for one extra harvest drop."),
			new Stat("Bone meal", settler.canUseBoneMeal() ? String.valueOf(settler.getBoneMealTargetCount()) : "-",
				settler.canUseBoneMeal() ? "Bone meal to keep on hand." : "Unlocks at skill " + FarmerEntity.BONE_MEAL_SKILL + "."));
	}
}
