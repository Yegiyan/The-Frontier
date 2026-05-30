package com.frontier.network.server;

import java.util.List;
import java.util.UUID;

import com.frontier.PlayerData;
import com.frontier.network.FrontierPacketIds;
import com.frontier.settlements.Settlement;
import com.frontier.settlements.SettlementManager;
import com.frontier.settlements.SettlementResourceService;

import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;

final class SettlementPacketsServer
{
	private SettlementPacketsServer()
	{
	}

	static void register()
	{
		ServerPlayNetworking.registerGlobalReceiver(FrontierPacketIds.CREATE_SETTLEMENT_ID, (server, player, handler, buf, responseSender) ->
		{
			String factionName = buf.readString(32767);
			server.execute(() ->
			{
				SettlementManager.create(player.getUuid(), factionName, server);
				if (SettlementManager.getSettlement(factionName) != null)
					SettlementManager.getSettlement(factionName).updateStatistic("Players", 1);
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(FrontierPacketIds.ABANDON_SETTLEMENT_ID, (server, player, handler, buf, responseSender) ->
		{
			String factionName = buf.readString(32767);
			server.execute(() ->
			{
				SettlementManager.abandon(player.getUuid(), factionName, server);
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(FrontierPacketIds.SETTLEMENT_RESOURCES_REQUEST_ARCHITECT_ID, (server, player, handler, buf, responseSender) ->
		{
			UUID settlerUUID = buf.readUuid();
			String settlerFaction = buf.readString(32767);

			server.execute(() ->
			{
				PlayerData playerData = PlayerData.players.get(player.getUuid());
				if (playerData != null)
				{
					Settlement settlement = SettlementManager.getSettlement(playerData.getFaction());
					List<ItemStack> structureInventory = SettlementResourceService.collectSharedInventory(settlement, player.getServer().getOverworld());

					PacketByteBuf buffer = new PacketByteBuf(Unpooled.buffer());
					buffer.writeInt(structureInventory.size());
					buffer.writeUuid(settlerUUID);
					buffer.writeString(settlerFaction);

					for (ItemStack itemStack : structureInventory)
					{
						buffer.writeItemStack(itemStack);
						buffer.writeInt(itemStack.getCount());
					}

					ServerPlayNetworking.send(player, FrontierPacketIds.SETTLEMENT_RESOURCES_RESPONSE_ARCHITECT_ID, buffer);
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(FrontierPacketIds.SETTLEMENT_RESOURCES_REQUEST_PLAYER_ID, (server, player, handler, buf, responseSender) ->
		{
			server.execute(() ->
			{
				PlayerData playerData = PlayerData.players.get(player.getUuid());
				if (playerData != null)
				{
					Settlement settlement = SettlementManager.getSettlement(playerData.getFaction());
					List<ItemStack> structureInventory = SettlementResourceService.collectSharedInventory(settlement, player.getServer().getOverworld());

					PacketByteBuf buffer = new PacketByteBuf(Unpooled.buffer());
					buffer.writeInt(structureInventory.size());
					for (ItemStack itemStack : structureInventory)
					{
						buffer.writeItemStack(itemStack);
						buffer.writeInt(itemStack.getCount());
					}

					ServerPlayNetworking.send(player, FrontierPacketIds.SETTLEMENT_RESOURCES_RESPONSE_PLAYER_ID, buffer);
				}
			});
		});
	}
}
