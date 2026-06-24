package com.frontier.pathing;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.frontier.entities.settler.SettlerEntity;

import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.ai.pathing.PathNode;
import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

class SettlerPathCache
{
	private static final int MAX_ENTRIES = 256;
	private static final int COMPLETE_MAX_AGE_TICKS = 200;
	private static final int PARTIAL_MAX_AGE_TICKS = 40;

	private static final Map<Key, CachedPath> CACHE = new LinkedHashMap<>(MAX_ENTRIES, 0.75F, true)
	{
		@Override
		protected boolean removeEldestEntry(Map.Entry<Key, CachedPath> eldest)
		{
			return size() > MAX_ENTRIES;
		}
	};

	private SettlerPathCache()
	{
	}

	static Path get(World world, SettlerEntity settler, BlockPos start, BlockPos target, int distance, SettlerPathTerrain terrain)
	{
		Key key = Key.of(world, settler, start, target, distance);
		CachedPath cachedPath = CACHE.get(key);
		if (cachedPath != null)
		{
			if (isExpired(world, cachedPath) || !cachedPath.isValidFrom(terrain, 0))
				CACHE.remove(key);
			else
				return cachedPath.toPath();
		}

		return getReusablePathSuffix(world, key, start, terrain);
	}

	static void put(World world, SettlerEntity settler, BlockPos start, BlockPos target, int distance, Path path)
	{
		if (path == null || path.getLength() == 0)
			return;

		CACHE.put(Key.of(world, settler, start, target, distance), CachedPath.from(world, path));
	}

	private static Path getReusablePathSuffix(World world, Key requestedKey, BlockPos start, SettlerPathTerrain terrain)
	{
		Iterator<Map.Entry<Key, CachedPath>> iterator = CACHE.entrySet().iterator();
		while (iterator.hasNext())
		{
			Map.Entry<Key, CachedPath> entry = iterator.next();
			CachedPath cachedPath = entry.getValue();
			if (isExpired(world, cachedPath))
			{
				iterator.remove();
				continue;
			}

			if (!entry.getKey().matchesExceptStart(requestedKey))
				continue;

			int startIndex = cachedPath.indexOf(start);
			if (startIndex < 0)
				continue;

			if (!cachedPath.isValidFrom(terrain, startIndex))
			{
				iterator.remove();
				continue;
			}

			return cachedPath.toPathFromIndex(startIndex);
		}

		return null;
	}

	private static boolean isExpired(World world, CachedPath cachedPath)
	{
		int maxAge = cachedPath.reachesTarget ? COMPLETE_MAX_AGE_TICKS : PARTIAL_MAX_AGE_TICKS;
		return world.getTime() - cachedPath.createdAt > maxAge;
	}

	private static class CachedPath
	{
		private final List<BlockPos> nodes;
		private final BlockPos target;
		private final boolean reachesTarget;
		private final long createdAt;

		private CachedPath(List<BlockPos> nodes, BlockPos target, boolean reachesTarget, long createdAt)
		{
			this.nodes = nodes;
			this.target = target;
			this.reachesTarget = reachesTarget;
			this.createdAt = createdAt;
		}

		private static CachedPath from(World world, Path path)
		{
			List<BlockPos> nodes = new ArrayList<>();
			for (int i = 0; i < path.getLength(); i++)
				nodes.add(path.getNodePos(i).toImmutable());

			return new CachedPath(nodes, path.getTarget(), path.reachesTarget(), world.getTime());
		}

		private Path toPath()
		{
			return toPathFromIndex(0);
		}

		private int indexOf(BlockPos start)
		{
			return nodes.indexOf(start);
		}

		private boolean isValidFrom(SettlerPathTerrain terrain, int startIndex)
		{
			if (startIndex < 0 || startIndex >= nodes.size())
				return false;

			for (int i = startIndex; i < nodes.size(); i++)
				if (!terrain.isStandable(nodes.get(i)))
					return false;

			for (int i = startIndex + 1; i < nodes.size(); i++)
				if (!terrain.canMoveBetween(nodes.get(i - 1), nodes.get(i)))
					return false;

			return true;
		}

		private Path toPathFromIndex(int startIndex)
		{
			List<PathNode> pathNodes = new ArrayList<>();
			for (int i = startIndex; i < nodes.size(); i++)
			{
				BlockPos pos = nodes.get(i);
				PathNode node = new PathNode(pos.getX(), pos.getY(), pos.getZ());
				node.type = PathNodeType.WALKABLE;
				pathNodes.add(node);
			}

			return new Path(pathNodes, target, reachesTarget);
		}
	}

	private static class Key
	{
		private final String worldKey;
		private final BlockPos start;
		private final BlockPos target;
		private final int distance;
		private final int width;
		private final int height;

		private Key(String worldKey, BlockPos start, BlockPos target, int distance, int width, int height)
		{
			this.worldKey = worldKey;
			this.start = start;
			this.target = target;
			this.distance = distance;
			this.width = width;
			this.height = height;
		}

		private static Key of(World world, SettlerEntity settler, BlockPos start, BlockPos target, int distance)
		{
			return new Key(
				world.getRegistryKey().getValue().toString(),
				start.toImmutable(),
				target.toImmutable(),
				distance,
				Math.round(settler.getWidth() * 100.0F),
				Math.round(settler.getHeight() * 100.0F));
		}

		@Override
		public boolean equals(Object object)
		{
			if (this == object)
				return true;

			if (!(object instanceof Key key))
				return false;

			return distance == key.distance
				&& width == key.width
				&& height == key.height
				&& Objects.equals(worldKey, key.worldKey)
				&& Objects.equals(start, key.start)
				&& Objects.equals(target, key.target);
		}

		@Override
		public int hashCode()
		{
			return Objects.hash(worldKey, start, target, distance, width, height);
		}

		private boolean matchesExceptStart(Key key)
		{
			return key != null
				&& distance == key.distance
				&& width == key.width
				&& height == key.height
				&& Objects.equals(worldKey, key.worldKey)
				&& Objects.equals(target, key.target);
		}
	}
}
