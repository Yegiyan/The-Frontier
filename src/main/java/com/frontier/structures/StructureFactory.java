package com.frontier.structures;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.frontier.Frontier;
import com.frontier.settlements.SettlementManager;
import com.frontier.structures.Structure.StructureCategory;
import com.frontier.structures.Structure.StructureManagementMode;
import com.frontier.structures.settlement.House;
import com.frontier.structures.settlement.TownHall;
import com.frontier.structures.settlement.Warehouse;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtLong;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

public class StructureFactory
{
	private static final Map<String, Class<? extends Structure>> STRUCTURE_TYPES = new HashMap<>();
	
	static // register structure types
	{
		for (StructureType type : StructureType.values())
		{
			String typeName = type.toString().toLowerCase();

			switch (type)
			{
				case TOWNHALL:
					registerStructureType(typeName, TownHall.class);
					break;
				case WAREHOUSE:
					registerStructureType(typeName, Warehouse.class);
					break;
				case HOUSE:
				case HOUSE_TINY:
				case HOUSE_SMALL:
				case HOUSE_MEDIUM:
				case HOUSE_LARGE:
					registerStructureType(typeName, House.class);
					break;
				default:
					Frontier.LOGGER.warn("StructureFactory() - No class registered for structure type: " + type);
					break;
			}
		}
	}

	public static void registerStructureType(String typeName, Class<? extends Structure> structureClass)
	{
		String lowercaseType = typeName.toLowerCase();
		STRUCTURE_TYPES.put(lowercaseType, structureClass);
	}

	public static Structure createStructure(String typeName, String faction, BlockPos position, Direction facing)
	{
		try
		{
			Class<? extends Structure> structureClass = STRUCTURE_TYPES.get(typeName.toLowerCase());
			if (structureClass == null)
			{
				Frontier.LOGGER.error("Unknown structure type: " + typeName);
				return null;
			}

			// create a new instance using reflection
			return structureClass.getConstructor(String.class, String.class, BlockPos.class, Direction.class).newInstance(typeName, faction, position, facing);
		}
		catch (Exception e)
		{
			Frontier.LOGGER.error("Failed to create structure: " + typeName, e);
			return null;
		}
	}
	
	public static void saveStructureToNbt(Structure structure, NbtCompound structureNbt)
	{
		structureNbt.putString("Name", structure.getName());
		structureNbt.putString("Faction", structure.getFaction());
		structureNbt.putString("Type", structure.getType().toString());
		structureNbt.putString("Category", structure.getCategory().toString());
		structureNbt.putString("ManagementMode", structure.getManagementMode().toString());
		structureNbt.putLong("Position", structure.getPosition().asLong());
		structureNbt.putString("Facing", structure.getFacing().getName());
		structureNbt.putInt("Tier", structure.getTier());
		structureNbt.putUuid("UUID", structure.getUUID());
		if (structure.getAssignedArchitectUuid() != null)
			structureNbt.putUuid("AssignedArchitectUuid", structure.getAssignedArchitectUuid());
		structureNbt.putBoolean("IsActive", structure.isActive());
		structureNbt.putBoolean("IsConstructed", structure.isConstructed());
		structureNbt.putBoolean("IsCustom", structure.isCustom());

		structureNbt.putBoolean("RequiresRepair", structure.getRepairManager().requiresRepair());
		structureNbt.putBoolean("CanConstruct", structure.getConstructionManager().canConstruct());
		structureNbt.putBoolean("IsConstructing", structure.getConstructionManager().isConstructing());
		structureNbt.putBoolean("IsUpgrading", structure.getUpgradeManager().isUpgrading());
		structureNbt.putBoolean("IsClearing", structure.getConstructionManager().isClearing());
		structureNbt.putInt("ConstructionTicksElapsed", structure.getConstructionManager().getConstructionTicksElapsed());
		structureNbt.putInt("UpgradeTicksElapsed", structure.getUpgradeManager().getUpgradeTicksElapsed());
		structureNbt.putInt("RepairTicksElapsed", structure.getRepairManager().getRepairTicksElapsed());

		structureNbt.put("AirBlocksQueue", SettlementManager.serializeQueue(structure.getConstructionManager().getAirBlocksQueue()));
		structureNbt.put("NonAirBlocksQueue", SettlementManager.serializeQueue(structure.getConstructionManager().getNonAirBlocksQueue()));
		structureNbt.put("ClearingQueue", SettlementManager.serializeQueue(structure.getConstructionManager().getClearingQueue()));
		structureNbt.put("UpgradeQueue", SettlementManager.serializeQueue(structure.getUpgradeManager().getUpgradeQueue()));
		structureNbt.put("RepairQueue", SettlementManager.serializeRepairQueue(structure.getRepairManager().getRepairQueue()));

		structureNbt.put("ConstructionMap", SettlementManager.serializeMap(structure.getConstructionManager().getConstructionMap()));
		structureNbt.put("UpgradeMap", SettlementManager.serializeMap(structure.getUpgradeManager().getUpgradeMap()));
		if (structure.hasValidStandingPositions())
			structureNbt.put("ValidStandingPositions", serializeBlockPosList(structure.getValidStandingPositions()));

		if (structure.hasCustomGeometry())
		{
			NbtCompound customGeometryNbt = new NbtCompound();
			customGeometryNbt.put("InteriorPositions", serializeBlockPosList(structure.getCustomInteriorPositions()));
			customGeometryNbt.put("CeilingPositions", serializeBlockPosList(structure.getCustomCeilingPositions()));
			if (structure.getCustomEntrancePos() != null)
				customGeometryNbt.putLong("EntrancePos", structure.getCustomEntrancePos().asLong());
			if (structure.getCustomItemFramePos() != null)
				customGeometryNbt.putLong("ItemFramePos", structure.getCustomItemFramePos().asLong());
			if (structure.getCustomMinPos() != null)
				customGeometryNbt.putLong("MinPos", structure.getCustomMinPos().asLong());
			if (structure.getCustomMaxPos() != null)
				customGeometryNbt.putLong("MaxPos", structure.getCustomMaxPos().asLong());
			structureNbt.put("CustomGeometry", customGeometryNbt);
		}

		if (structure instanceof House house)
		{
			structureNbt.put("BedClaims", house.writeBedClaimsToNbt());
			structureNbt.put("OriginalBedBlocks", house.writeOriginalBedBlocksToNbt());
		}
	}

	public static Structure loadStructureFromNbt(NbtCompound structureNbt, ServerWorld world)
	{
		try
		{
			String name = structureNbt.getString("Name");
			String faction = structureNbt.getString("Faction");
			String type = structureNbt.getString("Type");
			String category = structureNbt.getString("Category");
			BlockPos position = BlockPos.fromLong(structureNbt.getLong("Position"));
			Direction facing = Direction.byName(structureNbt.getString("Facing"));
			int tier = structureNbt.getInt("Tier");
			UUID uuid = structureNbt.getUuid("UUID");

			Structure structure = createStructure(type, faction, position, facing);
			if (structure == null)
				return null;

			structure.setName(name);
			structure.setType(StructureType.valueOf(type));
			structure.setCategory(StructureCategory.valueOf(category));
			if (structureNbt.contains("ManagementMode"))
				structure.setManagementMode(StructureManagementMode.valueOf(structureNbt.getString("ManagementMode")));
			else
				structure.setManagementMode(StructureManagementMode.ARCHITECT_MANAGED);
			structure.setTier(tier);
			structure.setUUID(uuid);
			if (structureNbt.containsUuid("AssignedArchitectUuid"))
				structure.setAssignedArchitectUuid(structureNbt.getUuid("AssignedArchitectUuid"));
			structure.setActive(structureNbt.getBoolean("IsActive"));
			structure.setConstructed(structureNbt.getBoolean("IsConstructed"));
			structure.setCustom(structureNbt.getBoolean("IsCustom"));

			structure.getRepairManager().setRepair(structureNbt.getBoolean("RequiresRepair"));
			structure.getConstructionManager().setCanConstruct(!structureNbt.contains("CanConstruct") || structureNbt.getBoolean("CanConstruct"));
			structure.getConstructionManager().setConstructing(structureNbt.getBoolean("IsConstructing"));
			structure.getUpgradeManager().setUpgrading(structureNbt.getBoolean("IsUpgrading"));
			structure.getConstructionManager().setClearing(structureNbt.getBoolean("IsClearing"));
			structure.getConstructionManager().setConstructionTicksElapsed(structureNbt.getInt("ConstructionTicksElapsed"));
			structure.getUpgradeManager().setUpgradeTicksElapsed(structureNbt.getInt("UpgradeTicksElapsed"));
			structure.getRepairManager().setRepairTicksElapsed(structureNbt.getInt("RepairTicksElapsed"));

			structure.getConstructionManager().setAirBlocksQueue(SettlementManager.deserializeQueue(structureNbt.getList("AirBlocksQueue", 10)));
			structure.getConstructionManager().setNonAirBlocksQueue(SettlementManager.deserializeQueue(structureNbt.getList("NonAirBlocksQueue", 10)));
			structure.getConstructionManager().setClearingQueue(SettlementManager.deserializeQueue(structureNbt.getList("ClearingQueue", 10)));
			structure.getUpgradeManager().setUpgradeQueue(SettlementManager.deserializeQueue(structureNbt.getList("UpgradeQueue", 10)));
			structure.getRepairManager().setRepairQueue(SettlementManager.deserializeRepairQueue(structureNbt.getList("RepairQueue", 10)));

			structure.getConstructionManager().setConstructionMap(SettlementManager.deserializeMap(structureNbt.getList("ConstructionMap", 10)));
			structure.getUpgradeManager().setUpgradeMap(SettlementManager.deserializeMap(structureNbt.getList("UpgradeMap", 10)));

			if (structureNbt.contains("CustomGeometry"))
			{
				NbtCompound customGeometryNbt = structureNbt.getCompound("CustomGeometry");
				structure.setCustomGeometry(
					deserializeBlockPosList(customGeometryNbt.getList("InteriorPositions", 4)),
					deserializeBlockPosList(customGeometryNbt.getList("CeilingPositions", 4)),
					customGeometryNbt.contains("EntrancePos") ? BlockPos.fromLong(customGeometryNbt.getLong("EntrancePos")) : null,
					customGeometryNbt.contains("ItemFramePos") ? BlockPos.fromLong(customGeometryNbt.getLong("ItemFramePos")) : null,
					customGeometryNbt.contains("MinPos") ? BlockPos.fromLong(customGeometryNbt.getLong("MinPos")) : null,
					customGeometryNbt.contains("MaxPos") ? BlockPos.fromLong(customGeometryNbt.getLong("MaxPos")) : null
				);
			}
			else if (structureNbt.contains("ValidStandingPositions"))
				structure.setValidStandingPositions(deserializeBlockPosList(structureNbt.getList("ValidStandingPositions", 4)));

			if (structure instanceof House house)
			{
				if (structureNbt.contains("BedClaims"))
					house.readBedClaimsFromNbt(structureNbt.getList("BedClaims", 10));
				if (structureNbt.contains("OriginalBedBlocks"))
					house.readOriginalBedBlocksFromNbt(structureNbt.getList("OriginalBedBlocks", 10));
			}

			// resume structure's operation if needed
			if (structure.isConstructing() || structure.isUpgrading() || structure.requiresRepair())
				structure.resume(world);

			return structure;
		}
		catch (Exception e)
		{
			Frontier.LOGGER.error("StructureFactory() - Failed to load structure from NBT", e);
			return null;
		}
	}

	private static NbtList serializeBlockPosList(java.util.List<BlockPos> positions)
	{
		NbtList list = new NbtList();
		for (BlockPos pos : positions)
			list.add(NbtLong.of(pos.asLong()));
		return list;
	}

	private static java.util.List<BlockPos> deserializeBlockPosList(NbtList list)
	{
		java.util.List<BlockPos> positions = new java.util.ArrayList<>();
		list.forEach(item -> positions.add(BlockPos.fromLong(((NbtLong) item).longValue())));
		return positions;
	}
}
