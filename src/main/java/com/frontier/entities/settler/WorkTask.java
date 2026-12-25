package com.frontier.entities.settler;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.block.PlantBlock;
import net.minecraft.block.SaplingBlock;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.state.property.IntProperty;
import net.minecraft.util.Identifier;

/** Stable keys are shared by the screen, server and settler NBT, independent of mod load order. */
public record WorkTask(Action action, String key, Item item, WorkTask replacement)
{
	public enum Action { PLANT, HARVEST, CHOP, REPLANT }

	private static volatile Catalog catalog = new Catalog();

	public static void reload()
	{
		Catalog updated = new Catalog();
		updated.discoverModdedTypes();
		catalog = updated;
	}

	public static List<WorkTask> forAction(Action action)
	{
		return catalog.byKey.values().stream().filter(task -> task.action == action).toList();
	}

	public static WorkTask byKey(String key) { return catalog.byKey.get(key); }
	public static WorkTask plant(Block crop) { return catalog.planting.get(crop); }
	public static WorkTask harvest(Block crop) { return catalog.harvesting.get(crop); }
	public static WorkTask chop(Block log) { return catalog.chopping.get(log); }
	public static WorkTask replant(Item sapling) { return catalog.replanting.get(sapling); }

	public boolean appliesTo(SettlerEntity settler)
	{
		return switch (action)
		{
			case PLANT, HARVEST -> settler instanceof FarmerEntity;
			case CHOP, REPLANT -> settler instanceof LumberjackEntity;
		};
	}

	public static void migrateDisabledGroups(NbtCompound disabled)
	{
		for (Action action : Action.values())
		{
			String group = action + "_OTHER";
			if (!disabled.contains(group))
				continue;

			for (WorkTask task : forAction(action))
				if (task.key.contains(":"))
					disabled.putBoolean(task.key, true);
			disabled.remove(group);
		}
	}

	private static final class Catalog
	{
		private final Map<String, WorkTask> byKey = new LinkedHashMap<>();
		private final Map<Block, WorkTask> planting = new IdentityHashMap<>();
		private final Map<Block, WorkTask> harvesting = new IdentityHashMap<>();
		private final Map<Block, WorkTask> chopping = new IdentityHashMap<>();
		private final Map<Item, WorkTask> replanting = new IdentityHashMap<>();

		Catalog()
		{
			crop(Action.PLANT, "PLANT_WHEAT", Items.WHEAT_SEEDS, Blocks.WHEAT);
			crop(Action.PLANT, "PLANT_CARROT", Items.CARROT, Blocks.CARROTS);
			crop(Action.PLANT, "PLANT_POTATO", Items.POTATO, Blocks.POTATOES);
			crop(Action.PLANT, "PLANT_BEETROOT", Items.BEETROOT_SEEDS, Blocks.BEETROOTS);
			crop(Action.PLANT, "PLANT_SWEET_BERRIES", Items.SWEET_BERRIES, Blocks.SWEET_BERRY_BUSH);
			crop(Action.PLANT, "PLANT_PUMPKIN", Items.PUMPKIN_SEEDS, Blocks.PUMPKIN_STEM);
			crop(Action.PLANT, "PLANT_MELON", Items.MELON_SEEDS, Blocks.MELON_STEM);
			crop(Action.PLANT, "PLANT_PITCHER", Items.PITCHER_POD, Blocks.PITCHER_CROP);
			crop(Action.PLANT, "PLANT_TORCHFLOWER", Items.TORCHFLOWER_SEEDS, Blocks.TORCHFLOWER_CROP);

			crop(Action.HARVEST, "HARVEST_WHEAT", Items.WHEAT, Blocks.WHEAT);
			crop(Action.HARVEST, "HARVEST_CARROT", Items.CARROT, Blocks.CARROTS);
			crop(Action.HARVEST, "HARVEST_POTATO", Items.POTATO, Blocks.POTATOES);
			crop(Action.HARVEST, "HARVEST_BEETROOT", Items.BEETROOT, Blocks.BEETROOTS);
			crop(Action.HARVEST, "HARVEST_SWEET_BERRIES", Items.SWEET_BERRIES, Blocks.SWEET_BERRY_BUSH);
			crop(Action.HARVEST, "HARVEST_PUMPKIN_STEM", Items.PUMPKIN_SEEDS, Blocks.PUMPKIN_STEM);
			crop(Action.HARVEST, "HARVEST_MELON_STEM", Items.MELON_SEEDS, Blocks.MELON_STEM);
			crop(Action.HARVEST, "HARVEST_PITCHER", Items.PITCHER_PLANT, Blocks.PITCHER_CROP);
			crop(Action.HARVEST, "HARVEST_GLOW_BERRIES", Items.GLOW_BERRIES, Blocks.CAVE_VINES, Blocks.CAVE_VINES_PLANT);
			crop(Action.HARVEST, "HARVEST_NETHER_WART", Items.NETHER_WART, Blocks.NETHER_WART);

			tree("OAK", Items.OAK_LOG, Items.OAK_SAPLING, Blocks.OAK_LOG, Blocks.OAK_WOOD, Blocks.STRIPPED_OAK_LOG, Blocks.STRIPPED_OAK_WOOD);
			tree("SPRUCE", Items.SPRUCE_LOG, Items.SPRUCE_SAPLING, Blocks.SPRUCE_LOG, Blocks.SPRUCE_WOOD, Blocks.STRIPPED_SPRUCE_LOG, Blocks.STRIPPED_SPRUCE_WOOD);
			tree("BIRCH", Items.BIRCH_LOG, Items.BIRCH_SAPLING, Blocks.BIRCH_LOG, Blocks.BIRCH_WOOD, Blocks.STRIPPED_BIRCH_LOG, Blocks.STRIPPED_BIRCH_WOOD);
			tree("JUNGLE", Items.JUNGLE_LOG, Items.JUNGLE_SAPLING, Blocks.JUNGLE_LOG, Blocks.JUNGLE_WOOD, Blocks.STRIPPED_JUNGLE_LOG, Blocks.STRIPPED_JUNGLE_WOOD);
			tree("ACACIA", Items.ACACIA_LOG, Items.ACACIA_SAPLING, Blocks.ACACIA_LOG, Blocks.ACACIA_WOOD, Blocks.STRIPPED_ACACIA_LOG, Blocks.STRIPPED_ACACIA_WOOD);
			tree("DARK_OAK", Items.DARK_OAK_LOG, Items.DARK_OAK_SAPLING, Blocks.DARK_OAK_LOG, Blocks.DARK_OAK_WOOD, Blocks.STRIPPED_DARK_OAK_LOG, Blocks.STRIPPED_DARK_OAK_WOOD);
			tree("MANGROVE", Items.MANGROVE_LOG, Items.MANGROVE_PROPAGULE, Blocks.MANGROVE_LOG, Blocks.MANGROVE_WOOD, Blocks.STRIPPED_MANGROVE_LOG, Blocks.STRIPPED_MANGROVE_WOOD);
			tree("CHERRY", Items.CHERRY_LOG, Items.CHERRY_SAPLING, Blocks.CHERRY_LOG, Blocks.CHERRY_WOOD, Blocks.STRIPPED_CHERRY_LOG, Blocks.STRIPPED_CHERRY_WOOD);
		}

		private void crop(Action action, String key, Item icon, Block... blocks)
		{
			WorkTask task = new WorkTask(action, key, icon, null);
			byKey.put(key, task);
			for (Block block : blocks)
				(action == Action.PLANT ? planting : harvesting).put(block, task);
		}

		private void tree(String type, Item log, Item sapling, Block... blocks)
		{
			WorkTask replacement = null;
			if (sapling != null)
			{
				replacement = new WorkTask(Action.REPLANT, "REPLANT_" + type, sapling, null);
				replanting.put(sapling, replacement);
				byKey.put(replacement.key, replacement);
			}
			WorkTask task = new WorkTask(Action.CHOP, "CHOP_" + type, log, replacement);
			byKey.put(task.key, task);
			for (Block block : blocks)
				chopping.put(block, task);
		}

		// Tags are available after data pack loading. Keep registry scans out of worker ticks.
		private void discoverModdedTypes()
		{
			Map<Block, Item> plantingItems = new IdentityHashMap<>();
			for (Item item : Registries.ITEM)
				if (item instanceof BlockItem blockItem && blockItem.getBlock() instanceof PlantBlock)
					plantingItems.putIfAbsent(blockItem.getBlock(), item);

			Map<Identifier, List<Block>> logs = new TreeMap<>();
			Map<Identifier, Item> saplings = new TreeMap<>();
			for (Identifier id : Registries.BLOCK.getIds().stream().sorted().toList())
			{
				if (id.getNamespace().equals("minecraft"))
					continue;

				Block block = Registries.BLOCK.get(id);
				var state = block.getDefaultState();
				if (state.isIn(BlockTags.LOGS))
					logs.computeIfAbsent(treeType(id), ignored -> new ArrayList<>()).add(block);
				else if (state.isIn(BlockTags.SAPLINGS) || block instanceof SaplingBlock)
				{
					if (block.asItem() instanceof BlockItem)
						saplings.put(treeType(id), block.asItem());
				}
				else if (block instanceof PlantBlock)
					addCrop(id, block, plantingItems.get(block));
			}

			for (var entry : logs.entrySet())
			{
				Identifier type = entry.getKey();
				List<Block> variants = entry.getValue();
				Item icon = variants.stream().sorted(Comparator.comparing(block ->
					!Registries.BLOCK.getId(block).getPath().equals(type.getPath() + "_log")))
					.map(Block::asItem).filter(item -> item != Items.AIR).findFirst().orElse(null);
				if (icon != null)
					tree(type.toString(), icon, saplings.get(type), variants.toArray(Block[]::new));
			}
		}

		private void addCrop(Identifier id, Block block, Item seed)
		{
			var state = block.getDefaultState();
			boolean harvestable = block instanceof CropBlock || state.getProperties().stream()
				.anyMatch(property -> property instanceof IntProperty && property.getName().equals("age"));
			if (seed != null && (harvestable || state.isIn(BlockTags.CROPS)))
				crop(Action.PLANT, "PLANT_" + id, seed, block);
			if (!harvestable)
				return;

			// Some crop blocks have no item form. Prefer the produce over its seeds when available.
			String path = seed == null ? id.getPath() : Registries.ITEM.getId(seed).getPath();
			Item produce = Registries.ITEM.get(id.withPath(path.replaceFirst("_seeds?$", "")));
			if (produce == Items.AIR)
				produce = seed != null ? seed : block.asItem();
			if (produce != Items.AIR)
				crop(Action.HARVEST, "HARVEST_" + id, produce, block);
		}

		private static Identifier treeType(Identifier id)
		{
			// Match variants and their sapling only within the same mod namespace.
			String path = id.getPath().replaceFirst("^stripped_", "")
				.replaceFirst("_(log|wood|stem|hyphae|sapling|propagule)$", "");
			return id.withPath(path);
		}
	}
}
