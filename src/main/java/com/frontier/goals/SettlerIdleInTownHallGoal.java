package com.frontier.goals;

import java.util.EnumSet;
import java.util.List;
import java.util.Random;

import com.frontier.entities.settler.SettlerEntity;
import com.frontier.entities.util.SettlerDoorHandler;
import com.frontier.settlements.Settlement;
import com.frontier.structures.Structure;
import com.frontier.structures.StructureType;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

public class SettlerIdleInTownHallGoal extends Goal
{
	private final SettlerEntity settler;
	private final double speed;
	private final SettlerDoorHandler doorHandler;
	private final Random random = new Random();

	private Structure townHall;
	private BlockPos targetPos;
	private int cooldown;

	public SettlerIdleInTownHallGoal(SettlerEntity settler, double speed)
	{
		this.settler = settler;
		this.speed = speed;
		this.doorHandler = new SettlerDoorHandler(settler);
		this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
	}

	@Override
	public boolean canStart()
	{
		if (!settler.shouldIdleInTownHall() || !(settler.getWorld() instanceof ServerWorld))
			return false;

		townHall = findTownHall();
		if (townHall == null)
			return false;

		return settler.isInsideStructure((ServerWorld) settler.getWorld(), townHall);
	}

	@Override
	public void start()
	{
		cooldown = 0;
		targetPos = null;
	}

	@Override
	public void tick()
	{
		doorHandler.tick(targetPos, speed);

		if (cooldown > 0)
		{
			cooldown--;
			return;
		}

		if (targetPos == null || settler.getNavigation().isIdle())
		{
			pickNewTarget();
			cooldown = 20 + random.nextInt(80);
		}
	}

	@Override
	public boolean shouldContinue()
	{
		return settler.shouldIdleInTownHall()
			&& townHall != null
			&& settler.getWorld() instanceof ServerWorld world
			&& settler.isInsideStructure(world, townHall);
	}

	@Override
	public void stop()
	{
		doorHandler.stop();
		settler.getNavigation().stop();
		targetPos = null;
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

	private void pickNewTarget()
	{
		if (!(settler.getWorld() instanceof ServerWorld world))
			return;

		List<BlockPos> standingPositions = settler.getStructureStandingPositions(world, townHall);
		if (standingPositions.isEmpty())
			return;

		for (int tries = 0; tries < Math.min(40, standingPositions.size()); tries++)
		{
			BlockPos candidate = standingPositions.get(random.nextInt(standingPositions.size()));
			Path path = settler.getNavigation().findPathTo(candidate, 0);
			if (!settler.isCompletePath(path))
				continue;

			targetPos = candidate;
			settler.getNavigation().startMovingAlong(path, speed);
			return;
		}
	}
}
