package com.frontier.structures.settlement;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.frontier.Frontier;
import com.frontier.entities.settler.ArchitectEntity;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.settlements.SettlementManager;
import com.frontier.structures.BlockStateHelper;
import com.frontier.structures.Structure;
import com.frontier.structures.StructureType;

import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.enums.BedPart;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

public class House extends Structure
{
	private static final int BED_REFRESH_INTERVAL_TICKS = 100;

	private final Map<BlockPos, UUID> bedClaims = new HashMap<>();
	private final Map<BlockPos, Block> originalBedBlocks = new HashMap<>();

    public House(String name, String faction, BlockPos position, Direction facing)
    {
        super(name, faction, getHouseType(name), position, facing);
        SettlementManager.updateStatistic(faction, "Housing", 1);
        this.setMaxTier(1);
    }
    
    @Override
	protected void update(ServerWorld world)
	{
    	if (!isActive() || !isConstructed())
    		return;

    	int refreshOffset = Math.floorMod(getUUID().hashCode(), BED_REFRESH_INTERVAL_TICKS);
    	if (world.getTime() % BED_REFRESH_INTERVAL_TICKS != refreshOffset)
    		return;

    	if (refreshBedClaims(world))
    		SettlementManager.requestDeferredSave(world.getServer());
	}

    @Override
    protected void onConstruction(ServerWorld world)
    {
    	if (isBlueprintTypeName(this.getName()))
    		this.setName(getDisplayName());
    	setActive(true);
    	refreshBedClaims(world);
    	SettlementManager.requestDeferredSave(world.getServer(), 100);
    	Frontier.LOGGER.info("Constructed " + this.getName() + " at (" + position + ")");
    }

    public boolean refreshBedClaims(ServerWorld world)
    {
    	List<BlockPos> currentBeds = sortBedsByClaimPriority(scanBedFootPositions(world));
    	rememberOriginalBedBlocks(world, currentBeds);
    	boolean changed = clearStaleClaims();
    	Set<BlockPos> claimableBeds = selectClaimableBeds(currentBeds);
    	Set<BlockPos> invalidBeds = new HashSet<>(currentBeds);
    	invalidBeds.removeAll(claimableBeds);

    	Set<BlockPos> knownBeds = new HashSet<>(bedClaims.keySet());
    	for (BlockPos bedPos : knownBeds)
    	{
    		if (!claimableBeds.contains(bedPos))
    		{
    			bedClaims.remove(bedPos);
    			changed = true;
    		}
    	}

    	for (BlockPos bedPos : claimableBeds)
    	{
    		if (!bedClaims.containsKey(bedPos))
    		{
    			bedClaims.put(bedPos, null);
    			changed = true;
    		}
    	}

    	for (Map.Entry<BlockPos, UUID> entry : bedClaims.entrySet())
    	{
    		applyBedClaimColor(world, entry.getKey(), entry.getValue() != null);
    	}

    	for (BlockPos bedPos : invalidBeds)
    		applyBedColor(world, bedPos, Blocks.RED_BED);

    	return changed;
    }

    private boolean clearStaleClaims()
    {
    	boolean changed = false;
    	for (Map.Entry<BlockPos, UUID> entry : bedClaims.entrySet())
    	{
    		if (isStaleClaim(entry.getValue()))
    		{
    			entry.setValue(null);
    			changed = true;
    		}
    	}
    	return changed;
    }

    private Set<BlockPos> selectClaimableBeds(List<BlockPos> currentBeds)
    {
    	Set<BlockPos> claimableBeds = new HashSet<>();
    	int maxClaimableBeds = getMaxClaimableBeds();
    	if (maxClaimableBeds <= 0)
    		return claimableBeds;

    	for (BlockPos bedPos : currentBeds)
    	{
    		if (bedClaims.get(bedPos) == null)
    			continue;

    		claimableBeds.add(bedPos);
    		if (claimableBeds.size() >= maxClaimableBeds)
    			return claimableBeds;
    	}

    	for (BlockPos bedPos : currentBeds)
    	{
    		claimableBeds.add(bedPos);
    		if (claimableBeds.size() >= maxClaimableBeds)
    			break;
    	}

    	return claimableBeds;
    }

    public void clearBedClaimsAndRestoreBeds(ServerWorld world)
    {
    	Set<BlockPos> bedPositions = new HashSet<>(scanBedFootPositions(world));
    	bedPositions.addAll(originalBedBlocks.keySet());
    	bedPositions.addAll(bedClaims.keySet());

    	for (BlockPos bedPos : bedPositions)
    	{
    		Block originalBedBlock = originalBedBlocks.get(bedPos);
    		if (originalBedBlock != null)
    			applyBedColor(world, bedPos, originalBedBlock);
    	}

    	bedClaims.clear();
    	originalBedBlocks.clear();
    }

    public boolean breakBedWithOriginalDrop(ServerWorld world, BlockPos brokenPos, BlockState brokenState, boolean dropItem)
    {
    	BlockPos footPos = normalizeBedFootPos(world, brokenPos);
    	if (footPos == null)
    		return false;

    	Block originalBedBlock = originalBedBlocks.get(footPos);
    	if (originalBedBlock == null)
    		return false;

    	Direction facing = getBedFacing(world, footPos, brokenState);
    	if (facing == null)
    		return false;

    	if (dropItem && originalBedBlock.asItem() != Items.AIR)
    		Block.dropStack(world, footPos, new ItemStack(originalBedBlock.asItem()));

    	BlockPos headPos = footPos.offset(facing);
    	int flags = Block.NOTIFY_LISTENERS | Block.FORCE_STATE;
    	world.setBlockState(footPos, Blocks.AIR.getDefaultState(), flags);
    	world.setBlockState(headPos, Blocks.AIR.getDefaultState(), flags);
    	bedClaims.remove(footPos);
    	originalBedBlocks.remove(footPos);
    	return true;
    }

    public boolean hasRememberedOriginalBed(ServerWorld world, BlockPos pos)
    {
    	BlockPos footPos = normalizeBedFootPos(world, pos);
    	return footPos != null && originalBedBlocks.containsKey(footPos);
    }

    public boolean hasBedClaim(UUID settlerUuid)
    {
    	if (settlerUuid == null)
    		return false;

    	return bedClaims.containsValue(settlerUuid);
    }

    public BlockPos getClaimedBed(UUID settlerUuid)
    {
    	if (settlerUuid == null)
    		return null;

    	for (Map.Entry<BlockPos, UUID> entry : bedClaims.entrySet())
    		if (settlerUuid.equals(entry.getValue()))
    			return entry.getKey();

    	return null;
    }

    public BlockPos findNearestUnclaimedBed(ServerWorld world, BlockPos origin)
    {
    	refreshBedClaims(world);

    	BlockPos nearestBed = null;
    	double nearestDistance = Double.MAX_VALUE;
    	for (Map.Entry<BlockPos, UUID> entry : bedClaims.entrySet())
    	{
    		if (entry.getValue() != null)
    			continue;

    		double distance = getSquaredDistance(origin, entry.getKey());
    		if (distance < nearestDistance)
    		{
    			nearestDistance = distance;
    			nearestBed = entry.getKey();
    		}
    	}

    	return nearestBed;
    }

    public boolean claimBed(ServerWorld world, BlockPos bedPos, UUID settlerUuid)
    {
    	if (bedPos == null || settlerUuid == null)
    		return false;

    	refreshBedClaims(world);

    	BlockPos normalizedBedPos = normalizeBedFootPos(world, bedPos);
    	if (normalizedBedPos == null)
    		return false;

    	UUID existingClaim = bedClaims.get(normalizedBedPos);
    	if (existingClaim != null && !existingClaim.equals(settlerUuid))
    		return false;

    	if (settlerUuid.equals(existingClaim))
    		return true;

    	clearClaimForSettler(settlerUuid);
    	bedClaims.put(normalizedBedPos, settlerUuid);
    	applyBedClaimColor(world, normalizedBedPos, true);
    	SettlementManager.requestDeferredSave(world.getServer());
    	return true;
    }

    public NbtList writeBedClaimsToNbt()
    {
    	NbtList list = new NbtList();
    	for (Map.Entry<BlockPos, UUID> entry : bedClaims.entrySet())
    	{
    		NbtCompound bedNbt = new NbtCompound();
    		bedNbt.putLong("Position", entry.getKey().asLong());
    		if (entry.getValue() != null)
    			bedNbt.putUuid("SettlerUuid", entry.getValue());
    		list.add(bedNbt);
    	}
    	return list;
    }

    public NbtList writeOriginalBedBlocksToNbt()
    {
    	NbtList list = new NbtList();
    	for (Map.Entry<BlockPos, Block> entry : originalBedBlocks.entrySet())
    	{
    		NbtCompound bedNbt = new NbtCompound();
    		bedNbt.putLong("Position", entry.getKey().asLong());
    		bedNbt.putString("Block", Registries.BLOCK.getId(entry.getValue()).toString());
    		list.add(bedNbt);
    	}
    	return list;
    }

    public void readBedClaimsFromNbt(NbtList list)
    {
    	bedClaims.clear();
    	for (int i = 0; i < list.size(); i++)
    	{
    		NbtCompound bedNbt = list.getCompound(i);
    		BlockPos bedPos = BlockPos.fromLong(bedNbt.getLong("Position"));
    		UUID settlerUuid = bedNbt.containsUuid("SettlerUuid") ? bedNbt.getUuid("SettlerUuid") : null;
    		bedClaims.put(bedPos, settlerUuid);
    	}
    }

    public void readOriginalBedBlocksFromNbt(NbtList list)
    {
    	originalBedBlocks.clear();
    	for (int i = 0; i < list.size(); i++)
    	{
    		NbtCompound bedNbt = list.getCompound(i);
    		BlockPos bedPos = BlockPos.fromLong(bedNbt.getLong("Position"));
    		Block block = Registries.BLOCK.get(Identifier.of(bedNbt.getString("Block")));
    		if (block instanceof BedBlock)
    			originalBedBlocks.put(bedPos, block);
    	}
    }

    private Set<BlockPos> scanBedFootPositions(ServerWorld world)
    {
    	Set<BlockPos> bedPositions = new HashSet<>();
    	StructureBounds bounds = getBounds();
    	if (bounds == null)
    		return bedPositions;

    	for (BlockPos pos : BlockPos.iterate(bounds.minPos, bounds.maxPos))
    	{
    		BlockPos footPos = normalizeBedFootPos(world, pos);
    		if (footPos != null && bounds.contains(footPos))
    			bedPositions.add(footPos);
    	}

    	return bedPositions;
    }

    private List<BlockPos> sortBedsByClaimPriority(Set<BlockPos> bedPositions)
    {
    	List<BlockPos> sortedBeds = new ArrayList<>(bedPositions);
    	BlockPos anchor = getClaimPriorityAnchor();
    	sortedBeds.sort(Comparator
    		.comparingDouble((BlockPos pos) -> getSquaredDistance(anchor, pos))
    		.thenComparingInt(BlockPos::getY)
    		.thenComparingInt(BlockPos::getX)
    		.thenComparingInt(BlockPos::getZ));
    	return sortedBeds;
    }

    private void rememberOriginalBedBlocks(ServerWorld world, List<BlockPos> bedPositions)
    {
    	Set<BlockPos> currentBedSet = new HashSet<>(bedPositions);
    	originalBedBlocks.keySet().removeIf(bedPos -> !currentBedSet.contains(bedPos));

    	for (BlockPos bedPos : bedPositions)
    	{
    		if (originalBedBlocks.containsKey(bedPos))
    			continue;

    		Block block = world.getBlockState(bedPos).getBlock();
    		if (block instanceof BedBlock)
    			originalBedBlocks.put(bedPos, block);
    	}
    }

    private BlockPos getClaimPriorityAnchor()
    {
    	if (getCustomEntrancePos() != null)
    		return getCustomEntrancePos();

    	BlockPos centerPos = getCenterGroundBlockPos();
    	return centerPos != null ? centerPos : getPosition();
    }

    private BlockPos normalizeBedFootPos(ServerWorld world, BlockPos pos)
    {
    	BlockState state = world.getBlockState(pos);
    	if (!(state.getBlock() instanceof BedBlock) || !state.contains(BedBlock.PART) || !state.contains(BedBlock.FACING))
    		return null;

    	if (state.get(BedBlock.PART) == BedPart.HEAD)
    		return pos.offset(state.get(BedBlock.FACING).getOpposite());

    	return pos.toImmutable();
    }

    private Direction getBedFacing(ServerWorld world, BlockPos footPos, BlockState fallbackState)
    {
    	BlockState footState = world.getBlockState(footPos);
    	if (footState.getBlock() instanceof BedBlock && footState.contains(BedBlock.FACING))
    		return footState.get(BedBlock.FACING);

    	if (fallbackState != null && fallbackState.getBlock() instanceof BedBlock && fallbackState.contains(BedBlock.FACING))
    		return fallbackState.get(BedBlock.FACING);

    	return null;
    }

    private void applyBedClaimColor(ServerWorld world, BlockPos footPos, boolean claimed)
    {
    	applyBedColor(world, footPos, claimed ? Blocks.GREEN_BED : Blocks.YELLOW_BED);
    }

    private void applyBedColor(ServerWorld world, BlockPos footPos, Block bedBlock)
    {
    	BlockState footState = world.getBlockState(footPos);
    	if (!(footState.getBlock() instanceof BedBlock) || !footState.contains(BedBlock.FACING))
    		return;

    	Direction facing = footState.get(BedBlock.FACING);
    	BlockPos headPos = footPos.offset(facing);
    	BlockState headState = world.getBlockState(headPos);
    	if (!(headState.getBlock() instanceof BedBlock))
    		return;

    	int flags = Block.NOTIFY_LISTENERS | Block.FORCE_STATE;
    	world.setBlockState(footPos, copyBedProperties(bedBlock.getDefaultState(), footState, BedPart.FOOT), flags);
    	world.setBlockState(headPos, copyBedProperties(bedBlock.getDefaultState(), headState, BedPart.HEAD), flags);
    }

    private BlockState copyBedProperties(BlockState targetState, BlockState sourceState, BedPart bedPart)
    {
    	if (sourceState.contains(BedBlock.FACING))
    		targetState = targetState.with(BedBlock.FACING, sourceState.get(BedBlock.FACING));
    	if (targetState.contains(BedBlock.PART))
    		targetState = targetState.with(BedBlock.PART, bedPart);
    	if (sourceState.contains(BedBlock.OCCUPIED) && targetState.contains(BedBlock.OCCUPIED))
    		targetState = targetState.with(BedBlock.OCCUPIED, sourceState.get(BedBlock.OCCUPIED));
    	return targetState;
    }

    private int getMaxClaimableBeds()
    {
    	return switch (getType())
    	{
    		case HOUSE, HOUSE_TINY, HOUSE_SMALL -> 2;
    		case HOUSE_MEDIUM -> 4;
    		case HOUSE_LARGE -> 6;
    		default -> 0;
    	};
    }

    private void clearClaimForSettler(UUID settlerUuid)
    {
    	for (Map.Entry<BlockPos, UUID> entry : bedClaims.entrySet())
    		if (settlerUuid.equals(entry.getValue()))
    			entry.setValue(null);
    }

    private boolean isStaleClaim(UUID settlerUuid)
    {
    	if (settlerUuid == null)
    		return false;

    	if (SettlementManager.getSettlement(getFaction()) == null)
    		return false;

    	SettlerEntity settler = SettlementManager.getSettlement(getFaction()).getSettlerByUUID(settlerUuid);
    	return settler == null || settler instanceof ArchitectEntity || settler.isNomad();
    }

    private StructureBounds getBounds()
    {
    	if (isCustom() && getCustomMinPos() != null && getCustomMaxPos() != null)
    		return new StructureBounds(getCustomMinPos(), getCustomMaxPos());

    	int[] size = getStructureSize();
    	if (size == null || size.length < 3 || size[0] <= 0 || size[1] <= 0 || size[2] <= 0)
    		return null;

    	BlockPos minPos = null;
    	BlockPos maxPos = null;
    	int[] xValues = { 0, size[0] - 1 };
    	int[] yValues = { 0, size[1] - 1 };
    	int[] zValues = { 0, size[2] - 1 };

    	for (int x : xValues)
    	{
    		for (int y : yValues)
    		{
    			for (int z : zValues)
    			{
    				BlockPos rotatedPos = BlockStateHelper.rotateAroundCenter(new BlockPos(x, y, z), getFacing(), size[0] / 2, size[2] / 2);
    				BlockPos worldPos = getPosition().add(rotatedPos);
    				minPos = minPos == null ? worldPos : min(minPos, worldPos);
    				maxPos = maxPos == null ? worldPos : max(maxPos, worldPos);
    			}
    		}
    	}

    	return new StructureBounds(minPos, maxPos);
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

    private BlockPos min(BlockPos a, BlockPos b)
    {
    	return new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
    }

    private BlockPos max(BlockPos a, BlockPos b)
    {
    	return new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
    }

    private record StructureBounds(BlockPos minPos, BlockPos maxPos)
    {
    	private boolean contains(BlockPos pos)
    	{
    		return pos.getX() >= minPos.getX()
    			&& pos.getX() <= maxPos.getX()
    			&& pos.getY() >= minPos.getY()
    			&& pos.getY() <= maxPos.getY()
    			&& pos.getZ() >= minPos.getZ()
    			&& pos.getZ() <= maxPos.getZ();
    	}
    }

    private static StructureType getHouseType(String name)
    {
    	if (name == null)
    		return StructureType.HOUSE_SMALL;

    	return switch (name.toUpperCase())
    	{
    		case "HOUSE", "HOUSE_TINY", "HOUSE_SMALL" -> StructureType.HOUSE_SMALL;
    		case "HOUSE_MEDIUM" -> StructureType.HOUSE_MEDIUM;
    		case "HOUSE_LARGE" -> StructureType.HOUSE_LARGE;
    		default -> StructureType.HOUSE_SMALL;
    	};
    }

    private boolean isBlueprintTypeName(String name)
    {
    	if (name == null)
    		return false;

    	return switch (name.toUpperCase())
    	{
    		case "HOUSE", "HOUSE_TINY", "HOUSE_SMALL", "HOUSE_MEDIUM", "HOUSE_LARGE" -> true;
    		default -> false;
    	};
    }

    private String getDisplayName()
    {
    	return switch (getType())
    	{
    		case HOUSE, HOUSE_TINY, HOUSE_SMALL -> "House Small";
    		case HOUSE_MEDIUM -> "House Medium";
    		case HOUSE_LARGE -> "House Large";
    		default -> "House";
    	};
    }

    @Override
    protected void onUpgrade()
    {
    	Frontier.LOGGER.info("Upgraded " + this.getName() + " to tier " + tier + " at " + position);
    }

	@Override
	protected void onRemove()
	{
		setActive(false);
	}
}
