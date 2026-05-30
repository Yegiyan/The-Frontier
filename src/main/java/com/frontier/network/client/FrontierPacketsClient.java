package com.frontier.network.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.frontier.PlayerData;
import com.frontier.entities.settler.ArchitectEntity;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.gui.ArchitectScreen;
import com.frontier.gui.PlayerCardScreen;
import com.frontier.gui.SettlerCardScreen;
import com.frontier.gui.SettlerNeedsScreen;
import com.frontier.network.FrontierPacketIds;
import com.frontier.settlements.SettlementManager;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.collection.DefaultedList;

public class FrontierPacketsClient
{
	public static void registerClientPacketHandlers()
	{
		ClientPlayNetworking.registerGlobalReceiver(FrontierPacketIds.SYNC_SETTLER_INVENTORY_ID, (client, handler, buf, responseSender) ->
		{
			int entityId = buf.readInt();
			DefaultedList<ItemStack> inventory = DefaultedList.ofSize(buf.readInt(), ItemStack.EMPTY);
			for (int i = 0; i < inventory.size(); i++)
				inventory.set(i, buf.readItemStack());
			client.execute(() ->
			{
				Entity entity = client.world.getEntityById(entityId);
				if (entity instanceof SettlerEntity)
					((SettlerEntity) entity).setClientInventory(inventory);
			});
		});
		
		ClientPlayNetworking.registerGlobalReceiver(FrontierPacketIds.SETTLEMENT_RESOURCES_RESPONSE_ARCHITECT_ID, (client, handler, buf, responseSender) ->
		{
			int size = buf.readInt();
			UUID settlerUUID = buf.readUuid();
			String settlerFaction = buf.readString(32767);
			
			List<ItemStack> structureInventory = new ArrayList<>();
			for (int i = 0; i < size; i++)
			{
			    ItemStack itemStack = buf.readItemStack();
			    int count = buf.readInt();
			    itemStack.setCount(count);
			    structureInventory.add(itemStack);
			}
		    
			ArchitectEntity architect = (ArchitectEntity) SettlementManager.getSettlerByUUID(settlerFaction, settlerUUID);
			
		    client.execute(() ->
		    {
		        MinecraftClient.getInstance().setScreen(new ArchitectScreen(structureInventory, architect));
		    });
		});
		
		ClientPlayNetworking.registerGlobalReceiver(FrontierPacketIds.SETTLEMENT_RESOURCES_RESPONSE_PLAYER_ID, (client, handler, buf, responseSender) ->
		{
			PlayerData playerData = PlayerData.players.get(client.player.getUuid());
			List<ItemStack> structureInventory = new ArrayList<>();
			
			if (SettlementManager.getSettlement(playerData.getFaction()) != null)
			{
				int size = buf.readInt();
				for (int i = 0; i < size; i++)
				{
				    ItemStack itemStack = buf.readItemStack();
				    int count = buf.readInt();
				    itemStack.setCount(count);
				    structureInventory.add(itemStack);
				}
			}
	
		    client.execute(() ->
		    {
		        MinecraftClient.getInstance().setScreen(new PlayerCardScreen(structureInventory));
		    });
		});

		ClientPlayNetworking.registerGlobalReceiver(FrontierPacketIds.SETTLER_NEEDS_RESPONSE_ID, (client, handler, buf, responseSender) ->
		{
			UUID settlerUUID = buf.readUuid();
			String structureName = buf.readString(32767);
			String structureCoords = buf.readString(32767);
			String structureState = buf.readString(32767);
			int size = buf.readInt();
			List<ItemStack> missingMaterials = new ArrayList<>();

			for (int i = 0; i < size; i++)
			{
				ItemStack itemStack = buf.readItemStack();
				int count = buf.readInt();
				int neededCount = buf.readInt();
				itemStack.setCount(count);
				itemStack.getOrCreateNbt().putInt("FrontierNeededCount", neededCount);
				missingMaterials.add(itemStack);
			}

			client.execute(() ->
			{
				if (MinecraftClient.getInstance().currentScreen instanceof SettlerNeedsScreen needsScreen)
					needsScreen.setMissingMaterials(settlerUUID, missingMaterials, structureName, structureCoords, structureState);
				else if (MinecraftClient.getInstance().currentScreen instanceof SettlerCardScreen cardScreen)
					cardScreen.setNotificationNeed(settlerUUID, structureName, structureState);
			});
		});
	}
}
