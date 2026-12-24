package com.frontier.structures;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

import com.frontier.Frontier;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Property;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

public class StructureSerializer
{
	// Packaged templates are immutable. Tree and leaf scans query their bounds for many blocks.
	private static final Map<String, int[]> TEMPLATE_SIZES = new ConcurrentHashMap<>();

	public static void processStructure(Structure structure, ServerWorld world, BiConsumer<BlockPos, BlockState> blockProcessor)
	{
	    String path = String.format("data/frontier/structures/settlement/%s_%d.nbt", structure.getType(), structure.getTier());
	    try (InputStream inputStream = StructureSerializer.class.getClassLoader().getResourceAsStream(path))
	    {
	        if (inputStream != null)
	        {
	            NbtCompound tag = NbtIo.readCompressed(inputStream, NbtSizeTracker.ofUnlimitedBytes());
	            NbtList blocksList = tag.getList("blocks", 10);
	            NbtList paletteList = tag.getList("palette", 10);

	            // get structure's dimensions for proper centering
	            int[] structureSize = readSize(tag);
	            Map<Integer, BlockState> paletteMap = buildPaletteMap(paletteList);

	            for (int i = 0; i < blocksList.size(); i++)
	            {
	                NbtCompound blockEntry = blocksList.getCompound(i);
	                int state = blockEntry.getInt("state");
	                BlockState blockState = paletteMap.get(state);

	                NbtList posList = blockEntry.getList("pos", 3);
	                int x = posList.getInt(0);
	                int y = posList.getInt(1);
	                int z = posList.getInt(2);

	                BlockPos blockPos = structure.getPosition().add(x, y, z);
	                BlockPos rotatedPos = BlockStateHelper.rotateAroundCenter
	                (
	                    new BlockPos(x, y, z),
	                    structure.getFacing(),
	                    structureSize[0] / 2,
	                    structureSize[2] / 2
	                );
	                
	                blockPos = structure.getPosition().add(rotatedPos);
	                BlockState rotatedState = BlockStateHelper.rotateBlockState(blockState, structure.getFacing());

	                blockProcessor.accept(blockPos, rotatedState);
	            }
	        }
	        else
	            Frontier.LOGGER.error("StructureSerializer() - NBT file not found: " + path);
	    }
	    catch (IOException e) { e.printStackTrace(); }
	}

	public static Map<BlockPos, BlockState> loadStructure(String name, int tier, BlockPos position, Direction facing)
	{
	    Map<BlockPos, BlockState> structureMap = new HashMap<>();
	    String path = String.format("data/frontier/structures/settlement/%s_%d.nbt", name, tier);

	    try (InputStream inputStream = StructureSerializer.class.getClassLoader().getResourceAsStream(path))
	    {
	        if (inputStream != null)
	        {
	            NbtCompound tag = NbtIo.readCompressed(inputStream, NbtSizeTracker.ofUnlimitedBytes());
	            NbtList blocksList = tag.getList("blocks", 10);
	            NbtList paletteList = tag.getList("palette", 10);
	            
	            // get structure dimensions for proper centering
	            int[] structureSize = readSize(tag);

	            Map<Integer, BlockState> paletteMap = buildPaletteMap(paletteList);

	            for (int i = 0; i < blocksList.size(); i++)
	            {
	                NbtCompound blockEntry = blocksList.getCompound(i);
	                int state = blockEntry.getInt("state");
	                BlockState blockState = paletteMap.get(state);

	                NbtList posList = blockEntry.getList("pos", 3);
	                int x = posList.getInt(0);
	                int y = posList.getInt(1);
	                int z = posList.getInt(2);

	                BlockPos rotatedPos = BlockStateHelper.rotateAroundCenter
	                (
	                    new BlockPos(x, y, z),
	                    facing,
	                    structureSize[0] / 2,
	                    structureSize[2] / 2
	                );
	                
	                BlockPos blockPos = position.add(rotatedPos);
	                BlockState rotatedState = BlockStateHelper.rotateBlockState(blockState, facing);

	                structureMap.put(blockPos, rotatedState);
	            }
	        }
	        else
	        {
	            Frontier.LOGGER.error("StructureSerializer() - NBT file not found: " + path);
	        }
	    }
	    catch (IOException e) { e.printStackTrace(); }
	    return structureMap;
	}

	public static Map<Integer, BlockState> buildPaletteMap(NbtList paletteList)
	{
		Map<Integer, BlockState> paletteMap = new HashMap<>();
		for (int i = 0; i < paletteList.size(); i++)
		{
			NbtCompound paletteEntry = paletteList.getCompound(i);
			String blockName = paletteEntry.getString("Name");
			Block block = Registries.BLOCK.get(Identifier.of(blockName));
			BlockState blockState = block.getDefaultState();
			if (paletteEntry.contains("Properties"))
			{
				NbtCompound properties = paletteEntry.getCompound("Properties");
				for (String key : properties.getKeys())
				{
					Property<?> property = block.getStateManager().getProperty(key);
					if (property != null)
					{
						String value = properties.getString(key);
						blockState = BlockStateHelper.applyProperty(blockState, property, value);
					}
				}
			}
			paletteMap.put(i, blockState);
		}
		return paletteMap;
	}

	public static int[] getStructureSize(String typeName, int tier)
	{
		String path = "data/frontier/structures/settlement/" + typeName + "_" + tier + ".nbt";
		int[] size = TEMPLATE_SIZES.computeIfAbsent(path, StructureSerializer::loadTemplateSize);
		return size == null ? new int[3] : size.clone();
	}

	private static int[] loadTemplateSize(String path)
	{
		try (InputStream inputStream = StructureSerializer.class.getClassLoader().getResourceAsStream(path))
		{
			if (inputStream != null)
				return readSize(NbtIo.readCompressed(inputStream, NbtSizeTracker.ofUnlimitedBytes()));

			Frontier.LOGGER.error("StructureSerializer() - NBT file not found: {}", path);
		}
		catch (IOException e)
		{
			Frontier.LOGGER.error("Failed to read structure dimensions from {}", path, e);
		}
		return null;
	}

	private static int[] readSize(NbtCompound tag)
	{
		NbtList size = tag.getList("size", 3);
		return new int[] { size.getInt(0), size.getInt(1), size.getInt(2) };
	}

	public static boolean structureExists(String typeName, int tier)
	{
		String path = String.format("data/frontier/structures/settlement/%s_%d.nbt", typeName, tier);
		try (InputStream inputStream = StructureSerializer.class.getClassLoader().getResourceAsStream(path))
		{
			return inputStream != null;
		}
		catch (IOException e)
		{
			e.printStackTrace();
			return false;
		}
	}
}
