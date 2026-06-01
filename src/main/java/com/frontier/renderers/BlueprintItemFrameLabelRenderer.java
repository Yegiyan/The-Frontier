package com.frontier.renderers;

import com.frontier.items.BlueprintItem;
import com.mojang.blaze3d.systems.RenderSystem;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

public class BlueprintItemFrameLabelRenderer
{
	private static final String BLUEPRINT_PREFIX = "Blueprint: ";
	private static final double MAX_LABEL_DISTANCE = 8.0D;
	private static final double MAX_LABEL_DISTANCE_SQUARED = 64.0D;
	private static final double FRAME_RAYCAST_PADDING = 0.25D;
	private static final double LABEL_HEIGHT = 0.85D;
	private static final float LABEL_SCALE = 0.025F;
	private static final int LABEL_COLOR = 0xFFFFFFFF;
	private static final int SEE_THROUGH_LABEL_COLOR = 0x20FFFFFF;

	public static void register()
	{
		WorldRenderEvents.LAST.register(context ->
		{
			MinecraftClient client = MinecraftClient.getInstance();
			if (client.player == null || client.world == null || client.options.hudHidden)
				return;

			ItemFrameEntity itemFrame = findLookedAtBlueprintFrame(client, context.camera().getPos(), client.player.getRotationVec(context.tickCounter().getTickDelta(false)));
			if (itemFrame == null)
				return;

			ItemStack heldStack = itemFrame.getHeldItemStack();
			renderLabel(client, context.matrixStack(), context.camera().getPos(), itemFrame, getStructureLabel(heldStack));
		});
	}

	private static ItemFrameEntity findLookedAtBlueprintFrame(MinecraftClient client, Vec3d cameraPos, Vec3d lookDirection)
	{
		Vec3d rayEnd = cameraPos.add(lookDirection.multiply(MAX_LABEL_DISTANCE));
		Box searchBox = new Box(cameraPos, cameraPos).expand(MAX_LABEL_DISTANCE);
		ItemFrameEntity closestFrame = null;
		double closestDistance = MAX_LABEL_DISTANCE_SQUARED;

		for (ItemFrameEntity itemFrame : client.world.getEntitiesByClass(ItemFrameEntity.class, searchBox, BlueprintItemFrameLabelRenderer::isBlueprintFrame))
		{
			double distance = cameraPos.squaredDistanceTo(itemFrame.getPos());
			if (distance > closestDistance)
				continue;

			if (itemFrame.getBoundingBox().expand(FRAME_RAYCAST_PADDING).raycast(cameraPos, rayEnd).isPresent())
			{
				closestFrame = itemFrame;
				closestDistance = distance;
			}
		}

		return closestFrame;
	}

	private static boolean isBlueprintFrame(ItemFrameEntity itemFrame)
	{
		ItemStack heldStack = itemFrame.getHeldItemStack();
		return !heldStack.isEmpty() && heldStack.getItem() instanceof BlueprintItem;
	}

	private static Text getStructureLabel(ItemStack heldStack)
	{
		String itemName = heldStack.getName().getString();
		if (itemName.startsWith(BLUEPRINT_PREFIX))
			return Text.literal(itemName.substring(BLUEPRINT_PREFIX.length()));

		return heldStack.getName();
	}

	private static void renderLabel(MinecraftClient client, MatrixStack matrices, Vec3d cameraPos, ItemFrameEntity itemFrame, Text text)
	{
		TextRenderer textRenderer = client.textRenderer;
		VertexConsumerProvider.Immediate vertexConsumers = VertexConsumerProvider.immediate(new BufferAllocator(256));
		Vec3d framePos = itemFrame.getPos();
		int backgroundColor = (int)(client.options.getTextBackgroundOpacity(0.25F) * 255.0F) << 24;
		float textX = -textRenderer.getWidth(text) / 2.0F;

		matrices.push();
		matrices.translate(framePos.x - cameraPos.x, framePos.y + LABEL_HEIGHT - cameraPos.y, framePos.z - cameraPos.z);
		matrices.multiply(client.gameRenderer.getCamera().getRotation());
		matrices.scale(-LABEL_SCALE, -LABEL_SCALE, LABEL_SCALE);

		RenderSystem.disableDepthTest();
		RenderSystem.depthMask(false);
		textRenderer.draw(text, textX, 0.0F, SEE_THROUGH_LABEL_COLOR, false, matrices.peek().getPositionMatrix(), vertexConsumers, TextRenderer.TextLayerType.SEE_THROUGH, backgroundColor, LightmapTextureManager.MAX_LIGHT_COORDINATE);
		vertexConsumers.draw();
		RenderSystem.depthMask(true);
		RenderSystem.enableDepthTest();

		textRenderer.draw(text, textX, 0.0F, LABEL_COLOR, false, matrices.peek().getPositionMatrix(), vertexConsumers, TextRenderer.TextLayerType.NORMAL, 0, LightmapTextureManager.MAX_LIGHT_COORDINATE);
		vertexConsumers.draw();
		matrices.pop();
	}
}
