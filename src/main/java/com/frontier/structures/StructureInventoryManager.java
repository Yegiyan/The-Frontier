package com.frontier.structures;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.entity.FurnaceBlockEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

public class StructureInventoryManager
{
	private final Structure structure;

	public StructureInventoryManager(Structure structure)
	{
		this.structure = structure;
	}

	public List<ItemStack> getStructureContents(ServerWorld world)
	{
		List<ItemStack> contents = new ArrayList<>();

		Map<BlockPos, List<ItemStack>> chestContents = getChestContents(world);
		for (List<ItemStack> itemList : chestContents.values())
			contents.addAll(itemList);

		Map<BlockPos, List<ItemStack>> barrelContents = getBarrelContents(world);
		for (List<ItemStack> itemList : barrelContents.values())
			contents.addAll(itemList);

		Map<BlockPos, ItemStack> furnaceOutputs = getFurnaceOutputContents(world);
		contents.addAll(furnaceOutputs.values());

		return contents;
	}

	public Map<BlockPos, List<ItemStack>> getChestContents(ServerWorld world)
	{
		List<BlockPos> chestPositions = findChests(world);
		Map<BlockPos, List<ItemStack>> chestContents = new HashMap<>();
		for (BlockPos chestPos : chestPositions)
		{
			BlockEntity blockEntity = world.getBlockEntity(chestPos);
			if (blockEntity instanceof ChestBlockEntity)
			{
				Inventory inventory = (Inventory) blockEntity;
				List<ItemStack> items = new ArrayList<>();
				for (int i = 0; i < inventory.size(); i++)
				{
					ItemStack itemStack = inventory.getStack(i);
					if (!itemStack.isEmpty())
						items.add(itemStack);
				}
				chestContents.put(chestPos, items);
			}
		}
		return chestContents;
	}

	public Map<BlockPos, List<ItemStack>> getBarrelContents(ServerWorld world)
	{
		List<BlockPos> barrelPositions = findBarrels(world);
		Map<BlockPos, List<ItemStack>> barrelContents = new HashMap<>();
		for (BlockPos barrelPos : barrelPositions)
		{
			BlockEntity blockEntity = world.getBlockEntity(barrelPos);
			if (blockEntity instanceof BarrelBlockEntity)
			{
				Inventory inventory = (Inventory) blockEntity;
				List<ItemStack> items = new ArrayList<>();
				for (int i = 0; i < inventory.size(); i++)
				{
					ItemStack itemStack = inventory.getStack(i);
					if (!itemStack.isEmpty())
						items.add(itemStack);
				}
				barrelContents.put(barrelPos, items);
			}
		}
		return barrelContents;
	}

	public Map<BlockPos, ItemStack> getFurnaceOutputContents(ServerWorld world)
	{
		List<BlockPos> furnacePositions = findFurnaces(world);
		Map<BlockPos, ItemStack> furnaceOutputs = new HashMap<>();
		for (BlockPos furnacePos : furnacePositions)
		{
			BlockEntity blockEntity = world.getBlockEntity(furnacePos);
			if (blockEntity instanceof FurnaceBlockEntity)
			{
				Inventory inventory = (Inventory) blockEntity;
				ItemStack outputStack = inventory.getStack(2); // output for furnace (slot 2)
				if (!outputStack.isEmpty())
					furnaceOutputs.put(furnacePos, outputStack);
			}
		}
		return furnaceOutputs;
	}

	public List<BlockPos> findChests(ServerWorld world)
	{
		if (structure.hasCustomGeometry())
			return findCustomBlocks(world, blockState -> blockState.isOf(Blocks.CHEST));

		List<BlockPos> chestPositions = new ArrayList<>();
		StructureSerializer.processStructure(structure, world, (blockPos, blockState) ->
		{
			if (blockState.isOf(Blocks.CHEST))
				chestPositions.add(blockPos);
		});
		return chestPositions;
	}

	public List<BlockPos> findBarrels(ServerWorld world)
	{
		if (structure.hasCustomGeometry())
			return findCustomBlocks(world, blockState -> blockState.isOf(Blocks.BARREL));

		List<BlockPos> barrelPositions = new ArrayList<>();
		StructureSerializer.processStructure(structure, world, (blockPos, blockState) ->
		{
			if (blockState.isOf(Blocks.BARREL))
				barrelPositions.add(blockPos);
		});
		return barrelPositions;
	}

	public List<BlockPos> findFurnaces(ServerWorld world)
	{
		if (structure.hasCustomGeometry())
			return findCustomBlocks(world, blockState -> blockState.isOf(Blocks.FURNACE));

		List<BlockPos> furnacePositions = new ArrayList<>();
		StructureSerializer.processStructure(structure, world, (blockPos, blockState) ->
		{
			if (blockState.isOf(Blocks.FURNACE))
				furnacePositions.add(blockPos);
		});
		return furnacePositions;
	}

	private List<BlockPos> findCustomBlocks(ServerWorld world, Predicate<net.minecraft.block.BlockState> predicate)
	{
		List<BlockPos> positions = new ArrayList<>();
		if (!structure.isActive() || !structure.isConstructed())
			return positions;

		List<BlockPos> interiorPositions = structure.getCustomInteriorPositions();
		List<BlockPos> ceilingPositions = structure.getCustomCeilingPositions();
		if (interiorPositions.isEmpty() || ceilingPositions.isEmpty())
			return positions;

		Set<BlockPos> visited = new HashSet<>();
		int columnCount = Math.min(interiorPositions.size(), ceilingPositions.size());
		for (int i = 0; i < columnCount; i++)
		{
			BlockPos floorPos = interiorPositions.get(i);
			BlockPos ceilingPos = ceilingPositions.get(i);
			int minY = Math.min(floorPos.getY(), ceilingPos.getY());
			int maxY = Math.max(floorPos.getY(), ceilingPos.getY());
			for (int y = minY; y <= maxY; y++)
			{
				BlockPos pos = new BlockPos(floorPos.getX(), y, floorPos.getZ());
				if (!visited.add(pos))
					continue;

				if (predicate.test(world.getBlockState(pos)))
					positions.add(pos);
			}
		}

		return positions;
	}

	public List<ItemStack> getStructureInventory(ServerWorld world)
	{
		Map<Item, ItemStack> itemMap = new HashMap<>();

		Map<BlockPos, List<ItemStack>> chestContents = getChestContents(world);
		for (List<ItemStack> itemList : chestContents.values())
		{
			for (ItemStack itemStack : itemList)
			{
				itemMap.merge(itemStack.getItem(), itemStack.copy(), (existing, newStack) ->
				{
					existing.increment(newStack.getCount());
					return existing;
				});
			}
		}

		Map<BlockPos, List<ItemStack>> barrelContents = getBarrelContents(world);
		for (List<ItemStack> itemList : barrelContents.values())
		{
			for (ItemStack itemStack : itemList)
			{
				itemMap.merge(itemStack.getItem(), itemStack.copy(), (existing, newStack) ->
				{
					existing.increment(newStack.getCount());
					return existing;
				});
			}
		}

		Map<BlockPos, ItemStack> furnaceOutputs = getFurnaceOutputContents(world);
		for (ItemStack itemStack : furnaceOutputs.values())
		{
			itemMap.merge(itemStack.getItem(), itemStack.copy(), (existing, newStack) ->
			{
				existing.increment(newStack.getCount());
				return existing;
			});
		}

		return new ArrayList<>(itemMap.values());
	}

	public List<ItemStack> getContainerInventory(ServerWorld world)
	{
		Map<Item, ItemStack> itemMap = new HashMap<>();

		addStacksToItemMap(itemMap, getChestContents(world));
		addStacksToItemMap(itemMap, getBarrelContents(world));

		return new ArrayList<>(itemMap.values());
	}

	public int transferItemToInventory(ServerWorld world, Item item, int count, SimpleInventory targetInventory)
	{
		int remaining = count;

		remaining = transferFromContainers(world, findChests(world), item, remaining, targetInventory);
		if (remaining > 0)
			remaining = transferFromContainers(world, findBarrels(world), item, remaining, targetInventory);

		return count - remaining;
	}

	public int transferInventoryToContainers(ServerWorld world, SimpleInventory sourceInventory, int startSlot)
	{
		if (sourceInventory == null)
			return 0;

		int transferred = 0;
		List<BlockPos> containerPositions = new ArrayList<>();
		containerPositions.addAll(findChests(world));
		containerPositions.addAll(findBarrels(world));

		for (int slot = Math.max(0, startSlot); slot < sourceInventory.size(); slot++)
		{
			ItemStack sourceStack = sourceInventory.getStack(slot);
			if (sourceStack.isEmpty())
				continue;

			ItemStack remainingStack = sourceStack.copy();
			for (BlockPos containerPos : containerPositions)
			{
				if (remainingStack.isEmpty())
					break;

				BlockEntity blockEntity = world.getBlockEntity(containerPos);
				if (!(blockEntity instanceof Inventory inventory))
					continue;

				insertIntoInventory(inventory, remainingStack);
				inventory.markDirty();
				blockEntity.markDirty();
			}

			int moved = sourceStack.getCount() - remainingStack.getCount();
			if (moved <= 0)
				continue;

			transferred += moved;
			if (remainingStack.isEmpty())
				sourceInventory.setStack(slot, ItemStack.EMPTY);
			else
				sourceInventory.setStack(slot, remainingStack);
		}

		return transferred;
	}
	
	public static List<ItemStack> mergeStacks(List<ItemStack> originalStacks)
	{
		Map<Item, Integer> merged = new HashMap<>();
		for (ItemStack stack : originalStacks)
		{
			Item item = stack.getItem();
			merged.put(item, merged.getOrDefault(item, 0) + stack.getCount());
		}

		List<ItemStack> mergedStacks = new ArrayList<>();
		for (Map.Entry<Item, Integer> entry : merged.entrySet())
		{
			int totalCount = entry.getValue();
			if (totalCount > 0)
				mergedStacks.add(new ItemStack(entry.getKey(), totalCount));
		}
		return mergedStacks;
	}

	private void addStacksToItemMap(Map<Item, ItemStack> itemMap, Map<BlockPos, List<ItemStack>> containerContents)
	{
		for (List<ItemStack> itemList : containerContents.values())
		{
			for (ItemStack itemStack : itemList)
			{
				itemMap.merge(itemStack.getItem(), itemStack.copy(), (existing, newStack) ->
				{
					existing.increment(newStack.getCount());
					return existing;
				});
			}
		}
	}

	private int transferFromContainers(ServerWorld world, List<BlockPos> containerPositions, Item item, int remaining, SimpleInventory targetInventory)
	{
		for (BlockPos containerPos : containerPositions)
		{
			if (remaining <= 0)
				break;

			BlockEntity blockEntity = world.getBlockEntity(containerPos);
			if (!(blockEntity instanceof Inventory inventory))
				continue;

			for (int slot = 0; slot < inventory.size() && remaining > 0; slot++)
			{
				ItemStack sourceStack = inventory.getStack(slot);
				if (sourceStack.isEmpty() || sourceStack.getItem() != item)
					continue;

				int requested = Math.min(sourceStack.getCount(), remaining);
				ItemStack transferStack = new ItemStack(item, requested);
				ItemStack remainder = targetInventory.addStack(transferStack);
				int accepted = requested - remainder.getCount();

				if (accepted <= 0)
					return remaining;

				sourceStack.decrement(accepted);
				if (sourceStack.isEmpty())
					inventory.setStack(slot, ItemStack.EMPTY);

				inventory.markDirty();
				blockEntity.markDirty();
				remaining -= accepted;
			}
		}

		return remaining;
	}

	private void insertIntoInventory(Inventory inventory, ItemStack stackToInsert)
	{
		if (stackToInsert.isEmpty())
			return;

		for (int slot = 0; slot < inventory.size() && !stackToInsert.isEmpty(); slot++)
		{
			ItemStack targetStack = inventory.getStack(slot);
			if (targetStack.isEmpty() || !ItemStack.areItemsAndComponentsEqual(targetStack, stackToInsert))
				continue;

			int maxCount = Math.min(targetStack.getMaxCount(), inventory.getMaxCountPerStack());
			int space = maxCount - targetStack.getCount();
			if (space <= 0)
				continue;

			int moved = Math.min(space, stackToInsert.getCount());
			targetStack.increment(moved);
			stackToInsert.decrement(moved);
		}

		for (int slot = 0; slot < inventory.size() && !stackToInsert.isEmpty(); slot++)
		{
			ItemStack targetStack = inventory.getStack(slot);
			if (!targetStack.isEmpty())
				continue;

			int moved = Math.min(stackToInsert.getCount(), Math.min(stackToInsert.getMaxCount(), inventory.getMaxCountPerStack()));
			ItemStack insertedStack = stackToInsert.copy();
			insertedStack.setCount(moved);
			inventory.setStack(slot, insertedStack);
			stackToInsert.decrement(moved);
		}
	}
}
