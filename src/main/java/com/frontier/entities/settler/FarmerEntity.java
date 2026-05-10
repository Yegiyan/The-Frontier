package com.frontier.entities.settler;

import java.util.EnumSet;
import java.util.List;

import com.frontier.goals.SelfDefenseGoal;
import com.frontier.structures.Structure;

import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

public class FarmerEntity extends SettlerEntity
{
	private static final TrackedData<Integer> HOE_STATUS = DataTracker.registerData(FarmerEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final int HOE_STATUS_READY = 0;
	private static final int HOE_STATUS_MISSING = 1;
	private static final int HOE_STATUS_TOO_ADVANCED = 2;
	private static final int HOE_CHECK_INTERVAL_TICKS = 20;
	private static final int HOE_STORAGE_SEARCH_INTERVAL_TICKS = 20;
	private static final double HOE_FETCH_SPEED = 0.45D;
	private static final Item[] HOES_BEST_TO_WORST = new Item[]
	{
		Items.NETHERITE_HOE,
		Items.DIAMOND_HOE,
		Items.IRON_HOE,
		Items.GOLDEN_HOE,
		Items.STONE_HOE,
		Items.WOODEN_HOE
	};
	private StorageItemTarget hoeStorageTarget;
	private int nextHoeStorageSearchAge;

	public static final Identifier[] FARMER_TEXTURES_MALE = new Identifier[]
	{
	        new Identifier("frontier", "textures/entity/farmer/farmer_male_0.png"),
	};
	
	public static final Identifier[] FARMER_TEXTURES_FEMALE = new Identifier[]
	{
	        new Identifier("frontier", "textures/entity/farmer/farmer_female_0.png"),
	};

	public FarmerEntity(EntityType<? extends PathAwareEntity> entityType, World world)
	{
		super(entityType, world);
		this.dataTracker.startTracking(HOE_STATUS, HOE_STATUS_MISSING);
	}

	@Override
	protected void initGoals()
	{
		super.initGoals();
		this.goalSelector.add(1, new SelfDefenseGoal(this));
		this.goalSelector.add(2, new FetchUsableHoeGoal());
	}
	
	@Override
	public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason spawnReason, EntityData entityData, NbtCompound entityNbt)
	{
		entityData = super.initialize(world, difficulty, spawnReason, entityData, entityNbt);
		refreshHoeStatus();
	    return entityData;
	}

	@Override
	public Identifier[] getTextures(boolean isMale)
	{
		return isMale ? FARMER_TEXTURES_MALE : FARMER_TEXTURES_FEMALE;
	}

	@Override
	public boolean shouldIdleInTownHall()
	{
		if (!super.shouldIdleInTownHall() || isLingeringAfterStorageInteraction())
			return false;

		if (!needsUsableHoe())
			return true;

		if (!(getWorld() instanceof ServerWorld world))
			return true;

		return !hasHoeStorageTarget(world);
	}

	@Override
	public void mobTick()
	{
		super.mobTick();
		if (!getWorld().isClient)
		{
			pickUpNearbyItems();
			if (this.age % HOE_CHECK_INTERVAL_TICKS == 0)
				refreshHoeStatus();
		}
	}

	private void pickUpNearbyItems()
	{
		List<ItemEntity> items = this.getWorld().getEntitiesByClass(ItemEntity.class, this.getBoundingBox().expand(2.0D, 1.0D, 2.0D), itemEntity -> !itemEntity.cannotPickup());
		for (ItemEntity itemEntity : items)
		{
			ItemStack itemStack = itemEntity.getStack();
			ItemStack remainder = this.getInventory().addStack(itemStack);

			if (remainder.isEmpty())
				itemEntity.discard();
			else
				itemEntity.setStack(remainder);

			syncInventory();
			markDirty();
			refreshHoeStatus();
		}
	}

	private void tickHoeStorageFetch(ServerWorld world)
	{
		if (isLingeringAfterStorageInteraction())
		{
			tickStorageItemFetch(world, hoeStorageTarget, HOE_FETCH_SPEED);
			return;
		}

		if (hasUsableHoe())
		{
			clearHoeStorageTarget();
			return;
		}

		if (hoeStorageTarget == null)
			return;

		StorageFetchResult fetchResult = tickStorageItemFetch(world, hoeStorageTarget, HOE_FETCH_SPEED);
		if (fetchResult == StorageFetchResult.TRANSFERRED)
		{
			refreshHoeStatus();
		}
		else if (fetchResult == StorageFetchResult.TARGET_MISSING || fetchResult == StorageFetchResult.TRANSFER_FAILED)
		{
			findHoeStorageTarget(world);
		}
	}

	private void findHoeStorageTarget(ServerWorld world)
	{
		hoeStorageTarget = null;

		List<Structure> storageStructures = getConstructedSharedAndOwnedStorageStructures();
		hoeStorageTarget = findStorageItemTarget(world, storageStructures, HOES_BEST_TO_WORST, hoeItem -> getHoeRequiredSkill(hoeItem) <= getSettlerSkill());
		if (hoeStorageTarget != null)
			resetStorageInteractionPathing();
	}

	private boolean hasHoeStorageTarget(ServerWorld world)
	{
		if (hoeStorageTarget != null && containerHasItem(world, hoeStorageTarget.containerPos, hoeStorageTarget.item))
			return true;

		if (age < nextHoeStorageSearchAge)
			return false;

		nextHoeStorageSearchAge = age + HOE_STORAGE_SEARCH_INTERVAL_TICKS;
		findHoeStorageTarget(world);
		return hoeStorageTarget != null;
	}

	private void clearHoeStorageTarget()
	{
		hoeStorageTarget = null;
		clearStorageInteractionState();
	}

	@Override
	public void setSettlerSkill(int skill)
	{
		super.setSettlerSkill(skill);
		refreshHoeStatus();
	}

	@Override
	public void setStack(int slot, ItemStack stack)
	{
		super.setStack(slot, stack);
		refreshHoeStatus();
	}

	@Override
	public ItemStack removeStack(int slot, int amount)
	{
		ItemStack removedStack = super.removeStack(slot, amount);
		refreshHoeStatus();
		return removedStack;
	}

	@Override
	public ItemStack removeStack(int slot)
	{
		ItemStack removedStack = super.removeStack(slot);
		refreshHoeStatus();
		return removedStack;
	}

	@Override
	public void setClientInventory(net.minecraft.util.collection.DefaultedList<ItemStack> inventory)
	{
		super.setClientInventory(inventory);
		refreshHoeStatus();
	}

	public boolean hasUsableHoe()
	{
		return getHoeStatus() == HOE_STATUS_READY;
	}

	public boolean needsUsableHoe()
	{
		return getHoeStatus() != HOE_STATUS_READY;
	}

	public String getHoeNeedTooltip()
	{
		return getHoeStatus() == HOE_STATUS_TOO_ADVANCED
			? "Hoe requires higher farming skill"
			: "Needs a hoe";
	}

	public ItemStack getBestUsableHoeStack()
	{
		ItemStack bestHoeStack = ItemStack.EMPTY;
		int bestRequiredSkill = -1;

		for (int slot = 0; slot < getInventory().size(); slot++)
		{
			ItemStack stack = getInventory().getStack(slot);
			int requiredSkill = getHoeRequiredSkill(stack.getItem());
			if (requiredSkill < 0 || requiredSkill > getSettlerSkill() || requiredSkill < bestRequiredSkill)
				continue;

			bestHoeStack = stack;
			bestRequiredSkill = requiredSkill;
		}

		return bestHoeStack;
	}

	private void refreshHoeStatus()
	{
		int status = determineHoeStatus();
		this.dataTracker.set(HOE_STATUS, status);
	}

	private int determineHoeStatus()
	{
		boolean hasAnyHoe = false;

		for (int slot = 0; slot < getInventory().size(); slot++)
		{
			ItemStack stack = getInventory().getStack(slot);
			int requiredSkill = getHoeRequiredSkill(stack.getItem());
			if (requiredSkill < 0)
				continue;

			hasAnyHoe = true;
			if (requiredSkill <= getSettlerSkill())
				return HOE_STATUS_READY;
		}

		return hasAnyHoe ? HOE_STATUS_TOO_ADVANCED : HOE_STATUS_MISSING;
	}

	private int getHoeStatus()
	{
		return this.dataTracker.get(HOE_STATUS);
	}

	public static int getHoeRequiredSkill(Item item)
	{
		if (item == Items.WOODEN_HOE)
			return 0;
		if (item == Items.STONE_HOE)
			return 20;
		if (item == Items.IRON_HOE || item == Items.GOLDEN_HOE)
			return 40;
		if (item == Items.DIAMOND_HOE)
			return 60;
		if (item == Items.NETHERITE_HOE)
			return 80;

		return -1;
	}

	private class FetchUsableHoeGoal extends Goal
	{
		private FetchUsableHoeGoal()
		{
			this.setControls(EnumSet.of(Goal.Control.MOVE));
		}

		@Override
		public boolean canStart()
		{
			if (isMovementPausedForInteraction() || !(getWorld() instanceof ServerWorld world))
				return false;

			refreshHoeStatus();
			if (hasUsableHoe())
				return false;

			if (hoeStorageTarget != null && containerHasItem(world, hoeStorageTarget.containerPos, hoeStorageTarget.item))
				return true;

			if (age < nextHoeStorageSearchAge)
				return false;

			nextHoeStorageSearchAge = age + HOE_STORAGE_SEARCH_INTERVAL_TICKS;
			findHoeStorageTarget(world);
			return hoeStorageTarget != null;
		}

		@Override
		public boolean shouldContinue()
		{
			if (isMovementPausedForInteraction() || !(getWorld() instanceof ServerWorld world))
				return false;

			if (isLingeringAfterStorageInteraction())
				return true;

			if (hasUsableHoe() || hoeStorageTarget == null)
				return false;

			if (!containerHasItem(world, hoeStorageTarget.containerPos, hoeStorageTarget.item))
				findHoeStorageTarget(world);

			return hoeStorageTarget != null;
		}

		@Override
		public boolean canStop()
		{
			return !isLingeringAfterStorageInteraction();
		}

		@Override
		public void start()
		{
			resetStorageInteractionPathing();
		}

		@Override
		public void tick()
		{
			if (getWorld() instanceof ServerWorld world)
				tickHoeStorageFetch(world);
		}

		@Override
		public void stop()
		{
			clearHoeStorageTarget();
			getNavigation().stop();
		}
	}
}
