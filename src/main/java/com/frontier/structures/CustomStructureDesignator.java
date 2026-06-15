package com.frontier.structures;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;

import com.frontier.Frontier;
import com.frontier.PlayerData;
import com.frontier.items.BlueprintItem;
import com.frontier.items.FrontierItems;
import com.frontier.settlements.FarmPlot;
import com.frontier.settlements.Settlement;
import com.frontier.settlements.SettlementManager;
import com.frontier.structures.settlement.House;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.block.BlockState;
import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.block.LadderBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.Blocks;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

public class CustomStructureDesignator
{
	private static final int MIN_CEILING_BLOCKS = 8;
	private static final int MAX_CEILING_HEIGHT = 32;
	private static final int MAX_FLOOD_FILL_CELLS = 512;
	private static final int FARM_PLOT_MIN_BLOCKS = 8;
	private static final int VALIDATION_DELAY_TICKS = 1;
	private static final int FRAME_MONITOR_INTERVAL_TICKS = 20;
	private static final int FRAME_MONITOR_STARTUP_GRACE_TICKS = 200;

	private static final List<PendingDesignation> pendingDesignations = new ArrayList<>();
	private static int frameMonitorTicks = 0;

	public static void register()
	{
		UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) ->
		{
			if (world.isClient || hand != Hand.MAIN_HAND || !(entity instanceof ItemFrameEntity itemFrame))
				return ActionResult.PASS;

			ItemStack stackInHand = player.getStackInHand(hand);
			if (!(stackInHand.getItem() instanceof BlueprintItem) || !(player instanceof ServerPlayerEntity serverPlayer))
				return ActionResult.PASS;

			StructureType type = getStructureType(stackInHand.getItem());
			if (type == StructureType.NULL)
				return ActionResult.PASS;

			queuePendingDesignation(serverPlayer.getUuid(), itemFrame.getUuid(), world.getRegistryKey(), type);
			return ActionResult.PASS;
		});

		ServerTickEvents.END_SERVER_TICK.register(server ->
		{
			processPendingDesignations(server);
			monitorCustomStructureFrames(server);
		});
	}

	private static void queuePendingDesignation(UUID playerUuid, UUID itemFrameUuid, RegistryKey<World> worldKey, StructureType type)
	{
		for (PendingDesignation pendingDesignation : pendingDesignations)
		{
			if (pendingDesignation.itemFrameUuid.equals(itemFrameUuid) && pendingDesignation.worldKey.equals(worldKey))
				return;
		}

		pendingDesignations.add(new PendingDesignation(playerUuid, itemFrameUuid, worldKey, type, VALIDATION_DELAY_TICKS));
	}

	private static void processPendingDesignations(MinecraftServer server)
	{
		Iterator<PendingDesignation> iterator = pendingDesignations.iterator();
		while (iterator.hasNext())
		{
			PendingDesignation pendingDesignation = iterator.next();
			pendingDesignation.ticksRemaining--;
			if (pendingDesignation.ticksRemaining > 0)
				continue;

			iterator.remove();
			ServerWorld world = server.getWorld(pendingDesignation.worldKey);
			if (world == null)
				continue;

			Entity entity = world.getEntity(pendingDesignation.itemFrameUuid);
			if (!(entity instanceof ItemFrameEntity itemFrame))
				continue;

			ServerPlayerEntity player = server.getPlayerManager().getPlayer(pendingDesignation.playerUuid);
			if (player == null)
				continue;

			ItemStack frameStack = itemFrame.getHeldItemStack();
			if (frameStack.isEmpty() || getStructureType(frameStack.getItem()) != pendingDesignation.type)
				continue;

			designateStructure(world, player, itemFrame, pendingDesignation.type);
		}
	}

	private static void designateStructure(ServerWorld world, ServerPlayerEntity player, ItemFrameEntity itemFrame, StructureType type)
	{
		PlayerData playerData = PlayerData.players.get(player.getUuid());
		if (playerData == null || !playerData.isLeader())
		{
			Frontier.sendMessage(player, "Only settlement leaders can designate custom structures.", Formatting.RED);
			return;
		}

		Settlement settlement = SettlementManager.getSettlement(playerData.getFaction());
		if (settlement == null)
		{
			Frontier.sendMessage(player, "Settlement not found.", Formatting.RED);
			return;
		}

		if (type != StructureType.TOWNHALL && !hasActiveTownHall(settlement))
		{
			Frontier.sendMessage(player, "A Town Hall must be constructed before designating other structures.", Formatting.RED);
			return;
		}

		if (type == StructureType.FARM)
		{
			designateFarmPlot(world, player, itemFrame, settlement);
			return;
		}

		BlockPos itemFramePos = itemFrame.getAttachedBlockPos();
		Entrance entrance = findEntrance(world, itemFramePos, itemFrame.getBlockPos(), itemFrame.getHorizontalFacing());
		if (entrance == null)
		{
			Frontier.sendMessage(player, "Place the item frame directly above a door or gate.", Formatting.RED);
			return;
		}

		if (hasActiveStructureAtFrame(settlement, type, entrance.pos, itemFramePos))
			return;

		if (!settlement.isWithinTerritory(entrance.pos))
		{
			Frontier.sendMessage(player, "That entrance is outside your settlement territory.", Formatting.RED);
			return;
		}

		ValidationResult validation = validateInterior(world, entrance.pos, itemFrame.getHorizontalFacing());
		if (!validation.success)
		{
			Frontier.sendMessage(player, validation.message, Formatting.RED);
			return;
		}

		if (overlapsArchitectManagedStructure(settlement, validation.interiorPositions))
		{
			Frontier.sendMessage(player, "That area already belongs to an architect-managed structure.", Formatting.RED);
			return;
		}

		if (hasDuplicateOrOverlap(settlement, entrance.pos, itemFramePos, validation.interiorPositions))
		{
			Frontier.sendMessage(player, "That custom structure overlaps an existing custom structure.", Formatting.RED);
			return;
		}

		Structure structure = findReusableInactiveCustomStructure(settlement, type, entrance.pos, itemFramePos);
		if (structure == null)
			structure = StructureFactory.createStructure(type.toString(), settlement.getName(), entrance.pos, itemFrame.getHorizontalFacing());

		if (structure == null)
		{
			Frontier.sendMessage(player, "That blueprint cannot create a custom structure yet.", Formatting.RED);
			return;
		}

		structure.setName(getDisplayName(type));
		structure.setConstructed(true);
		structure.setActive(true);
		structure.setConstructing(false);
		structure.setClearing(false);
		structure.setRepair(false);
		structure.setUpgrading(false);
		structure.getConstructionManager().setCanConstruct(false);
		structure.setCustomGeometry(validation.interiorPositions, validation.ceilingPositions, entrance.pos, itemFramePos, validation.minPos, validation.maxPos);
		if (structure instanceof House house)
			house.refreshBedClaims(world);

		if (!settlement.getStructures().contains(structure))
			settlement.addStructure(structure);

		SettlementManager.saveSettlements(world.getServer());
		Frontier.sendMessage(player, "Designated custom " + structure.getName() + " with " + validation.ceilingPositions.size() + " valid blocks.", Formatting.GREEN);
	}

	private static void designateFarmPlot(ServerWorld world, ServerPlayerEntity player, ItemFrameEntity itemFrame, Settlement settlement)
	{
		FarmPlot plot = findTouchedFarmPlot(world, settlement, itemFrame);
		if (plot == null)
		{
			Frontier.sendMessage(player, "Place the farm blueprint in an item frame touching a scanned farm plot.", Formatting.RED);
			return;
		}

		if (!settlement.isWithinTerritory(plot.getCenter()))
		{
			Frontier.sendMessage(player, "That farm plot is outside your settlement territory.", Formatting.RED);
			return;
		}

		if (plot.isCustom())
		{
			Frontier.sendMessage(player, "That farm plot is already designated as custom.", Formatting.YELLOW);
			return;
		}

		plot.setCustom(true);
		SettlementManager.saveSettlements(world.getServer());
		Frontier.sendMessage(player, "Designated custom farm plot with " + plot.size() + " farmland blocks.", Formatting.GREEN);
	}

	private static FarmPlot findTouchedFarmPlot(ServerWorld world, Settlement settlement, ItemFrameEntity itemFrame)
	{
		Set<BlockPos> touchPositions = getFarmPlotTouchPositions(itemFrame);
		FarmPlot closestPlot = null;
		double closestDistance = Double.MAX_VALUE;

		for (FarmPlot plot : settlement.getFarmPlots())
		{
			if (!plotTouchesPositions(plot, touchPositions))
				continue;

			double distance = itemFrame.getPos().squaredDistanceTo(plot.getCenter().getX() + 0.5D, plot.getCenter().getY() + 0.5D, plot.getCenter().getZ() + 0.5D);
			if (distance < closestDistance)
			{
				closestPlot = plot;
				closestDistance = distance;
			}
		}

		if (closestPlot != null)
			return closestPlot;

		FarmPlot discoveredPlot = discoverTouchedFarmPlot(world, settlement, touchPositions);
		if (discoveredPlot != null)
			settlement.getFarmPlots().add(discoveredPlot);

		return discoveredPlot;
	}

	private static FarmPlot discoverTouchedFarmPlot(ServerWorld world, Settlement settlement, Set<BlockPos> touchPositions)
	{
		for (BlockPos touchPos : touchPositions)
		{
			if (!settlement.isWithinTerritory(touchPos) || !world.getBlockState(touchPos).isOf(Blocks.FARMLAND))
				continue;

			List<BlockPos> farmlandBlocks = findConnectedFarmlandBlocks(world, settlement, touchPos);
			if (farmlandBlocks.size() >= FARM_PLOT_MIN_BLOCKS)
				return new FarmPlot(farmlandBlocks);
		}

		return null;
	}

	private static List<BlockPos> findConnectedFarmlandBlocks(ServerWorld world, Settlement settlement, BlockPos startPos)
	{
		List<BlockPos> farmlandBlocks = new ArrayList<>();
		Set<BlockPos> visited = new HashSet<>();
		Queue<BlockPos> queue = new ArrayDeque<>();

		visited.add(startPos);
		queue.add(startPos);

		while (!queue.isEmpty())
		{
			BlockPos currentPos = queue.poll();
			farmlandBlocks.add(currentPos);

			for (Direction direction : Direction.Type.HORIZONTAL)
			{
				BlockPos neighbor = currentPos.offset(direction);
				if (!settlement.isWithinTerritory(neighbor) || visited.contains(neighbor) || !world.getBlockState(neighbor).isOf(Blocks.FARMLAND))
					continue;

				visited.add(neighbor);
				queue.add(neighbor);
			}
		}

		return farmlandBlocks;
	}

	private static boolean plotTouchesPositions(FarmPlot plot, Set<BlockPos> touchPositions)
	{
		for (BlockPos farmlandBlock : plot.getFarmlandBlocks())
			if (touchPositions.contains(farmlandBlock))
				return true;

		return false;
	}

	private static Set<BlockPos> getFarmPlotTouchPositions(ItemFrameEntity itemFrame)
	{
		Set<BlockPos> positions = new HashSet<>();
		addFarmPlotTouchPositions(positions, itemFrame.getAttachedBlockPos());
		addFarmPlotTouchPositions(positions, itemFrame.getBlockPos());

		Direction facing = itemFrame.getHorizontalFacing();
		addFarmPlotTouchPositions(positions, itemFrame.getAttachedBlockPos().offset(facing));
		addFarmPlotTouchPositions(positions, itemFrame.getAttachedBlockPos().offset(facing.getOpposite()));
		addFarmPlotTouchPositions(positions, itemFrame.getBlockPos().offset(facing));
		addFarmPlotTouchPositions(positions, itemFrame.getBlockPos().offset(facing.getOpposite()));
		return positions;
	}

	private static void addFarmPlotTouchPositions(Set<BlockPos> positions, BlockPos basePos)
	{
		if (basePos == null)
			return;

		positions.add(basePos);
		positions.add(basePos.down());
		positions.add(basePos.up());
		for (Direction direction : Direction.Type.HORIZONTAL)
		{
			BlockPos horizontalPos = basePos.offset(direction);
			positions.add(horizontalPos);
			positions.add(horizontalPos.down());
			positions.add(horizontalPos.up());
		}
	}

	private static void monitorCustomStructureFrames(MinecraftServer server)
	{
		if (server.getTicks() < FRAME_MONITOR_STARTUP_GRACE_TICKS)
			return;

		frameMonitorTicks++;
		if (frameMonitorTicks < FRAME_MONITOR_INTERVAL_TICKS)
			return;

		frameMonitorTicks = 0;
		ServerWorld world = server.getOverworld();
		boolean changed = false;

		for (Settlement settlement : SettlementManager.getSettlements().values())
		{
			for (Structure structure : settlement.getStructures())
			{
				if (!structure.hasCustomGeometry())
					continue;

				BlueprintFrameState frameState = getBlueprintFrameState(world, structure);
				if (frameState == BlueprintFrameState.NOT_LOADED)
					continue;

				if (frameState == BlueprintFrameState.MATCHING)
				{
					if (!structure.isActive() || !structure.isConstructed())
					{
						structure.setActive(true);
						structure.setConstructed(true);
						structure.setConstructing(false);
						structure.setClearing(false);
						structure.setRepair(false);
						structure.setUpgrading(false);
						structure.clearAssignedArchitectUuid();
						if (structure instanceof House house)
							house.refreshBedClaims(world);
						changed = true;
					}
					continue;
				}

				if (structure.isActive() && structure.isConstructed())
				{
					if (structure instanceof House house)
						house.clearBedClaimsAndRestoreBeds(world);
					structure.setActive(false);
					structure.setConstructed(false);
					structure.setRepair(false);
					structure.setUpgrading(false);
					structure.setConstructing(false);
					structure.clearAssignedArchitectUuid();
					changed = true;
				}
			}
		}

		if (changed)
			SettlementManager.saveSettlements(server);
	}

	private static BlueprintFrameState getBlueprintFrameState(ServerWorld world, Structure structure)
	{
		BlockPos framePos = structure.getCustomItemFramePos();
		if (framePos == null)
			return BlueprintFrameState.MISSING;

		if (!areFrameSearchChunksLoaded(world, framePos))
			return BlueprintFrameState.NOT_LOADED;

		List<ItemFrameEntity> frames = world.getEntitiesByClass(ItemFrameEntity.class, new Box(framePos).expand(1.0D), itemFrame ->
			framePos.equals(itemFrame.getAttachedBlockPos()) || framePos.equals(itemFrame.getBlockPos()));

		for (ItemFrameEntity itemFrame : frames)
		{
			ItemStack frameStack = itemFrame.getHeldItemStack();
			if (!frameStack.isEmpty() && getStructureType(frameStack.getItem()) == structure.getType())
				return BlueprintFrameState.MATCHING;
		}

		return BlueprintFrameState.MISSING;
	}

	private static boolean areFrameSearchChunksLoaded(ServerWorld world, BlockPos framePos)
	{
		int minChunkX = (framePos.getX() - 1) >> 4;
		int maxChunkX = (framePos.getX() + 1) >> 4;
		int minChunkZ = (framePos.getZ() - 1) >> 4;
		int maxChunkZ = (framePos.getZ() + 1) >> 4;

		for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++)
			for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++)
				if (!world.isChunkLoaded(chunkX, chunkZ))
					return false;

		return true;
	}

	private static boolean hasActiveStructureAtFrame(Settlement settlement, StructureType type, BlockPos entrancePos, BlockPos itemFramePos)
	{
		for (Structure structure : settlement.getStructures())
		{
			if (!structure.hasCustomGeometry() || !structure.isActive() || !structure.isConstructed())
				continue;

			if (structure.getType() == type && entrancePos.equals(structure.getCustomEntrancePos()) && itemFramePos.equals(structure.getCustomItemFramePos()))
				return true;
		}

		return false;
	}

	private static Entrance findEntrance(ServerWorld world, BlockPos itemFramePos, BlockPos entityPos, Direction frameFacing)
	{
		List<BlockPos> candidateColumns = new ArrayList<>();
		addCandidateColumn(candidateColumns, itemFramePos);
		addCandidateColumn(candidateColumns, entityPos);
		addCandidateColumn(candidateColumns, itemFramePos.offset(frameFacing));
		addCandidateColumn(candidateColumns, itemFramePos.offset(frameFacing.getOpposite()));
		addCandidateColumn(candidateColumns, entityPos.offset(frameFacing));
		addCandidateColumn(candidateColumns, entityPos.offset(frameFacing.getOpposite()));

		for (BlockPos candidateColumn : candidateColumns)
		{
			Entrance entrance = findEntranceInColumn(world, candidateColumn);
			if (entrance != null)
				return entrance;
		}

		for (int dx = -1; dx <= 1; dx++)
		{
			for (int dz = -1; dz <= 1; dz++)
			{
				Entrance entrance = findEntranceInColumn(world, itemFramePos.add(dx, 0, dz));
				if (entrance != null)
					return entrance;
			}
		}

		return null;
	}

	private static void addCandidateColumn(List<BlockPos> candidateColumns, BlockPos pos)
	{
		if (pos != null && !candidateColumns.contains(pos))
			candidateColumns.add(pos);
	}

	private static Entrance findEntranceInColumn(ServerWorld world, BlockPos columnPos)
	{
		BlockPos oneBelow = columnPos.down();
		BlockState oneBelowState = world.getBlockState(oneBelow);
		if (oneBelowState.getBlock() instanceof FenceGateBlock)
			return new Entrance(oneBelow);

		if (oneBelowState.getBlock() instanceof DoorBlock)
			return new Entrance(getDoorLowerPos(oneBelow, oneBelowState));

		BlockPos twoBelow = columnPos.down(2);
		BlockState twoBelowState = world.getBlockState(twoBelow);
		if (twoBelowState.getBlock() instanceof DoorBlock)
			return new Entrance(getDoorLowerPos(twoBelow, twoBelowState));

		return null;
	}

	private static BlockPos getDoorLowerPos(BlockPos pos, BlockState state)
	{
		if (state.contains(DoorBlock.HALF) && state.get(DoorBlock.HALF) == DoubleBlockHalf.UPPER)
			return pos.down();

		return pos;
	}

	private static ValidationResult validateInterior(ServerWorld world, BlockPos entrancePos, Direction frameFacing)
	{
		ValidationResult result = tryValidateInterior(world, entrancePos, frameFacing.getOpposite());
		if (result.success)
			return result;

		ValidationResult fallbackResult = tryValidateInterior(world, entrancePos, frameFacing);
		return fallbackResult.success ? fallbackResult : result;
	}

	private static ValidationResult tryValidateInterior(ServerWorld world, BlockPos entrancePos, Direction insideDirection)
	{
		BlockPos startPos = entrancePos.offset(insideDirection);
		TraversalState traversalState = new TraversalState();
		Queue<BlockPos> queue = new ArrayDeque<>();

		enqueueReachableCell(world, startPos, traversalState, queue);
		if (traversalState.interiorPositions.isEmpty())
			return ValidationResult.failure("Could not find a walkable interior block behind that entrance.");

		while (!queue.isEmpty())
		{
			BlockPos currentPos = queue.poll();

			for (Direction direction : Direction.Type.HORIZONTAL)
			{
				String error = enqueueReachableCell(world, currentPos.offset(direction), traversalState, queue);
				if (error != null)
					return ValidationResult.failure(error);
			}

			String stairError = addStairTransitions(world, currentPos, traversalState, queue);
			if (stairError != null)
				return ValidationResult.failure(stairError);

			String ladderError = addLadderTransitions(world, currentPos, traversalState, queue);
			if (ladderError != null)
				return ValidationResult.failure(ladderError);
		}

		if (traversalState.ceilingPositions.size() < MIN_CEILING_BLOCKS)
			return ValidationResult.failure("Custom structures need at least " + MIN_CEILING_BLOCKS + " valid blocks.");

		return ValidationResult.success(traversalState.interiorPositions, traversalState.ceilingPositions, traversalState.minPos, traversalState.maxPos);
	}

	private static String enqueueReachableCell(ServerWorld world, BlockPos pos, TraversalState traversalState, Queue<BlockPos> queue)
	{
		if (traversalState.visited.contains(pos))
			return null;

		if (!isWalkableInteriorCell(world, pos))
			return null;

		BlockPos ceilingPos = findCeilingBlock(world, pos);
		if (ceilingPos == null)
			return null;

		traversalState.visited.add(pos);
		traversalState.interiorPositions.add(pos);
		traversalState.ceilingPositions.add(ceilingPos);
		traversalState.minPos = traversalState.minPos == null ? pos.down() : min(traversalState.minPos, pos.down());
		traversalState.maxPos = traversalState.maxPos == null ? ceilingPos : max(traversalState.maxPos, ceilingPos);

		if (traversalState.interiorPositions.size() > MAX_FLOOD_FILL_CELLS)
			return "That custom structure is too large. Maximum reachable footprint is " + MAX_FLOOD_FILL_CELLS + " valid blocks.";

		queue.add(pos);
		return null;
	}

	private static String addStairTransitions(ServerWorld world, BlockPos currentPos, TraversalState traversalState, Queue<BlockPos> queue)
	{
		Set<BlockPos> stairPositions = new HashSet<>();
		for (Direction direction : Direction.Type.HORIZONTAL)
		{
			BlockPos stairPos = currentPos.offset(direction);
			if (!(world.getBlockState(stairPos).getBlock() instanceof StairsBlock))
				continue;

			stairPositions.addAll(getConnectedStairPositions(world, stairPos));
		}

		for (BlockPos stairPos : stairPositions)
		{
			for (Direction exitDirection : Direction.Type.HORIZONTAL)
			{
				String sameLevelError = enqueueReachableCell(world, stairPos.offset(exitDirection), traversalState, queue);
				if (sameLevelError != null)
					return sameLevelError;

				String upLevelError = enqueueReachableCell(world, stairPos.offset(exitDirection).up(), traversalState, queue);
				if (upLevelError != null)
					return upLevelError;

				String downLevelError = enqueueReachableCell(world, stairPos.offset(exitDirection).down(), traversalState, queue);
				if (downLevelError != null)
					return downLevelError;
			}
		}

		return null;
	}

	private static Set<BlockPos> getConnectedStairPositions(ServerWorld world, BlockPos startPos)
	{
		Set<BlockPos> visitedStairs = new HashSet<>();
		Queue<BlockPos> stairQueue = new ArrayDeque<>();
		visitedStairs.add(startPos);
		stairQueue.add(startPos);

		while (!stairQueue.isEmpty() && visitedStairs.size() <= MAX_CEILING_HEIGHT * 4)
		{
			BlockPos stairPos = stairQueue.poll();
			for (Direction direction : Direction.Type.HORIZONTAL)
			{
				addConnectedStairIfPresent(world, stairPos.offset(direction), visitedStairs, stairQueue);
				addConnectedStairIfPresent(world, stairPos.offset(direction).up(), visitedStairs, stairQueue);
				addConnectedStairIfPresent(world, stairPos.offset(direction).down(), visitedStairs, stairQueue);
			}
		}

		return visitedStairs;
	}

	private static void addConnectedStairIfPresent(ServerWorld world, BlockPos pos, Set<BlockPos> visitedStairs, Queue<BlockPos> stairQueue)
	{
		if (visitedStairs.contains(pos) || !(world.getBlockState(pos).getBlock() instanceof StairsBlock))
			return;

		visitedStairs.add(pos);
		stairQueue.add(pos);
	}

	private static String addLadderTransitions(ServerWorld world, BlockPos currentPos, TraversalState traversalState, Queue<BlockPos> queue)
	{
		List<BlockPos> ladderPositions = getAdjacentLadderPositions(world, currentPos);
		for (BlockPos ladderPos : ladderPositions)
		{
			String error = addLadderColumnTransitions(world, ladderPos, traversalState, queue);
			if (error != null)
				return error;
		}

		return null;
	}

	private static List<BlockPos> getAdjacentLadderPositions(ServerWorld world, BlockPos currentPos)
	{
		List<BlockPos> ladderPositions = new ArrayList<>();
		addLadderPositionIfPresent(world, ladderPositions, currentPos);
		addLadderPositionIfPresent(world, ladderPositions, currentPos.up());

		for (Direction direction : Direction.Type.HORIZONTAL)
		{
			addLadderPositionIfPresent(world, ladderPositions, currentPos.offset(direction));
			addLadderPositionIfPresent(world, ladderPositions, currentPos.offset(direction).up());
		}

		return ladderPositions;
	}

	private static void addLadderPositionIfPresent(ServerWorld world, List<BlockPos> ladderPositions, BlockPos pos)
	{
		if (world.getBlockState(pos).getBlock() instanceof LadderBlock && !ladderPositions.contains(pos))
			ladderPositions.add(pos);
	}

	private static String addLadderColumnTransitions(ServerWorld world, BlockPos ladderPos, TraversalState traversalState, Queue<BlockPos> queue)
	{
		String error = addLadderDirectionTransitions(world, ladderPos, Direction.UP, traversalState, queue);
		if (error != null)
			return error;

		return addLadderDirectionTransitions(world, ladderPos, Direction.DOWN, traversalState, queue);
	}

	private static String addLadderDirectionTransitions(ServerWorld world, BlockPos ladderPos, Direction verticalDirection, TraversalState traversalState, Queue<BlockPos> queue)
	{
		BlockPos scanPos = ladderPos;
		for (int i = 0; i <= MAX_CEILING_HEIGHT; i++)
		{
			if (!(world.getBlockState(scanPos).getBlock() instanceof LadderBlock))
				break;

			for (Direction horizontalDirection : Direction.Type.HORIZONTAL)
			{
				BlockPos adjacentPos = scanPos.offset(horizontalDirection);
				String sameLevelError = enqueueReachableCell(world, adjacentPos, traversalState, queue);
				if (sameLevelError != null)
					return sameLevelError;

				String upLevelError = enqueueReachableCell(world, adjacentPos.up(), traversalState, queue);
				if (upLevelError != null)
					return upLevelError;

				String downLevelError = enqueueReachableCell(world, adjacentPos.down(), traversalState, queue);
				if (downLevelError != null)
					return downLevelError;
			}

			scanPos = scanPos.offset(verticalDirection);
		}

		return null;
	}

	private static boolean isWalkableInteriorCell(ServerWorld world, BlockPos pos)
	{
		return isOpenInteriorSpace(world, pos)
			&& isOpenInteriorSpace(world, pos.up())
			&& world.getBlockState(pos.down()).isSideSolidFullSquare(world, pos.down(), Direction.UP);
	}

	private static BlockPos findCeilingBlock(ServerWorld world, BlockPos floorPos)
	{
		if (!isOpenInteriorSpace(world, floorPos) || !isOpenInteriorSpace(world, floorPos.up()))
			return null;

		for (int dy = 2; dy <= MAX_CEILING_HEIGHT; dy++)
		{
			BlockPos ceilingPos = floorPos.up(dy);
			BlockState ceilingState = world.getBlockState(ceilingPos);
			if (ceilingState.isSideSolidFullSquare(world, ceilingPos, Direction.DOWN))
				return ceilingPos;
		}

		return null;
	}

	private static boolean isOpenInteriorSpace(ServerWorld world, BlockPos pos)
	{
		BlockState state = world.getBlockState(pos);
		return state.isAir() || isIgnoredInteriorFixture(state.getBlock());
	}

	private static boolean isIgnoredInteriorFixture(Block block)
	{
		return block instanceof BedBlock
			|| block == Blocks.CHEST
			|| block == Blocks.TRAPPED_CHEST
			|| block == Blocks.BARREL
			|| block == Blocks.ENDER_CHEST
			|| block == Blocks.CRAFTING_TABLE
			|| block == Blocks.FURNACE
			|| block == Blocks.BLAST_FURNACE
			|| block == Blocks.SMOKER
			|| block == Blocks.CARTOGRAPHY_TABLE
			|| block == Blocks.FLETCHING_TABLE
			|| block == Blocks.SMITHING_TABLE
			|| block == Blocks.LOOM
			|| block == Blocks.STONECUTTER
			|| block == Blocks.GRINDSTONE
			|| block == Blocks.BREWING_STAND
			|| block == Blocks.CAULDRON
			|| block == Blocks.WATER_CAULDRON
			|| block == Blocks.LAVA_CAULDRON
			|| block == Blocks.POWDER_SNOW_CAULDRON
			|| block == Blocks.COMPOSTER
			|| block == Blocks.JUKEBOX
			|| block == Blocks.NOTE_BLOCK
			|| block == Blocks.BELL
			|| block == Blocks.LECTERN
			|| block == Blocks.ENCHANTING_TABLE
			|| block == Blocks.ANVIL
			|| block == Blocks.CHIPPED_ANVIL
			|| block == Blocks.DAMAGED_ANVIL
			|| block == Blocks.WHITE_CARPET
			|| block == Blocks.ORANGE_CARPET
			|| block == Blocks.MAGENTA_CARPET
			|| block == Blocks.LIGHT_BLUE_CARPET
			|| block == Blocks.YELLOW_CARPET
			|| block == Blocks.LIME_CARPET
			|| block == Blocks.PINK_CARPET
			|| block == Blocks.GRAY_CARPET
			|| block == Blocks.LIGHT_GRAY_CARPET
			|| block == Blocks.CYAN_CARPET
			|| block == Blocks.PURPLE_CARPET
			|| block == Blocks.BLUE_CARPET
			|| block == Blocks.BROWN_CARPET
			|| block == Blocks.GREEN_CARPET
			|| block == Blocks.RED_CARPET
			|| block == Blocks.BLACK_CARPET
			|| block == Blocks.OAK_TRAPDOOR
			|| block == Blocks.SPRUCE_TRAPDOOR
			|| block == Blocks.BIRCH_TRAPDOOR
			|| block == Blocks.JUNGLE_TRAPDOOR
			|| block == Blocks.ACACIA_TRAPDOOR
			|| block == Blocks.DARK_OAK_TRAPDOOR
			|| block == Blocks.MANGROVE_TRAPDOOR
			|| block == Blocks.CHERRY_TRAPDOOR
			|| block == Blocks.BAMBOO_TRAPDOOR
			|| block == Blocks.CRIMSON_TRAPDOOR
			|| block == Blocks.WARPED_TRAPDOOR
			|| block == Blocks.IRON_TRAPDOOR
			|| block == Blocks.STONE_PRESSURE_PLATE
			|| block == Blocks.POLISHED_BLACKSTONE_PRESSURE_PLATE
			|| block == Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE
			|| block == Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE
			|| block == Blocks.OAK_PRESSURE_PLATE
			|| block == Blocks.SPRUCE_PRESSURE_PLATE
			|| block == Blocks.BIRCH_PRESSURE_PLATE
			|| block == Blocks.JUNGLE_PRESSURE_PLATE
			|| block == Blocks.ACACIA_PRESSURE_PLATE
			|| block == Blocks.DARK_OAK_PRESSURE_PLATE
			|| block == Blocks.MANGROVE_PRESSURE_PLATE
			|| block == Blocks.CHERRY_PRESSURE_PLATE
			|| block == Blocks.BAMBOO_PRESSURE_PLATE
			|| block == Blocks.CRIMSON_PRESSURE_PLATE
			|| block == Blocks.WARPED_PRESSURE_PLATE
			|| block == Blocks.STONE_BUTTON
			|| block == Blocks.POLISHED_BLACKSTONE_BUTTON
			|| block == Blocks.OAK_BUTTON
			|| block == Blocks.SPRUCE_BUTTON
			|| block == Blocks.BIRCH_BUTTON
			|| block == Blocks.JUNGLE_BUTTON
			|| block == Blocks.ACACIA_BUTTON
			|| block == Blocks.DARK_OAK_BUTTON
			|| block == Blocks.MANGROVE_BUTTON
			|| block == Blocks.CHERRY_BUTTON
			|| block == Blocks.BAMBOO_BUTTON
			|| block == Blocks.CRIMSON_BUTTON
			|| block == Blocks.WARPED_BUTTON
			|| block == Blocks.LEVER
			|| block == Blocks.TORCH
			|| block == Blocks.WALL_TORCH
			|| block == Blocks.SOUL_TORCH
			|| block == Blocks.SOUL_WALL_TORCH
			|| block == Blocks.REDSTONE_TORCH
			|| block == Blocks.REDSTONE_WALL_TORCH;
	}

	private static boolean overlapsArchitectManagedStructure(Settlement settlement, List<BlockPos> interiorPositions)
	{
		for (Structure structure : settlement.getStructures())
		{
			if (!structure.isArchitectManaged())
				continue;

			if (positionsIntersectBounds(interiorPositions, getStructureBounds(structure)))
				return true;
		}

		return false;
	}

	private static boolean positionsIntersectBounds(List<BlockPos> positions, StructureBounds bounds)
	{
		if (bounds == null)
			return false;

		for (BlockPos pos : positions)
			if (bounds.contains(pos))
				return true;

		return false;
	}

	private static StructureBounds getStructureBounds(Structure structure)
	{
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

	private static boolean hasDuplicateOrOverlap(Settlement settlement, BlockPos entrancePos, BlockPos itemFramePos, List<BlockPos> interiorPositions)
	{
		Set<BlockPos> newInterior = new HashSet<>(interiorPositions);
		for (Structure structure : settlement.getStructures())
		{
			if (!structure.hasCustomGeometry() || !structure.isActive() || !structure.isConstructed())
				continue;

			if (entrancePos.equals(structure.getCustomEntrancePos()) || itemFramePos.equals(structure.getCustomItemFramePos()))
				return true;

			for (BlockPos pos : structure.getCustomInteriorPositions())
				if (newInterior.contains(pos))
					return true;
		}

		return false;
	}

	private static Structure findReusableInactiveCustomStructure(Settlement settlement, StructureType type, BlockPos entrancePos, BlockPos itemFramePos)
	{
		for (Structure structure : settlement.getStructures())
		{
			if (!structure.hasCustomGeometry() || structure.isActive() || structure.isConstructed() || structure.getType() != type)
				continue;

			if (entrancePos.equals(structure.getCustomEntrancePos()) || itemFramePos.equals(structure.getCustomItemFramePos()))
				return structure;
		}

		return null;
	}

	private static boolean hasActiveTownHall(Settlement settlement)
	{
		for (Structure structure : settlement.getStructures())
			if (structure.getType() == StructureType.TOWNHALL && structure.isActive())
				return true;

		return false;
	}

	private static StructureType getStructureType(Item item)
	{
		if (item == FrontierItems.BLUEPRINT_TOWNHALL)
			return StructureType.TOWNHALL;
		if (item == FrontierItems.BLUEPRINT_WAREHOUSE)
			return StructureType.WAREHOUSE;
		if (item == FrontierItems.BLUEPRINT_HOUSE_SMALL)
			return StructureType.HOUSE_SMALL;
		if (item == FrontierItems.BLUEPRINT_HOUSE_MEDIUM)
			return StructureType.HOUSE_MEDIUM;
		if (item == FrontierItems.BLUEPRINT_HOUSE_LARGE)
			return StructureType.HOUSE_LARGE;
		if (item == FrontierItems.BLUEPRINT_FARM)
			return StructureType.FARM;

		return StructureType.NULL;
	}

	private static String getDisplayName(StructureType type)
	{
		return switch (type)
		{
			case TOWNHALL -> "Town Hall";
			case WAREHOUSE -> "Warehouse";
			case HOUSE, HOUSE_TINY, HOUSE_SMALL -> "House Small";
			case HOUSE_MEDIUM -> "House Medium";
			case HOUSE_LARGE -> "House Large";
			case FARM -> "Farm";
			default -> type.toString();
		};
	}

	private static BlockPos min(BlockPos a, BlockPos b)
	{
		return new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
	}

	private static BlockPos max(BlockPos a, BlockPos b)
	{
		return new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
	}

	private record Entrance(BlockPos pos) {}

	private record StructureBounds(BlockPos minPos, BlockPos maxPos)
	{
		private boolean contains(BlockPos pos)
		{
			return pos.getX() >= minPos.getX()
				&& pos.getX() <= maxPos.getX()
				&& pos.getY() >= minPos.getY()
				&& pos.getY() <= maxPos.getY()
				&& pos.getZ() >= minPos.getZ()
				&& pos.getZ() <= maxPos.getZ();
		}
	}

	private enum BlueprintFrameState
	{
		MATCHING,
		MISSING,
		NOT_LOADED
	}

	private static class PendingDesignation
	{
		private final UUID playerUuid;
		private final UUID itemFrameUuid;
		private final RegistryKey<World> worldKey;
		private final StructureType type;
		private int ticksRemaining;

		private PendingDesignation(UUID playerUuid, UUID itemFrameUuid, RegistryKey<World> worldKey, StructureType type, int ticksRemaining)
		{
			this.playerUuid = playerUuid;
			this.itemFrameUuid = itemFrameUuid;
			this.worldKey = worldKey;
			this.type = type;
			this.ticksRemaining = ticksRemaining;
		}
	}

	private static class ValidationResult
	{
		private final boolean success;
		private final String message;
		private final List<BlockPos> interiorPositions;
		private final List<BlockPos> ceilingPositions;
		private final BlockPos minPos;
		private final BlockPos maxPos;

		private ValidationResult(boolean success, String message, List<BlockPos> interiorPositions, List<BlockPos> ceilingPositions, BlockPos minPos, BlockPos maxPos)
		{
			this.success = success;
			this.message = message;
			this.interiorPositions = interiorPositions;
			this.ceilingPositions = ceilingPositions;
			this.minPos = minPos;
			this.maxPos = maxPos;
		}

		private static ValidationResult success(List<BlockPos> interiorPositions, List<BlockPos> ceilingPositions, BlockPos minPos, BlockPos maxPos)
		{
			return new ValidationResult(true, "", interiorPositions, ceilingPositions, minPos, maxPos);
		}

		private static ValidationResult failure(String message)
		{
			return new ValidationResult(false, message, List.of(), List.of(), null, null);
		}
	}

	private static class TraversalState
	{
		private final List<BlockPos> interiorPositions = new ArrayList<>();
		private final List<BlockPos> ceilingPositions = new ArrayList<>();
		private final Set<BlockPos> visited = new HashSet<>();
		private BlockPos minPos;
		private BlockPos maxPos;
	}
}
