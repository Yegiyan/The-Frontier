package com.frontier.settlements;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.util.math.BlockPos;

public class FarmPlot
{
	private final List<BlockPos> farmlandBlocks;
	private final BlockPos center;
	private boolean isCustom;
	private final Set<UUID> assignedFarmerUuids;

	public FarmPlot(List<BlockPos> farmlandBlocks)
	{
		this(farmlandBlocks, false);
	}

	public FarmPlot(List<BlockPos> farmlandBlocks, boolean isCustom)
	{
		this.farmlandBlocks = Collections.unmodifiableList(new ArrayList<>(farmlandBlocks));
		this.center = calculateCenter(this.farmlandBlocks);
		this.isCustom = isCustom;
		this.assignedFarmerUuids = new HashSet<>();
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

	public void setCustom(boolean isCustom)
	{
		this.isCustom = isCustom;
	}

	public Set<UUID> getAssignedFarmerUuids()
	{
		return Collections.unmodifiableSet(assignedFarmerUuids);
	}

	public void assignFarmer(UUID farmerUuid)
	{
		if (farmerUuid != null)
			assignedFarmerUuids.add(farmerUuid);
	}

	public void clearAssignedFarmers()
	{
		assignedFarmerUuids.clear();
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
