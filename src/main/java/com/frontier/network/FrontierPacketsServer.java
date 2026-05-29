package com.frontier.network;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.frontier.Frontier;
import com.frontier.PlayerData;
import com.frontier.entities.settler.ArchitectEntity;
import com.frontier.entities.settler.FarmerEntity;
import com.frontier.entities.settler.NomadEntity;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.entities.util.HireSettler;
import com.frontier.items.FrontierItems;
import com.frontier.register.FrontierEntities;
import com.frontier.settlements.Blueprint;
import com.frontier.settlements.Settlement;
import com.frontier.settlements.SettlementManager;
import com.frontier.structures.BlockStateHelper;
import com.frontier.structures.Structure;
import com.frontier.structures.StructureInventoryManager;
import com.frontier.structures.StructureType;
import com.frontier.structures.settlement.House;
import com.frontier.structures.settlement.TownHall;
import com.frontier.structures.settlement.Warehouse;
import com.frontier.util.FrontierUtil;

import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.Entity.RemovalReason;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

public class FrontierPacketsServer
{
	public static final Identifier CREATE_SETTLEMENT_ID = new Identifier(Frontier.MOD_ID, "create_settlement");
	public static final Identifier ABANDON_SETTLEMENT_ID = new Identifier(Frontier.MOD_ID, "abandon_settlement");
	
	public static final Identifier SETTLEMENT_RESOURCES_REQUEST_ARCHITECT_ID = new Identifier(Frontier.MOD_ID, "settlement_resources_request_architect");
	public static final Identifier SETTLEMENT_RESOURCES_REQUEST_PLAYER_ID = new Identifier(Frontier.MOD_ID, "settlement_resources_request_player");
	public static final Identifier SETTLER_NEEDS_REQUEST_ID = new Identifier(Frontier.MOD_ID, "settler_needs_request");
	
	public static final Identifier BUY_BLUEPRINT_ID = new Identifier(Frontier.MOD_ID, "build_structure");
	public static final Identifier UPGRADE_STRUCTURE_ID = new Identifier(Frontier.MOD_ID, "upgrade_structure");
	public static final Identifier REPAIR_STRUCTURE_ID = new Identifier(Frontier.MOD_ID, "repair_structure");
	public static final Identifier TOGGLE_ARCHITECT_AUTO_REPAIR_ID = new Identifier(Frontier.MOD_ID, "toggle_architect_auto_repair");
	public static final Identifier SETTLER_GUI_FOCUS_ID = new Identifier(Frontier.MOD_ID, "settler_gui_focus");
	
	public static final Identifier SYNC_SETTLER_INVENTORY_ID = new Identifier(Frontier.MOD_ID, "sync_settler_inventory");
	public static final Identifier HIRE_SETTLER_ID = new Identifier(Frontier.MOD_ID, "hire_settler");
	
	public static final Identifier BLUEPRINT_PLACEMENT_ID = new Identifier(Frontier.MOD_ID, "blueprint_placement");
	
	public static void registerHandlers()
	{
		ServerPlayNetworking.registerGlobalReceiver(CREATE_SETTLEMENT_ID, (server, player, handler, buf, responseSender) ->
	    {
	        String factionName = buf.readString(32767);
	        server.execute(() ->
	        {
	            SettlementManager.create(player.getUuid(), factionName, server);
	            if (SettlementManager.getSettlement(factionName) != null)
	            	SettlementManager.getSettlement(factionName).updateStatistic("Players", 1);
	        });
	    });
		
		ServerPlayNetworking.registerGlobalReceiver(ABANDON_SETTLEMENT_ID, (server, player, handler, buf, responseSender) ->
	    {
	        String factionName = buf.readString(32767);
	        server.execute(() ->
	        {
	        	SettlementManager.abandon(player.getUuid(), factionName, server);
	        });
	    });
		
		ServerPlayNetworking.registerGlobalReceiver(SETTLEMENT_RESOURCES_REQUEST_ARCHITECT_ID, (server, player, handler, buf, responseSender) ->
		{
			UUID settlerUUID = buf.readUuid();
			String settlerFaction = buf.readString(32767);

			server.execute(() ->
			{
				PlayerData playerData = PlayerData.players.get(player.getUuid());
				if (playerData != null)
				{
					List<ItemStack> structureInventory = new ArrayList<>();
					Settlement settlement = SettlementManager.getSettlement(playerData.getFaction());

					if (settlement != null)
					{
						// collect from TOWNHALL + WAREHOUSE
						for (Structure structure : settlement.getStructures())
							if (structure.getType() == StructureType.TOWNHALL || structure.getType() == StructureType.WAREHOUSE)
								structureInventory.addAll(structure.getStructureInventory(player.getServer().getOverworld()));
					}

					// merge identical stacks
					structureInventory = StructureInventoryManager.mergeStacks(structureInventory);

					// send results back to client
					PacketByteBuf buffer = new PacketByteBuf(Unpooled.buffer());
					buffer.writeInt(structureInventory.size()); // how many stacks we have
					buffer.writeUuid(settlerUUID);
					buffer.writeString(settlerFaction);

					// write each stack
					for (ItemStack itemStack : structureInventory)
					{
						buffer.writeItemStack(itemStack);
						buffer.writeInt(itemStack.getCount());
					}

					ServerPlayNetworking.send(player, FrontierPacketsClient.SETTLEMENT_RESOURCES_RESPONSE_ARCHITECT_ID, buffer);
				}
			});
		});
		
		ServerPlayNetworking.registerGlobalReceiver(SETTLEMENT_RESOURCES_REQUEST_PLAYER_ID, (server, player, handler, buf, responseSender) ->
		{
			server.execute(() ->
			{
				PlayerData playerData = PlayerData.players.get(player.getUuid());
				if (playerData != null)
				{
					PacketByteBuf buffer = new PacketByteBuf(Unpooled.buffer());
					List<ItemStack> structureInventory = new ArrayList<>();
					Settlement settlement = SettlementManager.getSettlement(playerData.getFaction());

					if (settlement != null)
					{
						// collect from TOWNHALL + WAREHOUSE
						for (Structure structure : settlement.getStructures())
							if (structure.getType() == StructureType.TOWNHALL || structure.getType() == StructureType.WAREHOUSE)
								structureInventory.addAll(structure.getStructureInventory(player.getServer().getOverworld()));
					}

					// merge identical stacks
					structureInventory = StructureInventoryManager.mergeStacks(structureInventory);

					// write merged results
					buffer.writeInt(structureInventory.size());
					for (ItemStack itemStack : structureInventory)
					{
						buffer.writeItemStack(itemStack);
						buffer.writeInt(itemStack.getCount());
					}

					ServerPlayNetworking.send(player, FrontierPacketsClient.SETTLEMENT_RESOURCES_RESPONSE_PLAYER_ID, buffer);
				}
			});
		});

		ServerPlayNetworking.registerGlobalReceiver(SETTLER_NEEDS_REQUEST_ID, (server, player, handler, buf, responseSender) ->
		{
			UUID settlerUUID = buf.readUuid();
			String settlerFaction = buf.readString(32767);

			server.execute(() ->
			{
				List<ItemStack> missingMaterials = new ArrayList<>();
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
								stack.setCount(entry.getValue());
								stack.getOrCreateNbt().putInt("FrontierNeededCount", requiredMaterials.getOrDefault(entry.getKey(), entry.getValue()));
								missingMaterials.add(stack);
							}
						}
					}
				}

				missingMaterials.sort((itemStack1, itemStack2) -> Integer.compare(itemStack2.getCount(), itemStack1.getCount()));

				PacketByteBuf buffer = new PacketByteBuf(Unpooled.buffer());
				buffer.writeUuid(settlerUUID);
				buffer.writeString(structureName);
				buffer.writeString(structureCoords);
				buffer.writeString(structureState);
				buffer.writeInt(missingMaterials.size());
				for (ItemStack itemStack : missingMaterials)
				{
					int neededCount = itemStack.getOrCreateNbt().getInt("FrontierNeededCount");
					buffer.writeItemStack(itemStack);
					buffer.writeInt(itemStack.getCount());
					buffer.writeInt(neededCount);
				}

				ServerPlayNetworking.send(player, FrontierPacketsClient.SETTLER_NEEDS_RESPONSE_ID, buffer);
			});
		});
		
		ServerPlayNetworking.registerGlobalReceiver(BUY_BLUEPRINT_ID, (server, player, handler, buf, responseSender) ->
		{
			int cost = buf.readInt();
			Blueprint blueprint = buf.readEnumConstant(Blueprint.class);
		    
		    server.execute(() ->
		    {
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
		
		// structure upgrades triggered by UI
		ServerPlayNetworking.registerGlobalReceiver(UPGRADE_STRUCTURE_ID, (server, player, handler, buf, responseSender) ->
		{
			UUID structureUUID = buf.readUuid();
			UUID preferredArchitectUuid = buf.readUuid();
			
			server.execute(() ->
			{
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
								clearStaleAssignedArchitect(world, settlement, structure);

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

								ArchitectEntity assignedArchitect = findPreferredArchitectForUpgrade(world, settlement, preferredArchitectUuid, structure);
								if (assignedArchitect == null)
									assignedArchitect = findAnyAvailableArchitectForUpgrade(world, settlement, structure, preferredArchitectUuid);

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
		
		ServerPlayNetworking.registerGlobalReceiver(REPAIR_STRUCTURE_ID, (server, player, handler, buf, responseSender) ->
		{
			UUID structureUUID = buf.readUuid();
			UUID preferredArchitectUuid = buf.readUuid();

			server.execute(() -> {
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
						clearStaleAssignedArchitect(world, settlement, structure);
						if (!structure.requiresRepair() && structure.isDamaged(world))
							structure.setRepair(true);

						if (!structure.requiresRepair())
						{
							player.sendMessage(Text.literal(structure.getName() + " does not need repairs."), false);
							return;
						}

						ArchitectEntity assignedArchitect = findPreferredArchitect(world, settlement, preferredArchitectUuid, structure);
						if (assignedArchitect == null)
							assignedArchitect = findAnyAvailableArchitect(world, settlement, structure, preferredArchitectUuid);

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

		ServerPlayNetworking.registerGlobalReceiver(TOGGLE_ARCHITECT_AUTO_REPAIR_ID, (server, player, handler, buf, responseSender) ->
		{
			UUID architectUuid = buf.readUuid();
			String architectFaction = buf.readString(32767);
			boolean autoRepairEnabled = buf.readBoolean();

			server.execute(() ->
			{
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
		
		ServerPlayNetworking.registerGlobalReceiver(SETTLER_GUI_FOCUS_ID, (server, player, handler, buf, responseSender) ->
		{
			UUID settlerUuid = buf.readUuid();
			boolean isOpen = buf.readBoolean();

			server.execute(() ->
			{
				ServerWorld world = player.getServerWorld();
				if (!(world.getEntity(settlerUuid) instanceof SettlerEntity settler))
					return;
				
				if (isOpen)
					settler.setGuiViewer(player.getUuid());
				else if (settler.isGuiViewer(player.getUuid()))
					settler.clearGuiViewer();
			});
		});
		
		ServerPlayNetworking.registerGlobalReceiver(SYNC_SETTLER_INVENTORY_ID, (server, player, handler, buf, responseSender) ->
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
		
		ServerPlayNetworking.registerGlobalReceiver(HIRE_SETTLER_ID, (server, player, handler, buf, responseSender) ->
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
		
		ServerPlayNetworking.registerGlobalReceiver(BLUEPRINT_PLACEMENT_ID, (server, player, handler, buf, responseSender) ->
		{
		    String faction = buf.readString(32767);
		    String blueprintName = buf.readString(32767);
		    String structureName = buf.readString(16);
		    BlockPos placementPos = buf.readBlockPos();
		    Direction facing = buf.readEnumConstant(Direction.class);
		    
		    server.execute(() ->
		    {
		        PlayerData playerData = PlayerData.players.get(player.getUuid());
		        if (playerData != null && playerData.isLeader())
		        {
		            Settlement settlement = SettlementManager.getSettlement(faction);
		            if (settlement != null)
		            {
		                Structure structure = null;
		                switch (blueprintName)
		                {
		                    case "TOWNHALL":
		                        structure = new TownHall(blueprintName, faction, placementPos, facing);
		                        break;
		                    case "WAREHOUSE":
		                        structure = new Warehouse(blueprintName, faction, placementPos, facing);
		                        break;
		                    case "HOUSE":
		                    case "HOUSE_TINY":
		                    case "HOUSE_SMALL":
		                    case "HOUSE_MEDIUM":
		                    case "HOUSE_LARGE":
		                        structure = new House(blueprintName, faction, placementPos, facing);
		                        break;
		                    default:
		                        Frontier.LOGGER.error("Unknown blueprint type: " + blueprintName);
		                        break;
		                }
		                
		                if (structure != null)
		                {
		                	structure.setName(structureName);
		                	if (!structure.getPosition().equals(placementPos))
		                        structure.setPosition(placementPos);

		                	if (overlapsExistingStructure(settlement, structure))
		                	{
		                		Frontier.sendMessage(player, "That blueprint overlaps an existing structure.", Formatting.RED);
		                		return;
		                	}
		                	
		                    settlement.addStructure(structure);
		                    SettlementManager.saveSettlements(server);
		                    
		                    boolean hasArchitect = false;
		                    for (SettlerEntity settler : settlement.getSettlers())
		                    {
		                    	if (settler instanceof ArchitectEntity)
		                    	{
		                    		hasArchitect = true;
		                    		break;
		                    	}
		                    }
		                    
		                    if (hasArchitect)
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

	private static boolean overlapsExistingStructure(Settlement settlement, Structure candidate)
	{
		StructureBounds candidateBounds = getStructureBounds(candidate);
		if (candidateBounds == null)
			return false;

		for (Structure structure : settlement.getStructures())
		{
			if (structure == null || structure.getUUID().equals(candidate.getUUID()))
				continue;

			StructureBounds existingBounds = getStructureBounds(structure);
			if (candidateBounds.footprintOverlaps(existingBounds))
				return true;
		}

		return false;
	}

	private static StructureBounds getStructureBounds(Structure structure)
	{
		if (structure == null)
			return null;

		if (structure.isCustom() && structure.getCustomMinPos() != null && structure.getCustomMaxPos() != null)
			return new StructureBounds(min(structure.getCustomMinPos(), structure.getCustomMaxPos()), max(structure.getCustomMinPos(), structure.getCustomMaxPos()));

		int[] size = structure.getStructureSize();
		if (size == null || size.length < 3 || size[0] <= 0 || size[1] <= 0 || size[2] <= 0)
			return null;

		BlockPos minPos = null;
		BlockPos maxPos = null;
		int[] xValues = { 0, size[0] - 1 };
		int[] yValues = { 0, size[1] - 1 };
		int[] zValues = { 0, size[2] - 1 };

		for (int x : xValues)
		{
			for (int y : yValues)
			{
				for (int z : zValues)
				{
					BlockPos rotatedPos = BlockStateHelper.rotateAroundCenter(new BlockPos(x, y, z), structure.getFacing(), size[0] / 2, size[2] / 2);
					BlockPos worldPos = structure.getPosition().add(rotatedPos);
					minPos = minPos == null ? worldPos : min(minPos, worldPos);
					maxPos = maxPos == null ? worldPos : max(maxPos, worldPos);
				}
			}
		}

		return new StructureBounds(minPos, maxPos);
	}

	private static BlockPos min(BlockPos first, BlockPos second)
	{
		return new BlockPos(
			Math.min(first.getX(), second.getX()),
			Math.min(first.getY(), second.getY()),
			Math.min(first.getZ(), second.getZ()));
	}

	private static BlockPos max(BlockPos first, BlockPos second)
	{
		return new BlockPos(
			Math.max(first.getX(), second.getX()),
			Math.max(first.getY(), second.getY()),
			Math.max(first.getZ(), second.getZ()));
	}

	private record StructureBounds(BlockPos minPos, BlockPos maxPos)
	{
		private boolean footprintOverlaps(StructureBounds other)
		{
			if (other == null)
				return false;

			return minPos.getX() <= other.maxPos.getX()
				&& maxPos.getX() >= other.minPos.getX()
				&& minPos.getZ() <= other.maxPos.getZ()
				&& maxPos.getZ() >= other.minPos.getZ();
		}
	}
	
	private static ArchitectEntity findPreferredArchitect(ServerWorld world, Settlement settlement, UUID preferredArchitectUuid, Structure structure)
	{
		if (preferredArchitectUuid == null)
			return null;

		ArchitectEntity preferredArchitect = getLiveArchitect(world, settlement.getSettlerByUUID(preferredArchitectUuid));
		if (preferredArchitect == null)
			return null;

		return canTakeManualRepairJob(preferredArchitect, structure) ? preferredArchitect : null;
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
	
	private static ArchitectEntity findAnyAvailableArchitect(ServerWorld world, Settlement settlement, Structure structure, UUID excludedArchitectUuid)
	{
		for (SettlerEntity settler : settlement.getSettlers())
		{
			ArchitectEntity architect = getLiveArchitect(world, settler);
			if (architect == null)
				continue;
			if (excludedArchitectUuid != null && excludedArchitectUuid.equals(architect.getUuid()))
				continue;
			if (canTakeManualRepairJob(architect, structure))
				return architect;
		}

		return null;
	}
	
	private static ArchitectEntity getLiveArchitect(ServerWorld world, SettlerEntity settler)
	{
		if (!(settler instanceof ArchitectEntity architect))
			return null;

		if (world.getEntity(architect.getUuid()) instanceof ArchitectEntity liveArchitect)
			return liveArchitect;

		return architect.isRemoved() ? null : architect;
	}
	
	private static void clearStaleAssignedArchitect(ServerWorld world, Settlement settlement, Structure structure)
	{
		if (structure == null)
			return;

		UUID assignedArchitectUuid = structure.getAssignedArchitectUuid();
		if (assignedArchitectUuid == null)
			return;

		ArchitectEntity assignedArchitect = getLiveArchitect(world, settlement.getSettlerByUUID(assignedArchitectUuid));
		if (assignedArchitect == null || assignedArchitect.isRemoved() || !assignedArchitect.isAlive())
			structure.clearAssignedArchitectUuid();
	}
	
	private static boolean canTakeManualRepairJob(ArchitectEntity architect, Structure structure)
	{
		if (architect == null || structure == null || !architect.isAlive() || architect.isRemoved())
			return false;

		Structure assignedStructure = architect.getAssignedStructure();
		if (assignedStructure != null && !assignedStructure.getUUID().equals(structure.getUUID()))
			return false;

		if (assignedStructure != null && assignedStructure.getUUID().equals(structure.getUUID()))
			return true;

		return architect.canAcceptManualRepairAssignment();
	}
	
	private static ArchitectEntity findPreferredArchitectForUpgrade(ServerWorld world, Settlement settlement, UUID preferredArchitectUuid, Structure structure)
	{
		if (preferredArchitectUuid == null)
			return null;

		ArchitectEntity preferredArchitect = getLiveArchitect(world, settlement.getSettlerByUUID(preferredArchitectUuid));
		if (preferredArchitect == null)
			return null;

		return canTakeManualUpgradeJob(preferredArchitect, structure) ? preferredArchitect : null;
	}
	
	private static ArchitectEntity findAnyAvailableArchitectForUpgrade(ServerWorld world, Settlement settlement, Structure structure, UUID excludedArchitectUuid)
	{
		for (SettlerEntity settler : settlement.getSettlers())
		{
			ArchitectEntity architect = getLiveArchitect(world, settler);
			if (architect == null)
				continue;
			if (excludedArchitectUuid != null && excludedArchitectUuid.equals(architect.getUuid()))
				continue;
			if (canTakeManualUpgradeJob(architect, structure))
				return architect;
		}

		return null;
	}
	
	private static boolean canTakeManualUpgradeJob(ArchitectEntity architect, Structure structure)
	{
		if (architect == null || structure == null || !architect.isAlive() || architect.isRemoved())
			return false;

		Structure assignedStructure = architect.getAssignedStructure();
		if (assignedStructure != null && !assignedStructure.getUUID().equals(structure.getUUID()))
			return false;

		if (assignedStructure != null && assignedStructure.getUUID().equals(structure.getUUID()))
			return true;

		return architect.canAcceptManualUpgradeAssignment();
	}
}
