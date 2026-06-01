package com.frontier.network.client;

import java.util.ArrayList;
import java.util.List;

import com.frontier.PlayerData;
import com.frontier.entities.settler.ArchitectEntity;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.gui.ArchitectScreen;
import com.frontier.gui.PlayerCardScreen;
import com.frontier.gui.SettlerCardScreen;
import com.frontier.gui.SettlerNeedsScreen;
import com.frontier.network.FrontierPayloads;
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
		FrontierPayloads.register();

		ClientPlayNetworking.registerGlobalReceiver(FrontierPayloads.SyncSettlerInventory.ID, (payload, context) ->
		{
			int entityId = payload.entityId();
			DefaultedList<ItemStack> inventory = DefaultedList.ofSize(payload.inventory().size(), ItemStack.EMPTY);
			for (int i = 0; i < inventory.size(); i++)
				inventory.set(i, payload.inventory().get(i));
			context.client().execute(() ->
			{
				var client = context.client();
				Entity entity = client.world.getEntityById(entityId);
				if (entity instanceof SettlerEntity)
					((SettlerEntity) entity).setClientInventory(inventory);
			});
		});
		
		ClientPlayNetworking.registerGlobalReceiver(FrontierPayloads.SettlementResourcesResponseArchitect.ID, (payload, context) ->
		{
			List<ItemStack> structureInventory = payload.structureInventory();
		    
			ArchitectEntity architect = (ArchitectEntity) SettlementManager.getSettlerByUUID(payload.settlerFaction(), payload.settlerUuid());
			
			context.client().execute(() ->
		    {
		        MinecraftClient.getInstance().setScreen(new ArchitectScreen(structureInventory, architect));
		    });
		});
		
		ClientPlayNetworking.registerGlobalReceiver(FrontierPayloads.SettlementResourcesResponsePlayer.ID, (payload, context) ->
		{
			var client = context.client();
			PlayerData playerData = PlayerData.players.get(client.player.getUuid());
			List<ItemStack> structureInventory = SettlementManager.getSettlement(playerData.getFaction()) != null
				? payload.structureInventory()
				: List.of();
	
		    client.execute(() ->
		    {
		        MinecraftClient.getInstance().setScreen(new PlayerCardScreen(structureInventory));
		    });
		});

		ClientPlayNetworking.registerGlobalReceiver(FrontierPayloads.SettlerNeedsResponse.ID, (payload, context) ->
		{
			List<FrontierPayloads.SettlerNeed> missingMaterials = new ArrayList<>(payload.missingMaterials());

			context.client().execute(() ->
			{
				if (MinecraftClient.getInstance().currentScreen instanceof SettlerNeedsScreen needsScreen)
					needsScreen.setMissingMaterials(payload.settlerUuid(), missingMaterials, payload.structureName(), payload.structureCoords(), payload.structureState());
				else if (MinecraftClient.getInstance().currentScreen instanceof SettlerCardScreen cardScreen)
					cardScreen.setNotificationNeed(payload.settlerUuid(), payload.structureName(), payload.structureState());
			});
		});
	}
}
