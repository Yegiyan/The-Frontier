package com.frontier.network.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.frontier.Frontier;
import com.frontier.PlayerData;
import com.frontier.entities.settler.ArchitectEntity;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.entities.util.ArchitectAssignmentService;
import com.frontier.network.FrontierPayloads;
import com.frontier.settlements.Settlement;
import com.frontier.settlements.SettlementManager;
import com.frontier.structures.Structure;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

final class ArchitectPacketsServer
{
	private ArchitectPacketsServer()
	{
	}

	static void register()
	{
		ServerPlayNetworking.registerGlobalReceiver(FrontierPayloads.SettlerNeedsRequest.ID, (payload, context) ->
		{
			UUID settlerUUID = payload.settlerUuid();
			String settlerFaction = payload.settlerFaction();

			context.server().execute(() ->
			{
				var player = context.player();
				List<FrontierPayloads.SettlerNeed> missingMaterials = new ArrayList<>();
				Settlement settlement = SettlementManager.getSettlement(settlerFaction);
				ServerWorld world = player.getServerWorld();
				String structureName = "";
				String structureCoords = "";
				String structureState = "";

				if (settlement != null)
				{
					SettlerEntity settler = settlement.getSettlerByUUID(settlerUUID);
					if (world.getEntity(settlerUUID) instanceof ArchitectEntity liveArchitect)
						settler = liveArchitect;

					if (settler instanceof ArchitectEntity architect)
					{
						Structure assignedStructure = architect.getAssignedStructure();
						if (assignedStructure != null)
						{
							structureName = getStructureDisplayName(assignedStructure);
							BlockPos structurePos = assignedStructure.getPosition();
							structureCoords = "[" + structurePos.getX() + ", " + structurePos.getY() + ", " + structurePos.getZ() + "]";
							structureState = getArchitectStructureState(architect, assignedStructure);

							Map<Item, Integer> requiredMaterials = architect.isUpgradeAssignment(assignedStructure)
								? assignedStructure.getUpgradeManager().getRemainingMaterialRequirements(world)
								: architect.isRepairAssignment(assignedStructure)
									? assignedStructure.getRepairManager().getRemainingMaterialRequirements(world)
									: assignedStructure.getConstructionManager().getRemainingMaterialRequirements(world);

							for (Map.Entry<Item, Integer> entry : architect.getMissingMaterials(world, assignedStructure).entrySet())
							{
								ItemStack stack = new ItemStack(entry.getKey());
								int missingCount = entry.getValue();
								int neededCount = requiredMaterials.getOrDefault(entry.getKey(), missingCount);
								stack.setCount(missingCount);
								missingMaterials.add(new FrontierPayloads.SettlerNeed(stack, missingCount, neededCount));
							}
						}
					}
				}

				missingMaterials.sort((need1, need2) -> Integer.compare(need2.count(), need1.count()));

				ServerPlayNetworking.send(player, new FrontierPayloads.SettlerNeedsResponse(settlerUUID, structureName, structureCoords, structureState, missingMaterials));
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(FrontierPayloads.UpgradeStructure.ID, (payload, context) ->
		{
			UUID structureUUID = payload.structureUuid();
			UUID preferredArchitectUuid = payload.preferredArchitectUuid();

			var server = context.server();
			server.execute(() ->
			{
				var player = context.player();
				PlayerData playerData = PlayerData.players.get(player.getUuid());
				if (playerData != null)
				{
					Settlement settlement = SettlementManager.getSettlement(playerData.getFaction());
					if (settlement != null)
					{
						for (Structure structure : settlement.getStructures())
						{
							if (structure.getUUID().equals(structureUUID))
							{
								if (!structure.getLeader().equals(player.getUuid()))
									break;

								if (!structure.isConstructed() || structure.isConstructing())
								{
									player.sendMessage(Text.literal("That structure cannot be upgraded right now."), false);
									break;
								}

								ServerWorld world = server.getOverworld();
								ArchitectAssignmentService.clearStaleAssignedArchitect(world, settlement, structure);

								if (structure.requiresRepair())
								{
									player.sendMessage(Text.literal("Repair " + structure.getName() + " before upgrading it."), false);
									break;
								}

								if (!structure.upgradeAvailable())
								{
									player.sendMessage(Text.literal(structure.getName() + " is already at max tier."), false);
									break;
								}

								ArchitectEntity assignedArchitect = ArchitectAssignmentService.findPreferredArchitectForUpgrade(world, settlement, preferredArchitectUuid, structure);
								if (assignedArchitect == null)
									assignedArchitect = ArchitectAssignmentService.findAnyAvailableArchitectForUpgrade(world, settlement, structure, preferredArchitectUuid);

								if (assignedArchitect == null)
								{
									player.sendMessage(Text.literal("No available architect can take that upgrade job right now."), false);
									break;
								}

								int previousTier = structure.getTier();
								structure.upgrade(world);
								if (!structure.isUpgrading())
								{
									if (structure.getTier() > previousTier)
										player.sendMessage(Text.literal(structure.getName() + " advanced to tier " + structure.getTier() + " immediately because the next tier has no block changes."), false);
									else
										player.sendMessage(Text.literal(structure.getName() + " was already ready for the next tier."), false);
									break;
								}

								if (assignedArchitect.assignUpgradeStructure(structure))
								{
									player.sendMessage(Text.literal(assignedArchitect.getSettlerName() + " is heading to upgrade " + structure.getName()), false);
									SettlementManager.saveSettlements(server);
								}
								else
								{
									structure.setUpgrading(false);
									structure.getUpgradeManager().setUpgradeQueue(new java.util.LinkedList<>());
									structure.getUpgradeManager().setUpgradeMap(new java.util.HashMap<>());
									player.sendMessage(Text.literal("No available architect can take that upgrade job right now."), false);
								}
								break;
							}
						}
					}
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(FrontierPayloads.RepairStructure.ID, (payload, context) ->
		{
			UUID structureUUID = payload.structureUuid();
			UUID preferredArchitectUuid = payload.preferredArchitectUuid();

			var server = context.server();
			server.execute(() ->
			{
				var player = context.player();
				PlayerData playerData = PlayerData.players.get(player.getUuid());
				if (playerData != null)
				{
					Settlement settlement = SettlementManager.getSettlement(playerData.getFaction());
					if (settlement != null)
					{
						Structure structure = settlement.getStructureByUUID(structureUUID);
						if (structure == null || !structure.isConstructed() || structure.isUpgrading() || structure.isConstructing())
							return;

						ServerWorld world = server.getOverworld();
						ArchitectAssignmentService.clearStaleAssignedArchitect(world, settlement, structure);
						if (!structure.requiresRepair() && structure.isDamaged(world))
							structure.setRepair(true);

						if (!structure.requiresRepair())
						{
							player.sendMessage(Text.literal(structure.getName() + " does not need repairs."), false);
							return;
						}

						ArchitectEntity assignedArchitect = ArchitectAssignmentService.findPreferredArchitectForRepair(world, settlement, preferredArchitectUuid, structure);
						if (assignedArchitect == null)
							assignedArchitect = ArchitectAssignmentService.findAnyAvailableArchitectForRepair(world, settlement, structure, preferredArchitectUuid);

						if (assignedArchitect != null && assignedArchitect.assignRepairStructure(structure))
						{
							player.sendMessage(Text.literal(assignedArchitect.getSettlerName() + " is heading to repair " + structure.getName()), false);
							SettlementManager.saveSettlements(server);
						}
						else
							player.sendMessage(Text.literal("No available architect can take that repair job right now."), false);
					}
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(FrontierPayloads.ToggleArchitectAutoRepair.ID, (payload, context) ->
		{
			UUID architectUuid = payload.architectUuid();
			String architectFaction = payload.architectFaction();
			boolean autoRepairEnabled = payload.autoRepairEnabled();

			var server = context.server();
			server.execute(() ->
			{
				var player = context.player();
				PlayerData playerData = PlayerData.players.get(player.getUuid());
				if (playerData == null || !playerData.isLeader())
					return;

				Settlement settlement = SettlementManager.getSettlement(playerData.getFaction());
				if (settlement == null || !settlement.getName().equals(architectFaction))
					return;

				SettlerEntity settler = settlement.getSettlerByUUID(architectUuid);
				if (!(settler instanceof ArchitectEntity architect))
					return;

				architect.setAutoRepairEnabled(autoRepairEnabled);
				ServerWorld world = server.getOverworld();
				if (world.getEntity(architectUuid) instanceof ArchitectEntity liveArchitect)
				{
					liveArchitect.setAutoRepairEnabled(autoRepairEnabled);
					architect = liveArchitect;
				}

				Frontier.LOGGER.info("Set auto repair for " + architect.getSettlerName() + ": " + (architect.isAutoRepairEnabled() ? "enabled" : "disabled"));
				ArchitectEntity.saveEntityData(architect, world);
			});
		});
	}

	private static String getArchitectStructureState(ArchitectEntity architect, Structure structure)
	{
		if (structure == null)
			return "";
		if (structure.isUpgrading() || architect.isUpgradeAssignment(structure))
			return "Upgrading";
		if (structure.requiresRepair() || architect.isRepairAssignment(structure))
			return "Repairing";
		if (!structure.isConstructed() || structure.isConstructing())
			return "Constructing";

		return "Assigned";
	}

	private static String getStructureDisplayName(Structure structure)
	{
		if (structure == null)
			return "";

		String customName = structure.getName();
		if (customName != null && !customName.isBlank())
			return customName;

		return switch (structure.getType())
		{
			case TOWNHALL -> "Town Hall";
			case WAREHOUSE -> "Warehouse";
			case HOUSE, HOUSE_TINY, HOUSE_SMALL -> "House Small";
			case HOUSE_MEDIUM -> "House Medium";
			case HOUSE_LARGE -> "House Large";
			case BOUNTYHALL -> "Bounty Hall";
			case WATCHTOWER -> "Watch Tower";
			case ALCHEMYLAB -> "Alchemy Lab";
			case COWBARN -> "Cow Barn";
			case CHICKENCOOP -> "Chicken Coop";
			case SHEEPPASTURE -> "Sheep Pasture";
			default -> formatStructureName(structure.getType().name());
		};
	}

	private static String formatStructureName(String name)
	{
		String[] words = name.toLowerCase().split("_");
		StringBuilder displayName = new StringBuilder();
		for (String word : words)
		{
			if (word.isEmpty())
				continue;
			if (displayName.length() > 0)
				displayName.append(" ");
			displayName.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
		}
		return displayName.toString();
	}
}
