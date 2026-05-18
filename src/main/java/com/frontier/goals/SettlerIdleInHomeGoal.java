package com.frontier.goals;

import java.util.EnumSet;
import java.util.Random;

import com.frontier.entities.settler.FarmerEntity;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.entities.util.SettlerDoorHandler;
import com.frontier.goals.farmer.FarmerState;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;

public class SettlerIdleInHomeGoal extends Goal
{
	private final SettlerEntity settler;
	private final double speed;
	private final SettlerDoorHandler doorHandler;
	private final Random random = new Random();

	private Box homeBounds;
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

		homeBounds = settler.getOwnedHouseBounds(world);
		return homeBounds != null && homeBounds.contains(settler.getX(), settler.getY(), settler.getZ());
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
			&& homeBounds != null
			&& homeBounds.contains(settler.getX(), settler.getY(), settler.getZ());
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
		if (homeBounds == null)
			return;

		World world = settler.getWorld();
		for (int tries = 0; tries < 40; tries++)
		{
			double lengthX = homeBounds.maxX - homeBounds.minX;
			double lengthZ = homeBounds.maxZ - homeBounds.minZ;
			int x = (int) Math.floor(homeBounds.minX + random.nextDouble() * Math.max(1.0D, lengthX));
			int z = (int) Math.floor(homeBounds.minZ + random.nextDouble() * Math.max(1.0D, lengthZ));

			for (int y = (int) Math.floor(homeBounds.minY); y <= (int) Math.ceil(homeBounds.maxY); y++)
			{
				BlockPos candidate = new BlockPos(x, y, z);
				if (!world.getBlockState(candidate.down()).isSolidBlock(world, candidate.down()) || !world.getBlockState(candidate).isAir() || !world.getBlockState(candidate.up()).isAir())
					continue;

				Path path = settler.getNavigation().findPathTo(candidate, 0);
				if (path == null)
					continue;

				targetPos = candidate;
				settler.getNavigation().startMovingAlong(path, speed);
				return;
			}
		}
	}
}
