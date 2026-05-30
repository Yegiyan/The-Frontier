package com.frontier.entities.util;

import java.util.UUID;

import com.frontier.entities.settler.ArchitectEntity;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.settlements.Settlement;
import com.frontier.structures.Structure;

import net.minecraft.server.world.ServerWorld;

public final class ArchitectAssignmentService
{
	private ArchitectAssignmentService() {}

	public static ArchitectEntity findPreferredArchitectForRepair(ServerWorld world, Settlement settlement, UUID preferredArchitectUuid, Structure structure)
	{
		if (preferredArchitectUuid == null)
			return null;

		ArchitectEntity preferredArchitect = getLiveArchitect(world, settlement.getSettlerByUUID(preferredArchitectUuid));
		if (preferredArchitect == null)
			return null;

		return canTakeManualRepairJob(preferredArchitect, structure) ? preferredArchitect : null;
	}

	public static ArchitectEntity findAnyAvailableArchitectForRepair(ServerWorld world, Settlement settlement, Structure structure, UUID excludedArchitectUuid)
	{
		for (SettlerEntity settler : settlement.getSettlers())
		{
			ArchitectEntity architect = getLiveArchitect(world, settler);
			if (architect == null)
				continue;
			if (excludedArchitectUuid != null && excludedArchitectUuid.equals(architect.getUuid()))
				continue;
			if (canTakeManualRepairJob(architect, structure))
				return architect;
		}

		return null;
	}

	public static ArchitectEntity findPreferredArchitectForUpgrade(ServerWorld world, Settlement settlement, UUID preferredArchitectUuid, Structure structure)
	{
		if (preferredArchitectUuid == null)
			return null;

		ArchitectEntity preferredArchitect = getLiveArchitect(world, settlement.getSettlerByUUID(preferredArchitectUuid));
		if (preferredArchitect == null)
			return null;

		return canTakeManualUpgradeJob(preferredArchitect, structure) ? preferredArchitect : null;
	}

	public static ArchitectEntity findAnyAvailableArchitectForUpgrade(ServerWorld world, Settlement settlement, Structure structure, UUID excludedArchitectUuid)
	{
		for (SettlerEntity settler : settlement.getSettlers())
		{
			ArchitectEntity architect = getLiveArchitect(world, settler);
			if (architect == null)
				continue;
			if (excludedArchitectUuid != null && excludedArchitectUuid.equals(architect.getUuid()))
				continue;
			if (canTakeManualUpgradeJob(architect, structure))
				return architect;
		}

		return null;
	}

	public static ArchitectEntity getLiveArchitect(ServerWorld world, SettlerEntity settler)
	{
		if (!(settler instanceof ArchitectEntity architect))
			return null;

		if (world.getEntity(architect.getUuid()) instanceof ArchitectEntity liveArchitect)
			return liveArchitect;

		return architect.isRemoved() ? null : architect;
	}

	public static void clearStaleAssignedArchitect(ServerWorld world, Settlement settlement, Structure structure)
	{
		if (structure == null)
			return;

		UUID assignedArchitectUuid = structure.getAssignedArchitectUuid();
		if (assignedArchitectUuid == null)
			return;

		ArchitectEntity assignedArchitect = getLiveArchitect(world, settlement.getSettlerByUUID(assignedArchitectUuid));
		if (assignedArchitect == null || assignedArchitect.isRemoved() || !assignedArchitect.isAlive())
			structure.clearAssignedArchitectUuid();
	}

	private static boolean canTakeManualRepairJob(ArchitectEntity architect, Structure structure)
	{
		if (architect == null || structure == null || !architect.isAlive() || architect.isRemoved())
			return false;

		Structure assignedStructure = architect.getAssignedStructure();
		if (assignedStructure != null && !assignedStructure.getUUID().equals(structure.getUUID()))
			return false;

		if (assignedStructure != null && assignedStructure.getUUID().equals(structure.getUUID()))
			return true;

		return architect.canAcceptManualRepairAssignment();
	}

	private static boolean canTakeManualUpgradeJob(ArchitectEntity architect, Structure structure)
	{
		if (architect == null || structure == null || !architect.isAlive() || architect.isRemoved())
			return false;

		Structure assignedStructure = architect.getAssignedStructure();
		if (assignedStructure != null && !assignedStructure.getUUID().equals(structure.getUUID()))
			return false;

		if (assignedStructure != null && assignedStructure.getUUID().equals(structure.getUUID()))
			return true;

		return architect.canAcceptManualUpgradeAssignment();
	}
}