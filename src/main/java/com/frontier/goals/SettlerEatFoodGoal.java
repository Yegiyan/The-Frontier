package com.frontier.goals;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.frontier.entities.settler.SettlerEntity;
import com.frontier.structures.Structure;

import net.minecraft.block.entity.BlockEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.FoodComponent;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ItemStackParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;

public class SettlerEatFoodGoal extends Goal
{
	public static final int HUNGER_EAT_THRESHOLD = 30;
	public static final int HUNGER_EAT_TARGET = 80;
	public static final int HUNGER_ALERT_THRESHOLD = HUNGER_EAT_THRESHOLD;

	private static final int HUNGER_RESTORE_MULTIPLIER = 5;
	private static final int MAX_HUNGER = 100;
	private static final int EATING_SOUND_INTERVAL_TICKS = 4;
	private static final int EATING_PARTICLE_COUNT = 6;

	private final SettlerEntity settler;
	private final double speed;
	private SettlerEntity.StorageItemsTarget storageTarget;
	private int eatingSlot = -1;
	private int eatingTicksRemaining;

	public SettlerEatFoodGoal(SettlerEntity settler, double speed)
	{
		this.settler = settler;
		this.speed = speed;
		this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
	}

	@Override
	public boolean canStart()
	{
		if (!(settler.getWorld() instanceof ServerWorld world))
			return false;

		if (!settler.isHungry() && !settler.shouldContinueEatingMeal() && !settler.isEatingFood())
			return false;

		if (hasInventoryFood())
			return true;

		if (settler.isLingeringAfterStorageInteraction())
			return true;

		storageTarget = findStorageFoodTarget(world);
		return storageTarget != null;
	}

	@Override
	public boolean shouldContinue()
	{
		if (!(settler.getWorld() instanceof ServerWorld world) || !shouldKeepEating())
			return false;

		return hasInventoryFood()
			|| settler.isLingeringAfterStorageInteraction()
			|| storageTargetHasFood(world)
			|| findStorageFoodTarget(world) != null;
	}

	@Override
	public boolean canStop()
	{
		return !isEating() && !settler.isLingeringAfterStorageInteraction();
	}

	@Override
	public void start()
	{
		settler.resetStorageInteractionPathing();
		if (settler.isEatingFood())
			resumeEatingDisplayedFood();
	}

	@Override
	public void tick()
	{
		if (!(settler.getWorld() instanceof ServerWorld world))
			return;

		if (isEating())
		{
			tickEating(world);
			return;
		}

		if (!shouldKeepEating())
		{
			settler.setContinueEatingMeal(false);
			return;
		}

		if (hasEnoughInventoryFoodForMeal() && startEatingBestInventoryFood())
		{
			storageTarget = null;
			return;
		}

		if (settler.isLingeringAfterStorageInteraction())
		{
			settler.getNavigation().stop();
			return;
		}

		if (storageTarget == null || !storageTargetHasFood(world))
		{
			storageTarget = findStorageFoodTarget(world);
			settler.resetStorageInteractionPathing();
		}

		if (storageTarget == null)
		{
			startEatingBestInventoryFood();
			return;
		}

		SettlerEntity.StorageFetchResult fetchResult = settler.tickStorageItemsFetch(world, storageTarget, speed);
		if (fetchResult == SettlerEntity.StorageFetchResult.TRANSFERRED)
		{
			storageTarget = null;
			if (hasEnoughInventoryFoodForMeal() || findStorageFoodTarget(world) == null)
				startEatingBestInventoryFood();
		}
		else if (fetchResult == SettlerEntity.StorageFetchResult.TARGET_MISSING || fetchResult == SettlerEntity.StorageFetchResult.TRANSFER_FAILED)
		{
			storageTarget = null;
		}
	}

	@Override
	public void stop()
	{
		clearEatingState(shouldKeepEating());
		storageTarget = null;
		if (!settler.isLingeringAfterStorageInteraction())
			settler.clearStorageInteractionState();
	}

	private boolean hasInventoryFood()
	{
		return findBestFoodSlot(settler.getInventory()) >= 0;
	}

	private boolean hasEnoughInventoryFoodForMeal()
	{
		return canReachMealTarget(getInventoryFoodCounts(), Map.of());
	}

	private boolean startEatingBestInventoryFood()
	{
		int slot = findBestFoodSlot(settler.getInventory());
		if (slot < 0)
			return false;

		ItemStack stack = settler.getInventory().getStack(slot);
		ItemStack displayStack = stack.copy();
		displayStack.setCount(1);
		eatingSlot = slot;
		eatingTicksRemaining = Math.max(1, stack.getMaxUseTime(settler));
		settler.beginEatingFoodDisplay(displayStack);
		settler.getNavigation().stop();
		playEatingEffects((ServerWorld) settler.getWorld());
		return true;
	}

	private boolean resumeEatingDisplayedFood()
	{
		int slot = findBestFoodSlot(settler.getInventory());
		if (slot < 0)
		{
			clearEatingState(false);
			return false;
		}

		ItemStack stack = settler.getInventory().getStack(slot);
		eatingSlot = slot;
		eatingTicksRemaining = Math.max(1, stack.getMaxUseTime(settler));
		settler.getNavigation().stop();
		playEatingEffects((ServerWorld) settler.getWorld());
		return true;
	}

	private void tickEating(ServerWorld world)
	{
		settler.getNavigation().stop();
		eatingTicksRemaining--;
		if (eatingTicksRemaining > 0)
		{
			if (eatingTicksRemaining % EATING_SOUND_INTERVAL_TICKS == 0)
				playEatingEffects(world);
			return;
		}

		finishEating();
	}

	private void finishEating()
	{
		if (eatingSlot >= 0)
		{
			ItemStack stack = settler.getInventory().getStack(eatingSlot);
			if (isFittingFood(stack))
			{
				settler.restoreSettlerHunger(getFoodRestoreAmount(stack));
				stack.decrement(1);
				if (stack.isEmpty())
					settler.getInventory().setStack(eatingSlot, ItemStack.EMPTY);

				settler.syncInventory();
				settler.markDirty();
			}
		}

		clearEatingState(shouldKeepEating());
	}

	private void clearEatingState(boolean continueMeal)
	{
		settler.clearEatingFoodDisplay();
		settler.setContinueEatingMeal(continueMeal);
		eatingSlot = -1;
		eatingTicksRemaining = 0;
	}

	private boolean isEating()
	{
		return eatingTicksRemaining > 0;
	}

	private boolean shouldKeepEating()
	{
		return settler.getSettlerHunger() < HUNGER_EAT_TARGET;
	}

	private void playEatingEffects(ServerWorld world)
	{
		world.playSound(null, settler.getX(), settler.getY(), settler.getZ(), SoundEvents.ENTITY_GENERIC_EAT, SoundCategory.NEUTRAL, 0.8F, 0.8F + settler.getRandom().nextFloat() * 0.4F);
		spawnEatingParticles(world);
	}

	private void spawnEatingParticles(ServerWorld world)
	{
		ItemStack stack = settler.getEquippedStack(EquipmentSlot.MAINHAND);
		if (stack.isEmpty())
			return;

		world.spawnParticles(
			new ItemStackParticleEffect(ParticleTypes.ITEM, stack),
			settler.getX(),
			settler.getEyeY() - 0.15D,
			settler.getZ(),
			EATING_PARTICLE_COUNT,
			0.12D,
			0.08D,
			0.12D,
			0.03D);
	}

	private int findBestFoodSlot(Inventory inventory)
	{
		int missingHunger = MAX_HUNGER - settler.getSettlerHunger();
		int bestSlot = -1;
		int bestRestore = -1;

		for (int slot = 0; slot < inventory.size(); slot++)
		{
			ItemStack stack = inventory.getStack(slot);
			if (!isFittingFood(stack, missingHunger))
				continue;

			int restore = getFoodRestoreAmount(stack);
			if (restore > bestRestore)
			{
				bestSlot = slot;
				bestRestore = restore;
			}
		}

		return bestSlot;
	}

	private SettlerEntity.StorageItemsTarget findStorageFoodTarget(ServerWorld world)
	{
		List<Structure> storageStructures = settler.getConstructedFoodStorageStructures();

		for (Structure storageStructure : storageStructures)
		{
			for (BlockPos containerPos : settler.getStorageContainerPositions(world, storageStructure))
			{
				Map<Item, Integer> requestedFood = getRequestedFoodFromContainer(world, containerPos);
				if (!requestedFood.isEmpty())
					return new SettlerEntity.StorageItemsTarget(containerPos, requestedFood);
			}
		}

		return null;
	}

	private boolean storageTargetHasFood(ServerWorld world)
	{
		if (storageTarget == null)
			return false;

		return settler.containerHasAnyRequestedItem(world, storageTarget.containerPos, storageTarget.items);
	}

	private Map<Item, Integer> getRequestedFoodFromContainer(ServerWorld world, BlockPos containerPos)
	{
		Map<Item, Integer> inventoryFood = getInventoryFoodCounts();
		Map<Item, Integer> containerFood = getContainerFoodCounts(world, containerPos);
		Map<Item, Integer> requestedFood = new HashMap<>();
		int simulatedHunger = settler.getSettlerHunger();

		while (simulatedHunger < HUNGER_EAT_TARGET)
		{
			Item foodItem = findBestAvailableFood(inventoryFood, containerFood, simulatedHunger);
			if (foodItem == null)
				break;

			int restore = getFoodRestoreAmount(foodItem);
			if (inventoryFood.getOrDefault(foodItem, 0) > 0)
			{
				inventoryFood.put(foodItem, inventoryFood.get(foodItem) - 1);
			}
			else
			{
				containerFood.put(foodItem, containerFood.get(foodItem) - 1);
				requestedFood.merge(foodItem, 1, Integer::sum);
			}

			simulatedHunger += restore;
		}

		return requestedFood;
	}

	private boolean canReachMealTarget(Map<Item, Integer> inventoryFood, Map<Item, Integer> containerFood)
	{
		int simulatedHunger = settler.getSettlerHunger();
		Map<Item, Integer> simulatedInventoryFood = new HashMap<>(inventoryFood);
		Map<Item, Integer> simulatedContainerFood = new HashMap<>(containerFood);

		while (simulatedHunger < HUNGER_EAT_TARGET)
		{
			Item foodItem = findBestAvailableFood(simulatedInventoryFood, simulatedContainerFood, simulatedHunger);
			if (foodItem == null)
				return false;

			if (simulatedInventoryFood.getOrDefault(foodItem, 0) > 0)
				simulatedInventoryFood.put(foodItem, simulatedInventoryFood.get(foodItem) - 1);
			else
				simulatedContainerFood.put(foodItem, simulatedContainerFood.get(foodItem) - 1);

			simulatedHunger += getFoodRestoreAmount(foodItem);
		}

		return true;
	}

	private Item findBestAvailableFood(Map<Item, Integer> inventoryFood, Map<Item, Integer> containerFood, int hunger)
	{
		Item bestItem = null;
		int bestRestore = -1;
		int missingHunger = MAX_HUNGER - hunger;

		for (Map.Entry<Item, Integer> entry : inventoryFood.entrySet())
		{
			if (entry.getValue() <= 0)
				continue;

			int restore = getFoodRestoreAmount(entry.getKey());
			if (restore > bestRestore && restore <= missingHunger)
			{
				bestItem = entry.getKey();
				bestRestore = restore;
			}
		}

		for (Map.Entry<Item, Integer> entry : containerFood.entrySet())
		{
			if (entry.getValue() <= 0)
				continue;

			int restore = getFoodRestoreAmount(entry.getKey());
			if (restore > bestRestore && restore <= missingHunger)
			{
				bestItem = entry.getKey();
				bestRestore = restore;
			}
		}

		return bestItem;
	}

	private Map<Item, Integer> getInventoryFoodCounts()
	{
		Map<Item, Integer> foodCounts = new HashMap<>();
		for (int slot = 0; slot < settler.getInventory().size(); slot++)
			addFoodCount(foodCounts, settler.getInventory().getStack(slot));

		return foodCounts;
	}

	private Map<Item, Integer> getContainerFoodCounts(ServerWorld world, BlockPos containerPos)
	{
		Map<Item, Integer> foodCounts = new HashMap<>();
		BlockEntity blockEntity = world.getBlockEntity(containerPos);
		if (!(blockEntity instanceof Inventory inventory))
			return foodCounts;

		for (int slot = 0; slot < inventory.size(); slot++)
			addFoodCount(foodCounts, inventory.getStack(slot));

		return foodCounts;
	}

	private void addFoodCount(Map<Item, Integer> foodCounts, ItemStack stack)
	{
		if (isFood(stack) && getFoodRestoreAmount(stack) > 0)
			foodCounts.merge(stack.getItem(), stack.getCount(), Integer::sum);
	}

	private boolean isFood(ItemStack stack)
	{
		return !stack.isEmpty() && stack.contains(DataComponentTypes.FOOD);
	}

	private boolean isFittingFood(ItemStack stack)
	{
		return isFittingFood(stack, getMissingHunger());
	}

	private boolean isFittingFood(ItemStack stack, int missingHunger)
	{
		int restore = getFoodRestoreAmount(stack);
		return isFood(stack) && restore > 0 && restore <= missingHunger;
	}

	private int getFoodRestoreAmount(ItemStack stack)
	{
		FoodComponent foodComponent = stack.get(DataComponentTypes.FOOD);
		return foodComponent == null ? 0 : foodComponent.nutrition() * HUNGER_RESTORE_MULTIPLIER;
	}

	private int getFoodRestoreAmount(Item item)
	{
		return getFoodRestoreAmount(item.getDefaultStack());
	}

	private int getMissingHunger()
	{
		return MAX_HUNGER - settler.getSettlerHunger();
	}
}
