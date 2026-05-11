package com.frontier.goals.architect;

import java.util.EnumSet;

import com.frontier.entities.settler.ArchitectEntity;
import com.frontier.entities.util.SettlerDoorHandler;
import com.frontier.structures.Structure;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

public class GoToBuildSiteGoal extends Goal
{
	private static final double ARRIVAL_DISTANCE_SQUARED = 9.0D;
	private static final int STUCK_TICKS_BEFORE_RECOVERY = 5;
	private static final int MAX_PATHFINDING_ATTEMPTS = 3;

	private final ArchitectEntity architect;
	private final double speed;
	private final SettlerDoorHandler doorHandler;

	private BlockPos targetPos;
	private Vec3d lastTickPosition;
	private int stuckTicks;
	private int pathfindingAttempts;

	public GoToBuildSiteGoal(ArchitectEntity architect, double speed)
	{
		this.architect = architect;
		this.speed = speed;
		this.doorHandler = new SettlerDoorHandler(architect);
		this.lastTickPosition = architect.getPos();
		this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
	}

	@Override
	public boolean canStart()
	{
		if (architect.getState() != ArchitectState.GOING_TO_BUILD_SITE)
			return false;

		if (!(architect.getWorld() instanceof ServerWorld world))
			return false;

		Structure structure = architect.getAssignedStructure();
		if (structure == null || (structure.isConstructed() && !architect.isRepairAssignment(structure) && !architect.isUpgradeAssignment(structure)))
			return false;

		if (!architect.hasRequiredMaterials(world, structure))
		{
			architect.setState(ArchitectState.GATHER_MATERIALS);
			return false;
		}

		return true;
	}

	@Override
	public void start()
	{
		this.stuckTicks = 0;
		this.pathfindingAttempts = 0;
		this.lastTickPosition = architect.getPos();
		updateTargetPos();
		navigateToTarget();
	}

	@Override
	public boolean shouldContinue()
	{
		if (architect.getState() != ArchitectState.GOING_TO_BUILD_SITE)
			return false;

		Structure structure = architect.getAssignedStructure();
		if (structure == null)
		{
			architect.clearAssignedStructure();
			architect.setState(architect.hasConstructedTownHall() ? ArchitectState.GOING_TO_TOWNHALL : ArchitectState.IDLE);
			return false;
		}

		if (structure.isConstructed() && !architect.isRepairAssignment(structure) && !architect.isUpgradeAssignment(structure))
		{
			architect.clearAssignedStructure();
			architect.setState(architect.hasConstructedTownHall() ? ArchitectState.GOING_TO_TOWNHALL : ArchitectState.IDLE);
			return false;
		}

		if (architect.getWorld() instanceof ServerWorld world && !architect.hasRequiredMaterials(world, structure))
		{
			architect.setState(ArchitectState.GATHER_MATERIALS);
			return false;
		}

		if (isAtBuildSite())
		{
			if (architect.isRepairAssignment(structure))
				architect.setState(ArchitectState.REPAIR_STRUCTURE);
			else if (architect.isUpgradeAssignment(structure))
				architect.setState(ArchitectState.UPGRADE_STRUCTURE);
			else
				architect.setState(ArchitectState.BUILD_STRUCTURE);
			return false;
		}

		return true;
	}

	@Override
	public void tick()
	{
		updateTargetPos();

		if (targetPos == null)
			return;

		Structure structure = architect.getAssignedStructure();
		if (structure != null && architect.getWorld() instanceof ServerWorld world && !architect.hasRequiredMaterials(world, structure))
		{
			architect.setState(ArchitectState.GATHER_MATERIALS);
			return;
		}

		architect.getLookControl().lookAt(targetPos.getX() + 0.5D, targetPos.getY() + 0.5D, targetPos.getZ() + 0.5D);
		doorHandler.tick(targetPos, speed);
		updateStuckTicks();

		if (stuckTicks >= STUCK_TICKS_BEFORE_RECOVERY && !isAtBuildSite())
			recoverFromStuck();

		if (architect.getNavigation().isIdle())
			navigateToTarget();

		lastTickPosition = architect.getPos();
	}

	@Override
	public void stop()
	{
		doorHandler.stop();
		architect.getNavigation().stop();
		targetPos = null;
		stuckTicks = 0;
		pathfindingAttempts = 0;
	}

	private void updateTargetPos()
	{
		Structure structure = architect.getAssignedStructure();
		if (structure == null)
		{
			targetPos = null;
			return;
		}

		targetPos = structure.getCenterGroundBlockPos();
		if (targetPos == null)
			targetPos = structure.getPosition();
	}

	private void navigateToTarget()
	{
		if (targetPos != null)
			architect.getNavigation().startMovingTo(targetPos.getX() + 0.5D, targetPos.getY(), targetPos.getZ() + 0.5D, speed);
	}

	private void updateStuckTicks()
	{
		if (architect.isMovementPausedForInteraction())
		{
			stuckTicks = 0;
			lastTickPosition = architect.getPos();
			return;
		}

		Vec3d currentPos = architect.getPos();
		if (currentPos.squaredDistanceTo(lastTickPosition) < 0.0001D)
			stuckTicks++;
		else
			stuckTicks = 0;
	}

	private void recoverFromStuck()
	{
		if (pathfindingAttempts < MAX_PATHFINDING_ATTEMPTS)
		{
			pathfindingAttempts++;
			stuckTicks = 0;
			navigateToTarget();
			return;
		}

		architect.teleportTowards(targetPos, 5.0D, 3.0D);
		stuckTicks = 0;
		pathfindingAttempts = 0;
		navigateToTarget();
	}

	private boolean isAtBuildSite()
	{
		if (targetPos == null)
			return false;

		return architect.getPos().squaredDistanceTo(Vec3d.ofCenter(targetPos)) <= ARRIVAL_DISTANCE_SQUARED;
	}
}
