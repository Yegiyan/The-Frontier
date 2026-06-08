package com.frontier.settlements;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.frontier.PlayerData;
import com.frontier.entities.settler.FarmerEntity;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.structures.Structure;
import com.frontier.structures.StructureType;
import com.frontier.util.FrontierUtil;

import net.minecraft.block.Blocks;
import net.minecraft.item.Items;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;

public class Settlement
{
    private String name;
    private UUID uuid;
    private UUID leader;
    private BlockPos position;
    private Set<ChunkPos> territory;
    
    private Map<UUID, Integer> reputations;
    private List<Structure> structures;
    private List<Grave> graves;
    private List<FarmPlot> farmPlots;
    private transient SettlementTreeIndex treeIndex;
    private Map<ChunkPos, Set<BlockPos>> farmScanCache;
    private List<ChunkPos> pendingFarmScanChunks;
    private boolean farmScanInProgress;
    
    private List<SettlerEntity> settlers;
    
    private List<UUID> players;
    private List<UUID> allies;
    private List<UUID> enemies;
    
    private List<String> alliedFactions;
    private List<String> enemyFactions;
    
    private HashMap<String, Integer> statistics;
    
    private final int TERRITORY_CHUNK_RADIUS = 4; // 4 = 128x128 radius (4 chunks in each direction) - prob make this a 6 tbh
    private static final int FARM_PLOT_MIN_BLOCKS = 8;
    private static final int FARM_PLOT_COLUMN_SCAN_DEPTH = 4;
    private static final int FARM_PLOT_CHUNKS_PER_TICK = 2;
    private static final Direction[] FARM_PLOT_CONNECTION_DIRECTIONS = new Direction[]
    {
        Direction.NORTH,
        Direction.SOUTH,
        Direction.EAST,
        Direction.WEST
    };
    
    public boolean abortSettlementCreation = false;

    public Settlement(String name, UUID leader, BlockPos position, MinecraftServer server)
    {
        this.name = name;
        this.uuid = UUID.randomUUID();
        this.leader = leader;
        this.position = position;
        this.territory = new HashSet<>();
        this.reputations = new HashMap<>();
        this.structures = new ArrayList<>();
        this.graves = new ArrayList<>();
        this.farmPlots = new ArrayList<>();
        this.treeIndex = new SettlementTreeIndex(this);
        this.farmScanCache = new HashMap<>();
        this.pendingFarmScanChunks = new ArrayList<>();
        this.farmScanInProgress = false;
        this.settlers = new ArrayList<>();
        this.players = new ArrayList<>();
        this.allies = new ArrayList<>();
        this.enemies = new ArrayList<>();
        this.alliedFactions = new ArrayList<>();
        this.enemyFactions = new ArrayList<>();
        this.statistics = new HashMap<>();
        
        initSettlementStats();
        generateTerritory();
        this.treeIndex.requestRebuild();
    }
    
    private void generateTerritory()
    {
        int centerX = this.position.getX() >> 4;
        int centerZ = this.position.getZ() >> 4;
        for (int dx = -TERRITORY_CHUNK_RADIUS; dx <= TERRITORY_CHUNK_RADIUS; dx++)
            for (int dz = -TERRITORY_CHUNK_RADIUS; dz <= TERRITORY_CHUNK_RADIUS; dz++)
                this.territory.add(new ChunkPos(centerX + dx, centerZ + dz));
        // TODO: add territory expansion from watchtowers here
    }
    
    private void initSettlementStats()
    {
        // population
        statistics.put("Players", 0);
        statistics.put("Settlers", 0);
        statistics.put("Visitors", 0);
        statistics.put("Merchants", 0);
        
        // infrastructure
        statistics.put("Structures", 0);
        statistics.put("Housing", 0);
        statistics.put("Roads", 0);
        statistics.put("Graves", 0);
        
        // economy
        statistics.put("Trades", 0);
        statistics.put("Patrons", 0);
        statistics.put("Festivals", 0);
        statistics.put("Influence", 0);
        
        // security
        statistics.put("Militia", 0);
        statistics.put("Towers", 0);
        statistics.put("Bounties", 0);
        statistics.put("Bandits", 0);
    }
    
    // upgrade all eligible structures
    public void upgradeStructures(ServerWorld world)
    {
        for (Structure structure : structures)
            if (structure.upgradeAvailable() && structure.isConstructed() && !structure.isUpgrading())
                structure.upgrade(world);
    }
    
    // upgrade a specific structure
    public boolean upgradeStructure(String structureName, ServerWorld world)
    {
        Structure structure = getStructureByName(structureName);
        if (structure != null && structure.upgradeAvailable() && structure.isConstructed() && !structure.isUpgrading())
        {
            structure.upgrade(world);
            return true;
        }
        return false;
    }
    
    // repair all eligible structures
    public void repairStructures(ServerWorld world)
    {
        for (Structure structure : structures)
            if (structure.requiresRepair() && structure.isConstructed() && !structure.isUpgrading())
                structure.getRepairManager().repairStructure(world);
    }
    
    // repair a specific structure
    public boolean repairStructure(String structureName, ServerWorld world)
    {
        Structure structure = getStructureByName(structureName);
        if (structure != null && structure.requiresRepair() && structure.isConstructed() && !structure.isUpgrading())
        {
            structure.getRepairManager().repairStructure(world);
            return true;
        }
        return false;
    }
    
	public List<Structure> getStructuresByType(StructureType type)
	{
		List<Structure> result = new ArrayList<>();
		for (Structure structure : structures)
			if (structure.getType() == type)
				result.add(structure);
		return result;
	}

	public List<Structure> getActiveStructures()
	{
		List<Structure> result = new ArrayList<>();
		for (Structure structure : structures)
			if (structure.isActive())
				result.add(structure);
		return result;
	}

	public List<Structure> getDamagedStructures(ServerWorld world)
	{
		List<Structure> result = new ArrayList<>();
		for (Structure structure : structures)
			if (structure.isDamaged(world))
				result.add(structure);
		return result;
	}
    
    public boolean isWithinTerritory(BlockPos pos)
    {
        int chunkX = pos.getX() >> 4;
        int chunkZ = pos.getZ() >> 4;
        ChunkPos chunkPos = new ChunkPos(chunkX, chunkZ);
        return this.territory.contains(chunkPos);
    }

    public boolean isLeaderHoldingClock(MinecraftServer server)
    {
        ServerWorld world = server.getOverworld();
        ServerPlayerEntity leaderPlayer = (ServerPlayerEntity) world.getPlayerByUuid(this.leader);
        
        if (leaderPlayer == null)
            return false;
        
        boolean isMainHandClock = leaderPlayer.getMainHandStack().getItem() == Items.CLOCK;
        boolean isOffHandClock = leaderPlayer.getOffHandStack().getItem() == Items.CLOCK;
        
        return isMainHandClock || isOffHandClock;
    }

    public void requestFarmPlotScan()
    {
        if (farmScanInProgress)
            return;

        pendingFarmScanChunks = new ArrayList<>(territory);
        pendingFarmScanChunks.sort(Settlement::compareChunkPos);
        farmScanCache.keySet().removeIf(chunk -> !territory.contains(chunk));
        farmScanInProgress = true;
    }

    public boolean tickFarmPlotScan(ServerWorld world)
    {
        if (world == null)
            return false;

        if (!farmScanInProgress)
            return false;

        int chunksScanned = 0;
        while (chunksScanned < FARM_PLOT_CHUNKS_PER_TICK && !pendingFarmScanChunks.isEmpty())
        {
            ChunkPos chunk = pendingFarmScanChunks.remove(0);
            if (world.isChunkLoaded(chunk.x, chunk.z))
                farmScanCache.put(chunk, findFarmlandBlocksInChunk(world, chunk));
            else
                farmScanCache.remove(chunk);

            chunksScanned++;
        }

        if (!pendingFarmScanChunks.isEmpty())
            return false;

        rebuildFarmPlotsFromScanCache();
        farmScanInProgress = false;
        return true;
    }

    private void rebuildFarmPlotsFromScanCache()
    {
        List<FarmPlot> previousPlots = this.farmPlots;
        Set<BlockPos> farmlandBlocks = new HashSet<>();
        for (Set<BlockPos> chunkFarmlandBlocks : farmScanCache.values())
            farmlandBlocks.addAll(chunkFarmlandBlocks);

        Set<BlockPos> visited = new HashSet<>();
        List<FarmPlot> discoveredPlots = new ArrayList<>();

        for (BlockPos farmlandBlock : farmlandBlocks)
        {
            if (visited.contains(farmlandBlock))
                continue;

            List<BlockPos> connectedBlocks = findConnectedFarmlandBlocks(farmlandBlock, farmlandBlocks, visited);
            if (connectedBlocks.size() >= FARM_PLOT_MIN_BLOCKS)
            {
                FarmPlot plot = new FarmPlot(connectedBlocks);
                copyAssignmentsFromMatchingPlot(plot, previousPlots);
                discoveredPlots.add(plot);
            }
        }

        this.farmPlots = discoveredPlots;
    }

    public void assignFarmersToFarmPlots(ServerWorld world)
    {
        List<FarmerEntity> farmers = getActiveFarmers(world);

        if (world == null || !world.isDay() || farmers.isEmpty())
            return;

        clearFarmerPlotAssignments(farmers);
        if (farmPlots.isEmpty())
            return;

        List<FarmPlot> sortedPlots = farmPlots.stream()
            .filter(plot -> hasEligibleFarmer(farmers, plot))
            .sorted(Comparator.comparing(FarmPlot::getCenter, Settlement::compareBlockPos))
            .toList();
        if (sortedPlots.isEmpty())
            return;

        int farmersPerPlot = Math.max(1, (farmers.size() + sortedPlots.size() - 1) / sortedPlots.size());
        Map<FarmerEntity, List<FarmPlot>> assignments = new HashMap<>();

        for (FarmerEntity farmer : farmers)
            assignments.put(farmer, new ArrayList<>());

        for (FarmPlot plot : sortedPlots)
        {
            for (int i = 0; i < farmersPerPlot; i++)
            {
                FarmerEntity farmer = getLeastAssignedFarmer(farmers, assignments, plot);
                if (farmer == null)
                    break;

                plot.assignFarmer(farmer.getUuid());
                assignments.get(farmer).add(plot);
            }
        }

        for (Map.Entry<FarmerEntity, List<FarmPlot>> assignment : assignments.entrySet())
            assignment.getKey().setAssignedFarmPlots(assignment.getValue());
    }

    private Set<BlockPos> findFarmlandBlocksInChunk(ServerWorld world, ChunkPos chunk)
    {
        Set<BlockPos> farmlandBlocks = new HashSet<>();

        int startX = chunk.x << 4;
        int startZ = chunk.z << 4;

        for (int x = startX; x < startX + 16; x++)
        {
            for (int z = startZ; z < startZ + 16; z++)
                addFarmlandBlocksInColumn(world, x, z, farmlandBlocks);
        }

        return farmlandBlocks;
    }

    private void addFarmlandBlocksInColumn(ServerWorld world, int x, int z, Set<BlockPos> farmlandBlocks)
    {
        int topY = world.getTopY(Heightmap.Type.WORLD_SURFACE, x, z);
        int bottomY = Math.max(world.getBottomY(), topY - FARM_PLOT_COLUMN_SCAN_DEPTH);
        BlockPos.Mutable mutablePos = new BlockPos.Mutable();

        for (int y = topY; y >= bottomY; y--)
        {
            mutablePos.set(x, y, z);
            if (world.getBlockState(mutablePos).isOf(Blocks.FARMLAND))
                farmlandBlocks.add(mutablePos.toImmutable());
        }
    }

    private List<BlockPos> findConnectedFarmlandBlocks(BlockPos start, Set<BlockPos> farmlandBlocks, Set<BlockPos> visited)
    {
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        List<BlockPos> connectedBlocks = new ArrayList<>();

        visited.add(start);
        queue.add(start);

        while (!queue.isEmpty())
        {
            BlockPos current = queue.removeFirst();
            connectedBlocks.add(current);

            for (Direction direction : FARM_PLOT_CONNECTION_DIRECTIONS)
            {
                BlockPos neighbor = current.offset(direction);
                if (farmlandBlocks.contains(neighbor) && visited.add(neighbor))
                    queue.add(neighbor);
            }
        }

        return connectedBlocks;
    }

    private List<FarmerEntity> getActiveFarmers(ServerWorld world)
    {
        List<FarmerEntity> farmers = new ArrayList<>();
        if (world == null)
            return farmers;

        for (SettlerEntity settler : settlers)
        {
            if (!(world.getEntity(settler.getUuid()) instanceof FarmerEntity farmer))
                continue;

            if (!farmer.isAlive() || farmer.isRemoved())
                continue;

            farmers.add(farmer);
        }

        farmers.sort(Comparator.comparing(farmer -> farmer.getUuid().toString()));
        return farmers;
    }

    private void clearFarmerPlotAssignments(List<FarmerEntity> farmers)
    {
        for (FarmPlot plot : farmPlots)
            plot.clearAssignedFarmers();

        for (FarmerEntity farmer : farmers)
            farmer.setAssignedFarmPlots(List.of());
    }

    private void copyAssignmentsFromMatchingPlot(FarmPlot plot, List<FarmPlot> previousPlots)
    {
        FarmPlot matchingPlot = findMatchingPlot(plot, previousPlots);
        if (matchingPlot == null)
            return;

        for (UUID farmerUuid : matchingPlot.getAssignedFarmerUuids())
            plot.assignFarmer(farmerUuid);

        plot.setCustom(matchingPlot.isCustom());
    }

    private FarmPlot findMatchingPlot(FarmPlot plot, List<FarmPlot> previousPlots)
    {
        if (previousPlots == null || previousPlots.isEmpty())
            return null;

        for (FarmPlot previousPlot : previousPlots)
            if (previousPlot.getCenter().equals(plot.getCenter()))
                return previousPlot;

        Set<BlockPos> plotBlocks = new HashSet<>(plot.getFarmlandBlocks());
        for (FarmPlot previousPlot : previousPlots)
            for (BlockPos farmlandBlock : previousPlot.getFarmlandBlocks())
                if (plotBlocks.contains(farmlandBlock))
                    return previousPlot;

        return null;
    }

    public void restoreFarmerPlotAssignments(ServerWorld world)
    {
        for (SettlerEntity settler : settlers)
        {
            if (settler instanceof FarmerEntity farmer)
                restoreFarmerPlotAssignment(farmer, true);

            if (world != null && world.getEntity(settler.getUuid()) instanceof FarmerEntity liveFarmer)
                restoreFarmerPlotAssignment(liveFarmer, true);
        }
    }

    public boolean restoreFarmerPlotAssignment(FarmerEntity farmer)
    {
        return restoreFarmerPlotAssignment(farmer, false);
    }

    private boolean restoreFarmerPlotAssignment(FarmerEntity farmer, boolean clearMissingAssignment)
    {
        if (farmer == null)
            return false;

        List<FarmPlot> assignments = new ArrayList<>();
        for (FarmPlot plot : farmPlots)
            if (plot.getAssignedFarmerUuids().contains(farmer.getUuid()))
                assignments.add(plot);

        if (assignments.isEmpty() && !clearMissingAssignment)
            return false;

        farmer.setAssignedFarmPlots(assignments);
        return !assignments.isEmpty();
    }

    private FarmerEntity getLeastAssignedFarmer(List<FarmerEntity> farmers, Map<FarmerEntity, List<FarmPlot>> assignments, FarmPlot plot)
    {
        FarmerEntity leastAssignedFarmer = null;
        int fewestAssignments = Integer.MAX_VALUE;

        for (FarmerEntity farmer : farmers)
        {
            List<FarmPlot> farmerAssignments = assignments.get(farmer);
            if (farmerAssignments == null || farmerAssignments.contains(plot))
                continue;
            if (!farmer.canFarmPlot(plot))
                continue;

            int assignmentCount = farmerAssignments.size();
            if (assignmentCount < fewestAssignments || (assignmentCount == fewestAssignments && isUuidBefore(farmer, leastAssignedFarmer)))
            {
                leastAssignedFarmer = farmer;
                fewestAssignments = assignmentCount;
            }
        }

        return leastAssignedFarmer;
    }

    private boolean hasEligibleFarmer(List<FarmerEntity> farmers, FarmPlot plot)
    {
        for (FarmerEntity farmer : farmers)
            if (farmer.canFarmPlot(plot))
                return true;

        return false;
    }

    private boolean isUuidBefore(FarmerEntity farmer, FarmerEntity otherFarmer)
    {
        if (otherFarmer == null)
            return true;

        return farmer.getUuid().toString().compareTo(otherFarmer.getUuid().toString()) < 0;
    }

    private static int compareBlockPos(BlockPos first, BlockPos second)
    {
        if (first.getX() != second.getX())
            return Integer.compare(first.getX(), second.getX());
        if (first.getZ() != second.getZ())
            return Integer.compare(first.getZ(), second.getZ());

        return Integer.compare(first.getY(), second.getY());
    }

    private static int compareChunkPos(ChunkPos first, ChunkPos second)
    {
        if (first.x != second.x)
            return Integer.compare(first.x, second.x);

        return Integer.compare(first.z, second.z);
    }
    
    public void expandTerritory(ChunkPos chunk) {
        this.territory.add(chunk);
        getTreeIndex().requestRebuild();
    }

    public void contractTerritory(ChunkPos chunk) {
        this.territory.remove(chunk);
        getTreeIndex().requestRebuild();
    }
    
    public void addStructure(Structure structure) {
    	this.structures.add(structure);
    }
    
    public String getName() {
        return name;
    }
    
    public UUID getUUID() {
        return uuid;
    }

    public void setUuid(UUID uuid) {
        this.uuid = uuid;
    }

    public UUID getLeader() {
        return leader;
    }

    public void setLeader(UUID leader) {
        this.leader = leader;
    }
    
    public BlockPos getPosition() {
        return position;
    }

    public void setPosition(BlockPos position) {
        this.position = position;
    }
    
    public Set<ChunkPos> getTerritory() {
        return this.territory;
    }

    public Map<UUID, Integer> getReputations() {
        return this.reputations;
    }
    
    public int getReputation(UUID uuid) {
        reputations.putIfAbsent(uuid, 0);
        return reputations.get(uuid);
    }
    
    public void setReputation(UUID uuid, int rep) {
        this.reputations.put(uuid, FrontierUtil.clamp(rep, -100, 100));
    }
    
    public void updateReputation(UUID uuid, int rep) {
        this.reputations.put(uuid, this.reputations.get(uuid) + FrontierUtil.clamp(rep, -100, 100));
    }
    
    // might have to make a separate method for other entities
    public void checkReputation(UUID uuid, MinecraftServer server) {
        if (reputations.putIfAbsent(uuid, 0) == null)
            SettlementManager.saveSettlements(server);
    }

    public List<Structure> getStructures() {
        return structures;
    }
    
    public Structure getStructureByName(String name)
    {
        for (Structure structure : structures)
            if (structure.getName().equals(name))
                return structure;
        return null;
    }
    
    public Structure getStructureByType(StructureType type)
    {
        for (Structure structure : structures)
            if (structure.getType().equals(type))
                return structure;
        return null;
    }
    
    public Structure getStructureByUUID(UUID uuid)
    {
        for (Structure structure : structures)
            if (structure.getUUID().equals(uuid))
                return structure;
        return null;
    }

    public List<Grave> getGraves() {
        return graves;
    }

    public List<FarmPlot> getFarmPlots() {
        return farmPlots;
    }

    public void setFarmPlots(List<FarmPlot> farmPlots) {
        this.farmPlots = farmPlots == null ? new ArrayList<>() : new ArrayList<>(farmPlots);
    }

    public SettlementTreeIndex getTreeIndex()
    {
        if (treeIndex == null)
        {
            treeIndex = new SettlementTreeIndex(this);
            treeIndex.requestRebuild();
        }

        return treeIndex;
    }
    
    public void addGrave(Grave grave) {
        this.graves.add(grave);
        updateStatistic("Graves", 1);
    }
    
    public void removeGrave(String name) {
        if (graves.removeIf(grave -> grave.getName().equals(name)))
            updateStatistic("Graves", -1);
    }
    
    public List<SettlerEntity> getSettlers() {
        return settlers;
    }

    public void addSettler(SettlerEntity settler) {
        this.settlers.add(settler);
        updateStatistic("Settlers", 1);
    }
    
    public SettlerEntity getSettlerByUUID(UUID uuid)
    {
        for (SettlerEntity settler : settlers)
            if (settler.getUuid().equals(uuid))
                return settler;
        return null;
    }
    
    public void removeSettler(UUID uuid) {
        if (settlers.removeIf(settler -> settler.getUuid().equals(uuid)))
            updateStatistic("Settlers", -1);
    }

    public void replaceSettlerReference(UUID uuid, SettlerEntity replacement)
    {
        for (int i = 0; i < settlers.size(); i++)
        {
            SettlerEntity settler = settlers.get(i);
            if (settler.getUuid().equals(uuid))
            {
                settlers.set(i, replacement);
                return;
            }
        }
    }

    public List<UUID> getPlayers() {
        return players;
    }
    
    public PlayerData getPlayerData(UUID uuid) {
        return PlayerData.players.get(uuid);
    }

    public void addPlayer(UUID player) {
        this.players.add(player);
        updateStatistic("Players", 1);
    }
    
    public void removePlayer(UUID player) {
        if (this.players.remove(player))
            updateStatistic("Players", -1);
    }
    
    public List<UUID> getAllies() {
        return allies;
    }

    public void addAlly(UUID entityUUID) {
        this.allies.add(entityUUID);
    }

    public List<UUID> getEnemies() {
        return enemies;
    }

    public void addEnemy(UUID entityUUID) {
        this.enemies.add(entityUUID);
    }

    public List<String> getAlliedFactions() {
        return alliedFactions;
    }

    public void addAllyFaction(String faction) {
        this.alliedFactions.add(faction);
    }

    public List<String> getEnemyFactions() {
        return enemyFactions;
    }

    public void addEnemyFaction(String faction) {
        this.enemyFactions.add(faction);
    }
    
    public HashMap<String, Integer> getStatistics() {
        return statistics;
    }

    public void updateStatistic(String key, int amount) // always non-negative
    {
        int currentValue = statistics.getOrDefault(key, 0);
        int newValue = currentValue + amount;
        if (newValue >= 0) statistics.put(key, newValue);
    }
}
