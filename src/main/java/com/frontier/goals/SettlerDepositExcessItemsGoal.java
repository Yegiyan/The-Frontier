package com.frontier.goals;

import java.util.EnumSet;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Predicate;

import com.frontier.entities.settler.SettlerEntity;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.item.Item;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

public class SettlerDepositExcessItemsGoal extends Goal
{
	private static final int RETRY_DELAY_TICKS = 200;

	private final SettlerEntity settler;
	private final double speed;
	private final Predicate<Item> managedItem;
	private final Predicate<Item> canKeepItem;
	private final BiPredicate<Item, Item> isBetterItem;
	private final Consumer<SettlerEntity> afterInventoryChanged;

	private BlockPos containerTarget;
	private int nextSearchAge;

	public SettlerDepositExcessItemsGoal(SettlerEntity settler, double speed, Predicate<Item> managedItem, Predicate<Item> canKeepItem, BiPredicate<Item, Item> isBetterItem, Consumer<SettlerEntity> afterInventoryChanged)
	{
		this.settler = settler;
		this.speed = speed;
		this.managedItem = managedItem;
		this.canKeepItem = canKeepItem;
		this.isBetterItem = isBetterItem;
		this.afterInventoryChanged = afterInventoryChanged;
		this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
	}

	@Override
	public boolean canStart()
	{
		if (settler.isMovementPausedForInteraction() || !(settler.getWorld() instanceof ServerWorld world))
			return false;
		if (settler.shouldRestInHome())
			return false;
		if (settler.isLingeringAfterStorageInteraction())
			return true;
		if (settler.age < nextSearchAge || !settler.hasExcessInventoryItem(managedItem, canKeepItem, isBetterItem))
			return false;

		containerTarget = settler.findOwnedHouseContainerClosestToClaimedBed(world);
		if (containerTarget == null)
		{
			nextSearchAge = settler.age + RETRY_DELAY_TICKS;
			return false;
		}

		return true;
	}

	@Override
	public boolean shouldContinue()
	{
		if (settler.isMovementPausedForInteraction() || !(settler.getWorld() instanceof ServerWorld))
			return false;
		if (settler.shouldRestInHome())
			return false;

		return settler.isLingeringAfterStorageInteraction()
			|| (containerTarget != null && settler.hasExcessInventoryItem(managedItem, canKeepItem, isBetterItem));
	}

	@Override
	public boolean canStop()
	{
		return !settler.isLingeringAfterStorageInteraction();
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

		SettlerEntity.StorageFetchResult depositResult = settler.tickDepositExcessInventoryItems(world, containerTarget, managedItem, canKeepItem, isBetterItem, speed);
		if (depositResult == SettlerEntity.StorageFetchResult.TRANSFERRED)
		{
			if (afterInventoryChanged != null)
				afterInventoryChanged.accept(settler);
			containerTarget = null;
		}
		else if (depositResult == SettlerEntity.StorageFetchResult.TARGET_MISSING || depositResult == SettlerEntity.StorageFetchResult.TRANSFER_FAILED)
		{
			containerTarget = null;
			nextSearchAge = settler.age + RETRY_DELAY_TICKS;
		}
	}

	@Override
	public void stop()
	{
		containerTarget = null;
		if (!settler.isLingeringAfterStorageInteraction())
			settler.clearStorageInteractionState();
	}
}
