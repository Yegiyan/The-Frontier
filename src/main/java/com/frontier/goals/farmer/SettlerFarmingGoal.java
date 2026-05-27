package com.frontier.goals.farmer;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.frontier.entities.settler.FarmerEntity;
import com.frontier.settlements.FarmPlot;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.block.PlantBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

public class SettlerFarmingGoal extends Goal
{
	private static final double WORK_DISTANCE_SQUARED = 4.0D;
	private static final int REPATH_COOLDOWN_TICKS = 20;
	private static final int WORK_COOLDOWN_TICKS = 20;
	private static final int TILL_ATTEMPT_INTERVAL_TICKS = 40;
	private static final int HOE_EQUIP_LINGER_TICKS = 100;
	private static final float TILL_CHANCE = 0.1F;
	private static final Direction[] CARDINAL_DIRECTIONS = new Direction[]
	{
		Direction.NORTH,
		Direction.SOUTH,
		Direction.EAST,
		Direction.WEST
	};

	private final FarmerEntity farmer;
	private final double speed;
	private FarmingMode mode = FarmingMode.PLANTING_SEEDS;
	private BlockPos targetCropPos;
	private int seedSlot = -1;
	private int repathCooldown;
	private int nextWorkAge;
	private int nextTillAttemptAge;

	public SettlerFarmingGoal(FarmerEntity farmer, double speed)
	{
		this.farmer = farmer;
		this.speed = speed;
		this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
	}

	@Override
	public boolean canStart()
	{
		if (!canFarm())
			return false;

		mode = chooseMode();
		return refreshTargetForMode();
	}

	@Override
	public void start()
	{
		if (mode == FarmingMode.HARVESTING_CROPS)
			farmer.setState(FarmerState.HARVEST_CROPS);
		else if (mode == FarmingMode.PLANTING_SEEDS)
			farmer.setState(FarmerState.PLANT_CROPS);
		else if (mode == FarmingMode.TILLING_LAND)
			farmer.setState(FarmerState.TILL_SOIL);

		repathCooldown = 0;
		nextWorkAge = farmer.age;
	}

	@Override
	public boolean shouldContinue()
	{
		if (!canFarm())
			return false;

		if (mode == FarmingMode.TILLING_LAND)
			return hasUsableTillingTarget();

		return hasUsableTargetForMode() || refreshTargetForMode();
	}

	@Override
	public void tick()
	{
		if (!(farmer.getWorld() instanceof ServerWorld world))
			return;

		if (mode == FarmingMode.HARVESTING_CROPS)
			tickHarvesting(world);
		else if (mode == FarmingMode.PLANTING_SEEDS)
			tickPlanting(world);
		else if (mode == FarmingMode.TILLING_LAND)
			tickTilling(world);
	}

	@Override
	public void stop()
	{
		farmer.getNavigation().stop();
		targetCropPos = null;
		seedSlot = -1;
		repathCooldown = 0;
	}

	private boolean canFarm()
	{
		return farmer.shouldWorkAtFarmPlot()
			&& farmer.isWithinAssignedFarmPlotRange()
			&& farmer.getWorld() instanceof ServerWorld;
	}

	private FarmingMode chooseMode()
	{
		if (farmer.getWorld() instanceof ServerWorld world)
		{
			if (findHarvestingTarget(world) != null)
				return FarmingMode.HARVESTING_CROPS;

			int plantableSeedSlot = findPlantableSeedSlot(world);
			if (plantableSeedSlot >= 0 && findPlantingTarget(world, getCropBlockFromSeedSlot(plantableSeedSlot)) != null)
				return FarmingMode.PLANTING_SEEDS;

			if (shouldAttemptTilling(world) && findTillingTarget(world) != null)
				return FarmingMode.TILLING_LAND;
		}

		return FarmingMode.PLANTING_SEEDS;
	}

	private boolean refreshTargetForMode()
	{
		if (mode == FarmingMode.HARVESTING_CROPS)
			return refreshHarvestingTarget();
		if (mode == FarmingMode.PLANTING_SEEDS)
			return refreshPlantingTarget();
		if (mode == FarmingMode.TILLING_LAND)
			return refreshTillingTarget();

		return false;
	}

	private boolean hasUsableTargetForMode()
	{
		if (mode == FarmingMode.HARVESTING_CROPS)
			return hasUsableHarvestTarget();
		if (mode == FarmingMode.PLANTING_SEEDS)
			return hasUsablePlantingTarget();
		if (mode == FarmingMode.TILLING_LAND)
			return hasUsableTillingTarget();

		return false;
	}

	private void tickHarvesting(ServerWorld world)
	{
		if (!hasUsableHarvestTarget() && !refreshHarvestingTarget())
			return;

		farmer.getLookControl().lookAt(targetCropPos.getX() + 0.5D, targetCropPos.getY() + 0.5D, targetCropPos.getZ() + 0.5D);
		if (farmer.getPos().squaredDistanceTo(Vec3d.ofCenter(targetCropPos)) > WORK_DISTANCE_SQUARED)
		{
			moveCloser(targetCropPos);
			return;
		}

		farmer.getNavigation().stop();
		if (farmer.age < nextWorkAge)
			return;

		if (harvestCrop(world))
			nextWorkAge = farmer.age + WORK_COOLDOWN_TICKS;
		else
			refreshHarvestingTarget();
	}

	private void tickPlanting(ServerWorld world)
	{
		if (!hasUsablePlantingTarget() && !refreshPlantingTarget())
			return;

		farmer.getLookControl().lookAt(targetCropPos.getX() + 0.5D, targetCropPos.getY() + 0.5D, targetCropPos.getZ() + 0.5D);
		if (farmer.getPos().squaredDistanceTo(Vec3d.ofCenter(targetCropPos)) > WORK_DISTANCE_SQUARED)
		{
			moveCloser(targetCropPos);
			return;
		}

		farmer.getNavigation().stop();
		if (farmer.age < nextWorkAge)
			return;

		if (plantSeed(world))
			nextWorkAge = farmer.age + WORK_COOLDOWN_TICKS;
		else
			refreshPlantingTarget();
	}

	private void tickTilling(ServerWorld world)
	{
		if (!hasUsableTillingTarget() && !refreshTillingTarget())
			return;

		farmer.getLookControl().lookAt(targetCropPos.getX() + 0.5D, targetCropPos.getY() + 0.5D, targetCropPos.getZ() + 0.5D);
		if (farmer.getPos().squaredDistanceTo(Vec3d.ofCenter(targetCropPos)) > WORK_DISTANCE_SQUARED)
		{
			moveCloser(targetCropPos);
			return;
		}

		farmer.getNavigation().stop();
		if (farmer.age < nextWorkAge)
			return;

		if (tillDirt(world))
			nextWorkAge = farmer.age + WORK_COOLDOWN_TICKS;
		else
			refreshTillingTarget();
	}

	private boolean refreshHarvestingTarget()
	{
		if (!(farmer.getWorld() instanceof ServerWorld world))
			return false;

		seedSlot = -1;
		targetCropPos = findHarvestingTarget(world);
		return targetCropPos != null;
	}

	private boolean refreshPlantingTarget()
	{
		if (!(farmer.getWorld() instanceof ServerWorld world))
			return false;

		seedSlot = findPlantableSeedSlot(world);
		if (seedSlot < 0)
		{
			targetCropPos = null;
			return false;
		}

		targetCropPos = findPlantingTarget(world, getCropBlockFromSeedSlot(seedSlot));
		return targetCropPos != null;
	}

	private boolean refreshTillingTarget()
	{
		if (!(farmer.getWorld() instanceof ServerWorld world))
			return false;

		seedSlot = -1;
		targetCropPos = findTillingTarget(world);
		return targetCropPos != null;
	}

	private boolean hasUsableHarvestTarget()
	{
		if (!(farmer.getWorld() instanceof ServerWorld world) || targetCropPos == null)
			return false;

		return isAssignedFarmland(targetCropPos.down()) && isMatureCrop(world, targetCropPos);
	}

	private boolean hasUsablePlantingTarget()
	{
		if (!(farmer.getWorld() instanceof ServerWorld world) || seedSlot < 0 || targetCropPos == null)
			return false;

		ItemStack stack = farmer.getInventory().getStack(seedSlot);
		if (!isPlantableSeed(stack, world, targetCropPos))
			return false;

		BlockPos farmlandPos = targetCropPos.down();
		return isAssignedFarmland(farmlandPos)
			&& isEmptyFarmlandCropPos(world, farmlandPos)
			&& isAllowedPlantingPosition(world, farmlandPos);
	}

	private boolean hasUsableTillingTarget()
	{
		if (!(farmer.getWorld() instanceof ServerWorld world) || targetCropPos == null)
			return false;

		return isTillableDirt(world, targetCropPos) && isAdjacentToConnectedFarmland(world, targetCropPos);
	}

	private boolean harvestCrop(ServerWorld world)
	{
		if (targetCropPos == null || !isMatureCrop(world, targetCropPos))
			return false;

		BlockState cropState = world.getBlockState(targetCropPos);
		BlockEntity blockEntity = world.getBlockEntity(targetCropPos);
		List<ItemStack> drops = Block.getDroppedStacks(cropState, world, targetCropPos, blockEntity, farmer, farmer.getBestUsableHoeStack());
		if (!world.breakBlock(targetCropPos, false, farmer, World.MAX_UPDATE_DEPTH))
			return false;

		for (ItemStack drop : drops)
		{
			ItemStack remainder = farmer.getInventory().addStack(drop.copy());
			if (!remainder.isEmpty())
				Block.dropStack(world, targetCropPos, remainder);
		}

		farmer.triggerWorkSwing();
		playBreakSound(world, targetCropPos, cropState);
		farmer.syncInventory();
		farmer.markDirty();
		targetCropPos = null;
		return true;
	}

	private boolean plantSeed(ServerWorld world)
	{
		if (seedSlot < 0 || targetCropPos == null)
			return false;

		ItemStack stack = farmer.getInventory().getStack(seedSlot);
		if (!isPlantableSeed(stack, world, targetCropPos))
			return false;

		Block block = ((BlockItem) stack.getItem()).getBlock();
		BlockState cropState = block.getDefaultState();
		if (!world.setBlockState(targetCropPos, cropState))
			return false;

		stack.decrement(1);
		if (stack.isEmpty())
			farmer.getInventory().setStack(seedSlot, ItemStack.EMPTY);

		farmer.triggerWorkSwing();
		playPlantSound(world, targetCropPos, cropState);
		farmer.syncInventory();
		farmer.markDirty();
		targetCropPos = null;
		seedSlot = -1;
		return true;
	}

	private boolean tillDirt(ServerWorld world)
	{
		if (targetCropPos == null || !hasUsableTillingTarget())
			return false;

		ItemStack hoeStack = farmer.getBestUsableHoeStack();
		if (hoeStack.isEmpty() || !hoeStack.isDamageable())
			return false;

		farmer.equipFarmingHoe(hoeStack, HOE_EQUIP_LINGER_TICKS);
		if (!world.setBlockState(targetCropPos, Blocks.FARMLAND.getDefaultState()))
			return false;

		hoeStack.damage(1, farmer, brokenFarmer -> brokenFarmer.sendEquipmentBreakStatus(EquipmentSlot.MAINHAND));
		if (!hoeStack.isEmpty())
			farmer.equipFarmingHoe(hoeStack, HOE_EQUIP_LINGER_TICKS);
		else
			farmer.clearFarmingHoeEquipment();

		farmer.triggerWorkSwing();
		playTillSound(world, targetCropPos);
		farmer.syncInventory();
		farmer.markDirty();
		targetCropPos = null;
		return true;
	}

	private int findPlantableSeedSlot(ServerWorld world)
	{
		BlockPos sampleCropPos = findSampleEmptyFarmlandCropPos(world);
		if (sampleCropPos == null)
			return -1;

		for (int slot = 0; slot < farmer.getInventory().size(); slot++)
		{
			ItemStack stack = farmer.getInventory().getStack(slot);
			if (isPlantableSeed(stack, world, sampleCropPos))
				return slot;
		}

		return -1;
	}

	private Block getCropBlockFromSeedSlot(int slot)
	{
		ItemStack stack = farmer.getInventory().getStack(slot);
		if (!(stack.getItem() instanceof BlockItem blockItem))
			return null;

		return blockItem.getBlock();
	}

	private boolean shouldAttemptTilling(ServerWorld world)
	{
		if (farmer.age < nextTillAttemptAge)
			return false;

		nextTillAttemptAge = farmer.age + TILL_ATTEMPT_INTERVAL_TICKS;
		return world.getRandom().nextFloat() < TILL_CHANCE;
	}

	private BlockPos findPlantingTarget(ServerWorld world, Block cropBlock)
	{
		if (cropBlock == null)
			return null;

		Set<BlockPos> plantedCrops = findPlantedCropPositions(world);
		if (plantedCrops.isEmpty())
			return findStarterPlantingTarget(world, cropBlock);

		return findAdjacentPlantingTarget(world, cropBlock, plantedCrops);
	}

	private BlockPos findStarterPlantingTarget(ServerWorld world, Block cropBlock)
	{
		for (FarmPlot plot : farmer.getAssignedFarmPlots())
			for (BlockPos farmlandPos : plot.getFarmlandBlocks())
				if (canPlantCropAt(world, cropBlock, farmlandPos.up()))
					return farmlandPos.up();

		return null;
	}

	private BlockPos findAdjacentPlantingTarget(ServerWorld world, Block cropBlock, Set<BlockPos> plantedCrops)
	{
		Set<BlockPos> assignedFarmland = getAssignedFarmlandPositions();

		for (BlockPos plantedCropPos : plantedCrops)
		{
			for (Direction direction : CARDINAL_DIRECTIONS)
			{
				BlockPos candidateFarmlandPos = plantedCropPos.down().offset(direction);
				if (!assignedFarmland.contains(candidateFarmlandPos))
					continue;

				BlockPos candidateCropPos = candidateFarmlandPos.up();
				if (canPlantCropAt(world, cropBlock, candidateCropPos))
					return candidateCropPos;
			}
		}

		return null;
	}

	private Set<BlockPos> findPlantedCropPositions(ServerWorld world)
	{
		Set<BlockPos> crops = new HashSet<>();
		for (FarmPlot plot : farmer.getAssignedFarmPlots())
			for (BlockPos farmlandPos : plot.getFarmlandBlocks())
			{
				BlockPos cropPos = farmlandPos.up();
				if (isPlantedCrop(world, cropPos))
					crops.add(cropPos);
			}

		return crops;
	}

	private BlockPos findHarvestingTarget(ServerWorld world)
	{
		BlockPos nearestTarget = null;
		double nearestDistance = Double.MAX_VALUE;

		for (FarmPlot plot : farmer.getAssignedFarmPlots())
			for (BlockPos farmlandPos : plot.getFarmlandBlocks())
			{
				BlockPos cropPos = farmlandPos.up();
				if (!isMatureCrop(world, cropPos))
					continue;

				double distance = farmer.getPos().squaredDistanceTo(Vec3d.ofCenter(cropPos));
				if (distance < nearestDistance)
				{
					nearestDistance = distance;
					nearestTarget = cropPos;
				}
			}

		return nearestTarget;
	}

	private BlockPos findTillingTarget(ServerWorld world)
	{
		BlockPos nearestTarget = null;
		double nearestDistance = Double.MAX_VALUE;
		Set<BlockPos> connectedFarmland = getConnectedFarmlandPositions(world);
		Set<BlockPos> checkedDirt = new HashSet<>();

		for (BlockPos farmlandPos : connectedFarmland)
		{
			for (Direction direction : CARDINAL_DIRECTIONS)
			{
				BlockPos dirtPos = farmlandPos.offset(direction);
				if (!checkedDirt.add(dirtPos) || !isTillableDirt(world, dirtPos))
					continue;

				double distance = farmer.getPos().squaredDistanceTo(Vec3d.ofCenter(dirtPos));
				if (distance < nearestDistance)
				{
					nearestDistance = distance;
					nearestTarget = dirtPos;
				}
			}
		}

		return nearestTarget;
	}

	private boolean isAllowedPlantingPosition(ServerWorld world, BlockPos farmlandPos)
	{
		Set<BlockPos> plantedCrops = findPlantedCropPositions(world);
		if (plantedCrops.isEmpty())
			return true;

		for (Direction direction : CARDINAL_DIRECTIONS)
			if (plantedCrops.contains(farmlandPos.up().offset(direction)))
				return true;

		return false;
	}

	private boolean isAssignedFarmland(BlockPos farmlandPos)
	{
		for (FarmPlot plot : farmer.getAssignedFarmPlots())
			if (plot.getFarmlandBlocks().contains(farmlandPos))
				return true;

		return false;
	}

	private Set<BlockPos> getAssignedFarmlandPositions()
	{
		Set<BlockPos> positions = new HashSet<>();
		for (FarmPlot plot : farmer.getAssignedFarmPlots())
			positions.addAll(plot.getFarmlandBlocks());
		return positions;
	}

	private Set<BlockPos> getConnectedFarmlandPositions(ServerWorld world)
	{
		Set<BlockPos> connectedFarmland = new HashSet<>();
		Set<BlockPos> frontier = new HashSet<>();

		for (FarmPlot plot : farmer.getAssignedFarmPlots())
			for (BlockPos farmlandPos : plot.getFarmlandBlocks())
				if (world.getBlockState(farmlandPos).isOf(Blocks.FARMLAND) && connectedFarmland.add(farmlandPos))
					frontier.add(farmlandPos);

		while (!frontier.isEmpty())
		{
			Set<BlockPos> nextFrontier = new HashSet<>();
			for (BlockPos farmlandPos : frontier)
			{
				for (Direction direction : CARDINAL_DIRECTIONS)
				{
					BlockPos neighbor = farmlandPos.offset(direction);
					if (world.getBlockState(neighbor).isOf(Blocks.FARMLAND) && connectedFarmland.add(neighbor))
						nextFrontier.add(neighbor);
				}
			}

			frontier = nextFrontier;
		}

		return connectedFarmland;
	}

	private BlockPos findSampleEmptyFarmlandCropPos(ServerWorld world)
	{
		for (FarmPlot plot : farmer.getAssignedFarmPlots())
			for (BlockPos farmlandPos : plot.getFarmlandBlocks())
				if (isEmptyFarmlandCropPos(world, farmlandPos))
					return farmlandPos.up();

		return null;
	}

	private boolean canPlantCropAt(ServerWorld world, Block cropBlock, BlockPos cropPos)
	{
		if (!(cropBlock instanceof PlantBlock))
			return false;

		return isEmptyFarmlandCropPos(world, cropPos.down())
			&& cropBlock.getDefaultState().canPlaceAt(world, cropPos);
	}

	private boolean isPlantableSeed(ItemStack stack, ServerWorld world, BlockPos cropPos)
	{
		if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem blockItem))
			return false;

		return canPlantCropAt(world, blockItem.getBlock(), cropPos);
	}

	private boolean isMatureCrop(ServerWorld world, BlockPos cropPos)
	{
		BlockState state = world.getBlockState(cropPos);
		if (!(state.getBlock() instanceof CropBlock cropBlock))
			return false;

		return world.getBlockState(cropPos.down()).isOf(Blocks.FARMLAND)
			&& cropBlock.isMature(state);
	}

	private boolean isPlantedCrop(ServerWorld world, BlockPos cropPos)
	{
		BlockState state = world.getBlockState(cropPos);
		return state.getBlock() instanceof PlantBlock
			&& world.getBlockState(cropPos.down()).isOf(Blocks.FARMLAND)
			&& state.canPlaceAt(world, cropPos);
	}

	private boolean isEmptyFarmlandCropPos(ServerWorld world, BlockPos farmlandPos)
	{
		return world.getBlockState(farmlandPos).isOf(Blocks.FARMLAND)
			&& world.getBlockState(farmlandPos.up()).isAir();
	}

	private boolean isAdjacentToConnectedFarmland(ServerWorld world, BlockPos dirtPos)
	{
		Set<BlockPos> connectedFarmland = getConnectedFarmlandPositions(world);
		for (Direction direction : CARDINAL_DIRECTIONS)
			if (connectedFarmland.contains(dirtPos.offset(direction)))
				return true;

		return false;
	}

	private boolean isTillableDirt(ServerWorld world, BlockPos pos)
	{
		BlockState state = world.getBlockState(pos);
		return (state.isOf(Blocks.DIRT) || state.isOf(Blocks.GRASS_BLOCK))
			&& world.getBlockState(pos.up()).isAir();
	}

	private void moveCloser(BlockPos cropPos)
	{
		if (repathCooldown > 0 && !farmer.getNavigation().isIdle())
		{
			repathCooldown--;
			return;
		}

		repathCooldown = REPATH_COOLDOWN_TICKS;
		BlockPos navigationTarget = mode == FarmingMode.HARVESTING_CROPS ? cropPos : findNonFarmlandStandingTarget(cropPos);
		if (navigationTarget == null)
			return;

		farmer.getNavigation().startMovingTo(navigationTarget.getX() + 0.5D, navigationTarget.getY(), navigationTarget.getZ() + 0.5D, speed);
	}

	private BlockPos findNonFarmlandStandingTarget(BlockPos workPos)
	{
		if (!(farmer.getWorld() instanceof ServerWorld world) || workPos == null)
			return null;

		BlockPos feetLevelWorkPos = mode == FarmingMode.TILLING_LAND ? workPos.up() : workPos;
		BlockPos nearestStandingPos = null;
		double nearestDistance = Double.MAX_VALUE;

		for (Direction direction : CARDINAL_DIRECTIONS)
		{
			BlockPos standingPos = feetLevelWorkPos.offset(direction);
			if (!isSafeNonFarmlandStandingPos(world, standingPos))
				continue;

			double distance = farmer.getPos().squaredDistanceTo(Vec3d.ofCenter(standingPos));
			if (distance < nearestDistance)
			{
				nearestDistance = distance;
				nearestStandingPos = standingPos;
			}
		}

		return nearestStandingPos;
	}

	private boolean isSafeNonFarmlandStandingPos(ServerWorld world, BlockPos standingPos)
	{
		BlockPos floorPos = standingPos.down();
		BlockState floorState = world.getBlockState(floorPos);
		BlockState feetState = world.getBlockState(standingPos);
		BlockState headState = world.getBlockState(standingPos.up());

		return !floorState.isOf(Blocks.FARMLAND)
			&& floorState.isSolidBlock(world, floorPos)
			&& feetState.getCollisionShape(world, standingPos).isEmpty()
			&& headState.getCollisionShape(world, standingPos.up()).isEmpty();
	}

	private void playPlantSound(ServerWorld world, BlockPos cropPos, BlockState cropState)
	{
		BlockSoundGroup soundGroup = cropState.getSoundGroup();
		world.playSound(null, cropPos, soundGroup.getPlaceSound(), SoundCategory.BLOCKS, (soundGroup.getVolume() + 1.0F) / 2.0F, soundGroup.getPitch() * 0.8F);
	}

	private void playBreakSound(ServerWorld world, BlockPos cropPos, BlockState cropState)
	{
		BlockSoundGroup soundGroup = cropState.getSoundGroup();
		world.playSound(null, cropPos, soundGroup.getBreakSound(), SoundCategory.BLOCKS, (soundGroup.getVolume() + 1.0F) / 2.0F, soundGroup.getPitch() * 0.8F);
	}

	private void playTillSound(ServerWorld world, BlockPos dirtPos)
	{
		world.playSound(null, dirtPos, SoundEvents.ITEM_HOE_TILL, SoundCategory.BLOCKS, 1.0F, 1.0F);
	}

	private enum FarmingMode
	{
		PLANTING_SEEDS,
		HARVESTING_CROPS,
		TILLING_LAND
	}
}
