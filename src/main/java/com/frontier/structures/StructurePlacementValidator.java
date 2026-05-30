package com.frontier.structures;

import com.frontier.settlements.Settlement;

import net.minecraft.util.math.BlockPos;

public final class StructurePlacementValidator
{
	private StructurePlacementValidator() {}

	public static boolean overlapsExistingStructure(Settlement settlement, Structure candidate)
	{
		StructureBounds candidateBounds = getStructureBounds(candidate);
		if (candidateBounds == null)
			return false;

		for (Structure structure : settlement.getStructures())
		{
			if (structure == null || structure.getUUID().equals(candidate.getUUID()))
				continue;

			StructureBounds existingBounds = getStructureBounds(structure);
			if (candidateBounds.footprintOverlaps(existingBounds))
				return true;
		}

		return false;
	}

	private static StructureBounds getStructureBounds(Structure structure)
	{
		if (structure == null)
			return null;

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
		private boolean footprintOverlaps(StructureBounds other)
		{
			if (other == null)
				return false;

			return minPos.getX() <= other.maxPos.getX()
				&& maxPos.getX() >= other.minPos.getX()
				&& minPos.getZ() <= other.maxPos.getZ()
				&& maxPos.getZ() >= other.minPos.getZ();
		}
	}
}