package com.frontier.mixin;

import com.frontier.renderers.BlueprintItemFrameLabelRenderer;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.ItemFrameEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.text.Text;
import net.minecraft.util.hit.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemFrameEntityRenderer.class)
public abstract class ItemFrameEntityRendererMixin extends EntityRenderer<ItemFrameEntity>
{
	protected ItemFrameEntityRendererMixin(EntityRendererFactory.Context context)
	{
		super(context);
	}

	@Inject(method = "render(Lnet/minecraft/entity/decoration/ItemFrameEntity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V", at = @At("HEAD"))
	private void renderBlueprintLabel(ItemFrameEntity itemFrame, float yaw, float tickDelta, MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light, CallbackInfo info)
	{
		if (!isTargetedFrame(itemFrame))
			return;

		Text label = BlueprintItemFrameLabelRenderer.getBlueprintLabel(itemFrame);
		if (label == null)
			return;

		matrices.push();
		matrices.translate(0.0F, 0.0F, 0.0F);
		super.renderLabelIfPresent(itemFrame, label, matrices, vertexConsumers, light, tickDelta);
		matrices.pop();
	}

	@Inject(method = "hasLabel(Lnet/minecraft/entity/decoration/ItemFrameEntity;)Z", at = @At("RETURN"), cancellable = true)
	private void hideVanillaBlueprintLabel(ItemFrameEntity itemFrame, CallbackInfoReturnable<Boolean> info)
	{
		if (BlueprintItemFrameLabelRenderer.getBlueprintLabel(itemFrame) != null)
			info.setReturnValue(false);
	}

	private boolean isTargetedFrame(ItemFrameEntity itemFrame)
	{
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.options.hudHidden || !(client.crosshairTarget instanceof EntityHitResult entityHitResult))
			return false;

		return itemFrame.equals(entityHitResult.getEntity());
	}
}
