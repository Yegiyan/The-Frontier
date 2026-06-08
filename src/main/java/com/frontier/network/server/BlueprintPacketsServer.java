package com.frontier.network.server;

import com.frontier.Frontier;
import com.frontier.PlayerData;
import com.frontier.entities.settler.ArchitectEntity;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.items.FrontierItems;
import com.frontier.network.FrontierPayloads;
import com.frontier.settlements.Blueprint;
import com.frontier.settlements.Settlement;
import com.frontier.settlements.SettlementManager;
import com.frontier.structures.Structure;
import com.frontier.structures.StructurePlacementValidator;
import com.frontier.structures.settlement.House;
import com.frontier.structures.settlement.TownHall;
import com.frontier.structures.settlement.Warehouse;
import com.frontier.util.FrontierUtil;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

final class BlueprintPacketsServer
{
	private BlueprintPacketsServer()
	{
	}

	static void register()
	{
		ServerPlayNetworking.registerGlobalReceiver(FrontierPayloads.BuyBlueprint.ID, (payload, context) ->
		{
			int cost = payload.cost();
			Blueprint blueprint = payload.blueprint();

			context.server().execute(() ->
			{
				var player = context.player();
				int effectiveCost = player.isCreative() ? 0 : cost;
				if (FrontierUtil.hasEnoughEmeralds(player, effectiveCost))
				{
					ItemStack item;
					switch (blueprint)
					{
						case TOWNHALL:
							item = new ItemStack(FrontierItems.BLUEPRINT_TOWNHALL);
							FrontierUtil.addItemToPlayerInventory(player.getInventory(), item);
							break;
						case WAREHOUSE:
							item = new ItemStack(FrontierItems.BLUEPRINT_WAREHOUSE);
							FrontierUtil.addItemToPlayerInventory(player.getInventory(), item);
							break;
						case HOUSE_SMALL:
							item = new ItemStack(FrontierItems.BLUEPRINT_HOUSE_SMALL);
							FrontierUtil.addItemToPlayerInventory(player.getInventory(), item);
							break;
						case HOUSE_MEDIUM:
							item = new ItemStack(FrontierItems.BLUEPRINT_HOUSE_MEDIUM);
							FrontierUtil.addItemToPlayerInventory(player.getInventory(), item);
							break;
						case HOUSE_LARGE:
							item = new ItemStack(FrontierItems.BLUEPRINT_HOUSE_LARGE);
							FrontierUtil.addItemToPlayerInventory(player.getInventory(), item);
							break;
						case FARM:
							item = new ItemStack(FrontierItems.BLUEPRINT_FARM);
							FrontierUtil.addItemToPlayerInventory(player.getInventory(), item);
							break;
						default:
							item = null;
							Frontier.LOGGER.error("FrontierPacketsServer() - No blueprint found!");
							FrontierUtil.refundEmeralds(player, effectiveCost);
							break;
					}
				}
				else
					Frontier.LOGGER.info(player.getDisplayName() + " does not have enough emeralds to buy a " + blueprint + " blueprint!");
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(FrontierPayloads.BlueprintPlacement.ID, (payload, context) ->
		{
			String faction = payload.faction();
			String blueprintName = payload.blueprintName();
			String structureName = payload.structureName();
			BlockPos placementPos = payload.placementPos();
			Direction facing = payload.facing();

			var server = context.server();
			server.execute(() ->
			{
				var player = context.player();
				PlayerData playerData = PlayerData.players.get(player.getUuid());
				if (playerData != null && playerData.isLeader())
				{
					Settlement settlement = SettlementManager.getSettlement(faction);
					if (settlement != null)
					{
						Structure structure = createStructure(blueprintName, faction, placementPos, facing);
						if (structure != null)
						{
							structure.setName(structureName);
							if (!structure.getPosition().equals(placementPos))
								structure.setPosition(placementPos);

							if (StructurePlacementValidator.overlapsExistingStructure(settlement, structure))
							{
								Frontier.sendMessage(player, "That blueprint overlaps an existing structure.", Formatting.RED);
								return;
							}

							settlement.addStructure(structure);
							SettlementManager.saveSettlements(server);

							if (hasArchitect(settlement))
								Frontier.sendMessage(player, "Queued construction of " + structure.getName() + " at " + placementPos.toShortString() + ".", Formatting.GREEN);
							else
								Frontier.sendMessage(player, "Queued construction of " + structure.getName() + ". Hire an architect to build it.", Formatting.YELLOW);
						}
					}
					else
						Frontier.sendMessage(player, "Settlement not found!", Formatting.RED);
				}
				else
					Frontier.sendMessage(player, "Only settlement leaders can confirm blueprint placement!", Formatting.RED);
			});
		});
	}

	private static Structure createStructure(String blueprintName, String faction, BlockPos placementPos, Direction facing)
	{
		switch (blueprintName)
		{
			case "TOWNHALL":
				return new TownHall(blueprintName, faction, placementPos, facing);
			case "WAREHOUSE":
				return new Warehouse(blueprintName, faction, placementPos, facing);
			case "HOUSE":
			case "HOUSE_TINY":
			case "HOUSE_SMALL":
			case "HOUSE_MEDIUM":
			case "HOUSE_LARGE":
				return new House(blueprintName, faction, placementPos, facing);
			default:
				Frontier.LOGGER.error("Unknown blueprint type: " + blueprintName);
				return null;
		}
	}

	private static boolean hasArchitect(Settlement settlement)
	{
		for (SettlerEntity settler : settlement.getSettlers())
			if (settler instanceof ArchitectEntity)
				return true;

		return false;
	}
}
