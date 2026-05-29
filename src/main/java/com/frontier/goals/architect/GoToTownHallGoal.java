package com.frontier.goals.architect;

import com.frontier.entities.util.SettlerDoorHandler;
import com.frontier.entities.settler.ArchitectEntity;
import com.frontier.settlements.Settlement;
import com.frontier.settlements.SettlementManager;
import com.frontier.structures.Structure;
import com.frontier.structures.StructureType;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

public class GoToTownHallGoal extends Goal
{
	private final ArchitectEntity architect;
	private final double speed;
	private BlockPos townHallCenter;
	private Structure townHall;
	private final SettlerDoorHandler doorHandler;

	private static final double ARRIVAL_DISTANCE_SQUARED = 4.0D;

	public GoToTownHallGoal(ArchitectEntity architect, double speed)
	{
		this.architect = architect;
		this.speed = speed;
		this.doorHandler = new SettlerDoorHandler(architect);
	}

	@Override
	public boolean canStart()
	{
		ArchitectState currentState = this.architect.getState();
		if (currentState != ArchitectState.GOING_TO_TOWNHALL)
			return false;

		if (!(this.architect.getEntityWorld() instanceof ServerWorld world))
			return false;

		String faction = this.architect.getSettlerFaction();
		if (faction == null)
			return false;

		Settlement settlement = SettlementManager.getSettlement(faction);
		if (settlement == null)
			return false;

		this.townHall = null;
		for (Structure structure : settlement.getStructures())
		{
			if (structure.getType() == StructureType.TOWNHALL && structure.isConstructed())
			{
				this.townHall = structure;
				break;
			}
		}

		if (this.townHall == null)
			return false;

		BlockPos centerPos = this.townHall.getCenterGroundBlockPos();
		if (centerPos == null)
			return false;

		BlockPos navigationTarget = this.architect.findStructureNavigationTarget(world, this.townHall, Vec3d.ofCenter(centerPos));
		this.townHallCenter = navigationTarget != null ? navigationTarget : centerPos;
		if (isAtTownHall())
		{
			this.architect.setState(ArchitectState.IDLE_IN_TOWNHALL);
			return false;
		}
		return true;
	}

	@Override
	public void start()
	{
		navigateToTownHall();
	}
	
	@Override
	public boolean shouldContinue()
	{
		if (this.architect.getState() != ArchitectState.GOING_TO_TOWNHALL)
			return false;

		if (resumeAssignedWorkIfReady())
			return false;
		
		if (isAtTownHall())
		{
			this.architect.setState(ArchitectState.IDLE_IN_TOWNHALL);
			return false;
		}

		return this.townHallCenter != null;
	}

	@Override
	public void tick()
	{
		if (resumeAssignedWorkIfReady())
			return;

		doorHandler.tick(townHallCenter, speed);
		if (this.townHallCenter != null && this.architect.getNavigation().isIdle() && !isAtTownHall())
			navigateToTownHall();
	}
	
	@Override
	public void stop()
	{
		doorHandler.stop();
		this.architect.getNavigation().stop();
	}

	private void navigateToTownHall()
	{
		this.architect.getNavigation().startMovingTo(this.townHallCenter.getX(), this.townHallCenter.getY(), this.townHallCenter.getZ(), this.speed);
	}

	private boolean isAtTownHall()
	{
		if (this.townHall != null && this.architect.getWorld() instanceof ServerWorld world && (this.architect.isInsideStructure(world, this.townHall) || this.architect.isInsideStructureBounds(this.townHall)))
			return true;

		if (this.townHallCenter == null)
			return false;
		
		double distanceSquared = this.architect.getPos().squaredDistanceTo(this.townHallCenter.getX(), this.townHallCenter.getY(), this.townHallCenter.getZ());
		return distanceSquared <= ARRIVAL_DISTANCE_SQUARED;
	}

	private boolean resumeAssignedWorkIfReady()
	{
		if (!(this.architect.getWorld() instanceof ServerWorld world))
			return false;

		Structure assignedStructure = this.architect.getAssignedStructure();
		if (assignedStructure == null)
			return false;

		ArchitectState nextState = this.architect.getAssignedWorkResourceState(world, assignedStructure);
		if (nextState != ArchitectState.GOING_TO_TOWNHALL)
		{
			this.architect.setState(nextState);
			return true;
		}

		return false;
	}

}
