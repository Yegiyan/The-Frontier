package com.frontier.network.server;

import java.util.UUID;

import com.frontier.Frontier;
import com.frontier.entities.settler.ArchitectEntity;
import com.frontier.entities.settler.FarmerEntity;
import com.frontier.entities.settler.LumberjackEntity;
import com.frontier.entities.settler.NomadEntity;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.entities.util.HireSettler;
import com.frontier.network.FrontierPayloads;
import com.frontier.register.FrontierEntities;
import com.frontier.util.FrontierUtil;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.Entity.RemovalReason;
import net.minecraft.item.ItemStack;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

final class SettlerPacketsServer
{
	private SettlerPacketsServer()
	{
	}

	static void register()
	{
		ServerPlayNetworking.registerGlobalReceiver(FrontierPayloads.SettlerGuiFocus.ID, (payload, context) ->
		{
			UUID settlerUuid = payload.settlerUuid();
			boolean isOpen = payload.open();

			context.server().execute(() ->
			{
				var player = context.player();
				if (!(player.getServerWorld().getEntity(settlerUuid) instanceof SettlerEntity settler))
					return;

				if (isOpen)
					settler.setGuiViewer(player.getUuid());
				else if (settler.isGuiViewer(player.getUuid()))
					settler.clearGuiViewer();
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(FrontierPayloads.SyncSettlerInventory.ID, (payload, context) ->
		{
			int entityId = payload.entityId();
			DefaultedList<ItemStack> inventory = DefaultedList.ofSize(payload.inventory().size(), ItemStack.EMPTY);
			for (int i = 0; i < inventory.size(); i++)
				inventory.set(i, payload.inventory().get(i));
			context.server().execute(() ->
			{
				var player = context.player();
				Entity entity = player.getWorld().getEntityById(entityId);
				if (entity instanceof SettlerEntity)
					((SettlerEntity) entity).setClientInventory(inventory);
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(FrontierPayloads.HireSettler.ID, (payload, context) ->
		{
			String settlerProfession = payload.profession();
			String settlerFaction = payload.faction();
			String settlerFirstName = payload.firstName();
			String settlerLastName = payload.lastName();
			String settlerName = payload.name();
			String settlerGender = payload.gender();
			String settlerExpertise = payload.expertise();
			int settlerHunger = payload.hunger();
			int settlerMorale = payload.morale();
			int settlerSkill = payload.skill();
			UUID settlerUUID = payload.uuid();
			BlockPos settlerPos = payload.pos();
			int cost = payload.cost();
			var player = context.player();
			World world = player.getServerWorld();

			context.server().execute(() ->
			{
				SettlerEntity nomad = NomadEntity.findSettlerEntityInRadius(world, settlerPos, settlerName);
				if (nomad != null)
				{
					int effectiveCost = player.isCreative() ? 0 : cost;
					if (FrontierUtil.hasEnoughEmeralds(player, effectiveCost))
					{
						switch (settlerProfession)
						{
							case "ARCHITECT":
								nomad.remove(RemovalReason.DISCARDED);
								ArchitectEntity architect = FrontierEntities.ARCHITECT_ENTITY.create(world);
								architect.refreshPositionAndAngles(settlerPos, 0, 0);
								HireSettler.architect(architect, settlerFirstName, settlerLastName, settlerName, settlerFaction, "Architect", settlerExpertise, settlerHunger, settlerMorale, settlerSkill, settlerUUID, settlerGender, world);
								break;
							case "FARMER":
								nomad.remove(RemovalReason.DISCARDED);
								FarmerEntity farmer = FrontierEntities.FARMER_ENTITY.create(world);
								farmer.refreshPositionAndAngles(settlerPos, 0, 0);
								HireSettler.farmer(farmer, settlerFirstName, settlerLastName, settlerName, settlerFaction, "Farmer", settlerExpertise, settlerHunger, settlerMorale, settlerSkill, settlerUUID, settlerGender, world);
								break;
							case "LUMBERJACK":
								nomad.remove(RemovalReason.DISCARDED);
								LumberjackEntity lumberjack = FrontierEntities.LUMBERJACK_ENTITY.create(world);
								lumberjack.refreshPositionAndAngles(settlerPos, 0, 0);
								HireSettler.lumberjack(lumberjack, settlerFirstName, settlerLastName, settlerName, settlerFaction, "Lumberjack", settlerExpertise, settlerHunger, settlerMorale, settlerSkill, settlerUUID, settlerGender, world);
								break;
							default:
								Frontier.LOGGER.error("FrontierPacketsServer() - No settler profession found!");
								FrontierUtil.refundEmeralds(player, effectiveCost);
								break;
						}
					}
					else
						Frontier.LOGGER.info(player.getDisplayName() + " does not have enough emeralds to hire " + settlerName + "!");
				}
				else
					Frontier.LOGGER.error("FrontierPacketsServer() - Nomad entity not found!");
			});
		});
	}
}
