package com.frontier.entities.settler;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Comparator;

import com.frontier.Frontier;
import com.frontier.goals.architect.ArchitectState;
import com.frontier.goals.architect.BuildStructureGoal;
import com.frontier.goals.architect.GatherMaterialsGoal;
import com.frontier.goals.architect.GoToBuildSiteGoal;
import com.frontier.goals.architect.GoToTownHallGoal;
import com.frontier.goals.architect.IdleInTownHallGoal;
import com.frontier.goals.architect.RepairStructureGoal;
import com.frontier.goals.architect.UpgradeStructureGoal;
import com.frontier.settlements.Settlement;
import com.frontier.structures.Structure;
import com.frontier.structures.StructureType;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.BedBlock;
import net.minecraft.block.enums.BedPart;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

public class ArchitectEntity extends SettlerEntity
{
	private static final TrackedData<Integer> ARCHITECT_STATE = DataTracker.registerData(ArchitectEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Boolean> AUTO_REPAIR_ENABLED = DataTracker.registerData(ArchitectEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
	private static final TrackedData<Boolean> NEEDS_MATERIALS = DataTracker.registerData(ArchitectEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

	public static final Identifier[] ARCHITECT_TEXTURES_MALE = new Identifier[]
	{
	        Identifier.of("frontier", "textures/entity/architect/architect_male_0.png"),
	        Identifier.of("frontier", "textures/entity/architect/architect_male_1.png"),
	        Identifier.of("frontier", "textures/entity/architect/architect_male_2.png"),
	};
	
	public static final Identifier[] ARCHITECT_TEXTURES_FEMALE = new Identifier[]
	{
			Identifier.of("frontier", "textures/entity/architect/architect_female_0.png"),
			Identifier.of("frontier", "textures/entity/architect/architect_female_1.png"),
			Identifier.of("frontier", "textures/entity/architect/architect_female_2.png"),
	};
	
	private ArchitectState currentState = ArchitectState.GOING_TO_TOWNHALL;
	private UUID assignedStructureUuid;
	private boolean forceUpgradeMaterialGather;
	
	public ArchitectEntity(EntityType<? extends PathAwareEntity> entityType, World world)
	{
	    super(entityType, world);
	    if (!world.isClient)
		{
	    	getInventory().setStack(0, new ItemStack(Items.WOODEN_SHOVEL, 1));
		}
	}

	@Override
	protected void initDataTracker(DataTracker.Builder builder)
	{
		super.initDataTracker(builder);
		builder.add(ARCHITECT_STATE, ArchitectState.GOING_TO_TOWNHALL.ordinal());
		builder.add(AUTO_REPAIR_ENABLED, false);
		builder.add(NEEDS_MATERIALS, false);
	}
	
	@Override
	protected void initGoals()
	{
		super.initGoals();
	    this.goalSelector.add(2, new BuildStructureGoal(this, 0.45D));
	    this.goalSelector.add(3, new RepairStructureGoal(this, 0.45D));
	    this.goalSelector.add(4, new UpgradeStructureGoal(this, 0.45D));
	    this.goalSelector.add(5, new GatherMaterialsGoal(this, 0.45D));
	    this.goalSelector.add(6, new GoToBuildSiteGoal(this, 0.45D));
	    this.goalSelector.add(7, new GoToTownHallGoal(this, 0.45D));
	    this.goalSelector.add(8, new IdleInTownHallGoal(this, 0.4D));
	}
	
	@Override
	public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason spawnReason, EntityData entityData)
	{
		entityData = super.initialize(world, difficulty, spawnReason, entityData);
	    return entityData;
	}
	
	@Override
	public void mobTick() 
	{
	    super.mobTick();
	    if (!this.getWorld().isClient)
	    {
	    	if (this.getAir() < this.getMaxAir())
	    		this.setAir(this.getMaxAir());

	    	if (getState() == ArchitectState.BUILD_STRUCTURE || getState() == ArchitectState.UPGRADE_STRUCTURE)
	    		moveOutOfSuffocatingSpace();

            if (this.age % 20 == 0)
            	refreshBuildAssignment();
	    }
	}
	
	@Override
	public void onDeath(DamageSource source)
	{
		if (!this.getWorld().isClient)
			clearAssignedStructure();
		super.onDeath(source);
	}
	
	@Override
	public void remove(RemovalReason reason)
	{
		if (!this.getWorld().isClient)
			clearAssignedStructure();
		super.remove(reason);
	}

	@Override
	public boolean isInvulnerableTo(DamageSource damageSource)
	{
		if (damageSource.isOf(DamageTypes.DROWN) || damageSource.isOf(DamageTypes.IN_WALL) || damageSource.isOf(DamageTypes.FALLING_BLOCK) || damageSource.isOf(DamageTypes.FALL))
			return true;

		return super.isInvulnerableTo(damageSource);
	}
	
	@Override
	public ActionResult interactAt(PlayerEntity player, Vec3d hitPos, Hand hand)
	{
	    return super.interactAt(player, hitPos, hand);
	}

	@Override
	public void readCustomDataFromNbt(NbtCompound nbt)
	{
	    super.readCustomDataFromNbt(nbt);

	    if (nbt.contains("ArchitectState"))
	    {
	        try
	        {
	            String state = nbt.getString("ArchitectState");
	            this.currentState = ArchitectState.valueOf(state);
	        }
	        catch (IllegalArgumentException e)
	        {
	            this.currentState = ArchitectState.GOING_TO_TOWNHALL;
	        }
	    }
	    this.dataTracker.set(ARCHITECT_STATE, this.currentState.ordinal());
	    if (nbt.contains("AutoRepairEnabled"))
	    {
	    	this.dataTracker.set(AUTO_REPAIR_ENABLED, nbt.getBoolean("AutoRepairEnabled"));
	    	Frontier.LOGGER.info("Loaded auto repair for " + getSettlerName() + ": " + (isAutoRepairEnabled() ? "enabled" : "disabled"));
	    }

	    if (nbt.containsUuid("AssignedStructureUuid"))
	        this.assignedStructureUuid = nbt.getUuid("AssignedStructureUuid");
	    else
	        this.assignedStructureUuid = null;
	}

	@Override
	public void writeCustomDataToNbt(NbtCompound nbt)
	{
	    super.writeCustomDataToNbt(nbt);
	    nbt.putString("ArchitectState", this.currentState.name());
	    nbt.putBoolean("AutoRepairEnabled", isAutoRepairEnabled());
	    if (this.assignedStructureUuid != null)
	    	nbt.putUuid("AssignedStructureUuid", this.assignedStructureUuid);
	}
	
	@Override
    public Identifier[] getTextures(boolean isMale) {
        return isMale ? ARCHITECT_TEXTURES_MALE : ARCHITECT_TEXTURES_FEMALE;
    }
	
	public ArchitectState getState() {
		int stateIndex = this.dataTracker.get(ARCHITECT_STATE);
		if (stateIndex >= 0 && stateIndex < ArchitectState.values().length)
			this.currentState = ArchitectState.values()[stateIndex];

	    return this.currentState;
	}

	public void setState(ArchitectState state) {
	    if (this.currentState == state)
	    	return;
	    this.currentState = state;
	    this.dataTracker.set(ARCHITECT_STATE, state.ordinal());
	    if (!getWorld().isClient && state != ArchitectState.BUILD_STRUCTURE && state != ArchitectState.REPAIR_STRUCTURE && state != ArchitectState.UPGRADE_STRUCTURE)
	    	clearDisplayedWorkBlock();
	    Frontier.LOGGER.info("Architect state changed to: " + state);
	}

	public Structure getAssignedStructure()
	{
		if (assignedStructureUuid == null || getSettlement() == null)
			return null;

		return getSettlement().getStructureByUUID(assignedStructureUuid);
	}

	public UUID getAssignedStructureUuid()
	{
		return assignedStructureUuid;
	}

	public void setAssignedStructureUuid(UUID assignedStructureUuid)
	{
		this.assignedStructureUuid = assignedStructureUuid;
	}

	public void clearAssignedStructure()
	{
		Structure assignedStructure = getAssignedStructure();
		if (assignedStructure != null && getUuid() != null && getUuid().equals(assignedStructure.getAssignedArchitectUuid()))
			assignedStructure.clearAssignedArchitectUuid();

		this.assignedStructureUuid = null;
		this.forceUpgradeMaterialGather = false;
		setNeedsMaterials(false);
	}

	public boolean hasConstructedTownHall()
	{
		Settlement settlement = getSettlement();
		if (settlement == null)
			return false;

		for (Structure structure : settlement.getStructures())
			if (structure.getType() == StructureType.TOWNHALL && structure.isConstructed())
				return true;

		return false;
	}

	public boolean hasRequiredMaterials(ServerWorld world, Structure structure)
	{
		return getMissingMaterials(world, structure).isEmpty();
	}

	public ArchitectState getAssignedWorkResourceState(ServerWorld world, Structure structure)
	{
		if (world == null || structure == null)
			return getMaterialWaitState(world);

		Map<Item, Integer> missingMaterials = getMissingMaterials(world, structure);
		if (missingMaterials.isEmpty())
			return ArchitectState.GOING_TO_BUILD_SITE;

		if (hasAvailableMissingMaterials(world, missingMaterials))
			return ArchitectState.GATHER_MATERIALS;

		return getMaterialWaitState(world);
	}

	public ArchitectState updateAssignedWorkStateFromResources(ServerWorld world, Structure structure)
	{
		setNeedsMaterials(world != null && structure != null && !getMissingMaterials(world, structure).isEmpty());
		ArchitectState nextState = getAssignedWorkResourceState(world, structure);
		if (getState() != nextState)
			setState(nextState);
		return nextState;
	}

	public boolean hasAvailableMissingMaterials(ServerWorld world, Structure structure)
	{
		if (world == null || structure == null)
			return false;

		return hasAvailableMissingMaterials(world, getMissingMaterials(world, structure));
	}

	private boolean hasAvailableMissingMaterials(ServerWorld world, Map<Item, Integer> missingMaterials)
	{
		if (world == null || missingMaterials == null || missingMaterials.isEmpty())
			return false;

		Map<Item, Integer> availableMaterials = getAvailableStorageMaterials(world);
		for (Map.Entry<Item, Integer> entry : missingMaterials.entrySet())
			if (availableMaterials.getOrDefault(entry.getKey(), 0) > 0)
				return true;

		return false;
	}

	public boolean isInsideStructureBounds(Structure structure)
	{
		Box bounds = getStrictStructureBounds(structure);
		return bounds != null && bounds.expand(0.5D).contains(getX(), getY(), getZ());
	}

	public Map<Item, Integer> getMissingMaterials(ServerWorld world, Structure structure)
	{
		Map<Item, Integer> requiredMaterials = isUpgradeAssignment(structure)
			? structure.getUpgradeManager().getRemainingMaterialRequirements(world)
			: isRepairAssignment(structure)
				? structure.getRepairManager().getRemainingMaterialRequirements(world)
				: structure.getConstructionManager().getRemainingMaterialRequirements(world);
		Map<Item, Integer> inventoryCounts = getInventoryCounts();
		Map<Item, Integer> missingMaterials = new HashMap<>();

		for (Map.Entry<Item, Integer> entry : requiredMaterials.entrySet())
		{
			int missingCount = entry.getValue() - inventoryCounts.getOrDefault(entry.getKey(), 0);
			if (missingCount > 0)
				missingMaterials.put(entry.getKey(), missingCount);
		}

		return missingMaterials;
	}

	public int gatherMaterialsFromStorage(ServerWorld world, Structure storageStructure, Structure buildTarget)
	{
		if (storageStructure == null || buildTarget == null)
			return 0;

		int transferred = 0;
		for (BlockPos containerPos : getStorageContainerPositions(world, storageStructure))
		{
			Map<Item, Integer> missingMaterials = getMissingMaterials(world, buildTarget);
			if (missingMaterials.isEmpty())
				break;

			transferred += transferRequestedItemsFromContainer(world, containerPos, missingMaterials);
		}

		if (transferred > 0)
		{
			syncInventory();
			markDirty();
		}

		return transferred;
	}

	public SettlerEntity.StorageItemsTarget findMaterialContainerTarget(ServerWorld world, Structure storageStructure, Structure buildTarget)
	{
		if (world == null || storageStructure == null || buildTarget == null)
			return null;

		Map<Item, Integer> missingMaterials = getMissingMaterials(world, buildTarget);
		if (missingMaterials.isEmpty())
			return null;

		for (BlockPos containerPos : getStorageContainerPositions(world, storageStructure))
			if (containerHasAnyRequestedItem(world, containerPos, missingMaterials))
				return new SettlerEntity.StorageItemsTarget(containerPos, missingMaterials);

		return null;
	}

	public boolean consumeMaterialForBlock(BlockState blockState)
	{
		Structure assignedStructure = getAssignedStructure();
		if (assignedStructure != null && !assignedStructure.isConstructed() && assignedStructure.getConstructionManager().isFreeBuildBlock(blockState))
			return true;
		if (assignedStructure != null && isRepairAssignment(assignedStructure) && assignedStructure.getConstructionManager().isFreeBuildBlock(blockState))
			return true;

		if (isBedHead(blockState) || isDoorUpperHalf(blockState))
			return true;

		Item requiredItem = blockState.getBlock().asItem();
		if (requiredItem == Items.AIR)
			return true;

		for (int slot = 0; slot < getInventory().size(); slot++)
		{
			ItemStack stack = getInventory().getStack(slot);
			if (stack.isEmpty() || stack.getItem() != requiredItem)
				continue;

			stack.decrement(1);
			if (stack.isEmpty())
				getInventory().setStack(slot, ItemStack.EMPTY);

			syncInventory();
			markDirty();
			return true;
		}

		return false;
	}

	private boolean isBedHead(BlockState blockState)
	{
		return blockState != null
			&& blockState.getBlock() instanceof BedBlock
			&& blockState.contains(BedBlock.PART)
			&& blockState.get(BedBlock.PART) == BedPart.HEAD;
	}

	private boolean isDoorUpperHalf(BlockState blockState)
	{
		return blockState != null
			&& blockState.getBlock() instanceof DoorBlock
			&& blockState.contains(DoorBlock.HALF)
			&& blockState.get(DoorBlock.HALF) == DoubleBlockHalf.UPPER;
	}

	public Structure findNearestStorageWithMissingMaterials(ServerWorld world, Structure buildTarget)
	{
		Map<Item, Integer> missingMaterials = getMissingMaterials(world, buildTarget);
		if (missingMaterials.isEmpty())
			return null;

		Structure nearestStorage = null;
		double nearestDistance = Double.MAX_VALUE;

		for (Structure storageStructure : getConstructedStorageStructures())
		{
			if (!storageHasAnyNeededMaterials(world, storageStructure, missingMaterials))
				continue;

			BlockPos storagePos = storageStructure.getCenterGroundBlockPos();
			if (storagePos == null)
				storagePos = storageStructure.getPosition();

			double distance = this.getPos().squaredDistanceTo(Vec3d.ofCenter(storagePos));
			if (distance < nearestDistance)
			{
				nearestDistance = distance;
				nearestStorage = storageStructure;
			}
		}

		return nearestStorage;
	}
	
	public Structure findNearestStorageStructure()
	{
		Structure nearestStorage = null;
		double nearestDistance = Double.MAX_VALUE;

		for (Structure storageStructure : getConstructedStorageStructures())
		{
			BlockPos storagePos = storageStructure.getCenterGroundBlockPos();
			if (storagePos == null)
				storagePos = storageStructure.getPosition();

			double distance = this.getPos().squaredDistanceTo(Vec3d.ofCenter(storagePos));
			if (distance < nearestDistance)
			{
				nearestDistance = distance;
				nearestStorage = storageStructure;
			}
		}

		return nearestStorage;
	}

	public boolean hasExcessMaterialsInInventory()
	{
		for (int slot = 1; slot < getInventory().size(); slot++)
		{
			if (!getInventory().getStack(slot).isEmpty())
				return true;
		}

		return false;
	}

	public int discardDisposableMaterials()
	{
		int discarded = 0;
		for (int slot = 1; slot < getInventory().size(); slot++)
		{
			ItemStack stack = getInventory().getStack(slot);
			if (stack.isEmpty() || stack.getItem() != Blocks.DIRT.asItem())
				continue;

			discarded += stack.getCount();
			getInventory().setStack(slot, ItemStack.EMPTY);
		}

		if (discarded > 0)
		{
			syncInventory();
			markDirty();
		}

		return discarded;
	}

	public int depositExcessMaterialsToStorage(ServerWorld world)
	{
		if (world == null || !hasExcessMaterialsInInventory())
			return 0;

		int transferred = 0;
		for (Structure storageStructure : getDepositStorageStructures())
		{
			for (BlockPos containerPos : getStorageContainerPositions(world, storageStructure))
			{
				transferred += transferInventoryToContainer(world, containerPos, getInventory(), 1);
				if (!hasExcessMaterialsInInventory())
					break;
			}

			if (!hasExcessMaterialsInInventory())
				break;
		}

		if (transferred > 0)
		{
			syncInventory();
			markDirty();
		}

		return transferred;
	}

	public BlockPos findExcessMaterialDepositContainer(ServerWorld world)
	{
		if (world == null || !hasExcessMaterialsInInventory())
			return null;

		for (Structure storageStructure : getDepositStorageStructures())
			for (BlockPos containerPos : getStorageContainerPositions(world, storageStructure))
				if (world.getBlockEntity(containerPos) instanceof Inventory)
					return containerPos;

		return null;
	}

	public SettlerEntity.StorageFetchResult tickDepositExcessMaterialsToStorage(ServerWorld world, BlockPos containerPos, double speed)
	{
		return tickInventoryDepositToContainer(world, containerPos, getInventory(), 1, speed);
	}

	private List<Structure> getDepositStorageStructures()
	{
		return getConstructedStorageStructures().stream()
			.sorted(Comparator
				.comparingInt(this::getStorageDepositPriority)
				.thenComparingDouble(structure ->
				{
					BlockPos storagePos = structure.getCenterGroundBlockPos();
					if (storagePos == null)
						storagePos = structure.getPosition();
					return this.getPos().squaredDistanceTo(Vec3d.ofCenter(storagePos));
				}))
			.toList();
	}

	private List<Structure> getConstructedStorageStructures()
	{
		Settlement settlement = getSettlement();
		if (settlement == null)
			return List.of();

		return settlement.getStructures().stream()
			.filter(structure -> structure.isConstructed() && (structure.getType() == StructureType.TOWNHALL || structure.getType() == StructureType.WAREHOUSE))
			.toList();
	}

	private int getStorageDepositPriority(Structure structure)
	{
		if (structure == null)
			return Integer.MAX_VALUE;

		if (structure.getType() == StructureType.TOWNHALL)
			return 0;
		if (structure.getType() == StructureType.WAREHOUSE)
			return 1;
		return 2;
	}

	private ArchitectState getMaterialWaitState(ServerWorld world)
	{
		if (!hasConstructedTownHall())
			return ArchitectState.IDLE;

		Structure townHall = getConstructedTownHall();
		if (world != null && townHall != null && (isInsideStructure(world, townHall) || isInsideStructureBounds(townHall)))
			return ArchitectState.IDLE_IN_TOWNHALL;

		return ArchitectState.GOING_TO_TOWNHALL;
	}

	private Structure getConstructedTownHall()
	{
		Settlement settlement = getSettlement();
		if (settlement == null)
			return null;

		for (Structure structure : settlement.getStructures())
			if (structure.getType() == StructureType.TOWNHALL && structure.isConstructed())
				return structure;

		return null;
	}

	private boolean storageHasAnyNeededMaterials(ServerWorld world, Structure storageStructure, Map<Item, Integer> missingMaterials)
	{
		Map<Item, Integer> availableMaterials = new HashMap<>();
		for (BlockPos containerPos : getStorageContainerPositions(world, storageStructure))
			addContainerMaterials(world, containerPos, availableMaterials);

		for (Map.Entry<Item, Integer> entry : missingMaterials.entrySet())
		{
			if (availableMaterials.getOrDefault(entry.getKey(), 0) > 0)
				return true;
		}

		return false;
	}

	private Map<Item, Integer> getAvailableStorageMaterials(ServerWorld world)
	{
		Map<Item, Integer> availableMaterials = new HashMap<>();
		for (Structure storageStructure : getConstructedStorageStructures())
			for (BlockPos containerPos : getStorageContainerPositions(world, storageStructure))
				addContainerMaterials(world, containerPos, availableMaterials);

		return availableMaterials;
	}

	private void addContainerMaterials(ServerWorld world, BlockPos containerPos, Map<Item, Integer> availableMaterials)
	{
		if (!(world.getBlockEntity(containerPos) instanceof Inventory inventory))
			return;

		for (int slot = 0; slot < inventory.size(); slot++)
		{
			ItemStack stack = inventory.getStack(slot);
			if (!stack.isEmpty())
				availableMaterials.merge(stack.getItem(), stack.getCount(), Integer::sum);
		}
	}

	private Map<Item, Integer> getInventoryCounts()
	{
		Map<Item, Integer> inventoryCounts = new HashMap<>();
		for (int slot = 0; slot < getInventory().size(); slot++)
		{
			ItemStack stack = getInventory().getStack(slot);
			if (!stack.isEmpty())
				inventoryCounts.merge(stack.getItem(), stack.getCount(), Integer::sum);
		}
		return inventoryCounts;
	}

	private void moveOutOfSuffocatingSpace()
	{
		BlockPos currentPos = getBlockPos();
		if (!isSuffocatingSpace(currentPos))
			return;

		BlockPos safePos = findNearestSafeStandingPos(currentPos, 4);
		if (safePos == null)
			return;

		getNavigation().stop();
		setVelocity(Vec3d.ZERO);
		refreshPositionAndAngles(safePos.getX() + 0.5D, safePos.getY(), safePos.getZ() + 0.5D, getYaw(), getPitch());
	}

	private BlockPos findNearestSafeStandingPos(BlockPos origin, int radius)
	{
		for (int searchRadius = 1; searchRadius <= radius; searchRadius++)
		{
			for (int yOffset = -1; yOffset <= 2; yOffset++)
			{
				for (int xOffset = -searchRadius; xOffset <= searchRadius; xOffset++)
				{
					for (int zOffset = -searchRadius; zOffset <= searchRadius; zOffset++)
					{
						if (Math.abs(xOffset) != searchRadius && Math.abs(zOffset) != searchRadius)
							continue;

						BlockPos candidate = origin.add(xOffset, yOffset, zOffset);
						if (isSafeStandingPos(candidate))
							return candidate;
					}
				}
			}
		}

		return null;
	}

	private boolean isSafeStandingPos(BlockPos pos)
	{
		if (isSuffocatingSpace(pos))
			return false;

		BlockState floorState = getWorld().getBlockState(pos.down());
		return !floorState.getCollisionShape(getWorld(), pos.down()).isEmpty();
	}

	private boolean isSuffocatingSpace(BlockPos pos)
	{
		BlockState feetState = getWorld().getBlockState(pos);
		BlockState headState = getWorld().getBlockState(pos.up());
		return isSuffocatingBlock(feetState, pos) || isSuffocatingBlock(headState, pos.up());
	}

	private boolean isSuffocatingBlock(BlockState state, BlockPos pos)
	{
		return !state.isAir() && state.shouldSuffocate(getWorld(), pos);
	}

	private void refreshBuildAssignment()
	{
		if (getSettlement() == null || !(getWorld() instanceof ServerWorld world))
			return;

		Structure assignedStructure = getAssignedStructure();
		if (assignedStructureUuid != null && assignedStructure == null)
		{
			Frontier.LOGGER.warn("Architect lost assigned structure " + assignedStructureUuid + ", resetting job state.");
			clearAssignedStructure();
			if (getState() == ArchitectState.GATHER_MATERIALS || getState() == ArchitectState.GOING_TO_BUILD_SITE || getState() == ArchitectState.BUILD_STRUCTURE)
				setState(hasConstructedTownHall() ? ArchitectState.GOING_TO_TOWNHALL : ArchitectState.IDLE);
			assignedStructure = null;
		}

		if (assignedStructure != null)
		{
			if (isRepairAssignment(assignedStructure))
			{
				if (assignedStructure.isUpgrading() || assignedStructure.isConstructing())
				{
					clearAssignedStructure();
					setState(hasConstructedTownHall() ? ArchitectState.GOING_TO_TOWNHALL : ArchitectState.IDLE);
					return;
				}

				updateAssignedWorkStateUnlessActive(world, assignedStructure, ArchitectState.REPAIR_STRUCTURE);
				return;
			}
			
			if (isUpgradeAssignment(assignedStructure))
			{
				if (!assignedStructure.isUpgrading() || assignedStructure.requiresRepair())
				{
					clearAssignedStructure();
					setState(hasConstructedTownHall() ? ArchitectState.GOING_TO_TOWNHALL : ArchitectState.IDLE);
					return;
				}

				if (assignedStructure.getAssignedArchitectUuid() != null && !assignedStructure.getAssignedArchitectUuid().equals(getUuid()))
				{
					clearAssignedStructure();
					if (isWorkState())
						setState(hasConstructedTownHall() ? ArchitectState.GOING_TO_TOWNHALL : ArchitectState.IDLE);
					return;
				}

				if (assignedStructure.getAssignedArchitectUuid() == null && getUuid() != null)
					assignedStructure.setAssignedArchitectUuid(getUuid());

				updateAssignedWorkStateUnlessActive(world, assignedStructure, ArchitectState.UPGRADE_STRUCTURE);
				return;
			}

			if (assignedStructure.isConstructed() || !assignedStructure.canConstruct() || assignedStructure.isPlayerManaged())
			{
				clearAssignedStructure();
				if (isWorkState())
					setState(hasConstructedTownHall() ? ArchitectState.GOING_TO_TOWNHALL : ArchitectState.IDLE);
				return;
			}

			if (assignedStructure.getAssignedArchitectUuid() != null && !assignedStructure.getAssignedArchitectUuid().equals(getUuid()))
			{
				clearAssignedStructure();
				if (isWorkState())
					setState(hasConstructedTownHall() ? ArchitectState.GOING_TO_TOWNHALL : ArchitectState.IDLE);
				return;
			}

			if (assignedStructure.getAssignedArchitectUuid() == null && getUuid() != null)
				assignedStructure.setAssignedArchitectUuid(getUuid());

			updateAssignedWorkStateUnlessActive(world, assignedStructure, ArchitectState.BUILD_STRUCTURE);
			return;
		}

		if (!canLeaveTownHallForWork())
			return;
		
		Structure nextUpgradeStructure = getNextUpgradingStructure();
		if (nextUpgradeStructure != null)
		{
			nextUpgradeStructure.setAssignedArchitectUuid(getUuid());
			setAssignedStructureUuid(nextUpgradeStructure.getUUID());
			updateAssignedWorkStateFromResources(world, nextUpgradeStructure);
			Frontier.LOGGER.info("Architect assigned to continue upgrade: " + nextUpgradeStructure.getUUID() + " tier " + nextUpgradeStructure.getTier());
			return;
		}

		Structure nextStructure = getNextPendingStructure();
		if (nextStructure != null)
		{
			nextStructure.setAssignedArchitectUuid(getUuid());
			setAssignedStructureUuid(nextStructure.getUUID());
			updateAssignedWorkStateFromResources(world, nextStructure);
			Frontier.LOGGER.info("Architect assigned to build structure: " + nextStructure.getUUID());
			return;
		}

		Structure nextRepairStructure = getNextDamagedStructure(world);
		if (nextRepairStructure != null)
		{
			nextRepairStructure.setAssignedArchitectUuid(getUuid());
			setAssignedStructureUuid(nextRepairStructure.getUUID());
			updateAssignedWorkStateFromResources(world, nextRepairStructure);
			Frontier.LOGGER.info("Architect assigned to repair structure: " + nextRepairStructure.getUUID() + " tier " + nextRepairStructure.getTier());
		}
	}

	private boolean canLeaveTownHallForWork()
	{
		return getState() == ArchitectState.IDLE || getState() == ArchitectState.IDLE_IN_TOWNHALL || !hasConstructedTownHall();
	}

	private void updateAssignedWorkStateUnlessActive(ServerWorld world, Structure assignedStructure, ArchitectState activeWorkState)
	{
		if (getState() == ArchitectState.GOING_TO_BUILD_SITE || getState() == activeWorkState)
			return;

		updateAssignedWorkStateFromResources(world, assignedStructure);
	}

	private Structure getNextPendingStructure()
	{
		Settlement settlement = getSettlement();
		if (settlement == null)
			return null;

		for (Structure structure : settlement.getStructures())
		{
			if (!structure.isConstructed() && structure.isArchitectManaged() && structure.canConstruct() && isStructureAvailableForAssignment(structure))
				return structure;
		}

		return null;
	}
	
	private Structure getNextUpgradingStructure()
	{
		Settlement settlement = getSettlement();
		if (settlement == null)
			return null;

		for (Structure structure : settlement.getStructures())
		{
			if (structure.isConstructed() && structure.isUpgrading() && !structure.requiresRepair() && !structure.isConstructing() && isStructureAvailableForAssignment(structure))
				return structure;
		}

		return null;
	}

	private boolean isStructureAvailableForAssignment(Structure structure)
	{
		if (structure == null)
			return false;
		
		clearStaleAssignedArchitect(structure);

		return structure.getAssignedArchitectUuid() == null || structure.getAssignedArchitectUuid().equals(getUuid());
	}
	
	private void clearStaleAssignedArchitect(Structure structure)
	{
		if (structure == null)
			return;

		UUID assignedArchitectUuid = structure.getAssignedArchitectUuid();
		if (assignedArchitectUuid == null || assignedArchitectUuid.equals(getUuid()))
			return;

		Settlement settlement = getSettlement();
		if (settlement == null)
		{
			structure.clearAssignedArchitectUuid();
			return;
		}

		SettlerEntity assignedSettler = settlement.getSettlerByUUID(assignedArchitectUuid);
		if (!(assignedSettler instanceof ArchitectEntity assignedArchitect))
		{
			structure.clearAssignedArchitectUuid();
			return;
		}

		if (assignedArchitect.isRemoved() || !assignedArchitect.isAlive())
		{
			structure.clearAssignedArchitectUuid();
			return;
		}

		if (getWorld() instanceof ServerWorld world)
		{
			if (!(world.getEntity(assignedArchitectUuid) instanceof ArchitectEntity liveArchitect) || liveArchitect.isRemoved() || !liveArchitect.isAlive())
				structure.clearAssignedArchitectUuid();
		}
	}

	public boolean isRepairAssignment(Structure structure)
	{
		return structure != null && structure.isConstructed() && structure.requiresRepair();
	}
	
	public boolean isUpgradeAssignment(Structure structure)
	{
		return structure != null && structure.isConstructed() && structure.isUpgrading();
	}
	
	public boolean canAcceptManualRepairAssignment()
	{
		return canAcceptManualWorkAssignment();
	}
	
	public boolean canAcceptManualUpgradeAssignment()
	{
		return canAcceptManualWorkAssignment();
	}
	
	private boolean canAcceptManualWorkAssignment()
	{
		return getAssignedStructure() == null
			&& (getState() == ArchitectState.IDLE
				|| getState() == ArchitectState.IDLE_IN_TOWNHALL
				|| getState() == ArchitectState.GOING_TO_TOWNHALL
				|| !hasConstructedTownHall());
	}
	
	public boolean assignRepairStructure(Structure structure)
	{
		if (structure == null || getUuid() == null)
			return false;

		Structure currentAssignment = getAssignedStructure();
		if (currentAssignment != null && !currentAssignment.getUUID().equals(structure.getUUID()))
			return false;

		if (structure.getAssignedArchitectUuid() != null && !structure.getAssignedArchitectUuid().equals(getUuid()))
			return false;

		structure.setAssignedArchitectUuid(getUuid());
		setAssignedStructureUuid(structure.getUUID());
		getNavigation().stop();
		clearDisplayedWorkBlock();
		if (getWorld() instanceof ServerWorld world)
			updateAssignedWorkStateFromResources(world, structure);
		else
			setState(ArchitectState.GATHER_MATERIALS);
		return true;
	}
	
	public boolean assignUpgradeStructure(Structure structure)
	{
		if (structure == null || getUuid() == null)
			return false;

		Structure currentAssignment = getAssignedStructure();
		if (currentAssignment != null && !currentAssignment.getUUID().equals(structure.getUUID()))
			return false;

		if (structure.getAssignedArchitectUuid() != null && !structure.getAssignedArchitectUuid().equals(getUuid()))
			return false;

		structure.setAssignedArchitectUuid(getUuid());
		setAssignedStructureUuid(structure.getUUID());
		this.forceUpgradeMaterialGather = structure.isUpgrading();
		getNavigation().stop();
		clearDisplayedWorkBlock();
		if (getWorld() instanceof ServerWorld world)
			updateAssignedWorkStateFromResources(world, structure);
		else
			setState(ArchitectState.GATHER_MATERIALS);
		return true;
	}
	
	public boolean shouldForceUpgradeMaterialGather()
	{
		return forceUpgradeMaterialGather;
	}
	
	public void clearForcedUpgradeMaterialGather()
	{
		this.forceUpgradeMaterialGather = false;
	}

	private Structure getNextDamagedStructure(ServerWorld world)
	{
		Settlement settlement = getSettlement();
		if (!isAutoRepairEnabled() || settlement == null)
			return null;

		for (Structure structure : settlement.getStructures())
		{
			if (!structure.isConstructed() || structure.isConstructing() || structure.isUpgrading() || !isStructureAvailableForAssignment(structure))
				continue;

			if (!structure.requiresRepair() && structure.isDamaged(world))
				structure.setRepair(true);

			if (structure.requiresRepair())
				return structure;
		}

		return null;
	}

	private boolean isWorkState()
	{
		return getState() == ArchitectState.GATHER_MATERIALS
			|| getState() == ArchitectState.GOING_TO_BUILD_SITE
			|| getState() == ArchitectState.BUILD_STRUCTURE
			|| getState() == ArchitectState.REPAIR_STRUCTURE
			|| getState() == ArchitectState.UPGRADE_STRUCTURE;
	}

	public void playBlockPlaceSound(ServerWorld world, BlockPos pos, BlockState blockState)
	{
		if (world == null || pos == null || blockState == null)
			return;

		BlockSoundGroup soundGroup = blockState.getSoundGroup();
		world.playSound(null, pos, soundGroup.getPlaceSound(), SoundCategory.BLOCKS, (soundGroup.getVolume() + 1.0F) / 2.0F, soundGroup.getPitch() * 0.8F);
	}

	public void setDisplayedWorkBlock(BlockState blockState)
	{
		if (getWorld().isClient)
			return;

		if (blockState == null)
		{
			clearDisplayedWorkBlock();
			return;
		}

		ItemStack displayStack = new ItemStack(blockState.getBlock().asItem());
		if (displayStack.isEmpty())
		{
			clearDisplayedWorkBlock();
			return;
		}

		displayStack.setCount(1);
		ItemStack currentStack = getEquippedStack(EquipmentSlot.MAINHAND);
		if (ItemStack.areEqual(currentStack, displayStack))
			return;

		equipStack(EquipmentSlot.MAINHAND, displayStack);
	}

	public void clearDisplayedWorkBlock()
	{
		if (getWorld().isClient)
			return;

		if (getEquippedStack(EquipmentSlot.MAINHAND).isEmpty())
			return;

		equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
	}

	public boolean isBuildAnimating()
	{
		int stateIndex = this.dataTracker.get(ARCHITECT_STATE);
		if (stateIndex < 0 || stateIndex >= ArchitectState.values().length)
			return false;

		ArchitectState syncedState = ArchitectState.values()[stateIndex];
		return syncedState == ArchitectState.BUILD_STRUCTURE || syncedState == ArchitectState.REPAIR_STRUCTURE || syncedState == ArchitectState.UPGRADE_STRUCTURE;
	}

	public boolean isAutoRepairEnabled()
	{
		return this.dataTracker.get(AUTO_REPAIR_ENABLED);
	}

	public void setAutoRepairEnabled(boolean autoRepairEnabled)
	{
		this.dataTracker.set(AUTO_REPAIR_ENABLED, autoRepairEnabled);
	}

	public boolean needsMaterials()
	{
		return this.dataTracker.get(NEEDS_MATERIALS);
	}

	private void setNeedsMaterials(boolean needsMaterials)
	{
		this.dataTracker.set(NEEDS_MATERIALS, needsMaterials);
	}
}
