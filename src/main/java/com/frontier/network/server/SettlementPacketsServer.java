package com.frontier.network.server;

import java.util.List;

import com.frontier.PlayerData;
import com.frontier.network.FrontierPayloads;
import com.frontier.settlements.Settlement;
import com.frontier.settlements.SettlementManager;
import com.frontier.settlements.SettlementResourceService;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.item.ItemStack;

final class SettlementPacketsServer
{
	private SettlementPacketsServer()
	{
	}

	static void register()
	{
		ServerPlayNetworking.registerGlobalReceiver(FrontierPayloads.CreateSettlement.ID, (payload, context) ->
		{
			String factionName = payload.factionName();
			var server = context.server();
			server.execute(() ->
			{
				var player = context.player();
				SettlementManager.create(player.getUuid(), factionName, server);
				if (SettlementManager.getSettlement(factionName) != null)
					SettlementManager.getSettlement(factionName).updateStatistic("Players", 1);
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(FrontierPayloads.AbandonSettlement.ID, (payload, context) ->
		{
			String factionName = payload.factionName();
			var server = context.server();
			server.execute(() ->
			{
				var player = context.player();
				SettlementManager.abandon(player.getUuid(), factionName, server);
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(FrontierPayloads.SettlementResourcesRequestArchitect.ID, (payload, context) ->
		{
			context.server().execute(() ->
			{
				var player = context.player();
				PlayerData playerData = PlayerData.players.get(player.getUuid());
				if (playerData != null)
				{
					Settlement settlement = SettlementManager.getSettlement(playerData.getFaction());
					List<ItemStack> structureInventory = SettlementResourceService.collectSharedInventory(settlement, player.getServer().getOverworld());

					ServerPlayNetworking.send(player, new FrontierPayloads.SettlementResourcesResponseArchitect(payload.settlerUuid(), payload.settlerFaction(), structureInventory));
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(FrontierPayloads.SettlementResourcesRequestPlayer.ID, (payload, context) ->
		{
			context.server().execute(() ->
			{
				var player = context.player();
				PlayerData playerData = PlayerData.players.get(player.getUuid());
				if (playerData != null)
				{
					Settlement settlement = SettlementManager.getSettlement(playerData.getFaction());
					List<ItemStack> structureInventory = SettlementResourceService.collectSharedInventory(settlement, player.getServer().getOverworld());

					ServerPlayNetworking.send(player, new FrontierPayloads.SettlementResourcesResponsePlayer(structureInventory));
				}
			});
		});
	}
}
