package com.frontier.structures;

import com.frontier.Frontier;
import com.frontier.settlements.Settlement;
import com.frontier.settlements.SettlementManager;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;

public class StructureManager
{
	private static final int SECONDS = 1; // update interval in seconds
	private int tickCounter = 0;

	public void register()
	{
		ServerTickEvents.START_SERVER_TICK.register(this::onServerTick);
		Frontier.LOGGER.info("StructureManager registered for tick events");
	}

	private void onServerTick(MinecraftServer server)
	{
		tickCounter++;
		if (tickCounter >= 1 * SECONDS)
		{
			tickCounter = 0;
			updateActivities(server);
		}
	}

	private void updateActivities(MinecraftServer server)
	{
		ServerWorld world = server.getOverworld();
		int totalSettlements = SettlementManager.getSettlements().size();
		
		Frontier.LOGGER.debug("StructureManager updating " + totalSettlements + " settlements");
		
		for (Settlement settlement : SettlementManager.getSettlements().values())
		{
			// auto flag damaged structures for repair
			for (Structure structure : settlement.getStructures())
			{
				if (structure.isConstructed() && structure.isDamaged(world) && !structure.isUpgrading() && !structure.isConstructing() && !structure.requiresRepair())
				{
					Frontier.LOGGER.info("Structure " + structure.getName() + " is damaged, flagging for repair");
					structure.getRepairManager().setRepair(true);
				}
			}
			
			// update all structures
			for (Structure structure : settlement.getStructures())
				structure.update(world);
		}
	}
}
