package com.frontier.goals.architect;

import java.util.EnumSet;

import com.frontier.entities.settler.ArchitectEntity;
import com.frontier.entities.util.SettlerDoorHandler;
import com.frontier.settlements.SettlementManager;
import com.frontier.structures.Structure;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

public class GatherMaterialsGoal extends Goal
{
	private static final double ARRIVAL_DISTANCE_SQUARED = 9.0D;
	private static final int GATHER_COOLDOWN_TICKS = 20;

	private final ArchitectEntity architect;
	private final double speed;
	private final SettlerDoorHandler doorHandler;

	private Structure targetStorage;
	private BlockPos targetPos;
	private int gatherCooldown;
	private boolean forcedUpgradeStorageVisitComplete;

	public GatherMaterialsGoal(ArchitectEntity architect, double speed)
	{
		this.architect = architect;
		this.speed = speed;
		this.doorHandler = new SettlerDoorHandler(architect);
		this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
	}

	@Override
	public boolean canStart()
	{
		return architect.getState() == ArchitectState.GATHER_MATERIALS && architect.getAssignedStructure() != null && architect.getWorld() instanceof ServerWorld;
	}

	@Override
	public void start()
	{
		gatherCooldown = 0;
		forcedUpgradeStorageVisitComplete = false;
		resolveTargetStorage();
		navigateToTarget();
	}

	@Override
	public boolean shouldContinue()
	{
		if (architect.getState() != ArchitectState.GATHER_MATERIALS)
			return false;

		if (!(architect.getWorld() instanceof ServerWorld world))
			return false;

		Structure buildTarget = architect.getAssignedStructure();
		if (buildTarget == null || (buildTarget.isConstructed() && !architect.isRepairAssignment(buildTarget) && !architect.isUpgradeAssignment(buildTarget)))
			return false;

		if (architect.hasRequiredMaterials(world, buildTarget) && !architect.shouldForceUpgradeMaterialGather())
		{
			architect.setState(ArchitectState.GOING_TO_BUILD_SITE);
			return false;
		}

		return true;
	}

	@Override
	public void tick()
	{
		if (!(architect.getWorld() instanceof ServerWorld world))
			return;

		Structure buildTarget = architect.getAssignedStructure();
		if (buildTarget == null)
			return;

		if (architect.hasRequiredMaterials(world, buildTarget) && !architect.shouldForceUpgradeMaterialGather())
		{
			architect.setState(ArchitectState.GOING_TO_BUILD_SITE);
			return;
		}

		if (targetStorage == null || targetStorage.isConstructed() == false)
		{
			resolveTargetStorage();
			navigateToTarget();
			return;
		}

		updateTargetPos();
		if (targetPos == null)
			return;

		architect.getLookControl().lookAt(targetPos.getX() + 0.5D, targetPos.getY() + 0.5D, targetPos.getZ() + 0.5D);
		doorHandler.tick(targetPos, speed);

		if (!isAtTargetStorage())
		{
			if (architect.getNavigation().isIdle())
				navigateToTarget();
			return;
		}

		architect.getNavigation().stop();

		if (gatherCooldown > 0)
		{
			gatherCooldown--;
			return;
		}

		int transferred = architect.gatherMaterialsFromStorage(world, targetStorage, buildTarget);
		if (transferred > 0)
			SettlementManager.saveSettlements(world.getServer());
		
		if (architect.shouldForceUpgradeMaterialGather())
		{
			forcedUpgradeStorageVisitComplete = true;
			architect.clearForcedUpgradeMaterialGather();
		}

		if (architect.hasRequiredMaterials(world, buildTarget))
		{
			architect.setState(ArchitectState.GOING_TO_BUILD_SITE);
			return;
		}

		Structure nextStorage = architect.findNearestStorageWithMissingMaterials(world, buildTarget);
		if (nextStorage != null && (targetStorage == null || !nextStorage.getUUID().equals(targetStorage.getUUID())))
		{
			targetStorage = nextStorage;
			navigateToTarget();
		}

		gatherCooldown = GATHER_COOLDOWN_TICKS;
	}

	@Override
	public void stop()
	{
		doorHandler.stop();
		architect.getNavigation().stop();
		targetStorage = null;
		targetPos = null;
		gatherCooldown = 0;
		forcedUpgradeStorageVisitComplete = false;
	}

	private void resolveTargetStorage()
	{
		if (!(architect.getWorld() instanceof ServerWorld world))
			return;

		Structure buildTarget = architect.getAssignedStructure();
		targetStorage = buildTarget == null ? null : architect.findNearestStorageWithMissingMaterials(world, buildTarget);
		if (targetStorage == null && architect.shouldForceUpgradeMaterialGather() && !forcedUpgradeStorageVisitComplete)
			targetStorage = architect.findNearestStorageStructure();
		if (targetStorage == null && architect.shouldForceUpgradeMaterialGather())
			architect.clearForcedUpgradeMaterialGather();
		updateTargetPos();
	}

	private void updateTargetPos()
	{
		if (targetStorage == null)
		{
			targetPos = null;
			return;
		}

		targetPos = targetStorage.getCenterGroundBlockPos();
		if (targetPos == null)
			targetPos = targetStorage.getPosition();
	}

	private void navigateToTarget()
	{
		updateTargetPos();
		if (targetPos != null)
			architect.getNavigation().startMovingTo(targetPos.getX() + 0.5D, targetPos.getY(), targetPos.getZ() + 0.5D, speed);
		else
			architect.getNavigation().stop();
	}

	private boolean isAtTargetStorage()
	{
		return targetPos != null && architect.getPos().squaredDistanceTo(Vec3d.ofCenter(targetPos)) <= ARRIVAL_DISTANCE_SQUARED;
	}
}
