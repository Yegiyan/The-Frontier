package com.frontier;

import com.frontier.settlements.SettlementManager;
import com.frontier.structures.StructureManager;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

public class FrontierUpdate
{
	private static final int PLAYER_REPUTATION_INTERVAL_TICKS = 20 * 5;
	private static final int FARM_PLOT_SCAN_INTERVAL_TICKS = 20 * 10;
	
	public static void worldEvents()
	{
		StructureManager structureManager = new StructureManager();
		structureManager.register();
		
	    ServerTickEvents.END_SERVER_TICK.register(server ->
	    {
	    	SettlementManager.tickFarmPlotScans(server);
	    	SettlementManager.tickTreeIndexes(server);

	        if (server.getTicks() % PLAYER_REPUTATION_INTERVAL_TICKS == 0)
	        	SettlementManager.updatePlayerReputations(server);

	        if (server.getTicks() % FARM_PLOT_SCAN_INTERVAL_TICKS == 0)
	        	SettlementManager.updateFarmPlots(server);
	    });
	}
}
