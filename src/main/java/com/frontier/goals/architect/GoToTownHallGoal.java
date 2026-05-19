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
	private Vec3d lastTickPosition;
	private int stuckTicks;
	private int pathfindingAttempts;
	private boolean isNavigatingToEntrance;
	private BlockPos entrancePos;
	private final SettlerDoorHandler doorHandler;

	private final double DISTANCE = 1D; // how close to consider "arrived"
	private final int MAX_PATHFINDING_ATTEMPTS = 3;

	public GoToTownHallGoal(ArchitectEntity architect, double speed)
	{
		this.architect = architect;
		this.speed = speed;
		this.doorHandler = new SettlerDoorHandler(architect);
		this.lastTickPosition = architect.getPos();
		this.stuckTicks = 0;
		this.pathfindingAttempts = 0;
		this.isNavigatingToEntrance = false;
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
		
		if (isAtTownHallCenter())
		{
			this.architect.setState(ArchitectState.IDLE_IN_TOWNHALL);
			return false;
		}

		// if we've reached the entrance, now head to the center
		if (this.isNavigatingToEntrance && this.entrancePos != null)
		{
			double distToEntrance = this.architect.getPos().squaredDistanceTo(Vec3d.ofCenter(this.entrancePos));
			if (distToEntrance < 2.0)
				navigateToTownHall();
		}

		return !this.architect.getNavigation().isIdle();
	}

	@Override
	public void tick()
	{
		doorHandler.tick(isNavigatingToEntrance ? entrancePos : townHallCenter, speed);
		updateStuckTicks();

		// if stuck for 5 ticks, try to recover
		if (this.stuckTicks >= 5)
		{
			if (this.pathfindingAttempts < MAX_PATHFINDING_ATTEMPTS)
				retryPathfinding();
			
			// if we've tried multiple path attempts and still stuck, teleport
			else if (!isAtTownHallCenter())
				teleportTowardsTownHall();
		}

		this.lastTickPosition = this.architect.getPos();
	}
	
	@Override
	public void stop()
	{
		doorHandler.stop();
	}

	private void navigateToTownHall()
	{
		this.isNavigatingToEntrance = false;
		this.architect.getNavigation().startMovingTo(this.townHallCenter.getX(), this.townHallCenter.getY(), this.townHallCenter.getZ(), this.speed);
	}

	private void retryPathfinding()
	{
		//Frontier.LOGGER.info("Architect stuck, retrying pathfinding (attempt " + (pathfindingAttempts + 1) + ")");

		this.pathfindingAttempts++;
		this.stuckTicks = 0;

		// if we were trying to go to the entrance and got stuck, try going straight to center instead
		if (this.isNavigatingToEntrance)
			navigateToTownHall();
		
		// if we were already going to center and got stuck, try a slightly different target position
		else
		{
			// offset the target position slightly
			int offsetX = (this.pathfindingAttempts % 2 == 0) ? 2 : -2;
			int offsetZ = (this.pathfindingAttempts % 3 == 0) ? 2 : -2;

			BlockPos newTarget = this.townHallCenter.add(offsetX, 0, offsetZ);
			this.architect.getNavigation().startMovingTo(newTarget.getX(), newTarget.getY(), newTarget.getZ(), this.speed);
		}
	}

	private boolean isAtTownHallCenter()
	{
		if (this.townHallCenter == null)
			return false;
		
		double distanceSquared = this.architect.getPos().squaredDistanceTo(this.townHallCenter.getX(), this.townHallCenter.getY(), this.townHallCenter.getZ());
		return distanceSquared <= DISTANCE * DISTANCE;
	}

	private void updateStuckTicks()
	{
		if (this.architect.isMovementPausedForInteraction())
		{
			this.stuckTicks = 0;
			this.lastTickPosition = this.architect.getPos();
			return;
		}

		Vec3d currentPos = this.architect.getPos();
		if (currentPos.squaredDistanceTo(this.lastTickPosition) < 0.0001)
			this.stuckTicks++;
		else
			this.stuckTicks = 0;
	}

	private void teleportTowardsTownHall()
	{
		this.architect.teleportTowards(this.townHallCenter, 5.0D, 32.0D);
		this.stuckTicks = 0;

		// start new path from the teleport position
		this.architect.getNavigation().startMovingTo(this.townHallCenter.getX(), this.townHallCenter.getY(), this.townHallCenter.getZ(), this.speed);
	}
}
