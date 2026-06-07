package com.frontier.structures;

import com.frontier.Frontier;
import com.frontier.settlements.Settlement;
import com.frontier.settlements.SettlementManager;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;

public class StructureManager
{
	private static final int REPAIR_CHECK_INTERVAL_TICKS = 20 * 5;

	public void register()
	{
		ServerTickEvents.START_SERVER_TICK.register(this::onServerTick);
		Frontier.LOGGER.info("StructureManager registered for tick events");
	}

	private void onServerTick(MinecraftServer server)
	{
		updateActivities(server, server.getTicks() % REPAIR_CHECK_INTERVAL_TICKS == 0);
	}

	private void updateActivities(MinecraftServer server, boolean shouldCheckRepairState)
	{
		ServerWorld world = server.getOverworld();
		int totalSettlements = SettlementManager.getSettlements().size();
		
		Frontier.LOGGER.debug("StructureManager updating " + totalSettlements + " settlements");
		
		for (Settlement settlement : SettlementManager.getSettlements().values())
		{
			// auto flag damaged structures for repair
			for (Structure structure : settlement.getStructures())
			{
				if (shouldCheckRepairState)
					updateRepairState(server, world, structure);
			}
			
			// update all structures
			for (Structure structure : settlement.getStructures())
				structure.update(world);
		}
	}

	private void updateRepairState(MinecraftServer server, ServerWorld world, Structure structure)
	{
		if (!structure.isConstructed() || structure.isUpgrading() || structure.isConstructing())
			return;

		boolean isDamaged = structure.isDamaged(world);
		if (isDamaged && !structure.requiresRepair())
		{
			Frontier.LOGGER.info("Structure " + structure.getName() + " is damaged, flagging for repair");
			structure.getRepairManager().setRepair(true);
			SettlementManager.requestDeferredSave(server);
		}
		else if (!isDamaged && structure.requiresRepair())
		{
			Frontier.LOGGER.info("Structure " + structure.getName() + " has been repaired, clearing repair flag");
			structure.getRepairManager().clearRepair();
			SettlementManager.requestDeferredSave(server);
		}
	}
}
