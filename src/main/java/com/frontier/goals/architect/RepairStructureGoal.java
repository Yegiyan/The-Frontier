package com.frontier.goals.architect;

import java.util.EnumSet;

import com.frontier.entities.settler.ArchitectEntity;
import com.frontier.settlements.SettlementManager;
import com.frontier.structures.Structure;

import net.minecraft.block.BlockState;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

public class RepairStructureGoal extends Goal
{
	private static final double WORK_DISTANCE_SQUARED = 64.0D;
	private static final int REPATH_COOLDOWN_TICKS = 20;

	private final ArchitectEntity architect;
	private final double speed;

	private BlockPos currentTargetPos;
	private int repathCooldown;

	public RepairStructureGoal(ArchitectEntity architect, double speed)
	{
		this.architect = architect;
		this.speed = speed;
		this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
	}

	@Override
	public boolean canStart()
	{
		return architect.getState() == ArchitectState.REPAIR_STRUCTURE && architect.isRepairAssignment(architect.getAssignedStructure()) && architect.getWorld() instanceof ServerWorld;
	}

	@Override
	public void start()
	{
		currentTargetPos = null;
		repathCooldown = 0;
		if (!(architect.getWorld() instanceof ServerWorld world))
			return;

		Structure structure = architect.getAssignedStructure();
		if (!architect.isRepairAssignment(structure))
		{
			finishRepair();
			return;
		}

		structure.getRepairManager().startArchitectRepair(world);
		if (!architect.hasRequiredMaterials(world, structure))
			architect.updateAssignedWorkStateFromResources(world, structure);
	}

	@Override
	public boolean shouldContinue()
	{
		if (architect.getState() != ArchitectState.REPAIR_STRUCTURE)
			return false;

		Structure structure = architect.getAssignedStructure();
		if (!architect.isRepairAssignment(structure))
		{
			finishRepair();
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
		if (!architect.isRepairAssignment(structure))
		{
			finishRepair();
			return;
		}

		if (!architect.hasRequiredMaterials(world, structure))
		{
			architect.clearDisplayedWorkBlock();
			architect.updateAssignedWorkStateFromResources(world, structure);
			return;
		}

		BlockPos nextRepairPos = structure.getRepairManager().getNextRepairPos();
		if (nextRepairPos == null)
		{
			structure.getRepairManager().startArchitectRepair(world);
			nextRepairPos = structure.getRepairManager().getNextRepairPos();
			if (nextRepairPos == null)
			{
				finishRepair();
				return;
			}
		}

		currentTargetPos = nextRepairPos;
		architect.getLookControl().lookAt(nextRepairPos.getX() + 0.5D, nextRepairPos.getY() + 0.5D, nextRepairPos.getZ() + 0.5D);

		double distanceSquared = architect.getPos().squaredDistanceTo(Vec3d.ofCenter(nextRepairPos));
		if (distanceSquared > WORK_DISTANCE_SQUARED)
		{
			moveCloser(nextRepairPos);
			return;
		}

		architect.getNavigation().stop();
		BlockState nextRepairState = structure.getRepairManager().getNextRepairState(world);
		architect.setDisplayedWorkBlock(nextRepairState);
		boolean repairedBlockThisTick = structure.getRepairManager().willRepairBlockThisTick();

		if (repairedBlockThisTick)
		{
			if (nextRepairState != null && !architect.consumeMaterialForBlock(nextRepairState))
			{
				architect.clearDisplayedWorkBlock();
				architect.updateAssignedWorkStateFromResources(world, structure);
				return;
			}

			architect.triggerWorkSwing();
			architect.playBlockPlaceSound(world, nextRepairPos, nextRepairState);
		}

		structure.getRepairManager().processTick(world);

		if (!structure.requiresRepair())
		{
			SettlementManager.saveSettlements(world.getServer());
			finishRepair();
		}
		else if (repairedBlockThisTick)
			SettlementManager.saveSettlements(world.getServer());
	}

	@Override
	public void stop()
	{
		architect.getNavigation().stop();
		architect.clearDisplayedWorkBlock();
		currentTargetPos = null;
		repathCooldown = 0;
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

	private void finishRepair()
	{
		architect.clearDisplayedWorkBlock();
		architect.clearAssignedStructure();
		architect.getNavigation().stop();
		architect.setState(architect.hasConstructedTownHall() ? ArchitectState.GOING_TO_TOWNHALL : ArchitectState.IDLE);
	}
}
