package com.frontier.goals;

import java.util.EnumSet;

import com.frontier.entities.settler.SettlerEntity;
import com.frontier.entities.util.SettlerDoorHandler;
import com.frontier.settlements.Settlement;
import com.frontier.structures.Structure;
import com.frontier.structures.StructureType;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

public class SettlerGoToTownHallGoal extends Goal
{
	private static final double ARRIVAL_DISTANCE_SQUARED = 4.0D;

	private final SettlerEntity settler;
	private final double speed;
	private final SettlerDoorHandler doorHandler;
	private Structure townHall;
	private BlockPos targetPos;

	public SettlerGoToTownHallGoal(SettlerEntity settler, double speed)
	{
		this.settler = settler;
		this.speed = speed;
		this.doorHandler = new SettlerDoorHandler(settler);
		this.setControls(EnumSet.of(Goal.Control.MOVE));
	}

	@Override
	public boolean canStart()
	{
		if (!settler.shouldIdleInTownHall() || !(settler.getWorld() instanceof ServerWorld world))
			return false;

		townHall = findTownHall();
		if (townHall == null)
			return false;

		BlockPos centerPos = townHall.getCenterGroundBlockPos();
		targetPos = settler.findStructureNavigationTarget(world, townHall, centerPos != null ? Vec3d.ofCenter(centerPos) : settler.getPos());
		return targetPos != null && !isAtTarget();
	}

	@Override
	public void start()
	{
		settler.getNavigation().startMovingTo(targetPos.getX() + 0.5D, targetPos.getY(), targetPos.getZ() + 0.5D, speed);
	}

	@Override
	public boolean shouldContinue()
	{
		return settler.shouldIdleInTownHall() && targetPos != null && !settler.getNavigation().isIdle() && !isAtTarget();
	}

	@Override
	public void tick()
	{
		doorHandler.tick(targetPos, speed);
	}

	@Override
	public void stop()
	{
		doorHandler.stop();
		settler.getNavigation().stop();
	}

	private Structure findTownHall()
	{
		Settlement settlement = settler.getSettlement();
		if (settlement == null)
			return null;

		for (Structure structure : settlement.getStructures())
			if (structure.getType() == StructureType.TOWNHALL && structure.isConstructed())
				return structure;

		return null;
	}

	private boolean isAtTarget()
	{
		return targetPos != null && settler.getPos().squaredDistanceTo(targetPos.getX() + 0.5D, targetPos.getY(), targetPos.getZ() + 0.5D) <= ARRIVAL_DISTANCE_SQUARED;
	}
}
