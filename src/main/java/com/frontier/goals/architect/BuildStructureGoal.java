package com.frontier.goals.architect;

import java.util.EnumSet;

import com.frontier.Frontier;
import com.frontier.entities.settler.ArchitectEntity;
import com.frontier.settlements.SettlementManager;
import com.frontier.structures.Structure;

import net.minecraft.block.BlockState;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

public class BuildStructureGoal extends Goal
{
	private static final double WORK_DISTANCE_SQUARED = 64.0D;
	private static final int REPATH_COOLDOWN_TICKS = 20;

	private final ArchitectEntity architect;
	private final double speed;

	private BlockPos currentTargetPos;
	private int repathCooldown;

	public BuildStructureGoal(ArchitectEntity architect, double speed)
	{
		this.architect = architect;
		this.speed = speed;
		this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
	}

	@Override
	public boolean canStart()
	{
		return architect.getState() == ArchitectState.BUILD_STRUCTURE && architect.getAssignedStructure() != null;
	}

	@Override
	public void start()
	{
		currentTargetPos = null;
		repathCooldown = 0;
		if (!(architect.getWorld() instanceof ServerWorld world))
			return;

		Structure structure = architect.getAssignedStructure();
		if (structure == null)
			return;

		if (!architect.hasRequiredMaterials(world, structure))
		{
			architect.clearDisplayedWorkBlock();
			architect.updateAssignedWorkStateFromResources(world, structure);
			return;
		}

		ensureConstructionStarted();
	}

	@Override
	public boolean shouldContinue()
	{
		if (architect.getState() != ArchitectState.BUILD_STRUCTURE)
			return false;

		Structure structure = architect.getAssignedStructure();
		if (structure == null)
			return false;

		if (structure.isConstructed())
		{
			finishAssignedBuild();
			return false;
		}

		return true;
	}

	@Override
	public void tick()
	{
		if (!(architect.getWorld() instanceof ServerWorld world))
			return;

		Structure structure = architect.getAssignedStructure();
		if (structure == null)
		{
			architect.clearDisplayedWorkBlock();
			abandonCurrentBuild();
			return;
		}

		if (structure.isConstructed())
		{
			architect.clearDisplayedWorkBlock();
			finishAssignedBuild();
			return;
		}

		if (!structure.isConstructing())
		{
			ensureConstructionStarted();
			if (architect.getState() != ArchitectState.BUILD_STRUCTURE)
				return;
		}

		BlockPos nextWorkPos = structure.getConstructionManager().getNextWorkPos();
		if (nextWorkPos == null)
		{
			architect.clearDisplayedWorkBlock();
			structure.getConstructionManager().processTick(world);
			if (structure.isConstructed())
				finishAssignedBuild();
			else if (!structure.isConstructing())
				abandonCurrentBuild();
			return;
		}

		currentTargetPos = nextWorkPos;
		architect.getLookControl().lookAt(nextWorkPos.getX() + 0.5D, nextWorkPos.getY() + 0.5D, nextWorkPos.getZ() + 0.5D);

		BlockState nextPlacementState = structure.getConstructionManager().getNextPlacementState(world);
		if (nextPlacementState != null)
			architect.setDisplayedWorkBlock(nextPlacementState);
		else
			architect.clearDisplayedWorkBlock();

		double distanceSquared = architect.getPos().squaredDistanceTo(Vec3d.ofCenter(nextWorkPos));
		if (distanceSquared > WORK_DISTANCE_SQUARED)
		{
			moveCloser(nextWorkPos);
			return;
		}

		architect.getNavigation().stop();
		boolean consumedMaterialThisTick = false;
		boolean shouldSwingHand = structure.getConstructionManager().willClearNonAirBlockThisTick(world);

		if (structure.getConstructionManager().willPlaceNonAirBlockThisTick())
		{
			shouldSwingHand = true;
			BlockPos nextPlacementPos = structure.getConstructionManager().getNextPlacementPos();
			nextPlacementState = structure.getConstructionManager().getNextPlacementState(world);
			if (nextPlacementPos != null && nextPlacementState != null && structure.getConstructionManager().needsMaterialForPlacement(world, nextPlacementPos, nextPlacementState) && !architect.consumeMaterialForBlock(nextPlacementState))
			{
				architect.clearDisplayedWorkBlock();
				architect.updateAssignedWorkStateFromResources(world, structure);
				return;
			}

			if (nextPlacementPos != null && nextPlacementState != null && structure.getConstructionManager().needsMaterialForPlacement(world, nextPlacementPos, nextPlacementState))
				consumedMaterialThisTick = true;

			if (nextPlacementPos != null && nextPlacementState != null)
				architect.playBlockPlaceSound(world, nextPlacementPos, nextPlacementState);
		}

		if (shouldSwingHand)
			architect.triggerWorkSwing();

		structure.getConstructionManager().processTick(world);

		if (consumedMaterialThisTick)
			SettlementManager.requestDeferredSave(world.getServer());

		if (structure.isConstructed())
		{
			SettlementManager.requestDeferredSave(world.getServer(), 100);
			finishAssignedBuild();
		}
	}

	@Override
	public void stop()
	{
		architect.getNavigation().stop();
		architect.clearDisplayedWorkBlock();
		currentTargetPos = null;
		repathCooldown = 0;
	}

	private void ensureConstructionStarted()
	{
		if (!(architect.getWorld() instanceof ServerWorld world))
			return;

		Structure structure = architect.getAssignedStructure();
		if (structure == null || structure.isConstructed() || structure.isConstructing())
			return;

		structure.constructStructure(world);
		SettlementManager.saveSettlements(world.getServer());

		if (!structure.canConstruct())
			handleConstructionFailure(world, structure);
	}

	private void moveCloser(BlockPos targetPos)
	{
		if (repathCooldown > 0 && targetPos.equals(currentTargetPos) && !architect.getNavigation().isIdle())
		{
			repathCooldown--;
			return;
		}

		repathCooldown = REPATH_COOLDOWN_TICKS;
		currentTargetPos = targetPos.toImmutable();
		architect.getNavigation().startMovingTo(targetPos.getX() + 0.5D, targetPos.getY(), targetPos.getZ() + 0.5D, speed);
	}

	private void finishAssignedBuild()
	{
		architect.clearAssignedStructure();
		architect.getNavigation().stop();
		architect.setState(architect.hasConstructedTownHall() ? ArchitectState.GOING_TO_TOWNHALL : ArchitectState.IDLE);
	}

	private void abandonCurrentBuild()
	{
		architect.clearAssignedStructure();
		architect.getNavigation().stop();
		architect.setState(architect.hasConstructedTownHall() ? ArchitectState.GOING_TO_TOWNHALL : ArchitectState.IDLE);
	}

	private void handleConstructionFailure(ServerWorld world, Structure structure)
	{
		ServerPlayerEntity leader = world.getServer().getPlayerManager().getPlayer(structure.getLeader());
		if (leader != null)
			Frontier.sendMessage(leader, "Your architect could not begin building " + structure.getName() + " at " + structure.getPosition().toShortString() + ".", Formatting.RED);

		abandonCurrentBuild();
		SettlementManager.saveSettlements(world.getServer());
	}
}
