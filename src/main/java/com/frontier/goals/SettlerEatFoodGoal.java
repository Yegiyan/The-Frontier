package com.frontier.goals;

import java.util.EnumSet;
import java.util.List;

import com.frontier.entities.settler.SettlerEntity;
import com.frontier.structures.Structure;

import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.FoodComponent;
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
	public static final int HUNGER_EAT_THRESHOLD = 80;
	public static final int HUNGER_ALERT_THRESHOLD = 20;

	private static final int HUNGER_RESTORE_MULTIPLIER = 5;
	private static final int MAX_HUNGER = 100;
	private static final int EATING_SOUND_INTERVAL_TICKS = 4;
	private static final int EATING_PARTICLE_COUNT = 6;

	private final SettlerEntity settler;
	private final double speed;
	private SettlerEntity.StorageItemTarget storageTarget;
	private ItemStack previousMainHandStack = ItemStack.EMPTY;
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
		if (settler.isMovementPausedForInteraction() || !(settler.getWorld() instanceof ServerWorld world) || !settler.isHungry())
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
		if (settler.isMovementPausedForInteraction() || !(settler.getWorld() instanceof ServerWorld world) || !settler.isHungry())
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

		if (startEatingBestInventoryFood())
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
			return;

		SettlerEntity.StorageFetchResult fetchResult = settler.tickStorageItemFetch(world, storageTarget, speed);
		if (fetchResult == SettlerEntity.StorageFetchResult.TRANSFERRED)
		{
			storageTarget = null;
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
		clearEatingState();
		storageTarget = null;
		if (!settler.isLingeringAfterStorageInteraction())
			settler.clearStorageInteractionState();
	}

	private boolean hasInventoryFood()
	{
		for (int slot = 0; slot < settler.getInventory().size(); slot++)
		{
			if (isFood(settler.getInventory().getStack(slot)))
				return true;
		}

		return false;
	}

	private boolean startEatingBestInventoryFood()
	{
		int slot = findBestFoodSlot(settler.getInventory());
		if (slot < 0)
			return false;

		ItemStack stack = settler.getInventory().getStack(slot);
		ItemStack displayStack = stack.copy();
		displayStack.setCount(1);
		previousMainHandStack = settler.getEquippedStack(EquipmentSlot.MAINHAND).copy();
		eatingSlot = slot;
		eatingTicksRemaining = Math.max(1, stack.getMaxUseTime());
		settler.setEatingFood(true);
		settler.equipStack(EquipmentSlot.MAINHAND, displayStack);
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
			if (isFood(stack))
			{
				settler.restoreSettlerHunger(getFoodRestoreAmount(stack));
				stack.decrement(1);
				if (stack.isEmpty())
					settler.getInventory().setStack(eatingSlot, ItemStack.EMPTY);

				settler.syncInventory();
				settler.markDirty();
			}
		}

		clearEatingState();
	}

	private void clearEatingState()
	{
		if (settler.isEatingFood())
			settler.equipStack(EquipmentSlot.MAINHAND, previousMainHandStack.copy());

		settler.setEatingFood(false);
		previousMainHandStack = ItemStack.EMPTY;
		eatingSlot = -1;
		eatingTicksRemaining = 0;
	}

	private boolean isEating()
	{
		return eatingTicksRemaining > 0;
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
		int fillingSlot = -1;
		int fillingRestore = Integer.MAX_VALUE;
		int largestSlot = -1;
		int largestRestore = -1;

		for (int slot = 0; slot < inventory.size(); slot++)
		{
			ItemStack stack = inventory.getStack(slot);
			if (!isFood(stack))
				continue;

			int restore = getFoodRestoreAmount(stack);
			if (restore >= missingHunger && restore < fillingRestore)
			{
				fillingSlot = slot;
				fillingRestore = restore;
			}

			if (restore > largestRestore)
			{
				largestSlot = slot;
				largestRestore = restore;
			}
		}

		return fillingSlot >= 0 ? fillingSlot : largestSlot;
	}

	private SettlerEntity.StorageItemTarget findStorageFoodTarget(ServerWorld world)
	{
		List<Structure> storageStructures = settler.getConstructedFoodStorageStructures();
		for (Structure storageStructure : storageStructures)
		{
			SettlerEntity.StorageItemTarget target = findBestFoodTargetInStructure(world, storageStructure);
			if (target != null)
				return target;
		}

		return null;
	}

	private SettlerEntity.StorageItemTarget findBestFoodTargetInStructure(ServerWorld world, Structure storageStructure)
	{
		SettlerEntity.StorageItemTarget bestTarget = null;
		int bestRestore = -1;
		int missingHunger = MAX_HUNGER - settler.getSettlerHunger();
		boolean bestFillsMissing = false;

		for (BlockPos containerPos : settler.getStorageContainerPositions(world, storageStructure))
		{
			BlockEntity blockEntity = world.getBlockEntity(containerPos);
			if (!(blockEntity instanceof Inventory inventory))
				continue;

			for (int slot = 0; slot < inventory.size(); slot++)
			{
				ItemStack stack = inventory.getStack(slot);
				if (!isFood(stack))
					continue;

				int restore = getFoodRestoreAmount(stack);
				boolean fillsMissing = restore >= missingHunger;
				if (bestTarget == null || isBetterFoodChoice(restore, fillsMissing, bestRestore, bestFillsMissing))
				{
					bestTarget = new SettlerEntity.StorageItemTarget(containerPos, stack.getItem());
					bestRestore = restore;
					bestFillsMissing = fillsMissing;
				}
			}
		}

		return bestTarget;
	}

	private boolean isBetterFoodChoice(int restore, boolean fillsMissing, int bestRestore, boolean bestFillsMissing)
	{
		if (fillsMissing)
			return !bestFillsMissing || restore < bestRestore;

		return !bestFillsMissing && restore > bestRestore;
	}

	private boolean storageTargetHasFood(ServerWorld world)
	{
		if (storageTarget == null)
			return false;

		BlockEntity blockEntity = world.getBlockEntity(storageTarget.containerPos);
		if (!(blockEntity instanceof Inventory inventory))
			return false;

		for (int slot = 0; slot < inventory.size(); slot++)
		{
			ItemStack stack = inventory.getStack(slot);
			if (!stack.isEmpty() && stack.getItem() == storageTarget.item && isFood(stack))
				return true;
		}

		return false;
	}

	private boolean isFood(ItemStack stack)
	{
		return !stack.isEmpty() && stack.isFood();
	}

	private int getFoodRestoreAmount(ItemStack stack)
	{
		Item item = stack.getItem();
		FoodComponent foodComponent = item.getFoodComponent();
		return foodComponent == null ? 0 : foodComponent.getHunger() * HUNGER_RESTORE_MULTIPLIER;
	}
}
