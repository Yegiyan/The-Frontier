package com.frontier.settlements;

import java.util.ArrayList;
import java.util.List;

import com.frontier.structures.Structure;
import com.frontier.structures.StructureInventoryManager;
import com.frontier.structures.StructureType;

import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;

public final class SettlementResourceService
{
	private SettlementResourceService() {}

	public static List<ItemStack> collectSharedInventory(Settlement settlement, ServerWorld world)
	{
		List<ItemStack> structureInventory = new ArrayList<>();

		if (settlement != null)
		{
			for (Structure structure : settlement.getStructures())
				if (structure.getType() == StructureType.TOWNHALL || structure.getType() == StructureType.WAREHOUSE)
					structureInventory.addAll(structure.getStructureInventory(world));
		}

		return StructureInventoryManager.mergeStacks(structureInventory);
	}
}