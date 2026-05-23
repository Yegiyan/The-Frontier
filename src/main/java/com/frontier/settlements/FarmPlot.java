package com.frontier.settlements;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.util.math.BlockPos;

public class FarmPlot
{
	private final List<BlockPos> farmlandBlocks;
	private final BlockPos center;
	private final boolean isCustom;

	public FarmPlot(List<BlockPos> farmlandBlocks)
	{
		this.farmlandBlocks = Collections.unmodifiableList(new ArrayList<>(farmlandBlocks));
		this.center = calculateCenter(this.farmlandBlocks);
		this.isCustom = false;
	}

	public List<BlockPos> getFarmlandBlocks()
	{
		return farmlandBlocks;
	}

	public BlockPos getCenter()
	{
		return center;
	}

	public int size()
	{
		return farmlandBlocks.size();
	}

	public boolean isCustom()
	{
		return isCustom;
	}

	private static BlockPos calculateCenter(List<BlockPos> farmlandBlocks)
	{
		if (farmlandBlocks.isEmpty())
			return BlockPos.ORIGIN;

		long xTotal = 0;
		long yTotal = 0;
		long zTotal = 0;

		for (BlockPos pos : farmlandBlocks)
		{
			xTotal += pos.getX();
			yTotal += pos.getY();
			zTotal += pos.getZ();
		}

		int size = farmlandBlocks.size();
		return new BlockPos(
			(int) Math.round(xTotal / (double) size),
			(int) Math.round(yTotal / (double) size),
			(int) Math.round(zTotal / (double) size)
		);
	}
}
