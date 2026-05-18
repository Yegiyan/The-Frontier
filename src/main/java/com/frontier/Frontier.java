package com.frontier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.frontier.calendar.FrontierCalendarManager;
import com.frontier.events.RequestNomads;
import com.frontier.items.FrontierItemGroup;
import com.frontier.items.FrontierItems;
import com.frontier.network.FrontierPacketsServer;
import com.frontier.regions.RegionManager;
import com.frontier.register.FrontierCommands;
import com.frontier.register.FrontierEntities;
import com.frontier.settlements.SettlementManager;
import com.frontier.structures.CustomStructureDesignator;
import com.frontier.structures.HouseBedBreakHandler;

import net.fabricmc.api.ModInitializer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

public class Frontier implements ModInitializer
{
	public static String MOD_ID = "frontier";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
 
    // Implement better pathfinding system?
    // Idling in home goal should letter settler do a variety of things (resting in bed, sitting on "chair", cooking food, crafting items, putting up paintings, etc)

    // Implement farmer going to and tilling, planting, and harvesting
    //  - Scan for tilled dirt, assign to that "plot"
    //  - Use farm blueprint to designate a plot
    //  - Farmer can toggle working at only designated plots
    //  - Farmers should try to split workload (if 4 plots and 2 farmers, then each farmer tends to 2 plots)
    //  - Plots with borders cannot expand, plots without a border can be expanded by a farmer

    // Farmers can use any seed -- skill can determine what tool they use, how fast they work, and how much they harvest
    // How to incorporate modded seeds, crops, and food?

    // Also implement dialogue system(?)

    @Override
    public void onInitialize()
    {
    	FrontierCommands.register();
        FrontierEntities.register();
        FrontierItemGroup.register();
        FrontierManager.registerEvents();
        FrontierPacketsServer.registerHandlers();

        RegionManager.registerCallback();
        SettlementManager.registerCallback();
        CustomStructureDesignator.register();
        HouseBedBreakHandler.register();
        RequestNomads.registerCallback();

        FrontierCalendarManager.initialize();
        FrontierItems.initialize();
        FrontierUpdate.worldEvents();
    }

	public static void sendMessage(ServerPlayerEntity player, String message, Formatting color)
	{
		if (player != null && message != null && color != null)
			player.sendMessage(Text.literal(message).styled(style -> style.withColor(color)), false);
		else
			LOGGER.error("Frontier - null message value!");
	}
}