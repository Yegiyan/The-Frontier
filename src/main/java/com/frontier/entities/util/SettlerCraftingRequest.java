package com.frontier.entities.util;

import java.util.List;

import com.frontier.entities.settler.SettlerEntity;
import com.frontier.structures.Structure;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

public interface SettlerCraftingRequest
{
	Item[] getOutputCandidatesBestToWorst();

	boolean canUseOutput(SettlerEntity settler, Item item);

	Block getWorkstationBlock();

	default boolean tryTransferOutputFromStorage(SettlerEntity settler, ServerWorld world, BlockPos containerPos, Item item)
	{
		return false;
	}

	default List<Structure> getStorageStructures(SettlerEntity settler)
	{
		return settler.getConstructedSharedAndOwnedStorageStructures();
	}

	default boolean isSatisfied(SettlerEntity settler)
	{
		for (int slot = 0; slot < settler.getInventory().size(); slot++)
		{
			Item item = settler.getInventory().getStack(slot).getItem();
			if (canUseOutput(settler, item))
				return true;
		}

		return false;
	}

	default void afterInventoryChanged(SettlerEntity settler)
	{
	}
}
