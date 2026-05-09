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

import net.fabricmc.api.ModInitializer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

public class Frontier implements ModInitializer
{
	// ability to choose structure style with architect
	// implement custom structure activation with blueprints/item frames

	// add commands for settlers
	// architect can repair any damaged structures if idle or discard dirt blocks
	// guard can follow player or protect a certain spot
	// etc...
	
	public static String MOD_ID = "frontier";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
 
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
