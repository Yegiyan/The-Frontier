package com.frontier.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.frontier.entities.settler.SettlerEntity;

import net.minecraft.entity.projectile.thrown.ExperienceBottleEntity;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;

@Mixin(ExperienceBottleEntity.class)
public class ExperienceBottleEntityMixin
{
	private static final int MAX_SETTLER_SKILL = 100;

	@Inject(method = "onCollision", at = @At("HEAD"))
	private void increaseSettlerSkillOnHit(HitResult hitResult, CallbackInfo ci)
	{
		if (((ExperienceBottleEntity) (Object) this).getWorld().isClient || !(hitResult instanceof EntityHitResult entityHitResult))
			return;

		if (entityHitResult.getEntity() instanceof SettlerEntity settler)
		{
			settler.setSettlerSkill(MathHelper.clamp(settler.getSettlerSkill() + 1, 0, MAX_SETTLER_SKILL));
			settler.markDirty();
		}
	}
}
