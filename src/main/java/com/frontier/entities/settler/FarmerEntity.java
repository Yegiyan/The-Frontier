package com.frontier.entities.settler;

import com.frontier.goals.SelfDefenseGoal;

import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.goal.WanderAroundFarGoal;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.Identifier;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

public class FarmerEntity extends SettlerEntity
{
	public static final Identifier[] FARMER_TEXTURES_MALE = new Identifier[]
	{
	        new Identifier("frontier", "textures/entity/farmer/farmer_male_0.png"),
	};
	
	public static final Identifier[] FARMER_TEXTURES_FEMALE = new Identifier[]
	{
	        new Identifier("frontier", "textures/entity/farmer/farmer_female_0.png"),
	};

	public FarmerEntity(EntityType<? extends PathAwareEntity> entityType, World world)
	{
		super(entityType, world);
	}

	@Override
	protected void initGoals()
	{
		super.initGoals();
		this.goalSelector.add(1, new SelfDefenseGoal(this));
		this.goalSelector.add(5, new WanderAroundFarGoal(this, 0.3D, 0.015F));
	}
	
	@Override
	public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason spawnReason, EntityData entityData, NbtCompound entityNbt)
	{
		entityData = super.initialize(world, difficulty, spawnReason, entityData, entityNbt);
	    return entityData;
	}

	@Override
	public Identifier[] getTextures(boolean isMale)
	{
		return isMale ? FARMER_TEXTURES_MALE : FARMER_TEXTURES_FEMALE;
	}
}
