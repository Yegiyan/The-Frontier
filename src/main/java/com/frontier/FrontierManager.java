package com.frontier;

import java.util.UUID;

import com.frontier.entities.settler.SettlerEntity;
import com.frontier.entities.settler.WorkTask;
import com.frontier.gui.PlayerCardScreen;
import com.frontier.network.FrontierPayloads;
import com.frontier.regions.RegionManager;
import com.frontier.register.FrontierKeyBindings;
import com.frontier.renderers.RegionMapRenderer;
import com.frontier.settlements.Settlement;
import com.frontier.settlements.SettlementManager;
import com.frontier.structures.Structure;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;

public class FrontierManager
{

	public static void registerEvents()
	{
		CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> WorkTask.reload());
		registerEntityData();
		registerPlayerData();
		registerSettlementData();
		registerRegionData();
		registerKeyBindings();
	}

	private static void registerEntityData()
	{
		ServerLifecycleEvents.SERVER_STARTED.register(server ->
		{
			ServerWorld world = server.getWorld(World.OVERWORLD);
			if (world != null && !world.isClient)
			{
				SettlerEntity.loadEntityData(world);
			}
		});
	}

	private static void registerPlayerData()
	{
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
		{
			ServerPlayerEntity player = handler.player;
			UUID playerUUID = player.getUuid();
			PlayerData playerData = PlayerData.players.getOrDefault(playerUUID, new PlayerData(playerUUID, player.getGameProfile().getName(), "N/A", "Adventurer", 0, server));
			if (!PlayerData.players.containsKey(playerUUID))
			{
				PlayerData.players.put(playerUUID, playerData);
				playerData.saveData();
			}
		});

		ServerLifecycleEvents.SERVER_STARTED.register(server ->
		{
			PlayerData.loadData(server);
		});

		ServerLifecycleEvents.SERVER_STOPPING.register(server ->
		{
			PlayerData.reset();
		});
	}

	private static void registerSettlementData()
	{
		ServerLifecycleEvents.SERVER_STARTED.register(server ->
		{
			SettlementManager.loadSettlements(server);
			SettlementManager.synchronizeLiveSettlers(server);

			for (Settlement settlement : SettlementManager.getSettlements().values())
			{
				for (Structure structure : settlement.getStructures())
				{
					structure.resume(server.getOverworld());
				}
			}
		});

		ServerLifecycleEvents.SERVER_STOPPING.register(server ->
		{
			SettlementManager.saveSettlements(server);
			SettlementManager.reset();
		});

		// world save event to save periodically
		ServerTickEvents.END_SERVER_TICK.register(server ->
		{
			if (server.getTicks() % 100 == 0)
				SettlementManager.synchronizeLiveSettlers(server);

			// save settlements every 5 minutes (6000 ticks)
			if (server.getTicks() % 6000 == 0)
			{
				Frontier.LOGGER.info("Auto saving settlement data...");
				SettlementManager.saveSettlements(server);
			}
		});
	}

	private static void registerRegionData()
	{
		ServerLifecycleEvents.SERVER_STARTED.register(server ->
		{
			RegionManager.setWorldSeed(server.getOverworld().getSeed());
			ServerWorld world = server.getWorld(World.OVERWORLD);
			if (world != null && !world.isClient)
			{
				RegionManager.loadRegionData(world);
			}
		});

		ServerLifecycleEvents.SERVER_STOPPING.register(server ->
		{
			ServerWorld world = server.getWorld(World.OVERWORLD);
			if (world != null && !world.isClient)
			{
				RegionManager.saveRegionData(world);
			}
			RegionManager.reset();
		});
	}

	private static void registerKeyBindings()
	{
		FrontierKeyBindings.register();
		KeyBindingHelper.registerKeyBinding(FrontierKeyBindings.keyCharacterSheet);
		KeyBindingHelper.registerKeyBinding(FrontierKeyBindings.keyToggleRegions);

		ClientTickEvents.END_CLIENT_TICK.register(client ->
		{
			if (FrontierKeyBindings.keyCharacterSheet.wasPressed())
			{
				if (client.currentScreen instanceof PlayerCardScreen)
					client.setScreen(null);
				else
					ClientPlayNetworking.send(FrontierPayloads.SettlementResourcesRequestPlayer.INSTANCE);
			}

			if (FrontierKeyBindings.keyToggleRegions.wasPressed())
				RegionMapRenderer.isRenderingEnabled = !RegionMapRenderer.isRenderingEnabled;
		});
	}
}
