package com.frontier.renderers;

import com.frontier.entities.settler.SettlerEntity;

import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.util.Arm;
import net.minecraft.util.math.MathHelper;

public class SettlerEntityModel extends PlayerEntityModel<SettlerEntity>
{
	public SettlerEntityModel(ModelPart root, boolean thinArms)
	{
		super(root, thinArms);
	}

	@Override
	public void setAngles(SettlerEntity entity, float limbAngle, float limbDistance, float animationProgress, float headYaw, float headPitch)
	{
		super.setAngles(entity, limbAngle, limbDistance, animationProgress, headYaw, headPitch);

		float tickDelta = MathHelper.clamp(animationProgress - entity.age, 0.0F, 1.0F);
		float workSwingProgress = entity.getWorkSwingProgress(tickDelta);
		if (workSwingProgress > 0.0F)
			animateWorkSwing(entity, workSwingProgress);

		if (entity.isEatingFood())
			animateEating(entity, animationProgress);
	}

	private void animateWorkSwing(SettlerEntity entity, float progress)
	{
		Arm mainArm = entity.getMainArm();
		ModelPart workingArm = mainArm == Arm.LEFT ? this.leftArm : this.rightArm;

		float bodyYaw = MathHelper.sin(MathHelper.sqrt(progress) * ((float)Math.PI * 2.0F)) * 0.2F;
		if (mainArm == Arm.LEFT)
			bodyYaw *= -1.0F;

		this.body.yaw = bodyYaw;
		this.rightArm.pivotZ = MathHelper.sin(bodyYaw) * 5.0F;
		this.rightArm.pivotX = -MathHelper.cos(bodyYaw) * 5.0F;
		this.leftArm.pivotZ = -MathHelper.sin(bodyYaw) * 5.0F;
		this.leftArm.pivotX = MathHelper.cos(bodyYaw) * 5.0F;
		this.rightArm.yaw += bodyYaw;
		this.leftArm.yaw += bodyYaw;
		this.leftArm.pitch += bodyYaw;

		float easedProgress = 1.0F - progress;
		easedProgress *= easedProgress;
		easedProgress *= easedProgress;
		easedProgress = 1.0F - easedProgress;

		float armPitchOffset = MathHelper.sin(easedProgress * (float)Math.PI);
		float headPitchOffset = MathHelper.sin(progress * (float)Math.PI) * -(this.head.pitch - 0.7F) * 0.75F;
		workingArm.pitch -= armPitchOffset * 1.2F + headPitchOffset;
		workingArm.yaw += bodyYaw * 2.0F;
		workingArm.roll += MathHelper.sin(progress * (float)Math.PI) * -0.4F;
	}

	private void animateEating(SettlerEntity entity, float animationProgress)
	{
		Arm mainArm = entity.getMainArm();
		ModelPart eatingArm = mainArm == Arm.LEFT ? this.leftArm : this.rightArm;
		float sideMultiplier = mainArm == Arm.LEFT ? -1.0F : 1.0F;

		eatingArm.yaw = sideMultiplier * -0.35F;
		eatingArm.pitch = -1.25F + MathHelper.sin(animationProgress * 0.6F) * 0.08F;
		eatingArm.roll = sideMultiplier * 0.12F;
	}
}
