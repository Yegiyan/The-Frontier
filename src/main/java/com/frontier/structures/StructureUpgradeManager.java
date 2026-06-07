package com.frontier.structures;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

import com.frontier.Frontier;
import com.frontier.settlements.SettlementManager;

import net.minecraft.block.BedBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.enums.BedPart;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

public class StructureUpgradeManager
{
    private final Structure structure;

    private boolean isUpgrading;
    private Queue<BlockPos> upgradeQueue = new LinkedList<>();
    private Map<BlockPos, BlockState> upgradeMap = new HashMap<>();

    private static final int BLOCK_UPGRADE_TICKS = 1;
    private int upgradeTicksElapsed = 0;

    public StructureUpgradeManager(Structure structure)
    {
        this.structure = structure;
        this.isUpgrading = false;
    }

    public void upgrade(ServerWorld world)
    {
        if (structure.isPlayerManaged())
            return;

        if (!upgradeAvailable())
        {
            Frontier.LOGGER.info("Structure " + structure.getName() + " cannot upgrade beyond tier " + getUpgradeTierCap() + " while the Town Hall is tier " + getConstructedTownHallTier());
            return;
        }

        this.isUpgrading = true;
        startArchitectUpgrade(world);
    }

    public void resume(ServerWorld world)
    {
        if (structure.isPlayerManaged())
            return;

        if (isUpgrading && (upgradeQueue.isEmpty() || upgradeMap.isEmpty()))
            startArchitectUpgrade(world);
    }

    public Map<Item, Integer> getRemainingMaterialRequirements(ServerWorld world)
    {
        if (structure.isPlayerManaged())
            return new HashMap<>();

        Map<Item, Integer> requirements = new HashMap<>();
        Map<BlockPos, BlockState> blocksToUpgrade = upgradeQueue.isEmpty() ? detectBlocksToUpgrade(world) : getUpgradeQueueMap();

        for (BlockState state : blocksToUpgrade.values())
            addRequiredMaterial(requirements, state);

        return requirements;
    }

    public void startArchitectUpgrade(ServerWorld world)
    {
        if (structure.isPlayerManaged())
            return;

        if (!structure.isConstructed() || !upgradeAvailable())
            return;

        Map<BlockPos, BlockState> blocksToUpgrade = detectBlocksToUpgrade(world);
        if (blocksToUpgrade.isEmpty())
        {
            Frontier.LOGGER.warn("No block differences found for " + structure.getName() + " between tier " + structure.getTier() + " and tier " + (structure.getTier() + 1) + ". Finishing upgrade immediately.");
            finishUpgrade(world);
            return;
        }

        upgradeQueue.clear();
        upgradeMap.clear();
        upgradeQueue.addAll(blocksToUpgrade.keySet());
        upgradeMap.putAll(blocksToUpgrade);
        upgradeTicksElapsed = 0;
        isUpgrading = true;
    }

    public boolean willUpgradeBlockThisTick()
    {
        return isUpgrading && !upgradeQueue.isEmpty() && upgradeTicksElapsed + 1 >= BLOCK_UPGRADE_TICKS;
    }

    public BlockPos getNextUpgradePos()
    {
        return upgradeQueue.isEmpty() ? null : upgradeQueue.peek();
    }

    public BlockState getNextUpgradeState(ServerWorld world)
    {
        if (upgradeQueue.isEmpty() && isUpgrading)
            startArchitectUpgrade(world);

        return upgradeQueue.isEmpty() ? null : upgradeMap.get(upgradeQueue.peek());
    }

    public void processTick(ServerWorld world)
    {
        if (!isUpgrading || upgradeQueue.isEmpty())
            return;

        upgradeTicksElapsed++;

        if (upgradeTicksElapsed >= BLOCK_UPGRADE_TICKS)
        {
            upgradeTicksElapsed = 0;

            BlockPos pos = upgradeQueue.poll();
            BlockState state = upgradeMap.getOrDefault(pos, Blocks.AIR.getDefaultState());
            world.setBlockState(pos, state);

            if (upgradeQueue.isEmpty())
                finishUpgrade(world);
        }
    }

    private Map<BlockPos, BlockState> detectBlocksToUpgrade(ServerWorld world)
    {
        Map<BlockPos, BlockState> blocksToUpgrade = new HashMap<>();
        int currentTier = structure.getTier();
        int nextTier = currentTier + 1;

        Map<BlockPos, BlockState> currentTierMap = StructureSerializer.loadStructure(structure.getTypeLowerCaseString(), currentTier, structure.getPosition(), structure.getFacing());
        Map<BlockPos, BlockState> nextTierMap = StructureSerializer.loadStructure(structure.getTypeLowerCaseString(), nextTier, structure.getPosition(), structure.getFacing());
        Set<BlockPos> allPositions = new HashSet<>();
        allPositions.addAll(currentTierMap.keySet());
        allPositions.addAll(nextTierMap.keySet());

        for (BlockPos pos : allPositions)
        {
            BlockState currentTierState = currentTierMap.getOrDefault(pos, Blocks.AIR.getDefaultState());
            BlockState nextTierState = nextTierMap.getOrDefault(pos, Blocks.AIR.getDefaultState());

            if (currentTierState.equals(nextTierState))
                continue;

            if (world.getBlockState(pos).equals(nextTierState))
                continue;

            blocksToUpgrade.put(pos, nextTierState);
        }

        return blocksToUpgrade;
    }

    private Map<BlockPos, BlockState> getUpgradeQueueMap()
    {
        Map<BlockPos, BlockState> queuedUpgrades = new HashMap<>();
        for (BlockPos pos : upgradeQueue)
            queuedUpgrades.put(pos, upgradeMap.getOrDefault(pos, Blocks.AIR.getDefaultState()));
        return queuedUpgrades;
    }

    private void addRequiredMaterial(Map<Item, Integer> requirements, BlockState blockState)
    {
        if (blockState == null || blockState.isOf(Blocks.AIR))
            return;

        if (isBedHead(blockState) || isDoorUpperHalf(blockState))
            return;

        Item item = blockState.getBlock().asItem();
        if (item == Items.AIR)
            return;

        requirements.merge(item, 1, Integer::sum);
    }

    private boolean isBedHead(BlockState blockState)
    {
        return blockState.getBlock() instanceof BedBlock
            && blockState.contains(BedBlock.PART)
            && blockState.get(BedBlock.PART) == BedPart.HEAD;
    }

    private boolean isDoorUpperHalf(BlockState blockState)
    {
        return blockState.getBlock() instanceof DoorBlock
            && blockState.contains(DoorBlock.HALF)
            && blockState.get(DoorBlock.HALF) == DoubleBlockHalf.UPPER;
    }

    private void finishUpgrade(ServerWorld world)
    {
        if (!isUpgrading)
            return;

        upgradeQueue.clear();
        upgradeMap.clear();
        upgradeTicksElapsed = 0;
        isUpgrading = false;

        if (structure.getTier() < structure.getMaxTier())
            structure.setTier(structure.getTier() + 1);

        structure.onUpgrade();
        SettlementManager.requestDeferredSave(world.getServer(), 100);
    }

    public boolean upgradeAvailable()
    {
        if (structure.isPlayerManaged())
            return false;

        return structure.getTier() < getUpgradeTierCap();
    }
    
    public boolean isBlockedByTownHallTier()
    {
        return structure.getType() != StructureType.TOWNHALL && structure.getTier() >= getUpgradeTierCap() && structure.getTier() < structure.getMaxTier();
    }

    private int getUpgradeTierCap()
    {
        if (structure.getType() == StructureType.TOWNHALL)
            return structure.getMaxTier();

        if (hasConstructedCustomTownHall())
            return structure.getMaxTier();

        int townHallTier = getConstructedTownHallTier();
        return Math.min(structure.getMaxTier(), townHallTier);
    }

    private boolean hasConstructedCustomTownHall()
    {
        com.frontier.settlements.Settlement settlement = SettlementManager.getSettlement(structure.getFaction());
        if (settlement == null)
            return false;

        for (Structure settlementStructure : settlement.getStructures())
        {
            if (settlementStructure.getType() == StructureType.TOWNHALL && settlementStructure.isConstructed() && (settlementStructure.isCustom() || settlementStructure.isPlayerManaged()))
                return true;
        }

        return false;
    }

    private int getConstructedTownHallTier()
    {
        com.frontier.settlements.Settlement settlement = SettlementManager.getSettlement(structure.getFaction());
        if (settlement == null)
            return 0;

        int highestTownHallTier = 0;
        for (Structure settlementStructure : settlement.getStructures())
        {
            if (settlementStructure.getType() == StructureType.TOWNHALL && settlementStructure.isConstructed())
                highestTownHallTier = Math.max(highestTownHallTier, settlementStructure.getTier());
        }

        return highestTownHallTier;
    }

    public boolean isUpgrading()
    {
        return isUpgrading;
    }

    public void setUpgrading(boolean isUpgrading)
    {
        this.isUpgrading = isUpgrading;
    }

    public Queue<BlockPos> getUpgradeQueue()
    {
        return upgradeQueue;
    }

    public void setUpgradeQueue(Queue<BlockPos> upgradeQueue)
    {
        this.upgradeQueue = upgradeQueue;
    }

    public Map<BlockPos, BlockState> getUpgradeMap()
    {
        return upgradeMap;
    }

    public void setUpgradeMap(Map<BlockPos, BlockState> upgradeMap)
    {
        this.upgradeMap = upgradeMap;
    }

    public int getUpgradeTicksElapsed()
    {
        return upgradeTicksElapsed;
    }

    public void setUpgradeTicksElapsed(int upgradeTicksElapsed)
    {
        this.upgradeTicksElapsed = upgradeTicksElapsed;
    }
}
