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

public class UpgradeStructureGoal extends Goal
{
	private static final double WORK_DISTANCE_SQUARED = 64.0D;
	private static final int REPATH_COOLDOWN_TICKS = 20;

	private final ArchitectEntity architect;
	private final double speed;

	private BlockPos currentTargetPos;
	private int repathCooldown;

	public UpgradeStructureGoal(ArchitectEntity architect, double speed)
	{
		this.architect = architect;
		this.speed = speed;
		this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
	}

	@Override
	public boolean canStart()
	{
		return architect.getState() == ArchitectState.UPGRADE_STRUCTURE && architect.isUpgradeAssignment(architect.getAssignedStructure()) && architect.getWorld() instanceof ServerWorld;
	}

	@Override
	public void start()
	{
		currentTargetPos = null;
		repathCooldown = 0;
		if (!(architect.getWorld() instanceof ServerWorld world))
			return;

		Structure structure = architect.getAssignedStructure();
		if (!architect.isUpgradeAssignment(structure))
		{
			finishUpgrade();
			return;
		}

		if (structure.getUpgradeManager().getNextUpgradePos() == null)
			structure.getUpgradeManager().startArchitectUpgrade(world);

		if (!architect.hasRequiredMaterials(world, structure))
			architect.updateAssignedWorkStateFromResources(world, structure);
	}

	@Override
	public boolean shouldContinue()
	{
		if (architect.getState() != ArchitectState.UPGRADE_STRUCTURE)
			return false;

		Structure structure = architect.getAssignedStructure();
		if (!architect.isUpgradeAssignment(structure))
		{
			finishUpgrade();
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
		if (!architect.isUpgradeAssignment(structure))
		{
			finishUpgrade();
			return;
		}

		if (!architect.hasRequiredMaterials(world, structure))
		{
			architect.clearDisplayedWorkBlock();
			architect.updateAssignedWorkStateFromResources(world, structure);
			return;
		}

		BlockPos nextUpgradePos = structure.getUpgradeManager().getNextUpgradePos();
		if (nextUpgradePos == null)
		{
			structure.getUpgradeManager().startArchitectUpgrade(world);
			nextUpgradePos = structure.getUpgradeManager().getNextUpgradePos();
			if (nextUpgradePos == null)
			{
				finishUpgrade();
				return;
			}
		}

		currentTargetPos = nextUpgradePos;
		architect.getLookControl().lookAt(nextUpgradePos.getX() + 0.5D, nextUpgradePos.getY() + 0.5D, nextUpgradePos.getZ() + 0.5D);

		double distanceSquared = architect.getPos().squaredDistanceTo(Vec3d.ofCenter(nextUpgradePos));
		if (distanceSquared > WORK_DISTANCE_SQUARED)
		{
			moveCloser(nextUpgradePos);
			return;
		}

		architect.getNavigation().stop();
		BlockState nextUpgradeState = structure.getUpgradeManager().getNextUpgradeState(world);
		if (nextUpgradeState != null && !nextUpgradeState.isAir())
			architect.setDisplayedWorkBlock(nextUpgradeState);
		else
			architect.clearDisplayedWorkBlock();

		boolean upgradeBlockThisTick = structure.getUpgradeManager().willUpgradeBlockThisTick();
		if (upgradeBlockThisTick)
		{
			if (nextUpgradeState != null && !nextUpgradeState.isAir() && !architect.consumeMaterialForBlock(nextUpgradeState))
			{
				architect.clearDisplayedWorkBlock();
				architect.updateAssignedWorkStateFromResources(world, structure);
				return;
			}

			architect.triggerWorkSwing();
			if (nextUpgradeState != null && !nextUpgradeState.isAir())
				architect.playBlockPlaceSound(world, nextUpgradePos, nextUpgradeState);
		}

		structure.getUpgradeManager().processTick(world);

		if (!structure.isUpgrading())
		{
			SettlementManager.saveSettlements(world.getServer());
			finishUpgrade();
		}
		else if (upgradeBlockThisTick)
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

	private void finishUpgrade()
	{
		architect.clearDisplayedWorkBlock();
		architect.clearAssignedStructure();
		architect.getNavigation().stop();
		architect.setState(architect.hasConstructedTownHall() ? ArchitectState.GOING_TO_TOWNHALL : ArchitectState.IDLE);
	}
}
