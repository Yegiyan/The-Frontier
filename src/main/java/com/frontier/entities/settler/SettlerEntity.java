package com.frontier.entities.settler;

import java.io.File;
import java.io.IOException;
import java.util.Optional;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.frontier.Frontier;
import com.frontier.PlayerData;
import com.frontier.calendar.FrontierCalendarManager;
import com.frontier.gui.SettlerCardScreen;
import com.frontier.goals.SettlerEatFoodGoal;
import com.frontier.goals.SettlerGoToHomeGoal;
import com.frontier.goals.SettlerGoToTownHallGoal;
import com.frontier.goals.SettlerIdleInHomeGoal;
import com.frontier.goals.SettlerIdleInTownHallGoal;
import com.frontier.network.FrontierPayloads;
import com.frontier.pathing.SettlerNavigation;
import com.frontier.settlements.Grave;
import com.frontier.settlements.Settlement;
import com.frontier.settlements.SettlementManager;
import com.frontier.structures.BlockStateHelper;
import com.frontier.structures.Structure;
import com.frontier.structures.StructureType;
import com.frontier.structures.settlement.House;

import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.block.Block;
import net.minecraft.block.BarrelBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

public abstract class SettlerEntity extends PathAwareEntity implements Inventory
{	
	private static final TrackedData<String> SETTLER_FIRST_NAME = DataTracker.registerData(SettlerEntity.class, TrackedDataHandlerRegistry.STRING);
	private static final TrackedData<String> SETTLER_LAST_NAME = DataTracker.registerData(SettlerEntity.class, TrackedDataHandlerRegistry.STRING);
	private static final TrackedData<String> SETTLER_FULL_NAME = DataTracker.registerData(SettlerEntity.class, TrackedDataHandlerRegistry.STRING);
	private static final TrackedData<String> SETTLER_FACTION = DataTracker.registerData(SettlerEntity.class, TrackedDataHandlerRegistry.STRING);
	private static final TrackedData<String> SETTLER_PROFESSION = DataTracker.registerData(SettlerEntity.class, TrackedDataHandlerRegistry.STRING);
	private static final TrackedData<String> SETTLER_EXPERTISE = DataTracker.registerData(SettlerEntity.class, TrackedDataHandlerRegistry.STRING);
	private static final TrackedData<Integer> SETTLER_MORALE = DataTracker.registerData(SettlerEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Integer> SETTLER_SKILL = DataTracker.registerData(SettlerEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Integer> SETTLER_HUNGER = DataTracker.registerData(SettlerEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<String> SETTLER_GENDER = DataTracker.registerData(SettlerEntity.class, TrackedDataHandlerRegistry.STRING);
	private static final TrackedData<Integer> SETTLER_TEXTURE = DataTracker.registerData(SettlerEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Boolean> SETTLER_HAS_CLAIMED_BED = DataTracker.registerData(SettlerEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
	private static final TrackedData<Boolean> SETTLER_IS_EATING = DataTracker.registerData(SettlerEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
	private static final TrackedData<NbtCompound> DISABLED_TASKS = DataTracker.registerData(SettlerEntity.class, TrackedDataHandlerRegistry.NBT_COMPOUND);
	
	public enum Expertise { GOVERNING, LABORING, CRAFTING, RANCHING, ARTISAN, MILITARY, NOVICE }
	public List<String> genders = Arrays.asList("Male", "Female");
	public abstract Identifier[] getTextures(boolean isMale);
	private SimpleInventory inventory;
	private UUID guiViewerUuid;
	private int guiViewerTicksRemaining;
	private int clientWorkSwingStartAge = -WORK_SWING_DURATION;
	private BlockPos openedContainerChestPos;
	private BlockPos openedContainerBarrelPos;
	private int openedContainerChestCloseAge;
	private int openedContainerBarrelCloseAge;
	private ItemStack previousEatingMainHandStack = ItemStack.EMPTY;
	private boolean continueEatingMeal;
	private int storageInteractionLingerUntilAge;
	private int storageInteractionRepathCooldown;

	private static final int GUI_VIEWER_TIMEOUT_TICKS = 40;
	private static final int WORK_SWING_DURATION = 6;
	private static final byte WORK_SWING_STATUS = 61;
	private static final int CONTAINER_CLOSE_DELAY_TICKS = 35;
	private static final int STORAGE_INTERACTION_LINGER_TICKS = 40;
	private static final int STORAGE_INTERACTION_REPATH_TICKS = 20;
	private static final double STORAGE_INTERACTION_DISTANCE_SQUARED = 9.0D;
	private static final int ITEM_PICKUP_SCAN_INTERVAL_TICKS = 5;
	private static final int BED_CLAIM_CHECK_INTERVAL_TICKS = 20 * 10;
	private static final int MAX_SETTLER_STAT = 100;
	private static final int MAX_SETTLER_SKILL_XP = 12000;
	public static final int SKILL_XP_PER_DISPLAY_POINT = MAX_SETTLER_SKILL_XP / MAX_SETTLER_STAT;
	private static final int HUNGER_DRAIN_INTERVAL_TICKS = 20 * 30;
	private static final float STARVING_MORALE_LOSS_CHANCE = 0.01F;
	private static final int MAX_STRUCTURE_CEILING_SCAN_HEIGHT = 32;
	private static final int STRUCTURE_LOOKUP_CACHE_TICKS = 100;
	private static final int STRUCTURE_LOOKUP_CACHE_MAX_ENTRIES = 512;
	private static final String STRUCTURE_LOOKUP_CONTAINERS = "containers";
	private static final String STRUCTURE_LOOKUP_BLOCKS = "blocks";
	private static final Map<StructureLookupCacheKey, CachedStructurePositions> STRUCTURE_LOOKUP_CACHE = new LinkedHashMap<>(STRUCTURE_LOOKUP_CACHE_MAX_ENTRIES, 0.75F, true)
	{
		@Override
		protected boolean removeEldestEntry(Map.Entry<StructureLookupCacheKey, CachedStructurePositions> eldest)
		{
			return size() > STRUCTURE_LOOKUP_CACHE_MAX_ENTRIES;
		}
	};
	private double moveSpeed = 0.5D;
	private int settlerSkillXp;

	// TODO: settlers without beds should leave the settlement if not housed in time
	
	public SettlerEntity(EntityType<? extends PathAwareEntity> entityType, World world)
    {
        super(entityType, world);
        this.inventory = new SimpleInventory(27);
    }

	@Override
	protected void initDataTracker(DataTracker.Builder builder)
	{
		super.initDataTracker(builder);
		builder.add(SETTLER_FIRST_NAME, "");
		builder.add(SETTLER_LAST_NAME, "");
		builder.add(SETTLER_FULL_NAME, "");
		builder.add(SETTLER_FACTION, "");
		builder.add(SETTLER_PROFESSION, "");
		builder.add(SETTLER_EXPERTISE, "");
		builder.add(SETTLER_HUNGER, 0);
		builder.add(SETTLER_MORALE, 0);
		builder.add(SETTLER_SKILL, 0);
		builder.add(SETTLER_GENDER, "");
		builder.add(SETTLER_TEXTURE, 0);
		builder.add(SETTLER_HAS_CLAIMED_BED, false);
		builder.add(SETTLER_IS_EATING, false);
		builder.add(DISABLED_TASKS, new NbtCompound());
	}

	public boolean isTaskEnabled(WorkTask task)
	{
		return task == null || !dataTracker.get(DISABLED_TASKS).contains(task.key());
	}

	public void setTaskEnabled(WorkTask task, boolean enabled)
	{
		if (task == null || !task.appliesTo(this) || isTaskEnabled(task) == enabled)
			return;

		NbtCompound disabled = dataTracker.get(DISABLED_TASKS).copy();
		if (enabled)
			disabled.remove(task.key());
		else
			disabled.putBoolean(task.key(), true);
		dataTracker.set(DISABLED_TASKS, disabled);
	}

	@Override
	protected EntityNavigation createNavigation(World world)
	{
		SettlerNavigation navigation = new SettlerNavigation(this, world);
		navigation.setCanPathThroughDoors(true);
		navigation.setCanEnterOpenDoors(true);
		this.setPathfindingPenalty(PathNodeType.DOOR_OPEN, 0.0F);
		this.setPathfindingPenalty(PathNodeType.WALKABLE_DOOR, 0.0F);
		this.setPathfindingPenalty(PathNodeType.DOOR_WOOD_CLOSED, 0.0F);
		return navigation;
	}
	
	@Override
	protected void initGoals() 
	{
	    this.goalSelector.add(0, new SwimGoal(this));
	    this.goalSelector.add(1, new SettlerEatFoodGoal(this, 0.45D));
	    this.goalSelector.add(2, new SettlerGoToTownHallGoal(this, 0.45D));
	    this.goalSelector.add(3, new SettlerIdleInTownHallGoal(this, 0.25D));
	    this.goalSelector.add(4, new SettlerGoToHomeGoal(this, 0.45D));
	    this.goalSelector.add(5, new SettlerIdleInHomeGoal(this, 0.25D));
	}
	
	@Override
	public ActionResult interactAt(PlayerEntity player, Vec3d hitPos, Hand hand)
	{
	    ItemStack itemStack = player.getStackInHand(hand);
	    PlayerData playerData = PlayerData.players.get(player.getUuid());
	    
	    if (!player.getWorld().isClient)
	    	syncInventory();
	    
	    if (itemStack.getItem() == Items.NAME_TAG)
	    {
	        if (itemStack.contains(DataComponentTypes.CUSTOM_NAME) && !this.getWorld().isClient())
	        {
	            this.setCustomName(itemStack.getName());
	            itemStack.decrement(1);
	            changeSettlerName(this.getSettlerFirstName(), itemStack.getName().getString(), getWorld());
	            this.setSettlerName(itemStack.getName().getString());
	            return ActionResult.SUCCESS;
	        }
	    }

	    boolean isUsingLead = itemStack.getItem() == Items.LEAD;
	    boolean isUsingExperienceBottle = itemStack.getItem() == Items.EXPERIENCE_BOTTLE;
	    boolean shouldOpenSettlerGui = playerData != null
	    	&& playerData.isLeader()
	    	&& hand.equals(Hand.MAIN_HAND)
	    	&& !isNomad()
	    	&& (!isUsingLead || player.shouldCancelInteraction())
	    	&& (!isUsingExperienceBottle || player.shouldCancelInteraction());

	    if (isUsingExperienceBottle)
	    {
	    	if (shouldOpenSettlerGui)
	    	{
	    		if (player.getWorld().isClient)
	    			MinecraftClient.getInstance().setScreen(new SettlerCardScreen(this));
	    		return ActionResult.SUCCESS;
	    	}

	    	return ActionResult.PASS;
	    }

	    if (player.getWorld().isClient && shouldOpenSettlerGui)
	    	MinecraftClient.getInstance().setScreen(new SettlerCardScreen(this));
	    
	    //printEntityInfo(player, hand);
	    return super.interactAt(player, hitPos, hand);
	}

	@Override
	public void handleStatus(byte status)
	{
		if (status == WORK_SWING_STATUS)
		{
			clientWorkSwingStartAge = this.age;
			return;
		}

		super.handleStatus(status);
	}

	public void triggerWorkSwing()
	{
		swingHand(Hand.MAIN_HAND);
		if (!getWorld().isClient)
			getWorld().sendEntityStatus(this, WORK_SWING_STATUS);
	}

	public float getWorkSwingProgress(float tickDelta)
	{
		float elapsedTicks = this.age + MathHelper.clamp(tickDelta, 0.0F, 1.0F) - clientWorkSwingStartAge;
		if (elapsedTicks < 0.0F || elapsedTicks > WORK_SWING_DURATION)
			return 0.0F;

		return elapsedTicks / (float) WORK_SWING_DURATION;
	}

	public StorageItemTarget findStorageItemTarget(ServerWorld world, List<Structure> storageStructures, Item[] itemsBestToWorst, Predicate<Item> canUseItem)
	{
		for (Item item : itemsBestToWorst)
		{
			if (canUseItem != null && !canUseItem.test(item))
				continue;

			for (Structure storageStructure : storageStructures)
			{
				for (BlockPos containerPos : getStorageContainerPositions(world, storageStructure))
				{
					if (containerHasItem(world, containerPos, item))
						return new StorageItemTarget(containerPos, item);
				}
			}
		}

		return null;
	}

	public StorageItemsTarget findStorageItemsTarget(ServerWorld world, List<Structure> storageStructures, Function<ItemStack, Integer> getRequestCount)
	{
		if (world == null || storageStructures == null || getRequestCount == null)
			return null;

		for (Structure storageStructure : storageStructures)
		{
			for (BlockPos containerPos : getStorageContainerPositions(world, storageStructure))
			{
				Inventory inventory = getContainerInventory(world, containerPos);
				if (inventory == null)
					continue;

				for (int slot = 0; slot < inventory.size(); slot++)
				{
					ItemStack stack = inventory.getStack(slot);
					if (stack.isEmpty())
						continue;

					int requestCount = getRequestCount.apply(stack);
					if (requestCount > 0)
						return new StorageItemsTarget(containerPos, Map.of(stack.getItem(), requestCount));
				}
			}
		}

		return null;
	}

	protected boolean transferOneItemFromContainer(ServerWorld world, BlockPos containerPos, Item item)
	{
		BlockEntity blockEntity = world.getBlockEntity(containerPos);
		Inventory inventory = getContainerInventory(world, containerPos);
		if (inventory == null)
			return false;

		for (int slot = 0; slot < inventory.size(); slot++)
		{
			ItemStack sourceStack = inventory.getStack(slot);
			if (sourceStack.isEmpty() || sourceStack.getItem() != item)
				continue;

			ItemStack transferStack = sourceStack.copy();
			transferStack.setCount(1);
			ItemStack remainder = getInventory().addStack(transferStack);
			if (!remainder.isEmpty())
				return false;

			sourceStack.decrement(1);
			if (sourceStack.isEmpty())
				inventory.setStack(slot, ItemStack.EMPTY);

			inventory.markDirty();
			blockEntity.markDirty();
			animateContainerTransfer(world, containerPos, blockEntity);
			return true;
		}

		return false;
	}

	public boolean containerHasItem(ServerWorld world, BlockPos containerPos, Item item)
	{
		Inventory inventory = getContainerInventory(world, containerPos);
		if (inventory == null)
			return false;

		for (int slot = 0; slot < inventory.size(); slot++)
		{
			ItemStack stack = inventory.getStack(slot);
			if (!stack.isEmpty() && stack.getItem() == item)
				return true;
		}

		return false;
	}

	private Inventory getContainerInventory(ServerWorld world, BlockPos containerPos)
	{
		if (world == null || containerPos == null)
			return null;

		BlockState state = world.getBlockState(containerPos);
		if (state.getBlock() instanceof ChestBlock chestBlock)
			return ChestBlock.getInventory(chestBlock, state, world, containerPos, true);

		BlockEntity blockEntity = world.getBlockEntity(containerPos);
		return blockEntity instanceof Inventory inventory ? inventory : null;
	}

	public List<BlockPos> getStorageContainerPositions(ServerWorld world, Structure storageStructure)
	{
		if (world == null || storageStructure == null)
			return List.of();

		return getCachedStructurePositions(world, storageStructure, null, STRUCTURE_LOOKUP_CONTAINERS, () -> scanStorageContainerPositions(world, storageStructure));
	}

	private List<BlockPos> scanStorageContainerPositions(ServerWorld world, Structure storageStructure)
	{
		List<BlockPos> containerPositions = new ArrayList<>();
		containerPositions.addAll(storageStructure.getInventoryManager().findChests(world));
		containerPositions.addAll(storageStructure.getInventoryManager().findBarrels(world));
		addContainersInsideStructureBounds(world, storageStructure, containerPositions);
		return containerPositions;
	}

	public List<BlockPos> findStructureBlockPositions(ServerWorld world, List<Structure> structures, Block block)
	{
		List<BlockPos> blockPositions = new ArrayList<>();
		if (world == null || structures == null || block == null)
			return blockPositions;

		for (Structure structure : structures)
		{
			Box bounds = getStructureBounds(structure);
			if (bounds == null)
				continue;

			for (BlockPos pos : getCachedStructurePositions(world, structure, block, STRUCTURE_LOOKUP_BLOCKS, () -> scanStructureBlockPositions(world, structure, block, bounds)))
				if (!blockPositions.contains(pos))
					blockPositions.add(pos);
		}

		return blockPositions;
	}

	private List<BlockPos> scanStructureBlockPositions(ServerWorld world, Structure structure, Block block, Box bounds)
	{
		List<BlockPos> blockPositions = new ArrayList<>();
		int minX = (int) Math.floor(bounds.minX);
		int minY = (int) Math.floor(bounds.minY);
		int minZ = (int) Math.floor(bounds.minZ);
		int maxX = (int) Math.ceil(bounds.maxX);
		int maxY = (int) Math.ceil(bounds.maxY);
		int maxZ = (int) Math.ceil(bounds.maxZ);

		for (int x = minX; x <= maxX; x++)
		{
			for (int y = minY; y <= maxY; y++)
			{
				for (int z = minZ; z <= maxZ; z++)
				{
					BlockPos pos = new BlockPos(x, y, z);
					if (world.getBlockState(pos).isOf(block))
						blockPositions.add(pos);
				}
			}
		}

		return blockPositions;
	}

	private List<BlockPos> getCachedStructurePositions(ServerWorld world, Structure structure, Block block, String lookupType, Supplier<List<BlockPos>> scanner)
	{
		if (structure.isConstructing() || structure.isUpgrading())
			return scanner.get();

		StructureLookupCacheKey key = StructureLookupCacheKey.of(world, structure, block, lookupType);
		CachedStructurePositions cachedPositions = STRUCTURE_LOOKUP_CACHE.get(key);
		if (cachedPositions != null && world.getTime() - cachedPositions.createdAt <= STRUCTURE_LOOKUP_CACHE_TICKS)
			return new ArrayList<>(cachedPositions.positions);

		List<BlockPos> positions = scanner.get();
		STRUCTURE_LOOKUP_CACHE.put(key, new CachedStructurePositions(positions, world.getTime()));
		return positions;
	}

	protected List<Structure> getConstructedSharedStorageStructures()
	{
		Settlement settlement = getSettlement();
		if (settlement == null)
			return List.of();

		return settlement.getStructures().stream()
			.filter(structure -> structure.isConstructed()
				&& (structure.getType() == StructureType.TOWNHALL
					|| structure.getType() == StructureType.WAREHOUSE))
			.toList();
	}

	public List<Structure> getConstructedSharedAndOwnedStorageStructures()
	{
		Settlement settlement = getSettlement();
		if (settlement == null)
			return List.of();

		return settlement.getStructures().stream()
			.filter(structure -> structure.isConstructed()
				&& (structure.getType() == StructureType.TOWNHALL
					|| structure.getType() == StructureType.WAREHOUSE
					|| isOwnedHouseStorage(structure)))
			.toList();
	}

	public List<Structure> getConstructedFoodStorageStructures()
	{
		Settlement settlement = getSettlement();
		if (settlement == null)
			return List.of();

		List<Structure> structures = new ArrayList<>();
		settlement.getStructures().stream()
			.filter(structure -> structure.isConstructed() && isOwnedHouseStorage(structure))
			.forEach(structures::add);
		settlement.getStructures().stream()
			.filter(structure -> structure.isConstructed() && structure.getType() == StructureType.TOWNHALL)
			.forEach(structures::add);
		settlement.getStructures().stream()
			.filter(structure -> structure.isConstructed() && structure.getType() == StructureType.WAREHOUSE)
			.forEach(structures::add);
		return structures;
	}

	public List<Structure> getConstructedOwnedWarehouseTownHallStorageStructures()
	{
		Settlement settlement = getSettlement();
		if (settlement == null)
			return List.of();

		List<Structure> structures = new ArrayList<>();
		settlement.getStructures().stream()
			.filter(structure -> structure.isConstructed() && isOwnedHouseStorage(structure))
			.forEach(structures::add);
		settlement.getStructures().stream()
			.filter(structure -> structure.isConstructed() && structure.getType() == StructureType.WAREHOUSE)
			.forEach(structures::add);
		settlement.getStructures().stream()
			.filter(structure -> structure.isConstructed() && structure.getType() == StructureType.TOWNHALL)
			.forEach(structures::add);
		return structures;
	}

	protected boolean isOwnedHouseStorage(Structure structure)
	{
		return hasClaimedBed()
			&& structure instanceof House house
			&& house.isActive()
			&& house.hasBedClaim(getUuid());
	}

	public StorageFetchResult tickStorageItemFetch(ServerWorld world, StorageItemTarget storageTarget, double speed)
	{
		if (isLingeringAfterStorageInteraction())
		{
			getNavigation().stop();
			return StorageFetchResult.LINGERING;
		}

		if (storageTarget == null)
			return StorageFetchResult.NO_TARGET;

		if (!containerHasItem(world, storageTarget.containerPos, storageTarget.item))
			return StorageFetchResult.TARGET_MISSING;

		if (isWithinStorageInteractionDistance(storageTarget.containerPos))
		{
			if (transferOneItemFromContainer(world, storageTarget.containerPos, storageTarget.item))
			{
				syncInventory();
				markDirty();
				startStorageInteractionLinger();
				return StorageFetchResult.TRANSFERRED;
			}

			return StorageFetchResult.TRANSFER_FAILED;
		}

		moveToStorageInteractionTarget(storageTarget.containerPos, speed);
		return StorageFetchResult.MOVING;
	}

	public StorageFetchResult tickStorageItemsFetch(ServerWorld world, StorageItemsTarget storageTarget, double speed)
	{
		if (isLingeringAfterStorageInteraction())
		{
			getNavigation().stop();
			return StorageFetchResult.LINGERING;
		}

		if (storageTarget == null)
			return StorageFetchResult.NO_TARGET;

		if (!containerHasAnyRequestedItem(world, storageTarget.containerPos, storageTarget.items))
			return StorageFetchResult.TARGET_MISSING;

		if (isWithinStorageInteractionDistance(storageTarget.containerPos))
		{
			if (transferRequestedItemsFromContainer(world, storageTarget.containerPos, storageTarget.items) > 0)
			{
				syncInventory();
				markDirty();
				startStorageInteractionLinger();
				return StorageFetchResult.TRANSFERRED;
			}

			return StorageFetchResult.TRANSFER_FAILED;
		}

		moveToStorageInteractionTarget(storageTarget.containerPos, speed);
		return StorageFetchResult.MOVING;
	}

	public boolean containerHasAnyRequestedItem(ServerWorld world, BlockPos containerPos, Map<Item, Integer> requestedItems)
	{
		if (requestedItems == null || requestedItems.isEmpty())
			return false;

		Inventory inventory = getContainerInventory(world, containerPos);
		if (inventory == null)
			return false;

		for (int slot = 0; slot < inventory.size(); slot++)
		{
			ItemStack stack = inventory.getStack(slot);
			if (!stack.isEmpty() && requestedItems.getOrDefault(stack.getItem(), 0) > 0)
				return true;
		}

		return false;
	}

	protected int transferRequestedItemsFromContainer(ServerWorld world, BlockPos containerPos, Map<Item, Integer> requestedItems)
	{
		if (requestedItems == null || requestedItems.isEmpty())
			return 0;

		BlockEntity blockEntity = world.getBlockEntity(containerPos);
		Inventory inventory = getContainerInventory(world, containerPos);
		if (inventory == null)
			return 0;

		Map<Item, Integer> remainingItems = new HashMap<>(requestedItems);
		int transferred = 0;

		for (int slot = 0; slot < inventory.size(); slot++)
		{
			ItemStack sourceStack = inventory.getStack(slot);
			if (sourceStack.isEmpty())
				continue;

			Item sourceItem = sourceStack.getItem();
			int remaining = remainingItems.getOrDefault(sourceItem, 0);
			if (remaining <= 0)
				continue;

			int requested = Math.min(sourceStack.getCount(), remaining);
			ItemStack transferStack = sourceStack.copy();
			transferStack.setCount(requested);
			ItemStack remainder = getInventory().addStack(transferStack);
			int accepted = requested - remainder.getCount();
			if (accepted <= 0)
				continue;

			sourceStack.decrement(accepted);
			if (sourceStack.isEmpty())
				inventory.setStack(slot, ItemStack.EMPTY);

			remainingItems.put(sourceItem, remaining - accepted);
			transferred += accepted;
		}

		if (transferred > 0)
		{
			inventory.markDirty();
			blockEntity.markDirty();
			animateContainerTransfer(world, containerPos, blockEntity);
		}

		return transferred;
	}

	protected int transferInventoryToContainer(ServerWorld world, BlockPos containerPos, SimpleInventory sourceInventory, int startSlot)
	{
		if (world == null || containerPos == null || sourceInventory == null)
			return 0;

		BlockEntity blockEntity = world.getBlockEntity(containerPos);
		Inventory containerInventory = getContainerInventory(world, containerPos);
		if (containerInventory == null)
			return 0;

		int transferred = 0;
		for (int slot = Math.max(0, startSlot); slot < sourceInventory.size(); slot++)
		{
			ItemStack sourceStack = sourceInventory.getStack(slot);
			if (sourceStack.isEmpty())
				continue;

			ItemStack remainingStack = sourceStack.copy();
			if (!insertStackIntoInventory(containerInventory, remainingStack))
			{
				int moved = sourceStack.getCount() - remainingStack.getCount();
				if (moved > 0)
				{
					sourceStack.setCount(remainingStack.getCount());
					transferred += moved;
				}
				continue;
			}

			transferred += sourceStack.getCount();
			sourceInventory.setStack(slot, ItemStack.EMPTY);
		}

		if (transferred > 0)
		{
			containerInventory.markDirty();
			blockEntity.markDirty();
			animateContainerTransfer(world, containerPos, blockEntity);
		}

		return transferred;
	}

	public boolean trySwapInventoryItemFromContainer(ServerWorld world, BlockPos containerPos, Item newItem, Predicate<Item> canUseItem, BiPredicate<Item, Item> isBetterItem)
	{
		if (world == null || containerPos == null || newItem == null || canUseItem == null || isBetterItem == null)
			return false;
		if (!canUseItem.test(newItem) || !isWithinStorageInteractionDistance(containerPos))
			return false;

		int oldItemSlot = getBestInventoryItemSlot(canUseItem, isBetterItem);
		if (oldItemSlot < 0 || !isBetterItem.test(newItem, getInventory().getStack(oldItemSlot).getItem()))
			return false;

		BlockEntity blockEntity = world.getBlockEntity(containerPos);
		Inventory containerInventory = getContainerInventory(world, containerPos);
		if (containerInventory == null)
			return false;

		for (int containerSlot = 0; containerSlot < containerInventory.size(); containerSlot++)
		{
			ItemStack sourceStack = containerInventory.getStack(containerSlot);
			if (sourceStack.isEmpty() || sourceStack.getItem() != newItem)
				continue;

			ItemStack oldItemStack = getInventory().getStack(oldItemSlot).copy();
			ItemStack newItemStack = sourceStack.copy();
			newItemStack.setCount(1);

			if (!canInsertStackIntoInventory(getInventory(), oldItemStack.copy(), oldItemSlot))
				return false;

			sourceStack.decrement(1);
			if (sourceStack.isEmpty())
				containerInventory.setStack(containerSlot, ItemStack.EMPTY);

			getInventory().setStack(oldItemSlot, newItemStack);
			insertStackIntoInventory(getInventory(), oldItemStack, oldItemSlot);
			containerInventory.markDirty();
			blockEntity.markDirty();
			animateContainerTransfer(world, containerPos, blockEntity);
			syncInventory();
			markDirty();
			return true;
		}

		return false;
	}

	public ItemStack getBestInventoryItemStack(Predicate<Item> canUseItem, BiPredicate<Item, Item> isBetterItem)
	{
		int bestItemSlot = getBestInventoryItemSlot(canUseItem, isBetterItem);
		return bestItemSlot >= 0 ? getInventory().getStack(bestItemSlot) : ItemStack.EMPTY;
	}

	public boolean hasExcessInventoryItem(Predicate<Item> managedItem, Predicate<Item> canKeepItem, BiPredicate<Item, Item> isBetterItem)
	{
		if (managedItem == null || canKeepItem == null || isBetterItem == null)
			return false;

		int keepItemSlot = getBestInventoryItemSlot(canKeepItem, isBetterItem);
		if (keepItemSlot < 0)
			return false;

		for (int slot = 0; slot < getInventory().size(); slot++)
		{
			if (slot == keepItemSlot)
				continue;

			ItemStack stack = getInventory().getStack(slot);
			if (!stack.isEmpty() && managedItem.test(stack.getItem()))
				return true;
		}

		return false;
	}

	public StorageFetchResult tickDepositExcessInventoryItems(ServerWorld world, BlockPos containerPos, Predicate<Item> managedItem, Predicate<Item> canKeepItem, BiPredicate<Item, Item> isBetterItem, double speed)
	{
		if (isLingeringAfterStorageInteraction())
		{
			getNavigation().stop();
			return StorageFetchResult.LINGERING;
		}

		if (containerPos == null)
			return StorageFetchResult.NO_TARGET;

		if (getContainerInventory(world, containerPos) == null)
			return StorageFetchResult.TARGET_MISSING;

		if (isWithinStorageInteractionDistance(containerPos))
		{
			if (depositExcessInventoryItemsToContainer(world, containerPos, managedItem, canKeepItem, isBetterItem) > 0)
			{
				syncInventory();
				markDirty();
				startStorageInteractionLinger();
				return StorageFetchResult.TRANSFERRED;
			}

			return StorageFetchResult.TRANSFER_FAILED;
		}

		moveToStorageInteractionTarget(containerPos, speed);
		return StorageFetchResult.MOVING;
	}

	public StorageFetchResult tickInventoryDepositToContainer(ServerWorld world, BlockPos containerPos, SimpleInventory sourceInventory, int startSlot, double speed)
	{
		if (isLingeringAfterStorageInteraction())
		{
			getNavigation().stop();
			return StorageFetchResult.LINGERING;
		}

		if (containerPos == null || sourceInventory == null)
			return StorageFetchResult.NO_TARGET;

		if (getContainerInventory(world, containerPos) == null)
			return StorageFetchResult.TARGET_MISSING;

		if (isWithinStorageInteractionDistance(containerPos))
		{
			if (transferInventoryToContainer(world, containerPos, sourceInventory, startSlot) > 0)
			{
				syncInventory();
				markDirty();
				startStorageInteractionLinger();
				return StorageFetchResult.TRANSFERRED;
			}

			return StorageFetchResult.TRANSFER_FAILED;
		}

		moveToStorageInteractionTarget(containerPos, speed);
		return StorageFetchResult.MOVING;
	}

	public StorageFetchResult tickInventoryItemsDepositToContainer(ServerWorld world, BlockPos containerPos, Predicate<Item> shouldDepositItem, double speed)
	{
		return tickInventoryItemsDepositToContainer(world, containerPos, shouldDepositItem, speed, Integer.MAX_VALUE, Integer.MAX_VALUE, false);
	}

	protected StorageFetchResult tickInventoryItemsDepositToContainer(ServerWorld world, BlockPos containerPos, Predicate<Item> shouldDepositItem, double speed, int maxSourceSlots, int maxItems, boolean lingerOnlyWhenComplete)
	{
		Function<ItemStack, Integer> getDepositCount = stack -> shouldDepositItem != null && shouldDepositItem.test(stack.getItem()) ? stack.getCount() : 0;
		return tickInventoryItemsDepositToContainer(world, containerPos, getDepositCount, speed, maxSourceSlots, maxItems, lingerOnlyWhenComplete);
	}

	protected StorageFetchResult tickInventoryItemsDepositToContainer(ServerWorld world, BlockPos containerPos, Function<ItemStack, Integer> getDepositCount, double speed, int maxSourceSlots, int maxItems, boolean lingerOnlyWhenComplete)
	{
		if (isLingeringAfterStorageInteraction())
		{
			getNavigation().stop();
			return StorageFetchResult.LINGERING;
		}

		if (containerPos == null || getDepositCount == null)
			return StorageFetchResult.NO_TARGET;

		if (getContainerInventory(world, containerPos) == null)
			return StorageFetchResult.TARGET_MISSING;

		if (isWithinStorageInteractionDistance(containerPos))
		{
			if (transferInventoryItemsToContainer(world, containerPos, getDepositCount, maxSourceSlots, maxItems) > 0)
			{
				syncInventory();
				markDirty();
				boolean hasRemainingItems = hasInventoryDepositItems(getDepositCount);
				if (!lingerOnlyWhenComplete || !hasRemainingItems)
					startStorageInteractionLinger();
				return lingerOnlyWhenComplete && hasRemainingItems ? StorageFetchResult.PARTIAL_TRANSFER : StorageFetchResult.TRANSFERRED;
			}

			return StorageFetchResult.TRANSFER_FAILED;
		}

		moveToStorageInteractionTarget(containerPos, speed);
		return StorageFetchResult.MOVING;
	}

	public BlockPos findOwnedHouseContainerClosestToClaimedBed(ServerWorld world)
	{
		House ownedHouse = getOwnedHouse(world);
		if (ownedHouse == null)
			return null;

		BlockPos claimedBed = ownedHouse.getClaimedBed(getUuid());
		if (claimedBed == null)
			return null;

		BlockPos nearestContainer = null;
		double nearestDistance = Double.MAX_VALUE;
		for (BlockPos containerPos : getStorageContainerPositions(world, ownedHouse))
		{
			if (getContainerInventory(world, containerPos) == null)
				continue;

			double distance = getSquaredDistance(claimedBed, containerPos);
			if (distance < nearestDistance)
			{
				nearestContainer = containerPos;
				nearestDistance = distance;
			}
		}

		return nearestContainer;
	}

	private int depositExcessInventoryItemsToContainer(ServerWorld world, BlockPos containerPos, Predicate<Item> managedItem, Predicate<Item> canKeepItem, BiPredicate<Item, Item> isBetterItem)
	{
		if (managedItem == null || canKeepItem == null || isBetterItem == null)
			return 0;

		BlockEntity blockEntity = world.getBlockEntity(containerPos);
		Inventory containerInventory = getContainerInventory(world, containerPos);
		if (containerInventory == null)
			return 0;

		int keepItemSlot = getBestInventoryItemSlot(canKeepItem, isBetterItem);
		if (keepItemSlot < 0)
			return 0;

		int transferred = 0;
		for (int slot = 0; slot < getInventory().size(); slot++)
		{
			if (slot == keepItemSlot)
				continue;

			ItemStack sourceStack = getInventory().getStack(slot);
			if (sourceStack.isEmpty() || !managedItem.test(sourceStack.getItem()))
				continue;

			ItemStack remainingStack = sourceStack.copy();
			if (!insertStackIntoInventory(containerInventory, remainingStack))
			{
				int moved = sourceStack.getCount() - remainingStack.getCount();
				if (moved > 0)
				{
					sourceStack.setCount(remainingStack.getCount());
					transferred += moved;
				}
				continue;
			}

			transferred += sourceStack.getCount();
			getInventory().setStack(slot, ItemStack.EMPTY);
		}

		if (transferred > 0)
		{
			containerInventory.markDirty();
			blockEntity.markDirty();
			animateContainerTransfer(world, containerPos, blockEntity);
		}

		return transferred;
	}

	@SuppressWarnings("unused")
	private int transferInventoryItemsToContainer(ServerWorld world, BlockPos containerPos, Predicate<Item> shouldDepositItem, int maxSourceSlots, int maxItems)
	{
		Function<ItemStack, Integer> getDepositCount = stack -> shouldDepositItem != null && shouldDepositItem.test(stack.getItem()) ? stack.getCount() : 0;
		return transferInventoryItemsToContainer(world, containerPos, getDepositCount, maxSourceSlots, maxItems);
	}

	private int transferInventoryItemsToContainer(ServerWorld world, BlockPos containerPos, Function<ItemStack, Integer> getDepositCount, int maxSourceSlots, int maxItems)
	{
		if (world == null || containerPos == null || getDepositCount == null)
			return 0;
		if (maxSourceSlots <= 0 || maxItems <= 0)
			return 0;

		BlockEntity blockEntity = world.getBlockEntity(containerPos);
		Inventory containerInventory = getContainerInventory(world, containerPos);
		if (containerInventory == null)
			return 0;

		int transferred = 0;
		int transferredSourceSlots = 0;
		for (int slot = 0; slot < getInventory().size(); slot++)
		{
			if (transferredSourceSlots >= maxSourceSlots || transferred >= maxItems)
				break;

			ItemStack sourceStack = getInventory().getStack(slot);
			if (sourceStack.isEmpty())
				continue;

			int depositCount = MathHelper.clamp(getDepositCount.apply(sourceStack), 0, sourceStack.getCount());
			if (depositCount <= 0)
				continue;

			ItemStack remainingStack = sourceStack.copy();
			remainingStack.setCount(Math.min(depositCount, maxItems - transferred));
			int attemptedMove = remainingStack.getCount();
			insertStackIntoInventory(containerInventory, remainingStack);
			int moved = attemptedMove - remainingStack.getCount();
			if (moved <= 0)
				continue;

			transferred += moved;
			transferredSourceSlots++;
			sourceStack.decrement(moved);
			if (sourceStack.isEmpty())
				getInventory().setStack(slot, ItemStack.EMPTY);
		}

		if (transferred > 0)
		{
			containerInventory.markDirty();
			blockEntity.markDirty();
			animateContainerTransfer(world, containerPos, blockEntity);
		}

		return transferred;
	}

	@SuppressWarnings("unused")
	private boolean hasInventoryItem(Predicate<Item> itemPredicate)
	{
		if (itemPredicate == null)
			return false;

		for (int slot = 0; slot < getInventory().size(); slot++)
		{
			ItemStack stack = getInventory().getStack(slot);
			if (!stack.isEmpty() && itemPredicate.test(stack.getItem()))
				return true;
		}

		return false;
	}

	private boolean hasInventoryDepositItems(Function<ItemStack, Integer> getDepositCount)
	{
		if (getDepositCount == null)
			return false;

		for (int slot = 0; slot < getInventory().size(); slot++)
		{
			ItemStack stack = getInventory().getStack(slot);
			if (!stack.isEmpty() && getDepositCount.apply(stack) > 0)
				return true;
		}

		return false;
	}

	private int getBestInventoryItemSlot(Predicate<Item> canUseItem, BiPredicate<Item, Item> isBetterItem)
	{
		if (canUseItem == null || isBetterItem == null)
			return -1;

		int bestItemSlot = -1;
		for (int slot = 0; slot < getInventory().size(); slot++)
		{
			ItemStack stack = getInventory().getStack(slot);
			if (stack.isEmpty() || !canUseItem.test(stack.getItem()))
				continue;
			if (bestItemSlot >= 0 && !isBetterItem.test(stack.getItem(), getInventory().getStack(bestItemSlot).getItem()))
				continue;

			bestItemSlot = slot;
		}

		return bestItemSlot;
	}

	private static boolean insertStackIntoInventory(Inventory inventory, ItemStack stackToInsert)
	{
		return insertStackIntoInventory(inventory, stackToInsert, -1);
	}

	private static boolean insertStackIntoInventory(Inventory inventory, ItemStack stackToInsert, int excludedSlot)
	{
		for (int slot = 0; slot < inventory.size() && !stackToInsert.isEmpty(); slot++)
		{
			if (slot == excludedSlot)
				continue;

			ItemStack targetStack = inventory.getStack(slot);
			if (targetStack.isEmpty() || !ItemStack.areItemsAndComponentsEqual(targetStack, stackToInsert))
				continue;

			int maxCount = Math.min(targetStack.getMaxCount(), inventory.getMaxCountPerStack());
			int moved = Math.min(stackToInsert.getCount(), maxCount - targetStack.getCount());
			if (moved <= 0)
				continue;

			targetStack.increment(moved);
			stackToInsert.decrement(moved);
		}

		for (int slot = 0; slot < inventory.size() && !stackToInsert.isEmpty(); slot++)
		{
			if (slot == excludedSlot)
				continue;

			if (!inventory.getStack(slot).isEmpty())
				continue;

			ItemStack insertedStack = stackToInsert.copy();
			insertedStack.setCount(Math.min(stackToInsert.getCount(), Math.min(stackToInsert.getMaxCount(), inventory.getMaxCountPerStack())));
			inventory.setStack(slot, insertedStack);
			stackToInsert.decrement(insertedStack.getCount());
		}

		return stackToInsert.isEmpty();
	}

	private static boolean canInsertStackIntoInventory(Inventory inventory, ItemStack stackToInsert, int excludedSlot)
	{
		if (inventory == null || stackToInsert.isEmpty())
			return false;

		for (int slot = 0; slot < inventory.size() && !stackToInsert.isEmpty(); slot++)
		{
			if (slot == excludedSlot)
				continue;

			ItemStack targetStack = inventory.getStack(slot);
			if (targetStack.isEmpty() || !ItemStack.areItemsAndComponentsEqual(targetStack, stackToInsert))
				continue;

			int maxCount = Math.min(targetStack.getMaxCount(), inventory.getMaxCountPerStack());
			int moved = Math.min(stackToInsert.getCount(), maxCount - targetStack.getCount());
			if (moved > 0)
				stackToInsert.decrement(moved);
		}

		for (int slot = 0; slot < inventory.size() && !stackToInsert.isEmpty(); slot++)
		{
			if (slot == excludedSlot || !inventory.getStack(slot).isEmpty())
				continue;

			stackToInsert.decrement(Math.min(stackToInsert.getCount(), Math.min(stackToInsert.getMaxCount(), inventory.getMaxCountPerStack())));
		}

		return stackToInsert.isEmpty();
	}

	public House getOwnedHouse(ServerWorld world)
	{
		Settlement settlement = getSettlement();
		if (world == null || settlement == null || !hasClaimedBed())
			return null;

		for (Structure structure : settlement.getStructures())
		{
			if (structure instanceof House house && house.isActive() && house.isConstructed() && house.hasBedClaim(getUuid()))
				return house;
		}

		return null;
	}

	public BlockPos getClaimedBed(ServerWorld world)
	{
		House ownedHouse = getOwnedHouse(world);
		return ownedHouse != null ? ownedHouse.getClaimedBed(getUuid()) : null;
	}

	public Box getOwnedHouseBounds(ServerWorld world)
	{
		House ownedHouse = getOwnedHouse(world);
		if (ownedHouse == null)
			return null;

		return getStrictStructureBounds(ownedHouse);
	}

	public boolean isInsideOwnedHouse(ServerWorld world)
	{
		return isInsideStructure(world, getOwnedHouse(world));
	}

	public List<BlockPos> getOwnedHouseStandingPositions(ServerWorld world)
	{
		return getStructureStandingPositions(world, getOwnedHouse(world));
	}

	public boolean isValidOwnedHouseStandingPos(ServerWorld world, BlockPos pos)
	{
		return isValidStructureStandingPos(world, getOwnedHouse(world), pos);
	}

	public Box getStrictStructureBounds(Structure structure)
	{
		if (structure == null)
			return null;

		if (structure.isCustom() && structure.getCustomMinPos() != null && structure.getCustomMaxPos() != null)
			return createInclusiveBox(structure.getCustomMinPos(), structure.getCustomMaxPos());

		int[] size = structure.getStructureSize();
		if (size == null || size.length < 3 || size[0] <= 0 || size[1] <= 0 || size[2] <= 0)
			return null;

		BlockPos[] corners = structure.getStructureCorners(structure.getPosition(), structure.getFacing(), size[0], size[2], size[1]);
		if (corners == null || corners.length < 2)
			return null;

		return createInclusiveBox(corners[0], corners[1]);
	}

	public boolean isInsideStructure(ServerWorld world, Structure structure)
	{
		if (structure == null)
			return false;

		if (structure.hasCustomGeometry())
			return structure.getCustomInteriorPositions().contains(getBlockPos());

		return isValidStructureStandingPos(world, structure, getBlockPos());
	}

	public List<BlockPos> getStructureStandingPositions(ServerWorld world, Structure structure)
	{
		if (structure == null)
			return List.of();

		if (structure.hasValidStandingPositions())
		{
			List<BlockPos> cachedPositions = getValidatedCachedStandingPositions(world, structure);
			if (!cachedPositions.isEmpty())
				return cachedPositions;
		}

		List<BlockPos> positions = new ArrayList<>();

		if (structure.hasCustomGeometry())
		{
			for (BlockPos pos : structure.getCustomInteriorPositions())
				if (isValidStructureStandingPos(world, structure, pos))
					positions.add(pos);
			structure.setValidStandingPositions(positions);
			return positions;
		}

		Box structureBounds = getStrictStructureBounds(structure);
		if (structureBounds == null)
			return positions;

		int minX = (int) Math.floor(structureBounds.minX);
		int minY = (int) Math.floor(structureBounds.minY);
		int minZ = (int) Math.floor(structureBounds.minZ);
		int maxX = (int) Math.ceil(structureBounds.maxX) - 1;
		int maxY = (int) Math.ceil(structureBounds.maxY) - 1;
		int maxZ = (int) Math.ceil(structureBounds.maxZ) - 1;

		for (int x = minX; x <= maxX; x++)
		{
			for (int y = minY; y <= maxY; y++)
			{
				for (int z = minZ; z <= maxZ; z++)
				{
					BlockPos pos = new BlockPos(x, y, z);
					if (isValidStructureStandingPos(world, structure, pos))
						positions.add(pos);
				}
			}
		}

		structure.setValidStandingPositions(positions);
		return positions;
	}

	public boolean isValidStructureStandingPos(ServerWorld world, Structure structure, BlockPos pos)
	{
		if (structure == null || pos == null)
			return false;

		if (structure.hasCustomGeometry() && !structure.getCustomInteriorPositions().contains(pos))
			return false;

		Box structureBounds = getStrictStructureBounds(structure);
		if (structureBounds == null || !structureBounds.contains(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D))
			return false;

		if (!world.getBlockState(pos.down()).isSideSolidFullSquare(world, pos.down(), Direction.UP)
			|| !world.getBlockState(pos).isAir()
			|| !world.getBlockState(pos.up()).isAir())
			return false;

		return structure.hasCustomGeometry() || hasStructureCeiling(world, structureBounds, pos);
	}

	private List<BlockPos> getValidatedCachedStandingPositions(ServerWorld world, Structure structure)
	{
		List<BlockPos> cachedPositions = structure.getValidStandingPositions();
		List<BlockPos> validPositions = new ArrayList<>();

		for (BlockPos pos : cachedPositions)
			if (isValidStructureStandingPos(world, structure, pos))
				validPositions.add(pos);

		if (validPositions.size() != cachedPositions.size())
			structure.setValidStandingPositions(validPositions);

		if (validPositions.isEmpty())
			structure.clearValidStandingPositions();

		return validPositions;
	}

	private boolean hasStructureCeiling(ServerWorld world, Box structureBounds, BlockPos floorPos)
	{
		int maxY = Math.min((int) Math.ceil(structureBounds.maxY) - 1, floorPos.getY() + MAX_STRUCTURE_CEILING_SCAN_HEIGHT);
		for (int y = floorPos.getY() + 2; y <= maxY; y++)
		{
			BlockPos ceilingPos = new BlockPos(floorPos.getX(), y, floorPos.getZ());
			if (world.getBlockState(ceilingPos).isSideSolidFullSquare(world, ceilingPos, Direction.DOWN))
				return true;
		}

		return false;
	}

	public BlockPos findStructureNavigationTarget(ServerWorld world, Structure structure, Vec3d preferredOrigin)
	{
		List<BlockPos> standingPositions = getStructureStandingPositions(world, structure);
		if (standingPositions.isEmpty())
			return null;

		Vec3d origin = preferredOrigin != null ? preferredOrigin : getPos();
		BlockPos bestTarget = null;
		double bestScore = Double.MAX_VALUE;

		for (BlockPos pos : standingPositions)
		{
			double score = getStructureTargetScore(origin, pos);
			if (score < bestScore)
			{
				bestScore = score;
				bestTarget = pos;
			}
		}

		return bestTarget;
	}

	public boolean isCompletePath(Path path)
	{
		return path != null && path.reachesTarget();
	}

	private double getStructureTargetScore(Vec3d origin, BlockPos pos)
	{
		double preferredDistance = origin.squaredDistanceTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
		double currentDistance = getPos().squaredDistanceTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
		return preferredDistance + currentDistance * 0.001D;
	}

	private Box createInclusiveBox(BlockPos firstPos, BlockPos secondPos)
	{
		BlockPos minPos = new BlockPos(
			Math.min(firstPos.getX(), secondPos.getX()),
			Math.min(firstPos.getY(), secondPos.getY()),
			Math.min(firstPos.getZ(), secondPos.getZ()));
		BlockPos maxPos = new BlockPos(
			Math.max(firstPos.getX(), secondPos.getX()) + 1,
			Math.max(firstPos.getY(), secondPos.getY()) + 1,
			Math.max(firstPos.getZ(), secondPos.getZ()) + 1);

		return new Box(Vec3d.of(minPos), Vec3d.of(maxPos));
	}

	public boolean isLingeringAfterStorageInteraction()
	{
		return storageInteractionLingerUntilAge > this.age;
	}

	public void resetStorageInteractionPathing()
	{
		storageInteractionRepathCooldown = 0;
	}

	public void clearStorageInteractionState()
	{
		storageInteractionLingerUntilAge = 0;
		storageInteractionRepathCooldown = 0;
	}

	private void startStorageInteractionLinger()
	{
		storageInteractionLingerUntilAge = this.age + STORAGE_INTERACTION_LINGER_TICKS;
		getNavigation().stop();
	}

	private boolean isWithinStorageInteractionDistance(BlockPos containerPos)
	{
		return this.getPos().squaredDistanceTo(containerPos.getX() + 0.5D, containerPos.getY() + 0.5D, containerPos.getZ() + 0.5D) <= STORAGE_INTERACTION_DISTANCE_SQUARED;
	}

	private void moveToStorageInteractionTarget(BlockPos targetPos, double speed)
	{
		if (storageInteractionRepathCooldown > 0 && !getNavigation().isIdle())
		{
			storageInteractionRepathCooldown--;
			return;
		}

		if (this instanceof LumberjackEntity && getNavigation() instanceof SettlerNavigation navigation)
			navigation.startMovingWithinDistance(Vec3d.ofCenter(targetPos), speed, STORAGE_INTERACTION_DISTANCE_SQUARED);
		else
			getNavigation().startMovingTo(targetPos.getX() + 0.5D, targetPos.getY(), targetPos.getZ() + 0.5D, speed);
		storageInteractionRepathCooldown = STORAGE_INTERACTION_REPATH_TICKS;
	}

	private void animateContainerTransfer(ServerWorld world, BlockPos containerPos, BlockEntity blockEntity)
	{
		triggerWorkSwing();
		if (blockEntity instanceof ChestBlockEntity)
			openContainerChest(world, containerPos);
		else if (blockEntity instanceof BarrelBlockEntity)
			openContainerBarrel(world, containerPos);
	}

	private void openContainerChest(ServerWorld world, BlockPos chestPos)
	{
		if (chestPos.equals(openedContainerChestPos))
		{
			openedContainerChestCloseAge = this.age + CONTAINER_CLOSE_DELAY_TICKS;
			return;
		}

		BlockState state = world.getBlockState(chestPos);
		if (!(state.getBlock() instanceof ChestBlock chestBlock))
			return;

		closeOpenedContainerChest(world);
		world.addSyncedBlockEvent(chestPos, chestBlock, 1, 1);
		world.playSound(null, chestPos, SoundEvents.BLOCK_CHEST_OPEN, SoundCategory.BLOCKS, 0.5F, world.random.nextFloat() * 0.1F + 0.9F);
		openedContainerChestPos = chestPos;
		openedContainerChestCloseAge = this.age + CONTAINER_CLOSE_DELAY_TICKS;
	}

	private void openContainerBarrel(ServerWorld world, BlockPos barrelPos)
	{
		if (barrelPos.equals(openedContainerBarrelPos))
		{
			openedContainerBarrelCloseAge = this.age + CONTAINER_CLOSE_DELAY_TICKS;
			return;
		}

		BlockState state = world.getBlockState(barrelPos);
		if (!(state.getBlock() instanceof BarrelBlock))
			return;

		closeOpenedContainerBarrel(world);
		if (!state.get(BarrelBlock.OPEN))
			world.setBlockState(barrelPos, state.with(BarrelBlock.OPEN, true), 3);

		world.playSound(null, barrelPos, SoundEvents.BLOCK_BARREL_OPEN, SoundCategory.BLOCKS, 0.5F, world.random.nextFloat() * 0.1F + 0.9F);
		openedContainerBarrelPos = barrelPos;
		openedContainerBarrelCloseAge = this.age + CONTAINER_CLOSE_DELAY_TICKS;
	}

	private void closeOpenedContainersIfReady(ServerWorld world)
	{
		if (openedContainerChestPos != null && this.age >= openedContainerChestCloseAge)
			closeOpenedContainerChest(world);

		if (openedContainerBarrelPos != null && this.age >= openedContainerBarrelCloseAge)
			closeOpenedContainerBarrel(world);
	}

	private void closeOpenedContainerChest(ServerWorld world)
	{
		if (openedContainerChestPos == null)
			return;

		BlockState state = world.getBlockState(openedContainerChestPos);
		if (state.getBlock() instanceof ChestBlock chestBlock)
		{
			world.addSyncedBlockEvent(openedContainerChestPos, chestBlock, 1, 0);
			world.playSound(null, openedContainerChestPos, SoundEvents.BLOCK_CHEST_CLOSE, SoundCategory.BLOCKS, 0.5F, world.random.nextFloat() * 0.1F + 0.9F);
		}

		openedContainerChestPos = null;
		openedContainerChestCloseAge = 0;
	}

	private void closeOpenedContainerBarrel(ServerWorld world)
	{
		if (openedContainerBarrelPos == null)
			return;

		BlockState state = world.getBlockState(openedContainerBarrelPos);
		if (state.getBlock() instanceof BarrelBlock && state.get(BarrelBlock.OPEN))
		{
			world.setBlockState(openedContainerBarrelPos, state.with(BarrelBlock.OPEN, false), 3);
			world.playSound(null, openedContainerBarrelPos, SoundEvents.BLOCK_BARREL_CLOSE, SoundCategory.BLOCKS, 0.5F, world.random.nextFloat() * 0.1F + 0.9F);
		}

		openedContainerBarrelPos = null;
		openedContainerBarrelCloseAge = 0;
	}

	private void addContainersInsideStructureBounds(ServerWorld world, Structure storageStructure, List<BlockPos> containerPositions)
	{
		Box bounds = getStructureBounds(storageStructure);
		if (bounds == null)
			return;

		int minX = (int) Math.floor(bounds.minX);
		int minY = (int) Math.floor(bounds.minY);
		int minZ = (int) Math.floor(bounds.minZ);
		int maxX = (int) Math.ceil(bounds.maxX);
		int maxY = (int) Math.ceil(bounds.maxY);
		int maxZ = (int) Math.ceil(bounds.maxZ);

		for (int x = minX; x <= maxX; x++)
		{
			for (int y = minY; y <= maxY; y++)
			{
				for (int z = minZ; z <= maxZ; z++)
				{
					BlockPos pos = new BlockPos(x, y, z);
					if (containerPositions.contains(pos))
						continue;

					BlockEntity blockEntity = world.getBlockEntity(pos);
					if (blockEntity instanceof ChestBlockEntity || blockEntity instanceof BarrelBlockEntity)
						containerPositions.add(pos);
				}
			}
		}
	}

	protected Box getStructureBounds(Structure structure)
	{
		if (structure == null)
			return null;

		if (structure.isCustom() && structure.getCustomMinPos() != null && structure.getCustomMaxPos() != null)
			return new Box(Vec3d.of(structure.getCustomMinPos()), Vec3d.of(structure.getCustomMaxPos().add(1, 1, 1))).expand(1.0D);

		int[] size = structure.getStructureSize();
		if (size == null || size.length < 3)
			return null;

		BlockPos minPos = structure.getPosition();
		RotatedFootprint footprint = getRotatedFootprint(size[0], size[2], structure.getFacing());
		BlockPos boundsMin = minPos.add(footprint.minX, 0, footprint.minZ);
		BlockPos boundsMax = minPos.add(footprint.maxX + 1, size[1] + 1, footprint.maxZ + 1);
		return new Box(Vec3d.of(boundsMin), Vec3d.of(boundsMax)).expand(1.0D);
	}

	private static RotatedFootprint getRotatedFootprint(int sizeX, int sizeZ, Direction facing)
	{
		int centerX = sizeX / 2;
		int centerZ = sizeZ / 2;
		int minX = Integer.MAX_VALUE;
		int minZ = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE;
		int maxZ = Integer.MIN_VALUE;

		int[] xValues = { 0, sizeX - 1 };
		int[] zValues = { 0, sizeZ - 1 };
		for (int x : xValues)
		{
			for (int z : zValues)
			{
				BlockPos rotatedPos = BlockStateHelper.rotateAroundCenter(new BlockPos(x, 0, z), facing, centerX, centerZ);
				minX = Math.min(minX, rotatedPos.getX());
				minZ = Math.min(minZ, rotatedPos.getZ());
				maxX = Math.max(maxX, rotatedPos.getX());
				maxZ = Math.max(maxZ, rotatedPos.getZ());
			}
		}

		return new RotatedFootprint(minX, minZ, maxX, maxZ);
	}
	
	@Override
	public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason spawnReason, EntityData entityData)
	{
		entityData = super.initialize(world, difficulty, spawnReason, entityData);
	    this.getDataTracker().set(SETTLER_TEXTURE, getSettlerTexture());
	    return entityData;
	}

	@Override
	public void writeCustomDataToNbt(NbtCompound nbt)
	{
	    super.writeCustomDataToNbt(nbt);
	    nbt.putUuid("UUID", this.uuid);
	    nbt.putLong("LastKnownPos", this.getBlockPos().asLong());
	    nbt.putString("FirstName", getSettlerFirstName());
	    nbt.putString("LastName", getSettlerLastName());
	    nbt.putString("Name", getSettlerName());
	    nbt.putString("Faction", getSettlerFaction());
	    nbt.putString("Profession", getSettlerProfession());
	    nbt.putString("Expertise", this.getDataTracker().get(SETTLER_EXPERTISE));
	    nbt.putInt("Morale", this.getDataTracker().get(SETTLER_MORALE));
	    nbt.putInt("Skill", this.getDataTracker().get(SETTLER_SKILL));
	    nbt.putInt("SkillXp", settlerSkillXp);
	    if (!dataTracker.get(DISABLED_TASKS).isEmpty())
	        nbt.put("DisabledTasks", dataTracker.get(DISABLED_TASKS).copy());
	    nbt.putInt("Hunger", this.getDataTracker().get(SETTLER_HUNGER));
	    nbt.putString("Gender", getSettlerGender());
	    nbt.putInt("Texture", this.getDataTracker().get(SETTLER_TEXTURE));
	    nbt.putBoolean("HasClaimedBed", hasClaimedBed());
	    nbt.putBoolean("ContinueEatingMeal", continueEatingMeal);
	    nbt.putBoolean("EatingFood", isEatingFood());
	    if (!previousEatingMainHandStack.isEmpty())
	        nbt.put("PreviousEatingMainHand", previousEatingMainHandStack.encode(getRegistryManager()));
	    
	    nbt.putString("EntityType", this.getType().toString());
	    
	    NbtList inventoryList = new NbtList();
	    for (int i = 0; i < inventory.size(); i++)
	    {
	        ItemStack stack = inventory.getStack(i);
	        if (!stack.isEmpty())
	        {
	            NbtElement encodedStack = stack.encode(getRegistryManager());
	            if (encodedStack instanceof NbtCompound itemTag)
	            {
	            	itemTag.putInt("Slot", i);
	            	inventoryList.add(itemTag);
	            }
	        }
	    }
	    nbt.put("Inventory", inventoryList);
	}
	
	@Override
	public void readCustomDataFromNbt(NbtCompound nbt)
	{
	    super.readCustomDataFromNbt(nbt);
	    NbtCompound disabledTasks = nbt.getCompound("DisabledTasks").copy();
	    WorkTask.migrateDisabledGroups(disabledTasks);
	    dataTracker.set(DISABLED_TASKS, disabledTasks);
	    if (nbt.contains("UUID")) 
	        this.uuid = nbt.getUuid("UUID");
	    if (nbt.contains("LastKnownPos"))
	    {
	    	BlockPos lastKnownPos = BlockPos.fromLong(nbt.getLong("LastKnownPos"));
	    	this.updatePosition(lastKnownPos.getX() + 0.5D, lastKnownPos.getY(), lastKnownPos.getZ() + 0.5D);
	    }
	    if (nbt.contains("FirstName"))
	        this.getDataTracker().set(SETTLER_FIRST_NAME, nbt.getString("FirstName"));
	    if (nbt.contains("LastName"))
	        this.getDataTracker().set(SETTLER_LAST_NAME, nbt.getString("LastName"));
	    if (nbt.contains("Name"))
	        this.getDataTracker().set(SETTLER_FULL_NAME, nbt.getString("Name"));
	    if (nbt.contains("Faction"))
	        this.getDataTracker().set(SETTLER_FACTION, nbt.getString("Faction"));
	    if (nbt.contains("Profession"))
	        this.getDataTracker().set(SETTLER_PROFESSION, nbt.getString("Profession"));
	    if (nbt.contains("Expertise"))
	    	this.getDataTracker().set(SETTLER_EXPERTISE, nbt.getString("Expertise"));
	    if (nbt.contains("Morale"))
	        this.getDataTracker().set(SETTLER_MORALE, nbt.getInt("Morale"));
	    if (nbt.contains("SkillXp"))
	    {
	    	settlerSkillXp = MathHelper.clamp(nbt.getInt("SkillXp"), 0, MAX_SETTLER_SKILL_XP);
	    	this.getDataTracker().set(SETTLER_SKILL, getSkillFromXp(settlerSkillXp));
	    }
	    else if (nbt.contains("Skill"))
	    	setSettlerSkill(nbt.getInt("Skill"));
	    if (nbt.contains("Hunger"))
	        this.getDataTracker().set(SETTLER_HUNGER, nbt.getInt("Hunger"));
	    if (nbt.contains("Gender"))
	        this.getDataTracker().set(SETTLER_GENDER, nbt.getString("Gender"));
	    if (nbt.contains("Texture"))
	        this.getDataTracker().set(SETTLER_TEXTURE, nbt.getInt("Texture"));
	    if (nbt.contains("HasClaimedBed"))
	    	this.getDataTracker().set(SETTLER_HAS_CLAIMED_BED, nbt.getBoolean("HasClaimedBed"));
	    continueEatingMeal = nbt.getBoolean("ContinueEatingMeal");
	    if (nbt.contains("PreviousEatingMainHand"))
	        previousEatingMainHandStack = ItemStack.fromNbt(getRegistryManager(), nbt.get("PreviousEatingMainHand")).orElse(ItemStack.EMPTY);
	    
	    NbtList inventoryList = nbt.getList("Inventory", NbtElement.COMPOUND_TYPE);
	    for (int i = 0; i < inventoryList.size(); i++)
	    {
	        NbtCompound itemTag = inventoryList.getCompound(i);
	        int slot = itemTag.getInt("Slot");
	        if (slot >= 0 && slot < inventory.size())
	        {
	        	Optional<ItemStack> stack = ItemStack.fromNbt(getRegistryManager(), itemTag);
	        	stack.ifPresent(itemStack -> inventory.setStack(slot, itemStack));
	        }
	    }

	    restoreReloadedEatingState(nbt);
	}

	public static void saveEntityData(SettlerEntity settler, World world)
	{
	    File saveDir = world.getServer().getSavePath(WorldSavePath.ROOT).toFile();
	    File nbtFile = new File(saveDir, "thefrontier/EntityData.nbt");
	    NbtCompound nbt;

	    if (nbtFile.exists())
	    {
	        try { nbt = NbtIo.readCompressed(nbtFile.toPath(), NbtSizeTracker.ofUnlimitedBytes()); } 
	        catch (IOException e) { e.printStackTrace(); return; }
	    }
	    
	    else
	    {
	        nbt = new NbtCompound();
	        nbt.put("Settlers", new NbtCompound()); 
	    }

	    NbtCompound settlerNbt = new NbtCompound();
	    NbtCompound settlers = nbt.getCompound("Settlers");
	    String settlerFaction = settler.getSettlerFaction();
	    NbtCompound faction = settlers.getCompound(settlerFaction);
	    String settlerUUID = settler.getUuid().toString();
	    
	    settlerNbt.putString("FirstName", settler.getSettlerFirstName());
	    settlerNbt.putLong("LastKnownPos", settler.getBlockPos().asLong());
	    settlerNbt.putString("LastName", settler.getSettlerLastName());
	    settlerNbt.putString("Name", settler.getSettlerName());
	    settlerNbt.putString("Profession", settler.getSettlerProfession());
	    settlerNbt.putString("Expertise", settler.getSettlerExpertise());
	    settlerNbt.putInt("Morale", settler.getSettlerMorale());
	    settlerNbt.putInt("Skill", settler.getSettlerSkill());
	    settlerNbt.putInt("SkillXp", settler.getSettlerSkillXp());
	    settlerNbt.putInt("Hunger", settler.getSettlerHunger());
	    settlerNbt.putString("Gender", settler.getSettlerGender());
	    settlerNbt.putInt("Texture", settler.getSettlerTexture());
	    if (settler instanceof ArchitectEntity architect)
	    	settlerNbt.putBoolean("AutoRepairEnabled", architect.isAutoRepairEnabled());
	    faction.put(settlerUUID, settlerNbt); 
	    settlers.put(settlerFaction, faction);
	    nbt.put("Settlers", settlers);

	    try { NbtIo.writeCompressed(nbt, nbtFile.toPath()); }
	    catch (IOException e) { e.printStackTrace(); }
	}

	public static Set<String> loadEntityData(World world)
	{
	    Set<String> occupiedNames = new HashSet<>();
	    File saveDir = world.getServer().getSavePath(WorldSavePath.ROOT).toFile();
	    File nbtFile = new File(saveDir, "thefrontier/EntityData.nbt");
	    NbtCompound nbt;
	    
	    try 
	    {
	        if (!nbtFile.exists())
	        {
	            if(!nbtFile.getParentFile().exists())
	                nbtFile.getParentFile().mkdirs();
	            
	            nbtFile.createNewFile();
	            nbt = new NbtCompound();
	            nbt.put("Settlers", new NbtCompound());
	            NbtIo.writeCompressed(nbt, nbtFile.toPath());
	        }
	        else
	            nbt = NbtIo.readCompressed(nbtFile.toPath(), NbtSizeTracker.ofUnlimitedBytes());

	        NbtCompound settlers = nbt.getCompound("Settlers");
	        for (String faction : settlers.getKeys()) 
	        {
	            NbtCompound factionNbt = settlers.getCompound(faction);
	            for(String uuid : factionNbt.getKeys()) 
	            {
	                NbtCompound settlerNbt = factionNbt.getCompound(uuid);
	                occupiedNames.add(settlerNbt.getString("Name"));
	            }
	        }
	    } 
	    catch(IOException e) { e.printStackTrace(); }
	    return occupiedNames;
	}
	
	public static void removeSettlerFromEntityData(UUID uuid, World world)
	{
	    File saveDir = world.getServer().getSavePath(WorldSavePath.ROOT).toFile();
	    File nbtFile = new File(saveDir, "thefrontier/EntityData.nbt");

	    NbtCompound nbt;
	    if (nbtFile.exists()) 
	    {
	        try { nbt = NbtIo.readCompressed(nbtFile.toPath(), NbtSizeTracker.ofUnlimitedBytes()); } 
	        catch (IOException e) { e.printStackTrace(); return; }
	    } 
	    else 
	        return;

	    NbtCompound settlers = nbt.getCompound("Settlers");
	    for (String faction : settlers.getKeys()) 
	    {
	        NbtCompound factionNbt = settlers.getCompound(faction);
	        if (factionNbt.contains(uuid.toString())) 
	        {
	            factionNbt.remove(uuid.toString());
	            settlers.put(faction, factionNbt);
	            break;
	        }
	    }
	    nbt.put("Settlers", settlers);

	    try { NbtIo.writeCompressed(nbt, nbtFile.toPath()); }
	    catch (IOException e) { e.printStackTrace(); }
	}
	
	public static void removeSettlerFromSettlementData(UUID uuid, String factionName, World world) 
	{
	    File saveDir = world.getServer().getSavePath(WorldSavePath.ROOT).toFile();
	    File nbtFile = new File(saveDir, "thefrontier/SettlementData.nbt");

	    NbtCompound nbt;
	    if (nbtFile.exists()) 
	    {
	        try { nbt = NbtIo.readCompressed(nbtFile.toPath(), NbtSizeTracker.ofUnlimitedBytes()); } 
	        catch (IOException e) { e.printStackTrace(); return; }
	    } 
	    else 
	        return;

	    if (nbt.contains("Settlements")) 
	    {
	        NbtCompound settlements = nbt.getCompound("Settlements");
	        if (settlements.contains(factionName)) 
	        {
	            NbtCompound factionNbt = settlements.getCompound(factionName);
	            if (factionNbt.contains("Settlers")) 
	            {
	                NbtCompound settlers = factionNbt.getCompound("Settlers");

	                for (String key : settlers.getKeys()) 
	                {
	                    NbtCompound settlerNbt = settlers.getCompound(key);
	                    int[] settlerUUID = settlerNbt.getIntArray("UUID");
	                    UUID settlerUUIDObject = new UUID(
	                        (long) settlerUUID[0] << 32 | (settlerUUID[1] & 0xFFFFFFFFL),
	                        (long) settlerUUID[2] << 32 | (settlerUUID[3] & 0xFFFFFFFFL)
	                    );

	                    if (settlerUUIDObject.equals(uuid)) 
	                    {
	                        settlers.remove(key);
	                        break;
	                    }
	                }

	                factionNbt.put("Settlers", settlers);
	                settlements.put(factionName, factionNbt);
	                nbt.put("Settlements", settlements);

	                try { NbtIo.writeCompressed(nbt, nbtFile.toPath()); }
	                catch (IOException e) { e.printStackTrace(); }
	            }
	        }
	    }
	}
	
	public static void changeSettlerName(String oldName, String newName, World world) 
	{
	    File saveDir = world.getServer().getSavePath(WorldSavePath.ROOT).toFile();
	    File nbtFile = new File(saveDir, "thefrontier/EntityData.nbt");

	    NbtCompound nbt;
	    if (nbtFile.exists()) 
	    {
	        try { nbt = NbtIo.readCompressed(nbtFile.toPath(), NbtSizeTracker.ofUnlimitedBytes()); } 
	        catch (IOException e) { e.printStackTrace(); return; }
	    }
	    else
	        return;

	    NbtCompound settlers = nbt.getCompound("Settlers");
	    for (String faction : settlers.getKeys()) 
	    {
	        NbtCompound factionNbt = settlers.getCompound(faction);
	        for(String uuid : factionNbt.getKeys()) 
	        {
	            NbtCompound settlerNbt = factionNbt.getCompound(uuid);
	            if(settlerNbt.getString("Name").equals(oldName)) 
	            {
	                settlerNbt.putString("Name", newName);
	                factionNbt.put(uuid, settlerNbt);
	                break;
	            }
	        }
	        settlers.put(faction, factionNbt);
	    }

	    nbt.put("Settlers", settlers);

	    try { NbtIo.writeCompressed(nbt, nbtFile.toPath()); } 
	    catch (IOException e) { e.printStackTrace(); }
	}
	
	public static SettlerEntity findSettlerEntityInRadius(World world, BlockPos pos, String name)
	{
		Box searchBox = new Box(pos).expand(10); // 20x20x20 area around pos
	    List<SettlerEntity> settlers = world.getEntitiesByClass(SettlerEntity.class, searchBox, settler -> settler.getSettlerName().equals(name));
	    return settlers.isEmpty() ? null : settlers.get(0);
	}

	public static Expertise generateExpertise()
	{
		int pick = new Random().nextInt(Expertise.values().length);
	    return Expertise.values()[pick];
	}
	
	public static int generateValue(int min, int max)
	{
	    if (min > max)
	        throw new IllegalArgumentException("SettlerEntity() - generateValue() max must be greater than min!");

	    Random rand = new Random();
	    int value = min + rand.nextInt((max - min) + 1);

	    double chance = 0.05; // 5%
	    if (rand.nextDouble() < chance)
	        value *= 2;

	    return value;
	}

	public boolean teleportTowards(BlockPos destination, double stepDistance, double snapDistance)
	{
		if (destination == null || this.getWorld().isClient)
			return false;

		Vec3d destinationCenter = Vec3d.ofCenter(destination);
		double squaredDistance = this.getPos().squaredDistanceTo(destinationCenter);
		BlockPos searchCenter;

		if (squaredDistance <= snapDistance * snapDistance)
			searchCenter = destination;
		else
		{
			Vec3d direction = destinationCenter.subtract(this.getPos());
			if (direction.lengthSquared() < 0.0001D)
				return false;

			Vec3d step = this.getPos().add(direction.normalize().multiply(stepDistance));
			searchCenter = new BlockPos((int) Math.floor(step.x), destination.getY(), (int) Math.floor(step.z));
		}

		BlockPos safePos = findSafeTeleportPos(searchCenter, 3);
		if (safePos == null)
			return false;

		this.updatePosition(safePos.getX() + 0.5D, safePos.getY(), safePos.getZ() + 0.5D);
		this.getNavigation().stop();
		return true;
	}

	private BlockPos findSafeTeleportPos(BlockPos center, int horizontalRadius)
	{
		int verticalRadius = 4;

		for (int radius = 0; radius <= horizontalRadius; radius++)
		{
			for (int xOffset = -radius; xOffset <= radius; xOffset++)
			{
				for (int zOffset = -radius; zOffset <= radius; zOffset++)
				{
					if (Math.max(Math.abs(xOffset), Math.abs(zOffset)) != radius)
						continue;

					int x = center.getX() + xOffset;
					int z = center.getZ() + zOffset;

					for (int yOffset = 0; yOffset <= verticalRadius; yOffset++)
					{
						BlockPos abovePos = new BlockPos(x, center.getY() + yOffset, z);
						if (isSafeStandingPos(abovePos))
							return abovePos;

						if (yOffset == 0)
							continue;

						BlockPos belowPos = new BlockPos(x, center.getY() - yOffset, z);
						if (isSafeStandingPos(belowPos))
							return belowPos;
					}
				}
			}
		}

		return null;
	}

	private boolean isSafeStandingPos(BlockPos pos)
	{
		BlockPos floorPos = pos.down();
		BlockState floorState = this.getWorld().getBlockState(floorPos);
		BlockState feetState = this.getWorld().getBlockState(pos);
		BlockState headState = this.getWorld().getBlockState(pos.up());

		return floorState.isSolidBlock(this.getWorld(), floorPos)
			&& feetState.getCollisionShape(this.getWorld(), pos).isEmpty()
			&& headState.getCollisionShape(this.getWorld(), pos.up()).isEmpty();
	}
	
	@SuppressWarnings("unused")
	private void printEntityInfo(PlayerEntity player, Hand hand)
	{
		if (!this.getWorld().isClient && player.getStackInHand(hand).isEmpty() && hand.equals(Hand.MAIN_HAND)) 
	    {
			Frontier.LOGGER.info("------------");
			Frontier.LOGGER.info("UUID: " + getUuid());
			Frontier.LOGGER.info("Name: " + this.getSettlerFirstName());
			Frontier.LOGGER.info("Faction: " + this.getSettlerFaction());
			Frontier.LOGGER.info("Profession: " + this.getSettlerProfession());
			Frontier.LOGGER.info("Expertise: " + this.getSettlerExpertise());
			Frontier.LOGGER.info("Morale: " + this.getSettlerMorale());
			Frontier.LOGGER.info("Skill: " + this.getSettlerSkill());
			Frontier.LOGGER.info("Hunger: " + this.getSettlerHunger());
			Frontier.LOGGER.info("Gender: " + this.getSettlerGender());
			Frontier.LOGGER.info("Texture: " + this.getSettlerTexture());
			Frontier.LOGGER.info("Inventory: " + this.getInventory());
			Frontier.LOGGER.info("------------");
	    }
	}
	
	@Override
	public void mobTick() 
	{
	    super.mobTick();

	    if (!this.getWorld().isClient && this.getWorld() instanceof ServerWorld world)
	    {
	        closeOpenedContainersIfReady(world);
	        tickHunger();
	    }

	    if (!this.getWorld().isClient && this.age % ITEM_PICKUP_SCAN_INTERVAL_TICKS == Math.floorMod(getUuid().hashCode(), ITEM_PICKUP_SCAN_INTERVAL_TICKS))
	    	pickUpNearbyItems();
	    
	    if (!this.getWorld().isClient && this.guiViewerUuid != null && this.getServer() != null)
	    {
	    	if (--this.guiViewerTicksRemaining <= 0)
	    	{
	    		clearGuiViewer();
	    	}
	    	else
	    	{
	    		ServerPlayerEntity viewer = this.getServer().getPlayerManager().getPlayer(this.guiViewerUuid);
	    		if (viewer == null || viewer.isRemoved() || !viewer.isAlive() || !viewer.getWorld().equals(this.getWorld()) || viewer.squaredDistanceTo(this) > 144.0D)
	    		{
	    			clearGuiViewer();
	    		}
	    		else if (!shouldContinueEatingThroughInteraction())
	    		{
	    			this.getNavigation().stop();
	    			this.getMoveControl().moveTo(this.getX(), this.getY(), this.getZ(), 0.0D);
	    			this.getLookControl().lookAt(viewer, 30.0F, 30.0F);
	    			return;
	    		}
	    	}
	    }
	    
	    LivingEntity target = this.getTarget();
	    if (target != null) 
	        this.getLookControl().lookAt(target, 30.0F, 30.0F);

	    if (!this.getWorld().isClient && shouldCheckForClaimedBed())
	    	claimAvailableBedIfNeeded();
	}

	private void tickHunger()
	{
		if (this.age > 0 && this.age % HUNGER_DRAIN_INTERVAL_TICKS == 0)
			decreaseSettlerHunger(1);

		if (getSettlerHunger() <= 0 && getSettlerMorale() > 0 && getRandom().nextFloat() < STARVING_MORALE_LOSS_CHANCE)
			setSettlerMorale(getSettlerMorale() - 1);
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
			afterNearbyItemPickedUp();
		}
	}

	protected void afterNearbyItemPickedUp() {}

	private boolean shouldCheckForClaimedBed()
	{
		if (isNomad() || this instanceof ArchitectEntity || getSettlerFaction().isBlank())
			return false;

		if (!hasClaimedBed())
			return this.age % 20 == Math.floorMod(getUuid().hashCode(), 20);

		return this.age % BED_CLAIM_CHECK_INTERVAL_TICKS == Math.floorMod(getUuid().hashCode(), BED_CLAIM_CHECK_INTERVAL_TICKS);
	}

	private void claimAvailableBedIfNeeded()
	{
		if (!(getWorld() instanceof ServerWorld world))
			return;

		Settlement settlement = getSettlement();
		if (settlement == null)
			return;

		House nearestHouse = null;
		BlockPos nearestBed = null;
		double nearestDistance = Double.MAX_VALUE;

		for (Structure structure : settlement.getStructures())
		{
			if (!(structure instanceof House house) || !house.isActive() || !house.isConstructed())
				continue;

			if (house.hasBedClaim(getUuid()))
			{
				setHasClaimedBed(true);
				return;
			}

			BlockPos availableBed = house.findNearestUnclaimedBed(world, getBlockPos());
			if (availableBed == null)
				continue;

			double distance = getSquaredDistance(getBlockPos(), availableBed);
			if (distance < nearestDistance)
			{
				nearestDistance = distance;
				nearestHouse = house;
				nearestBed = availableBed;
			}
		}

		if (nearestHouse != null)
			setHasClaimedBed(nearestHouse.claimBed(world, nearestBed, getUuid()));
		else
			setHasClaimedBed(false);
	}

	public boolean shouldHaveClaimedBed()
	{
		return !isNomad() && !(this instanceof ArchitectEntity) && !getSettlerFaction().isBlank();
	}

	public boolean needsClaimedBed()
	{
		return shouldHaveClaimedBed() && !hasClaimedBed();
	}

	public boolean shouldIdleInTownHall()
	{
		return needsClaimedBed() && !isMovementPausedForInteraction();
	}

	public boolean shouldIdleInHome()
	{
		return shouldHaveClaimedBed() && hasClaimedBed() && !isMovementPausedForInteraction();
	}

	public boolean shouldRestInHome()
	{
		return shouldIdleInHome() && getWorld() instanceof ServerWorld world && world.isNight();
	}

	public boolean hasClaimedBed()
	{
		return this.dataTracker.get(SETTLER_HAS_CLAIMED_BED);
	}

	private void setHasClaimedBed(boolean hasClaimedBed)
	{
		this.dataTracker.set(SETTLER_HAS_CLAIMED_BED, hasClaimedBed);
	}

	private double getSquaredDistance(BlockPos a, BlockPos b)
	{
		if (a == null || b == null)
			return Double.MAX_VALUE;

		double dx = a.getX() - b.getX();
		double dy = a.getY() - b.getY();
		double dz = a.getZ() - b.getZ();
		return dx * dx + dy * dy + dz * dz;
	}
	
	@Override
	public void onDeath(DamageSource source)
	{
	    super.onDeath(source);
	    this.dropInventory();
	    if (!this.getWorld().isClient)
	    {
	    	if (getSettlement() != null)
	    	{
	    		getSettlement().updateStatistic("Deaths", 1);
		    	getSettlement().addGrave(new Grave(getSettlerName(), getSettlerExpertise(), "0/0/0", FrontierCalendarManager.getDateWithZero()));
	    	}
	    }
	}
	
	@Override
	public void dropInventory()
	{
		super.dropInventory();
		for (int i = 0; i < inventory.size(); i++)
		{
			ItemStack stack = inventory.getStack(i);
			if (!stack.isEmpty())
			{
				this.dropStack(stack);
				inventory.setStack(i, ItemStack.EMPTY); // clear inventory slot after dropping item
			}
		}
	}
	
	@Override
	public void remove(RemovalReason reason)
	{
		if (!this.getWorld().isClient && reason.shouldDestroy())
		{
			if (this.getServer() != null)
			{
				if (!isNomad() && SettlementManager.settlementExists(getSettlerFaction()))
				{
					removeSettlerFromSettlementData(uuid, getSettlerFaction(), getEntityWorld());
					SettlementManager.getSettlement(getSettlerFaction()).removeSettler(getUuid());
					SettlementManager.saveSettlements(getServer());
				}
				
				removeSettlerFromEntityData(this.getUuid(), this.getEntityWorld());
			}
			else
				Frontier.LOGGER.error("SettlerEntity() - getServer is null!");
		}
		super.remove(reason);
	}

	public void syncInventory()
	{
	    List<ItemStack> inventoryStacks = new ArrayList<>(inventory.size());
	    for (int i = 0; i < inventory.size(); i++)
	        inventoryStacks.add(inventory.getStack(i).copy());
	    for (ServerPlayerEntity player : PlayerLookup.tracking(this))
	        ServerPlayNetworking.send(player, new FrontierPayloads.SyncSettlerInventory(this.getId(), inventoryStacks));
	}

	public void setClientInventory(DefaultedList<ItemStack> inventory)
	{
	    this.inventory.clear();
	    for (int i = 0; i < inventory.size(); i++)
	        this.inventory.setStack(i, inventory.get(i));
	}
	
	public SimpleInventory getInventory() {
		return inventory;
	}
	
	@Override
    public int size() {
        return inventory.size();
    }

    @Override
    public boolean isEmpty() {
        return inventory.isEmpty();
    }

    @Override
    public ItemStack getStack(int slot) {
        return inventory.getStack(slot);
    }

    @Override
    public ItemStack removeStack(int slot, int amount) {
        return inventory.removeStack(slot, amount);
    }

    @Override
    public ItemStack removeStack(int slot) {
        return inventory.removeStack(slot);
    }

    @Override
    public void setStack(int slot, ItemStack stack) {
        inventory.setStack(slot, stack);
    }

    @Override
    public void markDirty() {
        inventory.markDirty();
    }

    @Override
    public boolean canPlayerUse(PlayerEntity player) {
        return true;
    }

    @Override
    public void clear() {
        inventory.clear();
    }
	
    @Override
    public boolean canImmediatelyDespawn(double distanceSquared) {
        return false;
    }
    
	@Override
	public Text getName()
	{
	    if (this.hasCustomName())
	        return this.getCustomName();
	    else 
	        return Text.of(getSettlerName());
	}
	
	public String getSettlerName() {
		return getSettlerFirstName() + " " + getSettlerLastName();
	}
	
	public void setSettlerName(String name) {
	    this.dataTracker.set(SETTLER_FULL_NAME, name);
	}
	
	public String getSettlerFirstName() {
	    return this.dataTracker.get(SETTLER_FIRST_NAME);
	}
	
	public void setSettlerFirstName(String name) {
	    this.dataTracker.set(SETTLER_FIRST_NAME, name);
	}
	
	public String getSettlerLastName() {
	    return this.dataTracker.get(SETTLER_LAST_NAME);
	}
	
	public void setSettlerLastName(String name) {
	    this.dataTracker.set(SETTLER_LAST_NAME, name);
	}

	public boolean isNomad() {
    	return getSettlerFaction().equalsIgnoreCase("N/A");
    }
	
	public String getSettlerFaction() {
	    return this.dataTracker.get(SETTLER_FACTION);
	}

	public void setSettlerFaction(String faction) {
	    this.dataTracker.set(SETTLER_FACTION, faction);
	}
	
	public String getSettlerProfession() {
	    return this.dataTracker.get(SETTLER_PROFESSION);
	}

	public void setSettlerProfession(String profession) {
	    this.dataTracker.set(SETTLER_PROFESSION, profession);
	}
	
	public String getSettlerExpertise() {
	    return this.dataTracker.get(SETTLER_EXPERTISE);
	}

	public void setSettlerExpertise(String expertise) {
	    this.dataTracker.set(SETTLER_EXPERTISE, expertise);
	}
	
	public int getSettlerMorale() {
	    return this.dataTracker.get(SETTLER_MORALE);
	}

	public void setSettlerMorale(int morale) {
	    this.dataTracker.set(SETTLER_MORALE, MathHelper.clamp(morale, 0, MAX_SETTLER_STAT));
	}
	
	public int getSettlerSkill() {
	    return this.dataTracker.get(SETTLER_SKILL);
	}

	public void setSettlerSkill(int skill) {
		int clampedSkill = MathHelper.clamp(skill, 0, MAX_SETTLER_STAT);
		this.dataTracker.set(SETTLER_SKILL, clampedSkill);
		this.settlerSkillXp = getXpFromSkill(clampedSkill);
	}

	public int getSettlerSkillXp() {
		return settlerSkillXp;
	}

	public void addSettlerSkillXp(int amount) {
		if (amount <= 0 || getSettlerSkill() >= MAX_SETTLER_STAT)
			return;

		settlerSkillXp = MathHelper.clamp(settlerSkillXp + amount, 0, MAX_SETTLER_SKILL_XP);
		this.dataTracker.set(SETTLER_SKILL, getSkillFromXp(settlerSkillXp));
		markDirty();
	}

	private static int getSkillFromXp(int xp) {
		return MathHelper.clamp((int) Math.floor(xp * (double) MAX_SETTLER_STAT / MAX_SETTLER_SKILL_XP), 0, MAX_SETTLER_STAT);
	}

	private static int getXpFromSkill(int skill) {
		return MathHelper.clamp((int) Math.round(skill * (double) MAX_SETTLER_SKILL_XP / MAX_SETTLER_STAT), 0, MAX_SETTLER_SKILL_XP);
	}
	
	public int getSettlerHunger() {
	    return this.dataTracker.get(SETTLER_HUNGER);
	}

	public void setSettlerHunger(int hunger) {
	    this.dataTracker.set(SETTLER_HUNGER, MathHelper.clamp(hunger, 0, MAX_SETTLER_STAT));
	}

	public boolean isHungry() {
	    return getSettlerHunger() <= SettlerEatFoodGoal.HUNGER_EAT_THRESHOLD;
	}

	public boolean needsFood() {
	    return getSettlerHunger() <= SettlerEatFoodGoal.HUNGER_ALERT_THRESHOLD;
	}

	public void restoreSettlerHunger(int amount) {
	    setSettlerHunger(getSettlerHunger() + amount);
	}

	public void decreaseSettlerHunger(int amount) {
	    setSettlerHunger(getSettlerHunger() - amount);
	}

	public boolean isEatingFood() {
	    return this.dataTracker.get(SETTLER_IS_EATING);
	}

	public void setEatingFood(boolean isEatingFood) {
	    this.dataTracker.set(SETTLER_IS_EATING, isEatingFood);
	}

	public boolean shouldContinueEatingMeal()
	{
		return continueEatingMeal;
	}

	public void setContinueEatingMeal(boolean continueEatingMeal)
	{
		this.continueEatingMeal = continueEatingMeal;
	}

	public void beginEatingFoodDisplay(ItemStack displayStack)
	{
		if (displayStack == null || displayStack.isEmpty())
			return;

		if (!isEatingFood())
			previousEatingMainHandStack = getEquippedStack(EquipmentSlot.MAINHAND).copy();

		setEatingFood(true);
		continueEatingMeal = true;
		equipStack(EquipmentSlot.MAINHAND, displayStack.copy());
	}

	public void clearEatingFoodDisplay()
	{
		if (isEatingFood())
			equipStack(EquipmentSlot.MAINHAND, previousEatingMainHandStack.copy());

		setEatingFood(false);
		previousEatingMainHandStack = ItemStack.EMPTY;
	}
	
	public String getSettlerGender() {
	    return this.dataTracker.get(SETTLER_GENDER);
	}

	public void setSettlerGender(String gender) {
	    this.dataTracker.set(SETTLER_GENDER, gender);
	}

	public int getSettlerTexture() {
	    return this.dataTracker.get(SETTLER_TEXTURE);
	}

	public void setSettlerTexture(int texture) {
	    this.dataTracker.set(SETTLER_TEXTURE, texture);
	}
	
	public double getMoveSpeed() {
		return moveSpeed;
	}

	public void setMoveSpeed(double moveSpeed) {
		this.moveSpeed = moveSpeed;
	}
	
	public Settlement getSettlement() {
		return SettlementManager.getSettlement(getSettlerFaction());
	}
	
	public HashMap<String, Integer> getStatistic() {
		return SettlementManager.getSettlement(getSettlerFaction()).getStatistics();
	}
	
	public void setGuiViewer(UUID playerUuid)
	{
		this.guiViewerUuid = playerUuid;
		this.guiViewerTicksRemaining = GUI_VIEWER_TIMEOUT_TICKS;
	}
	
	public void clearGuiViewer()
	{
		this.guiViewerUuid = null;
		this.guiViewerTicksRemaining = 0;
	}
	
	public boolean isGuiViewer(UUID playerUuid)
	{
		return this.guiViewerUuid != null && this.guiViewerUuid.equals(playerUuid);
	}

	public boolean isMovementPausedForInteraction()
	{
		return this.guiViewerUuid != null;
	}

	private boolean shouldContinueEatingThroughInteraction()
	{
		return getSettlerHunger() < SettlerEatFoodGoal.HUNGER_EAT_TARGET;
	}

	private void restoreReloadedEatingState(NbtCompound nbt)
	{
		boolean wasEatingFood = nbt.getBoolean("EatingFood");
		ItemStack mainHandStack = getEquippedStack(EquipmentSlot.MAINHAND);

		if (!wasEatingFood && !continueEatingMeal && isInventoryFood(mainHandStack) && getSettlerHunger() < SettlerEatFoodGoal.HUNGER_EAT_TARGET)
		{
			wasEatingFood = true;
			continueEatingMeal = true;
			previousEatingMainHandStack = ItemStack.EMPTY;
		}

		setEatingFood(wasEatingFood);
		if (!continueEatingMeal && wasEatingFood)
			continueEatingMeal = getSettlerHunger() < SettlerEatFoodGoal.HUNGER_EAT_TARGET;

		if (!isEatingFood() && isInventoryFood(mainHandStack))
			equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
	}

	private boolean isInventoryFood(ItemStack stack)
	{
		if (stack == null || stack.isEmpty() || !stack.contains(DataComponentTypes.FOOD))
			return false;

		for (int slot = 0; slot < inventory.size(); slot++)
		{
			ItemStack inventoryStack = inventory.getStack(slot);
			if (!inventoryStack.isEmpty() && inventoryStack.getItem() == stack.getItem())
				return true;
		}

		return false;
	}

	public static class StorageItemTarget
	{
		public final BlockPos containerPos;
		public final Item item;

		public StorageItemTarget(BlockPos containerPos, Item item)
		{
			this.containerPos = containerPos;
			this.item = item;
		}
	}

	public static class StorageItemsTarget
	{
		public final BlockPos containerPos;
		public final Map<Item, Integer> items;

		public StorageItemsTarget(BlockPos containerPos, Map<Item, Integer> items)
		{
			this.containerPos = containerPos;
			this.items = items;
		}
	}

	public enum StorageFetchResult
	{
		NO_TARGET,
		MOVING,
		LINGERING,
		TARGET_MISSING,
		TRANSFERRED,
		PARTIAL_TRANSFER,
		TRANSFER_FAILED
	}

	private static class CachedStructurePositions
	{
		private final List<BlockPos> positions;
		private final long createdAt;

		private CachedStructurePositions(List<BlockPos> positions, long createdAt)
		{
			this.positions = new ArrayList<>(positions);
			this.createdAt = createdAt;
		}
	}

	private static record StructureLookupCacheKey(
		String worldKey,
		UUID structureUuid,
		int tier,
		boolean constructed,
		BlockPos position,
		Direction facing,
		String lookupType,
		Block block)
	{
		private static StructureLookupCacheKey of(ServerWorld world, Structure structure, Block block, String lookupType)
		{
			return new StructureLookupCacheKey(
				world.getRegistryKey().getValue().toString(),
				structure.getUUID(),
				structure.getTier(),
				structure.isConstructed(),
				structure.getPosition(),
				structure.getFacing(),
				lookupType,
				block);
		}
	}

	private static class RotatedFootprint
	{
		private final int minX;
		private final int minZ;
		private final int maxX;
		private final int maxZ;

		private RotatedFootprint(int minX, int minZ, int maxX, int maxZ)
		{
			this.minX = minX;
			this.minZ = minZ;
			this.maxX = maxX;
			this.maxZ = maxZ;
		}
	}
}
