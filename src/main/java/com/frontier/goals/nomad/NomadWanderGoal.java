package com.frontier.goals.nomad;

import com.frontier.entities.settler.NomadEntity;
import com.frontier.pathing.SettlerNavigation;

import net.minecraft.entity.ai.goal.WanderAroundFarGoal;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.util.math.BlockPos;

public class NomadWanderGoal extends WanderAroundFarGoal
{
	public NomadWanderGoal(NomadEntity nomad, double speed, float probability)
	{
		super(nomad, speed, probability);
	}

	@Override
	public void start()
	{
		if (!(mob.getNavigation() instanceof SettlerNavigation navigation))
		{
			super.start();
			return;
		}

		// A random walk is optional. Try the chosen block once with the bounded search.
		BlockPos target = BlockPos.ofFloored(targetX, targetY, targetZ);
		if (navigation.startMovingWithinReach(target, speed, target::equals))
		{
			Path path = navigation.getCurrentPath();
			if (path != null && !path.reachesTarget())
				navigation.stop();
		}
	}
}
