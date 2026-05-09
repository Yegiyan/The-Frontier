package com.frontier.gui;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.frontier.entities.settler.SettlerEntity;
import com.frontier.gui.util.TextUtil;
import com.frontier.gui.util.TextUtil.TextAlign;
import com.frontier.network.FrontierPacketsServer;

import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

public class SettlerNeedsScreen extends Screen
{
	public static final int UI_OFFSET_X = 0;
	public static final int UI_OFFSET_Y = 40;

	private static final Identifier BACKGROUND_TEXTURE = new Identifier("minecraft", "textures/gui/demo_background.png");
	private static final Identifier NAMEPLATE_TEXTURE = new Identifier("minecraft", "textures/gui/social_interactions.png");
	public static final int BACKGROUND_WIDTH = 256;
	public static final int BACKGROUND_HEIGHT = 250;
	private static final float NAMEPLATE_SCALE_Y = 1.20f;
	private static final int ITEM_SIZE = 16;
	private static final int ITEMS_PER_ROW = 10;
	private static final int LIGHT_RED = 0xFF7777;

	private final SettlerEntity settler;
	private final List<ItemStack> missingMaterials = new ArrayList<>();

	private int backgroundPosX;
	private int backgroundPosY;

	private Text structureNameText;
	private Text structureCoordsText;
	private Text structureStateText;
	private Text needMaterialsText;
	private Text loadingText;
	private Text noNeedsText;
	private ButtonWidget backButton;
	private boolean hasReceivedMissingMaterials;

	public SettlerNeedsScreen(SettlerEntity settler)
	{
		super(Text.literal("Settler Needs Screen"));
		this.settler = settler;
	}

	@Override
	protected void init()
	{
		backgroundPosX = ((this.width - BACKGROUND_WIDTH) / 2) + UI_OFFSET_X;
		backgroundPosY = ((this.height - BACKGROUND_HEIGHT) / 2) + UI_OFFSET_Y;

		structureNameText = Text.literal("Loading...");
		structureCoordsText = Text.literal("");
		structureStateText = Text.literal("");
		needMaterialsText = Text.literal("Need Materials!");
		loadingText = Text.literal("Loading...");
		noNeedsText = Text.literal("No missing materials.");

		this.backButton = ButtonWidget.builder(Text.literal(settler.getSettlerFirstName()), button ->
		{
			MinecraftClient.getInstance().setScreen(new SettlerCardScreen(settler));
		}).dimensions(backgroundPosX + 0, backgroundPosY - 25, 80, 20).build();

		addDrawableChild(backButton);
		requestMissingMaterials();
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta)
	{
		this.renderBackground(context);
		context.drawTexture(BACKGROUND_TEXTURE, backgroundPosX, backgroundPosY, 0, 0, BACKGROUND_WIDTH, BACKGROUND_HEIGHT, BACKGROUND_WIDTH, BACKGROUND_HEIGHT);
		context.getMatrices().push();
		context.getMatrices().translate(backgroundPosX + 5, backgroundPosY + 8, 0);
		context.getMatrices().scale(1.0f, NAMEPLATE_SCALE_Y, 1.0f);
		context.drawTexture(NAMEPLATE_TEXTURE, 0, 0, 0, 0, 238, 36, 256, 256);
		context.getMatrices().pop();
		renderNameplateText(context);
		renderMissingMaterials(context, mouseX, mouseY);

		super.render(context, mouseX, mouseY, delta);
	}

	public void setMissingMaterials(UUID settlerUUID, List<ItemStack> missingMaterials, String structureName, String structureCoords, String structureState)
	{
		if (!settler.getUuid().equals(settlerUUID))
			return;

		this.missingMaterials.clear();
		this.missingMaterials.addAll(missingMaterials);
		this.structureNameText = Text.literal(structureName);
		this.structureCoordsText = Text.literal(structureCoords);
		this.structureStateText = Text.literal(structureState);
		this.hasReceivedMissingMaterials = true;
	}

	private void requestMissingMaterials()
	{
		PacketByteBuf passedData = new PacketByteBuf(Unpooled.buffer());
		passedData.writeUuid(settler.getUuid());
		passedData.writeString(settler.getSettlerFaction());
		ClientPlayNetworking.send(FrontierPacketsServer.SETTLER_NEEDS_REQUEST_ID, passedData);
	}

	private void renderNameplateText(DrawContext context)
	{
		int leftX = backgroundPosX + 18;
		int rightX = backgroundPosX + 235;
		int topY = backgroundPosY + 20;
		int bottomY = backgroundPosY + 31;

		TextUtil.drawText(context, textRenderer, structureNameText, leftX, topY, new Color(255, 255, 255).getRGB(), true, true, 110, TextAlign.LEFT);
		TextUtil.drawText(context, textRenderer, structureCoordsText, leftX, bottomY, new Color(255, 255, 255).getRGB(), true, true, 110, TextAlign.LEFT);
		TextUtil.drawText(context, textRenderer, structureStateText, rightX, topY, new Color(255, 255, 255).getRGB(), true, true, 110, TextAlign.RIGHT);
		TextUtil.drawText(context, textRenderer, needMaterialsText, rightX, bottomY, LIGHT_RED, true, true, 110, TextAlign.RIGHT);
	}

	private void renderMissingMaterials(DrawContext context, int mouseX, int mouseY)
	{
		if (missingMaterials.isEmpty())
		{
			Text text = hasReceivedMissingMaterials ? noNeedsText : loadingText;
			TextUtil.drawText(context, textRenderer, text, backgroundPosX + (BACKGROUND_WIDTH / 2), backgroundPosY + 62, new Color(80, 80, 80).getRGB(), false, false, 238, TextAlign.CENTER);
			return;
		}

		int x = backgroundPosX + 10;
		int y = backgroundPosY + 55;

		for (int i = 0; i < missingMaterials.size(); i++)
		{
			ItemStack itemStack = missingMaterials.get(i);
			if (itemStack != null && !itemStack.isEmpty())
			{
				context.drawItem(itemStack, x, y);

				int count = Math.min(itemStack.getCount(), 999);
				String countString = String.valueOf(count);

				context.getMatrices().push();
				context.getMatrices().translate(0, 0, 200);
				context.drawText(this.textRenderer, countString, x + ITEM_SIZE - this.textRenderer.getWidth(countString), y + ITEM_SIZE - this.textRenderer.fontHeight, LIGHT_RED, true);
				context.getMatrices().pop();

				if (mouseX >= x && mouseX < x + ITEM_SIZE && mouseY >= y && mouseY < y + ITEM_SIZE)
				{
					int neededCount = itemStack.getOrCreateNbt().getInt("FrontierNeededCount");
					int architectHasCount = Math.max(0, neededCount - itemStack.getCount());
					context.drawTooltip(this.textRenderer, Text.literal(itemStack.getName().getString() + " (" + architectHasCount + "/" + neededCount + ")"), mouseX, mouseY);
				}
			}

			x += ITEM_SIZE + 7;
			if ((i + 1) % ITEMS_PER_ROW == 0)
			{
				x = backgroundPosX + 10;
				y += ITEM_SIZE + 6;
			}
		}
	}

	@Override
	public boolean shouldPause()
	{
		return false;
	}
}
