package com.frontier.goals;

import java.util.EnumSet;
import java.util.List;
import java.util.Random;

import com.frontier.entities.settler.FarmerEntity;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.entities.util.SettlerDoorHandler;
import com.frontier.goals.farmer.FarmerState;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

public class SettlerIdleInHomeGoal extends Goal
{
	private final SettlerEntity settler;
	private final double speed;
	private final SettlerDoorHandler doorHandler;
	private final Random random = new Random();

	private BlockPos targetPos;
	private int cooldown;

	public SettlerIdleInHomeGoal(SettlerEntity settler, double speed)
	{
		this.settler = settler;
		this.speed = speed;
		this.doorHandler = new SettlerDoorHandler(settler);
		this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
	}

	@Override
	public boolean canStart()
	{
		if (!settler.shouldIdleInHome() || !(settler.getWorld() instanceof ServerWorld world))
			return false;

		return settler.isInsideOwnedHouse(world);
	}

	@Override
	public void start()
	{
		cooldown = 0;
		targetPos = null;
		if (settler instanceof FarmerEntity farmer)
			farmer.setState(FarmerState.IDLE_IN_HOME);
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
		return settler.shouldIdleInHome()
			&& settler.getWorld() instanceof ServerWorld world
			&& settler.isInsideOwnedHouse(world);
	}

	@Override
	public void stop()
	{
		doorHandler.stop();
		settler.getNavigation().stop();
		targetPos = null;
	}

	private void pickNewTarget()
	{
		if (!(settler.getWorld() instanceof ServerWorld world))
			return;

		List<BlockPos> standingPositions = settler.getOwnedHouseStandingPositions(world);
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
