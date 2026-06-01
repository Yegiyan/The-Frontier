package com.frontier.goals;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.frontier.entities.settler.SettlerEntity;
import com.frontier.entities.util.SettlerCraftingRequest;
import com.frontier.entities.util.SettlerDoorHandler;
import com.frontier.structures.Structure;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.inventory.CraftingInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.CraftingRecipe;
import net.minecraft.recipe.Ingredient;
import net.minecraft.recipe.RecipeEntry;
import net.minecraft.recipe.RecipeType;
import net.minecraft.recipe.ShapedRecipe;
import net.minecraft.recipe.ShapelessRecipe;
import net.minecraft.recipe.input.CraftingRecipeInput;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;

public class SettlerCraftingGoal extends Goal
{
	private static final int WORK_SEARCH_INTERVAL_TICKS = 20;
	private static final int WORK_REPLAN_INTERVAL_TICKS = 20;
	private static final int WORKSTATION_REPATH_TICKS = 20;
	private static final int CRAFTING_LINGER_TICKS = 40;
	private static final int TARGET_STUCK_TIMEOUT_TICKS = 100;
	private static final double WORKSTATION_DISTANCE_SQUARED = 9.0D;

	private final SettlerEntity settler;
	private final SettlerCraftingRequest request;
	private final double speed;
	private final SettlerDoorHandler doorHandler;

	private SettlerEntity.StorageItemTarget outputTarget;
	private SettlerEntity.StorageItemsTarget ingredientTarget;
	private CraftingPlan craftingPlan;
	private BlockPos workstationPos;
	private BlockPos workstationApproachPos;
	private int nextWorkSearchAge;
	private int workstationRepathCooldown;
	private int craftingLingerUntilAge;
	private BlockPos trackedMoveTarget;
	private int trackedMoveTargetStartAge;
	private int trackedMoveTargetLastProgressAge;
	private double trackedMoveTargetBestDistanceSquared;

	public SettlerCraftingGoal(SettlerEntity settler, SettlerCraftingRequest request, double speed)
	{
		this.settler = settler;
		this.request = request;
		this.speed = speed;
		this.doorHandler = new SettlerDoorHandler(settler);
		this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
	}

	public static boolean hasAvailableWork(SettlerEntity settler, SettlerCraftingRequest request, ServerWorld world)
	{
		if (request.isSatisfied(settler))
			return false;

		List<Structure> storageStructures = request.getStorageStructures(settler);
		if (settler.findStorageItemTarget(world, storageStructures, request.getOutputCandidatesBestToWorst(), item -> request.canUseOutput(settler, item)) != null)
			return true;

		return createCraftingPlan(settler, request, world, storageStructures) != null;
	}

	@Override
	public boolean canStart()
	{
		if (settler.isMovementPausedForInteraction() || !(settler.getWorld() instanceof ServerWorld world))
			return false;

		if (request.isSatisfied(settler))
			return false;

		if (settler.isLingeringAfterStorageInteraction())
			return true;

		if (hasWorkTarget(world))
			return true;

		if (settler.age < nextWorkSearchAge)
			return false;

		nextWorkSearchAge = settler.age + WORK_SEARCH_INTERVAL_TICKS;
		findWorkTarget(world);
		return hasWorkTarget(world);
	}

	@Override
	public boolean shouldContinue()
	{
		if (settler.isMovementPausedForInteraction() || !(settler.getWorld() instanceof ServerWorld world))
			return false;

		if (settler.isLingeringAfterStorageInteraction())
			return true;

		if (request.isSatisfied(settler))
			return false;

		return hasWorkTarget(world);
	}

	@Override
	public boolean canStop()
	{
		return !settler.isLingeringAfterStorageInteraction() && !isLingeringAtWorkstation();
	}

	@Override
	public void start()
	{
		settler.resetStorageInteractionPathing();
		workstationRepathCooldown = 0;
	}

	@Override
	public void tick()
	{
		if (!(settler.getWorld() instanceof ServerWorld world))
			return;

		if (request.isSatisfied(settler))
		{
			clearWorkTarget();
			return;
		}

		if (settler.isLingeringAfterStorageInteraction())
		{
			settler.getNavigation().stop();
			return;
		}

		if (tickOutputFetch(world))
			return;

		if (craftingPlan == null)
		{
			if (settler.age >= nextWorkSearchAge)
			{
				nextWorkSearchAge = settler.age + WORK_REPLAN_INTERVAL_TICKS;
				findWorkTarget(world);
			}
			return;
		}

		if (tickIngredientFetch(world))
			return;

		tickCrafting(world);
	}

	@Override
	public void stop()
	{
		clearWorkTarget();
		doorHandler.stop();
		settler.getNavigation().stop();
	}

	private boolean hasWorkTarget(ServerWorld world)
	{
		if (outputTarget != null && settler.containerHasItem(world, outputTarget.containerPos, outputTarget.item))
			return true;

		return craftingPlan != null && workstationPos != null && world.getBlockState(workstationPos).isOf(request.getWorkstationBlock());
	}

	private void findWorkTarget(ServerWorld world)
	{
		clearWorkTarget();
		List<Structure> storageStructures = request.getStorageStructures(settler);
		outputTarget = settler.findStorageItemTarget(world, storageStructures, request.getOutputCandidatesBestToWorst(), item -> request.canUseOutput(settler, item));
		if (outputTarget != null)
		{
			settler.resetStorageInteractionPathing();
			return;
		}

		craftingPlan = createCraftingPlan(settler, request, world, storageStructures);
		if (craftingPlan != null)
		{
			workstationPos = craftingPlan.workstationPos;
			workstationApproachPos = craftingPlan.workstationApproachPos;
		}
	}

	private boolean tickOutputFetch(ServerWorld world)
	{
		if (outputTarget == null)
			return false;

		if (request.tryTransferOutputFromStorage(settler, world, outputTarget.containerPos, outputTarget.item))
		{
			request.afterInventoryChanged(settler);
			clearWorkTarget();
			return true;
		}

		SettlerEntity.StorageFetchResult fetchResult = settler.tickStorageItemFetch(world, outputTarget, speed);
		if (fetchResult == SettlerEntity.StorageFetchResult.TRANSFERRED)
		{
			request.afterInventoryChanged(settler);
			clearWorkTarget();
			return true;
		}

		if (fetchResult == SettlerEntity.StorageFetchResult.TARGET_MISSING || fetchResult == SettlerEntity.StorageFetchResult.TRANSFER_FAILED)
		{
			findWorkTarget(world);
			return true;
		}

		if (fetchResult == SettlerEntity.StorageFetchResult.MOVING && isMovementTargetStuck(outputTarget.containerPos))
		{
			clearWorkTarget();
			nextWorkSearchAge = settler.age;
			return true;
		}

		return fetchResult == SettlerEntity.StorageFetchResult.MOVING || fetchResult == SettlerEntity.StorageFetchResult.LINGERING;
	}

	private boolean tickIngredientFetch(ServerWorld world)
	{
		Map<Item, Integer> missingItems = getMissingInventoryIngredients();
		if (missingItems.isEmpty())
		{
			ingredientTarget = null;
			return false;
		}

		if (ingredientTarget == null || !settler.containerHasAnyRequestedItem(world, ingredientTarget.containerPos, missingItems))
		{
			ingredientTarget = findIngredientTarget(world, missingItems);
			if (ingredientTarget == null)
			{
				clearWorkTarget();
				nextWorkSearchAge = settler.age + WORK_REPLAN_INTERVAL_TICKS;
				return true;
			}
			settler.resetStorageInteractionPathing();
		}

		SettlerEntity.StorageFetchResult fetchResult = settler.tickStorageItemsFetch(world, ingredientTarget, speed);
		if (fetchResult == SettlerEntity.StorageFetchResult.TRANSFERRED)
		{
			request.afterInventoryChanged(settler);
			ingredientTarget = null;
			return true;
		}

		if (fetchResult == SettlerEntity.StorageFetchResult.TARGET_MISSING || fetchResult == SettlerEntity.StorageFetchResult.TRANSFER_FAILED)
		{
			ingredientTarget = null;
			return true;
		}

		if (fetchResult == SettlerEntity.StorageFetchResult.MOVING && isMovementTargetStuck(ingredientTarget.containerPos))
		{
			ingredientTarget = null;
			nextWorkSearchAge = settler.age;
			return true;
		}

		return fetchResult == SettlerEntity.StorageFetchResult.MOVING || fetchResult == SettlerEntity.StorageFetchResult.LINGERING;
	}

	private void tickCrafting(ServerWorld world)
	{
		if (workstationPos == null || !world.getBlockState(workstationPos).isOf(request.getWorkstationBlock()))
		{
			clearWorkTarget();
			return;
		}

		settler.getLookControl().lookAt(workstationPos.getX() + 0.5D, workstationPos.getY() + 0.5D, workstationPos.getZ() + 0.5D);
		if (!isAtWorkstation())
		{
			if (!moveToWorkstation())
			{
				clearWorkTarget();
				nextWorkSearchAge = settler.age;
			}
			return;
		}

		settler.getNavigation().stop();
		if (!hasStartedCraftingLinger())
		{
			startCraftingLinger();
			return;
		}

		if (isLingeringAtWorkstation())
			return;

		if (performCraft(world))
		{
			request.afterInventoryChanged(settler);
			clearWorkTarget();
			return;
		}

		clearWorkTarget();
		nextWorkSearchAge = settler.age;
	}

	private SettlerEntity.StorageItemsTarget findIngredientTarget(ServerWorld world, Map<Item, Integer> missingItems)
	{
		for (Structure storageStructure : request.getStorageStructures(settler))
		{
			for (BlockPos containerPos : settler.getStorageContainerPositions(world, storageStructure))
			{
				Map<Item, Integer> containedItems = getContainedRequestedItems(world, containerPos, missingItems);
				if (!containedItems.isEmpty())
					return new SettlerEntity.StorageItemsTarget(containerPos, containedItems);
			}
		}

		return null;
	}

	private Map<Item, Integer> getContainedRequestedItems(ServerWorld world, BlockPos containerPos, Map<Item, Integer> missingItems)
	{
		Map<Item, Integer> containedItems = new HashMap<>();
		if (!(world.getBlockEntity(containerPos) instanceof net.minecraft.inventory.Inventory inventory))
			return containedItems;

		for (int slot = 0; slot < inventory.size(); slot++)
		{
			ItemStack stack = inventory.getStack(slot);
			int missingCount = missingItems.getOrDefault(stack.getItem(), 0);
			if (!stack.isEmpty() && missingCount > 0)
				containedItems.put(stack.getItem(), Math.min(missingCount, containedItems.getOrDefault(stack.getItem(), 0) + stack.getCount()));
		}

		return containedItems;
	}

	private Map<Item, Integer> getMissingInventoryIngredients()
	{
		Map<Item, Integer> missingItems = new HashMap<>();
		Map<Item, Integer> inventoryCounts = getInventoryCounts();
		for (Map.Entry<Item, Integer> entry : craftingPlan.requiredItems.entrySet())
		{
			if (inventoryCounts.getOrDefault(entry.getKey(), 0) < entry.getValue())
				missingItems.put(entry.getKey(), entry.getValue() - inventoryCounts.getOrDefault(entry.getKey(), 0));
		}

		return missingItems;
	}

	private boolean isAtWorkstation()
	{
		return workstationPos != null
			&& settler.getPos().squaredDistanceTo(workstationPos.getX() + 0.5D, workstationPos.getY() + 0.5D, workstationPos.getZ() + 0.5D) <= WORKSTATION_DISTANCE_SQUARED;
	}

	private boolean hasStartedCraftingLinger()
	{
		return craftingLingerUntilAge > 0;
	}

	private boolean isLingeringAtWorkstation()
	{
		return craftingLingerUntilAge > settler.age;
	}

	private void startCraftingLinger()
	{
		craftingLingerUntilAge = settler.age + CRAFTING_LINGER_TICKS;
		settler.getNavigation().stop();
	}

	private boolean moveToWorkstation()
	{
		BlockPos moveTarget = workstationApproachPos != null ? workstationApproachPos : workstationPos;
		if (isMovementTargetStuck(moveTarget))
			return false;

		doorHandler.tick(moveTarget, speed);
		if (workstationRepathCooldown > 0 && !settler.getNavigation().isIdle())
		{
			workstationRepathCooldown--;
			return true;
		}

		boolean moving = settler.getNavigation().startMovingTo(moveTarget.getX() + 0.5D, moveTarget.getY(), moveTarget.getZ() + 0.5D, speed);
		workstationRepathCooldown = WORKSTATION_REPATH_TICKS;
		return moving;
	}

	private boolean performCraft(ServerWorld world)
	{
		if (!hasRequiredIngredientsInInventory())
			return false;

		CraftingRecipeInput recipeInput = craftingPlan.createInput();
		ItemStack outputStack = craftingPlan.recipe.craft(recipeInput, world.getRegistryManager());
		if (outputStack.isEmpty())
			return false;

		List<ItemStack> additions = new ArrayList<>();
		DefaultedList<ItemStack> remainders = craftingPlan.recipe.getRemainder(recipeInput);
		for (ItemStack remainder : remainders)
		{
			if (!remainder.isEmpty())
				additions.add(remainder.copy());
		}
		additions.add(outputStack.copy());

		if (!canApplyCraftResult(additions))
			return false;

		for (ItemStack ingredientStack : craftingPlan.gridStacks)
		{
			if (!ingredientStack.isEmpty() && !removeOneInventoryItem(ingredientStack.getItem()))
				return false;
		}

		for (ItemStack addition : additions)
		{
			ItemStack remainder = settler.getInventory().addStack(addition.copy());
			if (!remainder.isEmpty())
				return false;
		}

		settler.triggerWorkSwing();
		settler.syncInventory();
		settler.markDirty();
		return true;
	}

	private boolean hasRequiredIngredientsInInventory()
	{
		Map<Item, Integer> inventoryCounts = getInventoryCounts();
		for (Map.Entry<Item, Integer> entry : craftingPlan.requiredItems.entrySet())
		{
			if (inventoryCounts.getOrDefault(entry.getKey(), 0) < entry.getValue())
				return false;
		}

		return true;
	}

	private boolean canApplyCraftResult(List<ItemStack> additions)
	{
		List<ItemStack> simulatedInventory = copyInventoryStacks();
		for (ItemStack ingredientStack : craftingPlan.gridStacks)
		{
			if (!ingredientStack.isEmpty() && !removeOneFromStacks(simulatedInventory, ingredientStack.getItem()))
				return false;
		}

		for (ItemStack addition : additions)
		{
			if (!insertIntoStacks(simulatedInventory, addition.copy()))
				return false;
		}

		return true;
	}

	private boolean removeOneInventoryItem(Item item)
	{
		for (int slot = 0; slot < settler.getInventory().size(); slot++)
		{
			ItemStack stack = settler.getInventory().getStack(slot);
			if (stack.isEmpty() || stack.getItem() != item)
				continue;

			stack.decrement(1);
			if (stack.isEmpty())
				settler.getInventory().setStack(slot, ItemStack.EMPTY);
			return true;
		}

		return false;
	}

	private Map<Item, Integer> getInventoryCounts()
	{
		Map<Item, Integer> counts = new HashMap<>();
		for (int slot = 0; slot < settler.getInventory().size(); slot++)
		{
			ItemStack stack = settler.getInventory().getStack(slot);
			if (!stack.isEmpty())
				counts.merge(stack.getItem(), stack.getCount(), Integer::sum);
		}
		return counts;
	}

	private List<ItemStack> copyInventoryStacks()
	{
		List<ItemStack> stacks = new ArrayList<>();
		for (int slot = 0; slot < settler.getInventory().size(); slot++)
			stacks.add(settler.getInventory().getStack(slot).copy());
		return stacks;
	}

	private void clearWorkTarget()
	{
		outputTarget = null;
		ingredientTarget = null;
		craftingPlan = null;
		workstationPos = null;
		workstationApproachPos = null;
		workstationRepathCooldown = 0;
		craftingLingerUntilAge = 0;
		trackedMoveTarget = null;
		settler.clearStorageInteractionState();
		doorHandler.stop();
	}

	private boolean isMovementTargetStuck(BlockPos targetPos)
	{
		if (targetPos == null)
			return false;

		if (!targetPos.equals(trackedMoveTarget))
		{
			trackedMoveTarget = targetPos.toImmutable();
			trackedMoveTargetStartAge = settler.age;
			trackedMoveTargetLastProgressAge = settler.age;
			trackedMoveTargetBestDistanceSquared = getSquaredDistanceToTarget(targetPos);
			return false;
		}

		double distanceSquared = getSquaredDistanceToTarget(targetPos);
		if (distanceSquared < trackedMoveTargetBestDistanceSquared - 0.25D)
		{
			trackedMoveTargetBestDistanceSquared = distanceSquared;
			trackedMoveTargetLastProgressAge = settler.age;
			return false;
		}

		return settler.age - trackedMoveTargetLastProgressAge >= TARGET_STUCK_TIMEOUT_TICKS
			|| settler.getNavigation().isIdle() && settler.age - trackedMoveTargetStartAge >= TARGET_STUCK_TIMEOUT_TICKS;
	}

	private double getSquaredDistanceToTarget(BlockPos targetPos)
	{
		return settler.getPos().squaredDistanceTo(targetPos.getX() + 0.5D, targetPos.getY() + 0.5D, targetPos.getZ() + 0.5D);
	}

	private static CraftingPlan createCraftingPlan(SettlerEntity settler, SettlerCraftingRequest request, ServerWorld world, List<Structure> storageStructures)
	{
		WorkstationTarget workstationTarget = findNearestWorkstation(settler, request, world, storageStructures);
		if (workstationTarget == null)
			return null;

		Map<Item, Integer> availableCounts = getAvailableCounts(settler, world, storageStructures);
		for (Item outputCandidate : request.getOutputCandidatesBestToWorst())
		{
			if (!request.canUseOutput(settler, outputCandidate))
				continue;

			for (RecipeEntry<CraftingRecipe> recipeEntry : world.getRecipeManager().listAllOfType(RecipeType.CRAFTING))
			{
				CraftingRecipe recipe = recipeEntry.value();
				ItemStack outputStack = recipe.getResult(world.getRegistryManager());
				if (outputStack.isEmpty() || outputStack.getItem() != outputCandidate || !recipe.fits(3, 3))
					continue;

				CraftingPlan plan = createPlanForRecipe(recipe, availableCounts, workstationTarget);
				if (plan != null)
					return plan;
			}
		}

		return null;
	}

	private static CraftingPlan createPlanForRecipe(CraftingRecipe recipe, Map<Item, Integer> availableCounts, WorkstationTarget workstationTarget)
	{
		if (recipe instanceof ShapedRecipe shapedRecipe)
			return createShapedPlan(shapedRecipe, availableCounts, workstationTarget);

		if (recipe instanceof ShapelessRecipe)
			return createShapelessPlan(recipe, availableCounts, workstationTarget);

		return null;
	}

	private static CraftingPlan createShapedPlan(ShapedRecipe recipe, Map<Item, Integer> availableCounts, WorkstationTarget workstationTarget)
	{
		Map<Item, Integer> remainingCounts = new HashMap<>(availableCounts);
		DefaultedList<ItemStack> gridStacks = DefaultedList.ofSize(9, ItemStack.EMPTY);
		DefaultedList<Ingredient> ingredients = recipe.getIngredients();

		for (int y = 0; y < recipe.getHeight(); y++)
		{
			for (int x = 0; x < recipe.getWidth(); x++)
			{
				Ingredient ingredient = ingredients.get(x + y * recipe.getWidth());
				Item item = chooseIngredientItem(ingredient, remainingCounts);
				if (item == null && !ingredient.isEmpty())
					return null;
				if (item == null)
					continue;

				gridStacks.set(x + y * 3, new ItemStack(item));
				remainingCounts.put(item, remainingCounts.get(item) - 1);
			}
		}

		return new CraftingPlan(recipe, gridStacks, workstationTarget);
	}

	private static CraftingPlan createShapelessPlan(CraftingRecipe recipe, Map<Item, Integer> availableCounts, WorkstationTarget workstationTarget)
	{
		Map<Item, Integer> remainingCounts = new HashMap<>(availableCounts);
		DefaultedList<ItemStack> gridStacks = DefaultedList.ofSize(9, ItemStack.EMPTY);
		int slot = 0;

		for (Ingredient ingredient : recipe.getIngredients())
		{
			Item item = chooseIngredientItem(ingredient, remainingCounts);
			if (item == null)
				return null;

			gridStacks.set(slot++, new ItemStack(item));
			remainingCounts.put(item, remainingCounts.get(item) - 1);
		}

		return new CraftingPlan(recipe, gridStacks, workstationTarget);
	}

	private static Item chooseIngredientItem(Ingredient ingredient, Map<Item, Integer> remainingCounts)
	{
		if (ingredient.isEmpty())
			return null;

		for (ItemStack matchingStack : ingredient.getMatchingStacks())
		{
			Item item = matchingStack.getItem();
			if (remainingCounts.getOrDefault(item, 0) > 0)
				return item;
		}

		return null;
	}

	private static WorkstationTarget findNearestWorkstation(SettlerEntity settler, SettlerCraftingRequest request, ServerWorld world, List<Structure> storageStructures)
	{
		WorkstationTarget nearestTarget = null;
		double nearestDistance = Double.MAX_VALUE;

		for (BlockPos pos : settler.findStructureBlockPositions(world, storageStructures, request.getWorkstationBlock()))
		{
			double distance = settler.getPos().squaredDistanceTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
			if (distance >= nearestDistance)
				continue;

			BlockPos approachPos = findWorkstationApproachPos(settler, world, pos);
			if (approachPos == null)
				continue;

			nearestTarget = new WorkstationTarget(pos, approachPos);
			nearestDistance = distance;
		}

		return nearestTarget;
	}

	private static BlockPos findWorkstationApproachPos(SettlerEntity settler, ServerWorld world, BlockPos workstationPos)
	{
		if (settler.getPos().squaredDistanceTo(workstationPos.getX() + 0.5D, workstationPos.getY(), workstationPos.getZ() + 0.5D) <= WORKSTATION_DISTANCE_SQUARED)
			return settler.getBlockPos();

		int[][] offsets = new int[][]
		{
			{ 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 },
			{ 1, 1 }, { 1, -1 }, { -1, 1 }, { -1, -1 }
		};

		for (int[] offset : offsets)
		{
			BlockPos candidate = workstationPos.add(offset[0], 0, offset[1]);
			if (!isStandable(world, candidate))
				continue;

			Path path = settler.getNavigation().findPathTo(candidate, 0);
			if (settler.isCompletePath(path))
				return candidate;
		}

		return null;
	}

	private static boolean isStandable(ServerWorld world, BlockPos pos)
	{
		return world.getBlockState(pos.down()).isSolidBlock(world, pos.down())
			&& world.getBlockState(pos).getCollisionShape(world, pos).isEmpty()
			&& world.getBlockState(pos.up()).getCollisionShape(world, pos.up()).isEmpty();
	}

	private static Map<Item, Integer> getAvailableCounts(SettlerEntity settler, ServerWorld world, List<Structure> storageStructures)
	{
		Map<Item, Integer> counts = new HashMap<>();
		for (int slot = 0; slot < settler.getInventory().size(); slot++)
		{
			ItemStack stack = settler.getInventory().getStack(slot);
			if (!stack.isEmpty())
				counts.merge(stack.getItem(), stack.getCount(), Integer::sum);
		}

		for (Structure storageStructure : storageStructures)
		{
			for (BlockPos containerPos : settler.getStorageContainerPositions(world, storageStructure))
			{
				if (!(world.getBlockEntity(containerPos) instanceof net.minecraft.inventory.Inventory inventory))
					continue;

				for (int slot = 0; slot < inventory.size(); slot++)
				{
					ItemStack stack = inventory.getStack(slot);
					if (!stack.isEmpty())
						counts.merge(stack.getItem(), stack.getCount(), Integer::sum);
				}
			}
		}

		return counts;
	}

	private static boolean removeOneFromStacks(List<ItemStack> stacks, Item item)
	{
		for (int i = 0; i < stacks.size(); i++)
		{
			ItemStack stack = stacks.get(i);
			if (stack.isEmpty() || stack.getItem() != item)
				continue;

			stack.decrement(1);
			if (stack.isEmpty())
				stacks.set(i, ItemStack.EMPTY);
			return true;
		}

		return false;
	}

	private static boolean insertIntoStacks(List<ItemStack> stacks, ItemStack stackToInsert)
	{
		for (ItemStack stack : stacks)
		{
			if (stackToInsert.isEmpty())
				return true;
			if (stack.isEmpty() || !ItemStack.areItemsAndComponentsEqual(stack, stackToInsert))
				continue;

			int space = stack.getMaxCount() - stack.getCount();
			if (space <= 0)
				continue;

			int moved = Math.min(space, stackToInsert.getCount());
			stack.increment(moved);
			stackToInsert.decrement(moved);
		}

		for (int i = 0; i < stacks.size(); i++)
		{
			if (stackToInsert.isEmpty())
				return true;
			if (!stacks.get(i).isEmpty())
				continue;

			ItemStack insertedStack = stackToInsert.copy();
			insertedStack.setCount(Math.min(insertedStack.getCount(), insertedStack.getMaxCount()));
			stacks.set(i, insertedStack);
			stackToInsert.decrement(insertedStack.getCount());
		}

		return stackToInsert.isEmpty();
	}

	private static class CraftingPlan
	{
		private final CraftingRecipe recipe;
		private final DefaultedList<ItemStack> gridStacks;
		private final Map<Item, Integer> requiredItems;
		private final BlockPos workstationPos;
		private final BlockPos workstationApproachPos;

		private CraftingPlan(CraftingRecipe recipe, DefaultedList<ItemStack> gridStacks, WorkstationTarget workstationTarget)
		{
			this.recipe = recipe;
			this.gridStacks = gridStacks;
			this.requiredItems = new HashMap<>();
			this.workstationPos = workstationTarget.workstationPos;
			this.workstationApproachPos = workstationTarget.approachPos;

			for (ItemStack stack : gridStacks)
			{
				if (!stack.isEmpty())
					requiredItems.merge(stack.getItem(), stack.getCount(), Integer::sum);
			}
		}

		private CraftingRecipeInput createInput()
		{
			CraftingInventory inventory = new CraftingInventory(null, 3, 3, DefaultedList.copyOf(ItemStack.EMPTY, gridStacks.toArray(new ItemStack[0])));
			return inventory.createRecipeInput();
		}
	}

	private static class WorkstationTarget
	{
		private final BlockPos workstationPos;
		private final BlockPos approachPos;

		private WorkstationTarget(BlockPos workstationPos, BlockPos approachPos)
		{
			this.workstationPos = workstationPos;
			this.approachPos = approachPos;
		}
	}
}
