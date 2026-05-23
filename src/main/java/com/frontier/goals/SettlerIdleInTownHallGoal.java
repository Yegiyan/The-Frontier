package com.frontier.goals;

import java.util.EnumSet;
import java.util.Random;

import com.frontier.entities.settler.SettlerEntity;
import com.frontier.entities.util.SettlerDoorHandler;
import com.frontier.settlements.Settlement;
import com.frontier.structures.Structure;
import com.frontier.structures.StructureType;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

public class SettlerIdleInTownHallGoal extends Goal
{
	private static final int RANDOM_TARGET_TRIES = 1;
	private static final int RANDOM_TARGET_HORIZONTAL_RANGE = 4;
	private static final int RANDOM_TARGET_VERTICAL_RANGE = 1;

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

		BlockPos origin = settler.getBlockPos();
		for (int tries = 0; tries < RANDOM_TARGET_TRIES; tries++)
		{
			BlockPos candidate = origin.add(
				random.nextInt(RANDOM_TARGET_HORIZONTAL_RANGE * 2 + 1) - RANDOM_TARGET_HORIZONTAL_RANGE,
				random.nextInt(RANDOM_TARGET_VERTICAL_RANGE * 2 + 1) - RANDOM_TARGET_VERTICAL_RANGE,
				random.nextInt(RANDOM_TARGET_HORIZONTAL_RANGE * 2 + 1) - RANDOM_TARGET_HORIZONTAL_RANGE
			);

			if (!settler.isValidStructureStandingPos(world, townHall, candidate))
				continue;

			targetPos = candidate;
			settler.getNavigation().startMovingTo(targetPos.getX() + 0.5D, targetPos.getY(), targetPos.getZ() + 0.5D, speed);
			return;
		}
	}
}
