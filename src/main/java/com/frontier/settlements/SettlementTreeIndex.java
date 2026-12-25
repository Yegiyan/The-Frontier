package com.frontier.settlements;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import com.frontier.structures.BlockStateHelper;
import com.frontier.structures.Structure;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtLong;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.Heightmap;

public class SettlementTreeIndex
{
	private static final int COLUMNS_PER_CHUNK = 16 * 16;
	private static final int TREE_COLUMN_SCAN_DEPTH = 32;
	private static final int MAX_TREE_LOGS = 96;
	private static final int NATURAL_LEAF_RADIUS = 5;

	private final Settlement settlement;
	private final Map<ChunkPos, Set<BlockPos>> treeBasesByChunk = new HashMap<>();
	private final Map<ChunkPos, Set<BlockPos>> saplingsByChunk = new HashMap<>();
	private final Map<BlockPos, UUID> claimedTreeBases = new HashMap<>();
	private final Set<BlockPos> rebuildConsideredTreeBases = new HashSet<>();
	private final Set<BlockPos> repairConsideredTreeBases = new HashSet<>();

	private List<ChunkPos> rebuildChunks = List.of();
	private List<ChunkPos> repairChunks = List.of();
	private boolean dirty = true;
	private boolean rebuildInProgress;
	private int rebuildChunkIndex;
	private int rebuildColumnIndex;
	private int repairChunkIndex;
	private int repairColumnIndex;

	public SettlementTreeIndex(Settlement settlement)
	{
		this.settlement = settlement;
	}

	public void requestRebuild()
	{
		dirty = true;
		rebuildInProgress = false;
		rebuildChunks = List.of();
		rebuildChunkIndex = 0;
		rebuildColumnIndex = 0;
		repairChunks = List.of();
		repairChunkIndex = 0;
		repairColumnIndex = 0;
		rebuildConsideredTreeBases.clear();
		repairConsideredTreeBases.clear();
	}

	public boolean isRebuilding()
	{
		return dirty || rebuildInProgress;
	}

	public NbtCompound writeToNbt()
	{
		NbtCompound nbt = new NbtCompound();
		nbt.put("TreeBases", writePositions(treeBasesByChunk));
		nbt.put("Saplings", writePositions(saplingsByChunk));
		return nbt;
	}

	public void readFromNbt(NbtCompound nbt)
	{
		treeBasesByChunk.clear();
		saplingsByChunk.clear();
		claimedTreeBases.clear();
		rebuildConsideredTreeBases.clear();
		repairConsideredTreeBases.clear();

		if (nbt == null)
		{
			requestRebuild();
			return;
		}

		readPositions(nbt.getList("TreeBases", 4), treeBasesByChunk);
		readPositions(nbt.getList("Saplings", 4), saplingsByChunk);
		dirty = false;
		rebuildInProgress = false;
		rebuildChunks = List.of();
		rebuildChunkIndex = 0;
		rebuildColumnIndex = 0;
		repairChunks = List.of();
		repairChunkIndex = 0;
		repairColumnIndex = 0;
	}

	public boolean tickRebuild(ServerWorld world, int maxColumns)
	{
		if (world == null || maxColumns <= 0)
			return false;

		if (!rebuildInProgress)
		{
			if (!dirty)
			{
				tickRepair(world, maxColumns);
				return false;
			}

			startRebuild();
		}

		int scannedColumns = 0;
		while (rebuildChunkIndex < rebuildChunks.size() && scannedColumns < maxColumns)
		{
			ChunkPos chunk = rebuildChunks.get(rebuildChunkIndex);
			if (!world.isChunkLoaded(chunk.x, chunk.z))
			{
				rebuildChunkIndex++;
				rebuildColumnIndex = 0;
				scannedColumns++;
				continue;
			}

			int localColumn = rebuildColumnIndex++;
			scannedColumns++;
			if (rebuildColumnIndex >= COLUMNS_PER_CHUNK)
			{
				rebuildChunkIndex++;
				rebuildColumnIndex = 0;
			}

			int x = (chunk.x << 4) + (localColumn & 15);
			int z = (chunk.z << 4) + (localColumn >> 4);
			scanColumn(world, x, z, rebuildConsideredTreeBases);
		}

		if (rebuildChunkIndex < rebuildChunks.size())
			return false;

		rebuildInProgress = false;
		dirty = false;
		rebuildChunks = List.of();
		rebuildConsideredTreeBases.clear();
		return true;
	}

	private void tickRepair(ServerWorld world, int maxColumns)
	{
		if (repairChunks.isEmpty())
			startRepairPass();

		if (repairChunks.isEmpty())
			return;

		int scannedColumns = 0;
		while (repairChunkIndex < repairChunks.size() && scannedColumns < maxColumns)
		{
			ChunkPos chunk = repairChunks.get(repairChunkIndex);
			if (!settlement.getTerritory().contains(chunk))
			{
				repairChunkIndex++;
				repairColumnIndex = 0;
				continue;
			}

			if (!world.isChunkLoaded(chunk.x, chunk.z))
			{
				repairChunkIndex++;
				repairColumnIndex = 0;
				scannedColumns++;
				continue;
			}

			int localColumn = repairColumnIndex++;
			scannedColumns++;
			if (repairColumnIndex >= COLUMNS_PER_CHUNK)
			{
				repairChunkIndex++;
				repairColumnIndex = 0;
			}

			int x = (chunk.x << 4) + (localColumn & 15);
			int z = (chunk.z << 4) + (localColumn >> 4);
			repairConsideredTreeBases.clear();
			scanColumn(world, x, z, repairConsideredTreeBases);
		}

		if (repairChunkIndex >= repairChunks.size())
			startRepairPass();
	}

	public BlockPos findNearestTree(ServerWorld world, BlockPos origin, UUID lumberjackId)
	{
		return findNearestTree(world, origin, lumberjackId, Set.of());
	}

	public BlockPos findNearestTree(ServerWorld world, BlockPos origin, UUID lumberjackId, Set<BlockPos> excludedBases)
	{
		return findNearestTree(world, origin, lumberjackId, excludedBases, state -> true);
	}

	public BlockPos findNearestTree(ServerWorld world, BlockPos origin, UUID lumberjackId, Set<BlockPos> excludedBases, Predicate<BlockState> canChop)
	{
		if (world == null || origin == null || lumberjackId == null)
			return null;

		releaseClaim(lumberjackId);
		List<BlockPos> candidates = new ArrayList<>();

		for (Iterator<Map.Entry<ChunkPos, Set<BlockPos>>> bucketIterator = treeBasesByChunk.entrySet().iterator(); bucketIterator.hasNext();)
		{
			Map.Entry<ChunkPos, Set<BlockPos>> bucket = bucketIterator.next();
			if (!settlement.getTerritory().contains(bucket.getKey()))
			{
				bucketIterator.remove();
				continue;
			}

			// Skipping disabled species can take the search far beyond the nearest tree.
			if (!world.isChunkLoaded(bucket.getKey().x, bucket.getKey().z))
				continue;

			for (Iterator<BlockPos> baseIterator = bucket.getValue().iterator(); baseIterator.hasNext();)
			{
				BlockPos base = baseIterator.next();
				if (excludedBases != null && excludedBases.contains(base))
					continue;

				UUID claimOwner = claimedTreeBases.get(base);
				if (claimOwner != null && !claimOwner.equals(lumberjackId))
					continue;

				candidates.add(base);
			}

			if (bucket.getValue().isEmpty())
				bucketIterator.remove();
		}

		candidates.sort(Comparator.comparingDouble(base -> base.getSquaredDistance(origin)));
		for (BlockPos base : candidates)
		{
			// A worker's preferences must never invalidate a tree for the other lumberjacks.
			BlockState state = world.getBlockState(base);
			if (state.isIn(BlockTags.LOGS) && !canChop.test(state))
				continue;

			if (!isValidTreeBase(world, base))
			{
				removeTree(base);
				continue;
			}

			claimedTreeBases.put(base, lumberjackId);
			return base;
		}

		return null;
	}

	public BlockPos findNearestSapling(ServerWorld world, BlockPos origin)
	{
		return findNearestSapling(world, origin, Set.of());
	}

	public BlockPos findNearestSapling(ServerWorld world, BlockPos origin, Set<BlockPos> excludedSaplings)
	{
		if (world == null || origin == null)
			return null;

		List<BlockPos> candidates = new ArrayList<>();

		for (Iterator<Map.Entry<ChunkPos, Set<BlockPos>>> bucketIterator = saplingsByChunk.entrySet().iterator(); bucketIterator.hasNext();)
		{
			Map.Entry<ChunkPos, Set<BlockPos>> bucket = bucketIterator.next();
			if (!settlement.getTerritory().contains(bucket.getKey()))
			{
				bucketIterator.remove();
				continue;
			}

			for (Iterator<BlockPos> saplingIterator = bucket.getValue().iterator(); saplingIterator.hasNext();)
			{
				BlockPos sapling = saplingIterator.next();
				candidates.add(sapling);
			}

			if (bucket.getValue().isEmpty())
				bucketIterator.remove();
		}

		candidates.sort(Comparator.comparingDouble(sapling -> sapling.getSquaredDistance(origin)));
		for (BlockPos sapling : candidates)
		{
			if (excludedSaplings != null && excludedSaplings.contains(sapling))
				continue;

			if (isValidSapling(world, sapling))
				return sapling;

			removeSapling(sapling);
		}

		return null;
	}

	public void claimTree(BlockPos base, UUID lumberjackId)
	{
		if (base != null && lumberjackId != null)
			claimedTreeBases.put(base.toImmutable(), lumberjackId);
	}

	public void releaseClaim(UUID lumberjackId)
	{
		if (lumberjackId == null)
			return;

		claimedTreeBases.entrySet().removeIf(entry -> lumberjackId.equals(entry.getValue()));
	}

	public void removeTree(BlockPos base)
	{
		if (base == null)
			return;

		BlockPos immutableBase = base.toImmutable();
		removeFromBucket(treeBasesByChunk, immutableBase);
		claimedTreeBases.remove(immutableBase);
	}

	public void addOrValidateTree(ServerWorld world, BlockPos base)
	{
		if (base == null)
			return;

		BlockPos immutableBase = base.toImmutable();
		if (isValidTreeBase(world, immutableBase))
			addToBucket(treeBasesByChunk, immutableBase);
		else
			removeTree(immutableBase);
	}

	public void addOrValidateSapling(ServerWorld world, BlockPos pos)
	{
		if (pos == null)
			return;

		BlockPos immutablePos = pos.toImmutable();
		if (isValidSapling(world, immutablePos))
			addToBucket(saplingsByChunk, immutablePos);
		else
			removeSapling(immutablePos);
	}

	public void removeSapling(BlockPos pos)
	{
		if (pos != null)
			removeFromBucket(saplingsByChunk, pos.toImmutable());
	}

	private void startRebuild()
	{
		treeBasesByChunk.clear();
		saplingsByChunk.clear();
		claimedTreeBases.clear();
		rebuildConsideredTreeBases.clear();
		rebuildChunks = new ArrayList<>(settlement.getTerritory());
		rebuildChunks.sort(SettlementTreeIndex::compareChunkPos);
		rebuildChunkIndex = 0;
		rebuildColumnIndex = 0;
		rebuildInProgress = true;
	}

	private void startRepairPass()
	{
		repairChunks = new ArrayList<>(settlement.getTerritory());
		repairChunks.sort(SettlementTreeIndex::compareChunkPos);
		repairChunkIndex = 0;
		repairColumnIndex = 0;
	}

	private void scanColumn(ServerWorld world, int x, int z, Set<BlockPos> consideredTreeBases)
	{
		int topY = world.getTopY(Heightmap.Type.WORLD_SURFACE, x, z);
		int bottomY = Math.max(world.getBottomY(), topY - TREE_COLUMN_SCAN_DEPTH);
		for (int y = topY; y >= bottomY; y--)
		{
			BlockPos pos = new BlockPos(x, y, z);
			BlockState state = world.getBlockState(pos);
			if (state.isIn(BlockTags.SAPLINGS))
			{
				addOrValidateSapling(world, pos);
				continue;
			}

			if (!state.isIn(BlockTags.LOGS))
				continue;

			BlockPos base = findBaseLog(world, pos);
			if (consideredTreeBases == null || consideredTreeBases.add(base))
				addOrValidateTree(world, base);
		}
	}

	private boolean isValidTreeBase(ServerWorld world, BlockPos base)
	{
		if (world == null
			|| base == null
			|| !settlement.isWithinTerritory(base)
			|| !world.getBlockState(base).isIn(BlockTags.LOGS)
			|| world.getBlockState(base.down()).isOf(Blocks.COBBLESTONE)
			|| isInsideConstructedStructureBounds(base)
			|| !hasNearbyLeaves(world, base))
			return false;

		int logCount = countConnectedTreeLogs(world, base);
		return logCount > 0 && logCount <= MAX_TREE_LOGS;
	}

	private boolean isValidSapling(ServerWorld world, BlockPos pos)
	{
		return world != null
			&& pos != null
			&& settlement.isWithinTerritory(pos)
			&& world.getBlockState(pos).isIn(BlockTags.SAPLINGS)
			&& !isInsideConstructedStructureBounds(pos);
	}

	private BlockPos findBaseLog(ServerWorld world, BlockPos pos)
	{
		BlockPos base = pos.toImmutable();
		while (base.getY() > world.getBottomY() && world.getBlockState(base.down()).isIn(BlockTags.LOGS))
			base = base.down();

		return base;
	}

	private int countConnectedTreeLogs(ServerWorld world, BlockPos base)
	{
		int logs = 0;
		Set<BlockPos> visited = new HashSet<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		queue.add(base);
		visited.add(base);

		while (!queue.isEmpty() && logs <= MAX_TREE_LOGS)
		{
			BlockPos current = queue.removeFirst();
			if (!world.getBlockState(current).isIn(BlockTags.LOGS) || isInsideConstructedStructureBounds(current))
				continue;

			logs++;
			for (int dx = -1; dx <= 1; dx++)
			{
				for (int dy = -1; dy <= 1; dy++)
				{
					for (int dz = -1; dz <= 1; dz++)
					{
						if (dx == 0 && dy == 0 && dz == 0)
							continue;

						BlockPos neighbor = current.add(dx, dy, dz);
						if (visited.add(neighbor) && world.getBlockState(neighbor).isIn(BlockTags.LOGS))
							queue.add(neighbor);
					}
				}
			}
		}

		return logs;
	}

	private boolean hasNearbyLeaves(ServerWorld world, BlockPos base)
	{
		for (BlockPos scannedPos : BlockPos.iterate(base.add(-NATURAL_LEAF_RADIUS, -1, -NATURAL_LEAF_RADIUS), base.add(NATURAL_LEAF_RADIUS, 10, NATURAL_LEAF_RADIUS)))
			if (world.getBlockState(scannedPos).isIn(BlockTags.LEAVES))
				return true;

		return false;
	}

	private boolean isInsideConstructedStructureBounds(BlockPos pos)
	{
		for (Structure structure : settlement.getStructures())
		{
			if (structure == null || !structure.isConstructed())
				continue;

			StructureBounds bounds = getStructureBounds(structure);
			if (bounds != null && bounds.contains(pos))
				return true;
		}

		return false;
	}

	private StructureBounds getStructureBounds(Structure structure)
	{
		if (structure.isCustom() && structure.getCustomMinPos() != null && structure.getCustomMaxPos() != null)
			return new StructureBounds(min(structure.getCustomMinPos(), structure.getCustomMaxPos()), max(structure.getCustomMinPos(), structure.getCustomMaxPos()));

		int[] size = structure.getStructureSize();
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
					BlockPos rotatedPos = BlockStateHelper.rotateAroundCenter(new BlockPos(x, y, z), structure.getFacing(), size[0] / 2, size[2] / 2);
					BlockPos worldPos = structure.getPosition().add(rotatedPos);
					minPos = minPos == null ? worldPos : min(minPos, worldPos);
					maxPos = maxPos == null ? worldPos : max(maxPos, worldPos);
				}
			}
		}

		return new StructureBounds(minPos, maxPos);
	}

	private static void addToBucket(Map<ChunkPos, Set<BlockPos>> buckets, BlockPos pos)
	{
		buckets.computeIfAbsent(chunkOf(pos), chunk -> new HashSet<>()).add(pos.toImmutable());
	}

	private static NbtList writePositions(Map<ChunkPos, Set<BlockPos>> buckets)
	{
		NbtList positions = new NbtList();
		Set<BlockPos> written = new HashSet<>();
		for (Set<BlockPos> bucket : buckets.values())
		{
			for (BlockPos pos : bucket)
			{
				if (written.add(pos))
					positions.add(NbtLong.of(pos.asLong()));
			}
		}

		return positions;
	}

	private void readPositions(NbtList positions, Map<ChunkPos, Set<BlockPos>> buckets)
	{
		for (int i = 0; i < positions.size(); i++)
		{
			BlockPos pos = BlockPos.fromLong(((NbtLong) positions.get(i)).longValue());
			if (settlement.isWithinTerritory(pos) && !isInsideConstructedStructureBounds(pos))
				addToBucket(buckets, pos);
		}
	}

	private static void removeFromBucket(Map<ChunkPos, Set<BlockPos>> buckets, BlockPos pos)
	{
		Set<BlockPos> positions = buckets.get(chunkOf(pos));
		if (positions == null)
			return;

		positions.remove(pos);
		if (positions.isEmpty())
			buckets.remove(chunkOf(pos));
	}

	private static ChunkPos chunkOf(BlockPos pos)
	{
		return new ChunkPos(pos.getX() >> 4, pos.getZ() >> 4);
	}

	private static int compareChunkPos(ChunkPos first, ChunkPos second)
	{
		return Comparator.comparingInt((ChunkPos chunk) -> chunk.x)
			.thenComparingInt(chunk -> chunk.z)
			.compare(first, second);
	}

	private static BlockPos min(BlockPos first, BlockPos second)
	{
		return new BlockPos(
			Math.min(first.getX(), second.getX()),
			Math.min(first.getY(), second.getY()),
			Math.min(first.getZ(), second.getZ()));
	}

	private static BlockPos max(BlockPos first, BlockPos second)
	{
		return new BlockPos(
			Math.max(first.getX(), second.getX()),
			Math.max(first.getY(), second.getY()),
			Math.max(first.getZ(), second.getZ()));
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
}
