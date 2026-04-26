package com.frontier.goals.nomad;

import com.frontier.entities.settler.NomadEntity;
import com.frontier.entities.settler.SettlerEntity;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

public class MoveTowardsBellGoal extends Goal 
{
    private final NomadEntity nomad;
    private final double speed;
    private Vec3d lastTickPosition;
    private int stuckTicks;
    
    private final double DISTANCE = 5D;

    public MoveTowardsBellGoal(NomadEntity nomad, double speed) 
    {
        this.nomad = nomad;
        this.speed = speed;
        this.lastTickPosition = nomad.getPos();
        this.stuckTicks = 0;
    }

    @Override
    public boolean canStart() 
    {
        ServerWorld world = (ServerWorld) this.nomad.getEntityWorld();
        return this.nomad instanceof SettlerEntity && world.isDay() && this.nomad.getBellPosition() != null;
    }

    @Override
    public void start() 
    {
    	this.nomad.getNavigation().startMovingTo(this.nomad.getBellPosition().getX(), this.nomad.getBellPosition().getY(), this.nomad.getBellPosition().getZ(), this.speed);
    }

    @Override
    public boolean shouldContinue() 
    {
        return isInBellRange();
    }

    @Override
    public void tick() 
    {
        updateStuckTicks();

        if (this.stuckTicks >= 60 && !isInBellRange())
            teleportTowardsBell();

        this.lastTickPosition = this.nomad.getPos();
    }
    
    private boolean isInBellRange() 
    {
        BlockPos bellPos = this.nomad.getBellPosition();
        return bellPos != null && bellPos.isWithinDistance(this.nomad.getPos(), DISTANCE);
    }

    private void updateStuckTicks() 
    {
        if (this.nomad.isMovementPausedForInteraction())
        {
            this.stuckTicks = 0;
            this.lastTickPosition = this.nomad.getPos();
            return;
        }

        if (this.nomad.getPos().equals(this.lastTickPosition))
            this.stuckTicks++;
        else 
            this.stuckTicks = 0;
    }

    private void teleportTowardsBell() 
    {
        BlockPos bellPos = this.nomad.getBellPosition();
        this.nomad.teleportTowards(bellPos, 5.0D, 5.0D);
        this.stuckTicks = 0;
    }
}
