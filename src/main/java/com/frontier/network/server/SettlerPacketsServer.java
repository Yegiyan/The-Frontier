package com.frontier.network.server;

import java.util.UUID;

import com.frontier.Frontier;
import com.frontier.entities.settler.ArchitectEntity;
import com.frontier.entities.settler.FarmerEntity;
import com.frontier.entities.settler.LumberjackEntity;
import com.frontier.entities.settler.NomadEntity;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.entities.util.HireSettler;
import com.frontier.network.FrontierPacketIds;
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
		ServerPlayNetworking.registerGlobalReceiver(FrontierPacketIds.SETTLER_GUI_FOCUS_ID, (server, player, handler, buf, responseSender) ->
		{
			UUID settlerUuid = buf.readUuid();
			boolean isOpen = buf.readBoolean();

			server.execute(() ->
			{
				if (!(player.getServerWorld().getEntity(settlerUuid) instanceof SettlerEntity settler))
					return;

				if (isOpen)
					settler.setGuiViewer(player.getUuid());
				else if (settler.isGuiViewer(player.getUuid()))
					settler.clearGuiViewer();
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(FrontierPacketIds.SYNC_SETTLER_INVENTORY_ID, (server, player, handler, buf, responseSender) ->
		{
			int entityId = buf.readInt();
			DefaultedList<ItemStack> inventory = DefaultedList.ofSize(buf.readInt(), ItemStack.EMPTY);
			for (int i = 0; i < inventory.size(); i++)
				inventory.set(i, buf.readItemStack());
			server.execute(() ->
			{
				Entity entity = player.getWorld().getEntityById(entityId);
				if (entity instanceof SettlerEntity)
					((SettlerEntity) entity).setClientInventory(inventory);
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(FrontierPacketIds.HIRE_SETTLER_ID, (server, player, handler, buf, responseSender) ->
		{
			String settlerProfession = buf.readString(32767);
			String settlerFaction = buf.readString(32767);
			String settlerFirstName = buf.readString(32767);
			String settlerLastName = buf.readString(32767);
			String settlerName = buf.readString(32767);
			String settlerGender = buf.readString(32767);
			String settlerExpertise = buf.readString(32767);
			int settlerHunger = buf.readInt();
			int settlerMorale = buf.readInt();
			int settlerSkill = buf.readInt();
			UUID settlerUUID = buf.readUuid();
			BlockPos settlerPos = buf.readBlockPos();
			int cost = buf.readInt();
			World world = player.getServerWorld();

			server.execute(() ->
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
