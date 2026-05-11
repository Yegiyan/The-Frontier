package com.frontier.goals;

import java.util.EnumSet;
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
import net.minecraft.util.math.Box;
import net.minecraft.world.World;

public class SettlerIdleInTownHallGoal extends Goal
{
	private final SettlerEntity settler;
	private final double speed;
	private final SettlerDoorHandler doorHandler;
	private final Random random = new Random();

	private Structure townHall;
	private Box townHallBounds;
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

		townHallBounds = getStructureBounds(townHall);
		return townHallBounds != null && townHallBounds.contains(settler.getX(), settler.getY(), settler.getZ());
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
			&& townHallBounds != null
			&& townHallBounds.contains(settler.getX(), settler.getY(), settler.getZ());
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

	private Box getStructureBounds(Structure structure)
	{
		int[] size = structure.getStructureSize();
		if (size == null || size.length < 3)
			return null;

		BlockPos minPos = structure.getPosition();
		BlockPos maxPos = minPos.add(size[0], size[1], size[2]);
		return new Box(minPos, maxPos).expand(1.0D);
	}

	private void pickNewTarget()
	{
		if (townHallBounds == null)
			return;

		World world = settler.getWorld();
		for (int tries = 0; tries < 40; tries++)
		{
			double lengthX = townHallBounds.maxX - townHallBounds.minX;
			double lengthZ = townHallBounds.maxZ - townHallBounds.minZ;
			int x = (int) Math.floor(townHallBounds.minX + random.nextDouble() * Math.max(1.0D, lengthX));
			int z = (int) Math.floor(townHallBounds.minZ + random.nextDouble() * Math.max(1.0D, lengthZ));

			for (int y = (int) Math.floor(townHallBounds.minY); y <= (int) Math.ceil(townHallBounds.maxY); y++)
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
