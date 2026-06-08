package com.frontier.settlements;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import com.frontier.Frontier;
import com.frontier.PlayerData;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.gui.AbandonSettlementScreen;
import com.frontier.gui.CreateSettlementScreen;
import com.frontier.items.FrontierItems;
import com.frontier.register.FrontierEntities;
import com.frontier.structures.Structure;
import com.frontier.structures.StructureFactory;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.EntityType;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtInt;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtLong;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.nbt.NbtString;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Property;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;

public class SettlementManager
{
    private static Map<String, Settlement> settlements = new HashMap<>();
    private static BlockPos settlementOriginPos = null;
	private static final int TREE_INDEX_COLUMNS_PER_TICK = 32;
	private static final int DEFERRED_SAVE_INTERVAL_TICKS = 100;
	private static boolean deferredSavePending = false;
	private static int deferredSaveTicks = 0;
    //world.getBlockState(blockHitResult.getBlockPos()).getBlock() == Blocks.BELL
    
    public static void registerCallback()
	{
		ServerTickEvents.END_SERVER_TICK.register(SettlementManager::tickDeferredSave);
		ServerLifecycleEvents.SERVER_STOPPING.register(SettlementManager::flushDeferredSave);

	    UseBlockCallback.EVENT.register((player, world, hand, blockHitResult) ->
	    {
	    	PlayerData playerData = PlayerData.players.get(player.getUuid());
	    	if (playerData != null)
	    	{
	    		if (!world.isClient && !playerData.getProfession().equals("Leader") && player.getStackInHand(hand).getItem() == FrontierItems.SETTLEMENT_CHARTER)
	    			settlementOriginPos = blockHitResult.getBlockPos();
	    		
	    		if (world.isClient && !playerData.getProfession().equals("Leader") && player.getStackInHand(hand).getItem() == FrontierItems.SETTLEMENT_CHARTER)
		        {
		        	MinecraftClient.getInstance().setScreen(new CreateSettlementScreen());
		            return ActionResult.SUCCESS;
		        }
		        
		        else if (world.isClient && playerData.getProfession().equals("Leader") && player.getStackInHand(hand).getItem() == Items.COMPASS && world.getBlockState(blockHitResult.getBlockPos()).getBlock() == Blocks.BELL) 
		        {
		        	MinecraftClient.getInstance().setScreen(new AbandonSettlementScreen());
		            return ActionResult.SUCCESS;
		        }
	    	}
	    	return ActionResult.PASS;
	    });
	}

	public static void synchronizeLiveSettlers(MinecraftServer server)
	{
		if (server == null)
			return;

		for (Settlement settlement : settlements.values())
		{
			for (SettlerEntity savedSettler : settlement.getSettlers())
			{
				SettlerEntity liveSettler = getLiveSettler(server, savedSettler.getUuid());
				if (liveSettler == null)
					continue;

				NbtCompound settlerNbt = new NbtCompound();
				savedSettler.writeCustomDataToNbt(settlerNbt);
				liveSettler.readCustomDataFromNbt(settlerNbt);
				settlement.replaceSettlerReference(savedSettler.getUuid(), liveSettler);
			}

			settlement.restoreFarmerPlotAssignments(server.getOverworld());
		}
	}
    
    public static Settlement createSettlement(UUID leader, String factionName, MinecraftServer server)
    {
        PlayerData playerData = PlayerData.players.get(leader);
        if(playerData != null)
        {
            if (!settlementExists(factionName)) // TODO: check for faction names that aren't necessarily settlements
            {
                BlockPos newSettlementPos = playerData.getPlayer(server).getBlockPos();
                
                if (settlementOriginPos == null)
                {
                	playerData.getPlayer(server).sendMessage(Text.literal("Settlement not created due invalid settlement establishment position!").styled(style -> style.withColor(Formatting.WHITE)), false);
               	 	Frontier.LOGGER.error("SettlementManager - settlementOriginPos is null!");
               	 	return null;
                }
                
                if (!isTerritoryOverlap(newSettlementPos))
                {
                    Settlement settlement = new Settlement(factionName, leader, newSettlementPos, server);
                    settlements.put(factionName, settlement);
                    
                    if (settlement.abortSettlementCreation)
                    {
                    	playerData.getPlayer(server).sendMessage(Text.literal("Cannot construct townhall here, choose a more suitable location!").styled(style -> style.withColor(Formatting.WHITE)), false);
                    	settlements.remove(factionName);
                    	return null;
                    }
                    
                    //server.getOverworld().setBlockState(settlementOriginPos, Blocks.AIR.getDefaultState());
                    return settlement;
                } 
                else
                {
                    playerData.getPlayer(server).sendMessage(Text.literal("Settlement not created due to territory overlap with another settlement!").styled(style -> style.withColor(Formatting.WHITE)), false);
                    return null;
                }
            }
            else
            {
                playerData.getPlayer(server).sendMessage(Text.literal("Settlement not created, faction name is taken!").styled(style -> style.withColor(Formatting.WHITE)), false);
                return null;
            }
        }
        Frontier.LOGGER.error("SettlementManager - createSettlement() playerData is null!");
        return null;
    }
    
    public static void create(UUID leader, String factionName, MinecraftServer server)
	{
		Settlement newSettlement = createSettlement(leader, factionName, server);
		PlayerData playerData = PlayerData.players.get(leader);
		
		if (playerData != null)
		{
			if (newSettlement != null)
		    {
		    	playerData.setFaction(factionName);
	    		playerData.setProfession("Leader");
	    		playerData.saveData();
	    		
	    		newSettlement.addPlayer(playerData.getPlayer(server).getUuid());
	    		newSettlement.setLeader(playerData.getPlayer(server).getUuid());
	    		
	    		saveSettlements(server);
		    	playerData.getPlayer(server).sendMessage(Text.literal("You're now the leader of a new settlement called " + factionName + "! Ring the bell with a clock to request nomads or ring it with a compass to abandon your settlement.").styled(style -> style.withColor(Formatting.WHITE)), false);
		    }
		}
		else
			Frontier.LOGGER.error("SettlementManager - create() playerData is null!");
    }
	
    public static void abandon(UUID leader, String factionName, MinecraftServer server)
	{
		PlayerData playerData = PlayerData.players.get(leader);
		loadSettlements(server);

		if (playerData != null)
		{
			if(playerData.getPlayer(server) != null)
	    	{
				playerData.getPlayer(server).sendMessage(Text.literal("You've abandoned " + playerData.getFaction() + "!").styled(style -> style.withColor(Formatting.WHITE)), false);
				
				getSettlement(factionName).getPlayers().remove(playerData.getPlayer(server).getUuid());
	    		playerData.setFaction("N/A");
	    		playerData.setProfession("Adventurer");
	    		playerData.saveData();
	    	}
		}
		else
			Frontier.LOGGER.error("SettlementManager - abandon() playerData is null!");
		
		electNewLeader(leader, factionName, server);
    }
	
	public static boolean upgradeSettlementStructure(String settlementName, String structureName, MinecraftServer server)
	{
		Settlement settlement = getSettlement(settlementName);
		if (settlement != null)
			return settlement.upgradeStructure(structureName, server.getOverworld());
		return false;
	}

	public static boolean repairSettlementStructure(String settlementName, String structureName, MinecraftServer server)
	{
		Settlement settlement = getSettlement(settlementName);
		if (settlement != null)
			return settlement.repairStructure(structureName, server.getOverworld());
		return false;
	}

	public static void requestDeferredSave(MinecraftServer server)
	{
		requestDeferredSave(server, 0);
	}

	public static void requestDeferredSave(MinecraftServer server, int minimumDelayTicks)
	{
		if (server == null)
			return;

		deferredSavePending = true;
		if (deferredSaveTicks <= 0)
			deferredSaveTicks = DEFERRED_SAVE_INTERVAL_TICKS;
		if (minimumDelayTicks > 0 && deferredSaveTicks < minimumDelayTicks)
			deferredSaveTicks = minimumDelayTicks;
	}

	private static void tickDeferredSave(MinecraftServer server)
	{
		if (!deferredSavePending)
			return;

		if (deferredSaveTicks > 0)
		{
			deferredSaveTicks--;
			return;
		}

		saveSettlements(server);
	}

	private static void flushDeferredSave(MinecraftServer server)
	{
		if (deferredSavePending)
			saveSettlements(server);
	}
    
	private static void electNewLeader(UUID leader, String faction, MinecraftServer server)
	{
		// if there are no players and settlers
		if (getSettlement(faction).getPlayers().isEmpty() && getSettlement(faction).getSettlers().isEmpty())
		{
			if (server != null)
			{
			    PlayerManager playerManager = server.getPlayerManager();
			    Text message = Text.literal("The faction '" + faction + "' has been disbanded!").styled(style -> style.withColor(Formatting.WHITE));
			    playerManager.broadcast(message, false);
			}
			deleteSettlement(faction);
			saveSettlements(server);
		}
		
		// if there are players (except the departing leader)
		else if (!getSettlement(faction).getPlayers().isEmpty())
		{
		    List<UUID> players = new ArrayList<>(getSettlement(faction).getPlayers());
		    players.removeIf(uuid -> uuid.equals(leader));

		    // choose random player at the moment
		    Random rand = new Random();
		    UUID newLeader = players.get(rand.nextInt(players.size()));
		    getSettlement(faction).setLeader(newLeader);
			PlayerData.players.get(newLeader).setProfession("Leader");
			PlayerData.players.get(newLeader).saveData();
			saveSettlements(server);
		}
		
		// if there are no players but there are settlers
		else if (getSettlement(faction).getPlayers().isEmpty() && !getSettlement(faction).getSettlers().isEmpty())
		{
			// TODO: !!! assign the most appropriate settler as the leader (architect or commander)
			// need a contingency for when the leader is killed
			// need a contingency for when there are no players and all settlers are killed
			Frontier.LOGGER.info("TODO: Assign the most appropriate settler as the leader!");
			getSettlement(faction).setLeader(new UUID(0L, 0L)); // empty uuid
			saveSettlements(server);
		}
	}
	
	public static void switchPlayerSettlement(UUID uuid, String factionFrom, String factionTo, MinecraftServer server)
	{
		if (settlementExists(factionFrom))
		{
			if(getSettlement(factionFrom).getLeader() == uuid)
				abandon(uuid, factionFrom, server);
			else
				getSettlement(factionFrom).removePlayer(uuid);
		}
		
		if (settlementExists(factionTo))
			getSettlement(factionTo).addPlayer(uuid);
		
		saveSettlements(server);
	}
	
	public static void saveSettlements(MinecraftServer server)
	{
		if (server == null)
			return;

		deferredSavePending = false;
		deferredSaveTicks = 0;

	    Path saveDir = server.getSavePath(WorldSavePath.ROOT);
	    Path frontierDir = saveDir.resolve("thefrontier");
	    Path nbtFile = frontierDir.resolve("SettlementData.nbt");
	    NbtCompound rootNbt = new NbtCompound();
	    try { Files.createDirectories(frontierDir); }
	    catch (IOException e) { e.printStackTrace(); }

	    NbtCompound settlementsNbt = new NbtCompound();
	    for (Map.Entry<String, Settlement> entry : settlements.entrySet())
	    {
	        String factionName = entry.getKey();
	        Settlement settlement = entry.getValue();
	        NbtCompound settlementNbt = new NbtCompound();

	        // save territory
	        NbtList territoryNbt = new NbtList();
	        for (ChunkPos chunk : settlement.getTerritory())
	        {
	            NbtCompound chunkNbt = new NbtCompound();
	            chunkNbt.putInt("X", chunk.x);
	            chunkNbt.putInt("Z", chunk.z);
	            territoryNbt.add(chunkNbt);
	        }

	        // save reputations
	        NbtCompound reputationsNbt = new NbtCompound();
	        for (Map.Entry<UUID, Integer> repEntry : settlement.getReputations().entrySet())
	            reputationsNbt.putInt(repEntry.getKey().toString(), repEntry.getValue());

	        // save settlers
	        NbtList settlersNbt = new NbtList();
	        for (int i = 0; i < settlement.getSettlers().size(); i++)
	        {
	        	SettlerEntity settler = settlement.getSettlers().get(i);
	        	SettlerEntity liveSettler = getLiveSettler(server, settler.getUuid());
	        	if (liveSettler != null)
	        		settler = liveSettler;

	            NbtCompound settlerNbt = new NbtCompound();
	            settler.writeCustomDataToNbt(settlerNbt);
	            settlersNbt.add(settlerNbt);
	        }
	        
	        // save players
	        NbtList playersNbt = new NbtList();
	        for (UUID playerUuid : settlement.getPlayers())
	            playersNbt.add(NbtString.of(playerUuid.toString()));

	        // save allies
	        NbtList alliesNbt = new NbtList();
	        for (UUID ally : settlement.getAllies())
	            alliesNbt.add(NbtString.of(ally.toString()));
	        
	        // save enemies
	        NbtList enemiesNbt = new NbtList();
	        for (UUID enemy : settlement.getEnemies())
	            enemiesNbt.add(NbtString.of(enemy.toString()));
	        
	        // save allied factions
	        NbtList alliedFactionsNbt = new NbtList();
	        for (String ally : settlement.getAlliedFactions())
	        	alliedFactionsNbt.add(NbtString.of(ally));
	        
	        // save enemy factions
	        NbtList enemyFactionsNbt = new NbtList();
	        for (String enemy : settlement.getEnemyFactions())
	            enemyFactionsNbt.add(NbtString.of(enemy));

	        // save graves
	        NbtList gravesNbt = new NbtList();
	        for (Grave grave : settlement.getGraves())
	        {
	            NbtCompound graveNbt = new NbtCompound();
	            graveNbt.putString("Name", grave.getName());
	            graveNbt.putString("Expertise", grave.getExperise());
	            graveNbt.putString("Birth", grave.getBirth());
	            graveNbt.putString("Death", grave.getDeath());
	            graveNbt.putString("Eulogy", grave.getEulogy());
	            gravesNbt.add(graveNbt);
	        }
	        
	        // save structures
			NbtList structuresNbt = new NbtList();
			for (Structure structure : settlement.getStructures())
			{
				NbtCompound structureNbt = new NbtCompound();
				StructureFactory.saveStructureToNbt(structure, structureNbt);
				structuresNbt.add(structureNbt);
			}

	        // save farm plots
			NbtList farmPlotsNbt = serializeFarmPlots(settlement.getFarmPlots());
			NbtCompound treeIndexNbt = settlement.getTreeIndex().writeToNbt();

	        // save statistics
	        NbtCompound statisticsNbt = new NbtCompound();
	        for (Map.Entry<String, Integer> statEntry : settlement.getStatistics().entrySet())
	        	statisticsNbt.put(statEntry.getKey(), NbtInt.of(statEntry.getValue()));
	        
	        settlementNbt.putUuid("UUID", settlement.getUUID());
	        settlementNbt.putUuid("Leader", settlement.getLeader());
	        settlementNbt.putLong("Position", settlement.getPosition().asLong());
	        settlementNbt.put("Territory", territoryNbt);
	        settlementNbt.put("Reputations", reputationsNbt);
	        settlementNbt.put("Settlers", settlersNbt);
	        settlementNbt.put("Players", playersNbt);
	        settlementNbt.put("Allies", alliesNbt);
	        settlementNbt.put("Enemies", enemiesNbt);
	        settlementNbt.put("AlliedFactions", alliedFactionsNbt);
	        settlementNbt.put("EnemyFactions", enemyFactionsNbt);
	        settlementNbt.put("Graves", gravesNbt);
	        settlementNbt.put("Structures", structuresNbt);
	        settlementNbt.put("FarmPlots", farmPlotsNbt);
	        settlementNbt.put("TreeIndex", treeIndexNbt);
	        settlementNbt.put("Statistics", statisticsNbt);

	        settlementsNbt.put(factionName, settlementNbt);
	    }

	    rootNbt.put("Settlements", settlementsNbt);

	    try
	    {
	        NbtIo.writeCompressed(rootNbt, nbtFile);
	    }
	    catch (IOException e) { e.printStackTrace(); }
	}

	public static void loadSettlements(MinecraftServer server)
	{
	    Path saveDir = server.getSavePath(WorldSavePath.ROOT);
	    Path nbtFile = saveDir.resolve("thefrontier").resolve("SettlementData.nbt");

	    if (!Files.exists(nbtFile))
	    {
	        saveSettlements(server);
	        return;
	    }

	    try
	    {
	        NbtCompound rootNbt = NbtIo.readCompressed(nbtFile, NbtSizeTracker.ofUnlimitedBytes());
	        if (rootNbt.contains("Settlements"))
	        {
	            NbtCompound settlementsNbt = rootNbt.getCompound("Settlements");

	            for (String factionName : settlementsNbt.getKeys())
	            {
	                NbtCompound settlementNbt = settlementsNbt.getCompound(factionName);

	                UUID settlementUUID = settlementNbt.getUuid("UUID");
	                UUID leader = settlementNbt.getUuid("Leader");
	                BlockPos position = BlockPos.fromLong(settlementNbt.getLong("Position"));
	                
	                Settlement settlement = new Settlement(factionName, leader, position, server);
	                settlement.setUuid(settlementUUID);
	                settlements.put(factionName, settlement);

	                // load territory
	                if (settlementNbt.contains("Territory", 9))
	                {
	                    NbtList territoryNbt = settlementNbt.getList("Territory", 10);
	                    for (int i = 0; i < territoryNbt.size(); i++) {
	                        NbtCompound chunkNbt = territoryNbt.getCompound(i);
	                        int x = chunkNbt.getInt("X");
	                        int z = chunkNbt.getInt("Z");
	                        ChunkPos chunkPos = new ChunkPos(x, z);
	                        settlement.expandTerritory(chunkPos);
	                    }
	                }

	                // load reputations
	                NbtCompound reputationsNbt = settlementNbt.getCompound("Reputations");
	                for (String uuidKey : reputationsNbt.getKeys())
	                {
	                    UUID uuid = UUID.fromString(uuidKey);
	                    int reputation = reputationsNbt.getInt(uuidKey);
	                    settlement.setReputation(uuid, reputation);
	                }

	                // load settlers
	                NbtList settlersNbt = settlementNbt.getList("Settlers", 10);
	                for (int i = 0; i < settlersNbt.size(); i++)
	                {
	                    NbtCompound settlerNbt = settlersNbt.getCompound(i);
	                    String profession = settlerNbt.getString("Profession");
	                    EntityType<? extends SettlerEntity> entityType = FrontierEntities.getEntityType(profession);

	                    SettlerEntity settler = entityType.create(server.getOverworld());
	                    
	                    if (settlerNbt.contains("UUID"))
	                        settler.setUuid(settlerNbt.getUuid("UUID"));
	                    
	                    settler.readCustomDataFromNbt(settlerNbt);
	                    settlement.addSettler(settler);
	                }
	                
	                // load players
	                NbtList playersNbt = settlementNbt.getList("Players", 8);
	                for (int i = 0; i < playersNbt.size(); i++)
	                {
	                    UUID playerUuid = UUID.fromString(playersNbt.getString(i));
	                    settlement.addPlayer(playerUuid);
	                }
	                
	                // load allies
	                NbtList alliesNbt = settlementNbt.getList("Allies", 8);
	                for (int i = 0; i < alliesNbt.size(); i++)
	                {
	                    UUID alliedUuid = UUID.fromString(alliesNbt.getString(i));
	                    settlement.addAlly(alliedUuid);
	                }

	                // load enemies
	                NbtList enemiesNbt = settlementNbt.getList("Enemies", 8);
	                for (int i = 0; i < enemiesNbt.size(); i++)
	                {
	                    UUID enemyUuid = UUID.fromString(enemiesNbt.getString(i));
	                    settlement.addEnemy(enemyUuid);
	                }

	                // load allied factions
	                NbtList alliedFactionsNbt = settlementNbt.getList("AlliedFactions", 8);
	                for (int i = 0; i < alliedFactionsNbt.size(); i++)
	                    settlement.addAllyFaction(alliedFactionsNbt.getString(i));

	                // load enemy factions
	                NbtList enemyFactionsNbt = settlementNbt.getList("EnemyFactions", 8);
	                for (int i = 0; i < enemyFactionsNbt.size(); i++)
	                    settlement.addEnemyFaction(enemyFactionsNbt.getString(i));

	                // load graves
	                NbtList gravesNbt = settlementNbt.getList("Graves", 10);
	                for (int i = 0; i < gravesNbt.size(); i++)
	                {
	                    NbtCompound graveNbt = gravesNbt.getCompound(i);
	                    String name = graveNbt.getString("Name");
	                    String expertise = graveNbt.getString("Expertise");
	                    String birth = graveNbt.getString("Birth");
	                    String death = graveNbt.getString("Death");
	                    String eulogy = graveNbt.getString("Eulogy");

	                    Grave grave = new Grave(name, expertise, birth, death);
	                    grave.setEulogy(eulogy);
	                    
	                    settlement.getGraves().add(grave);
	                }
	                
	                // load structures
					NbtList structuresNbt = settlementNbt.getList("Structures", 10);
					for (int i = 0; i < structuresNbt.size(); i++)
					{
						NbtCompound structureNbt = structuresNbt.getCompound(i);
						Structure structure = StructureFactory.loadStructureFromNbt(structureNbt, server.getOverworld());
						if (structure != null)
							settlement.getStructures().add(structure);
					}

					if (settlementNbt.contains("FarmPlots", 9))
					{
						NbtList farmPlotsNbt = settlementNbt.getList("FarmPlots", 10);
						settlement.setFarmPlots(deserializeFarmPlots(farmPlotsNbt));
						settlement.restoreFarmerPlotAssignments(server.getOverworld());
					}
					if (settlementNbt.contains("TreeIndex", 10))
						settlement.getTreeIndex().readFromNbt(settlementNbt.getCompound("TreeIndex"));
					else
						settlement.getTreeIndex().requestRebuild();
	                
	                // load statistics
	                NbtCompound statisticsNbt = settlementNbt.getCompound("Statistics");
	                for (String stringKey : statisticsNbt.getKeys())
	                {
	                    NbtElement element = statisticsNbt.get(stringKey);
	                    if (element instanceof NbtInt)
	                    	settlement.getStatistics().put(stringKey, ((NbtInt) element).intValue());
	                }
	            }
	        }
	    }
	    catch (IOException e) { e.printStackTrace(); }
	}
	
	public static NbtList serializeMap(Map<BlockPos, BlockState> map)
	{
		NbtList list = new NbtList();
		for (Map.Entry<BlockPos, BlockState> entry : map.entrySet())
		{
			NbtCompound mapEntry = new NbtCompound();
			mapEntry.putLong("Position", entry.getKey().asLong());
			mapEntry.put("BlockState", NbtHelper.fromBlockState(entry.getValue()));
			list.add(mapEntry);
		}
		return list;
	}

	private static NbtList serializeFarmPlots(List<FarmPlot> farmPlots)
	{
		NbtList plotsNbt = new NbtList();
		for (FarmPlot plot : farmPlots)
		{
			NbtCompound plotNbt = new NbtCompound();
			NbtList blocksNbt = new NbtList();
			for (BlockPos farmlandBlock : plot.getFarmlandBlocks())
				blocksNbt.add(NbtLong.of(farmlandBlock.asLong()));

			NbtList farmersNbt = new NbtList();
			for (UUID farmerUuid : plot.getAssignedFarmerUuids())
				farmersNbt.add(NbtString.of(farmerUuid.toString()));

			plotNbt.put("Blocks", blocksNbt);
			plotNbt.putBoolean("IsCustom", plot.isCustom());
			plotNbt.put("AssignedFarmers", farmersNbt);
			plotsNbt.add(plotNbt);
		}

		return plotsNbt;
	}

	private static List<FarmPlot> deserializeFarmPlots(NbtList plotsNbt)
	{
		List<FarmPlot> farmPlots = new ArrayList<>();
		for (int i = 0; i < plotsNbt.size(); i++)
		{
			NbtCompound plotNbt = plotsNbt.getCompound(i);
			NbtList blocksNbt = plotNbt.getList("Blocks", 4);
			List<BlockPos> farmlandBlocks = new ArrayList<>();
			for (int blockIndex = 0; blockIndex < blocksNbt.size(); blockIndex++)
				farmlandBlocks.add(BlockPos.fromLong(((NbtLong) blocksNbt.get(blockIndex)).longValue()));

			if (farmlandBlocks.isEmpty())
				continue;

			FarmPlot plot = new FarmPlot(farmlandBlocks, plotNbt.getBoolean("IsCustom"));
			NbtList farmersNbt = plotNbt.getList("AssignedFarmers", 8);
			for (int farmerIndex = 0; farmerIndex < farmersNbt.size(); farmerIndex++)
			{
				try
				{
					plot.assignFarmer(UUID.fromString(farmersNbt.getString(farmerIndex)));
				}
				catch (IllegalArgumentException ignored) { }
			}

			farmPlots.add(plot);
		}

		return farmPlots;
	}

	public static Map<BlockPos, BlockState> deserializeMap(NbtList list)
	{
		Map<BlockPos, BlockState> map = new HashMap<>();
		for (int i = 0; i < list.size(); i++)
		{
			NbtCompound mapEntry = list.getCompound(i);
			BlockPos pos = BlockPos.fromLong(mapEntry.getLong("Position"));
			BlockState state = deserializeBlockState(mapEntry.getCompound("BlockState"));
			map.put(pos, state);
		}
		return map;
	}

	public static BlockState deserializeBlockState(NbtCompound compound)
	{
		String blockName = compound.getString("Name");
		Block block = Registries.BLOCK.get(Identifier.of(blockName));
		BlockState state = block.getDefaultState();
		NbtCompound properties = compound.getCompound("Properties");
		for (String key : properties.getKeys())
		{
			Property<?> property = block.getStateManager().getProperty(key);
			if (property != null)
				state = applyProperty(state, property, properties.getString(key));
		}
		return state;
	}
	
	public static NbtList serializeQueue(Queue<BlockPos> queue)
	{
	    NbtList list = new NbtList();
	    for (BlockPos pos : queue)
	        list.add(NbtLong.of(pos.asLong()));
	    return list;
	}
	
	public static Queue<BlockPos> deserializeQueue(NbtList list)
	{
	    Queue<BlockPos> queue = new LinkedList<>();
	    list.forEach(item ->
	    {
	        long posLong = ((NbtLong) item).longValue();
	        queue.add(BlockPos.fromLong(posLong));
	    });
	    return queue;
	}
	
	public static NbtList serializeRepairQueue(Queue<Map.Entry<BlockPos, BlockState>> queue)
	{
		NbtList list = new NbtList();
		for (Map.Entry<BlockPos, BlockState> entry : queue)
		{
			NbtCompound compound = new NbtCompound();
			compound.putLong("pos", entry.getKey().asLong());
			compound.put("state", NbtHelper.fromBlockState(entry.getValue()));
			list.add(compound);
		}
		return list;
	}

	public static Queue<Map.Entry<BlockPos, BlockState>> deserializeRepairQueue(NbtList list)
	{
		Queue<Map.Entry<BlockPos, BlockState>> queue = new LinkedList<>();
		list.forEach(item ->
		{
			NbtCompound compound = (NbtCompound) item;
			long posLong = compound.getLong("pos");
			BlockPos pos = BlockPos.fromLong(posLong);
			BlockState state = deserializeBlockState(compound.getCompound("state"));
			queue.add(new AbstractMap.SimpleEntry<>(pos, state));
		});
		return queue;
	}
	
	public static <T extends Comparable<T>> BlockState applyProperty(BlockState state, Property<T> property, String value)
	{
		Optional<T> optional = property.parse(value);
		if (optional.isPresent())
			return state.with(property, optional.get());
		return state;
	}

	@SuppressWarnings("unused")
	private static BlockPos getFrontPosition(ServerPlayerEntity player, int distance)
	{
	    Direction facing = player.getHorizontalFacing();
	    return settlementOriginPos.offset(facing, distance);
	}
	
	public static boolean isTerritoryOverlap(BlockPos newSettlementPos)
	{
        for (Settlement existingSettlement : settlements.values())
        {
            Set<ChunkPos> existingTerritory = existingSettlement.getTerritory();
            Set<ChunkPos> proposedTerritory = calculateInitialTerritory(newSettlementPos);
            for (ChunkPos chunk : proposedTerritory)
                if (existingTerritory.contains(chunk))
                    return true;
        }
        return false;
    }

    private static Set<ChunkPos> calculateInitialTerritory(BlockPos center)
    {
        Set<ChunkPos> territory = new HashSet<>();
        int centerX = center.getX() >> 4;
        int centerZ = center.getZ() >> 4;
        int radius = 1; // assuming a radius of 1 chunk for initial territory
        for (int dx = -radius; dx <= radius; dx++)
            for (int dz = -radius; dz <= radius; dz++)
                territory.add(new ChunkPos(centerX + dx, centerZ + dz));
        return territory;
    }
	
	public static void updatePlayerReputations(MinecraftServer server)
	{
        List<ServerPlayerEntity> onlinePlayers = server.getPlayerManager().getPlayerList();
        for (ServerPlayerEntity player : onlinePlayers)
        {
            UUID playerUUID = player.getUuid();
            BlockPos playerPos = player.getBlockPos();
            for (Settlement settlement : settlements.values())
                if (settlement.isWithinTerritory(playerPos))
                    settlement.checkReputation(playerUUID, server);
        }
    }

	public static void updateFarmPlots(MinecraftServer server)
	{
		if (server == null)
			return;

		ServerWorld world = server.getOverworld();
		for (Settlement settlement : settlements.values())
		{
			settlement.requestFarmPlotScan();
			settlement.assignFarmersToFarmPlots(world);
		}
	}

	public static void tickFarmPlotScans(MinecraftServer server)
	{
		if (server == null)
			return;

		ServerWorld world = server.getOverworld();
		for (Settlement settlement : settlements.values())
			if (settlement.tickFarmPlotScan(world))
				settlement.assignFarmersToFarmPlots(world);
	}

	public static void tickTreeIndexes(MinecraftServer server)
	{
		if (server == null)
			return;

		ServerWorld world = server.getOverworld();
		for (Settlement settlement : settlements.values())
			settlement.getTreeIndex().tickRebuild(world, TREE_INDEX_COLUMNS_PER_TICK);
	}
    
	public static String getSettlementTerritoryName(BlockPos pos)
	{
        for (Map.Entry<String, Settlement> entry : settlements.entrySet())
        {
            String settlementName = entry.getKey();
            Settlement settlement = entry.getValue();
            if (settlement.isWithinTerritory(pos))
                return settlementName;
        }
        return "Uncontested";
    }
	
	public static void updateStatistic(String faction, String key, int amount) {
		SettlementManager.getSettlement(faction).updateStatistic(key, amount);
	}
	
    public static SettlerEntity getSettlerByUUID(String settlementName, UUID uuid)
	{
        Settlement settlement = settlements.get(settlementName);
        if (settlement != null)
            return settlement.getSettlerByUUID(uuid);
        return null;
    }

	private static SettlerEntity getLiveSettler(MinecraftServer server, UUID uuid)
	{
		if (server == null || uuid == null)
			return null;

		if (server.getOverworld().getEntity(uuid) instanceof SettlerEntity settler)
			return settler;

		return null;
	}
	
    public static Map<String, Settlement> getSettlements() {
        return settlements;
    }
    
    public static Settlement getSettlement(String name) {
        return settlements.get(name);
    }
    
    public static boolean settlementExists(String name) {
    	return settlements.containsKey(name);
    }

    public static void deleteSettlement(String name) {
        settlements.remove(name);
    }
    
    public static void reset() {
        settlements.clear();
    }
}
