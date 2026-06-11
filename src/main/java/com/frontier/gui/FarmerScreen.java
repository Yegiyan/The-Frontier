package com.frontier.gui;

import com.frontier.entities.settler.FarmerEntity;
import com.frontier.network.FrontierPayloads;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

public class FarmerScreen extends FrontierScreen
{
	public static final int UI_OFFSET_X = 0;
	public static final int UI_OFFSET_Y = ArchitectScreen.UI_OFFSET_Y;

	private static final Identifier BACKGROUND_TEXTURE = Identifier.of("minecraft", "textures/gui/demo_background.png");
	public static final int BACKGROUND_WIDTH = ArchitectScreen.BACKGROUND_WIDTH;
	public static final int BACKGROUND_HEIGHT = ArchitectScreen.BACKGROUND_HEIGHT;

	private final FarmerEntity farmer;
	private int backgroundPosX;
	private int backgroundPosY;
	private ButtonWidget farmerButton;
	private ButtonWidget professionButton;

	public FarmerScreen(FarmerEntity farmer)
	{
		super(Text.literal("Farmer Screen"));
		this.farmer = farmer;
	}

	@Override
	protected void init()
	{
		backgroundPosX = ((this.width - BACKGROUND_WIDTH) / 2) + UI_OFFSET_X;
		backgroundPosY = ((this.height - BACKGROUND_HEIGHT) / 2) + UI_OFFSET_Y;
		sendGuiFocusState(true);

		farmerButton = ButtonWidget.builder(Text.literal(farmer.getSettlerFirstName()), button ->
		{
			MinecraftClient.getInstance().setScreen(new SettlerCardScreen(farmer));
		}).dimensions(backgroundPosX + 0, backgroundPosY - 25, 80, 20).build();

		professionButton = ButtonWidget.builder(Text.literal("Profession"), button -> {}).dimensions(backgroundPosX + 84, backgroundPosY - 25, 80, 20).build();
		professionButton.active = false;

		addDrawableChild(farmerButton);
		addDrawableChild(professionButton);
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta)
	{
		FrontierScreenBackground.render(context, this.width, this.height);
		context.drawTexture(BACKGROUND_TEXTURE, backgroundPosX, backgroundPosY, 0, 0, BACKGROUND_WIDTH, BACKGROUND_HEIGHT, BACKGROUND_WIDTH, BACKGROUND_HEIGHT);
		super.render(context, mouseX, mouseY, delta);
	}

	@Override
	public void tick()
	{
		super.tick();
		if (farmer != null && farmer.isAlive() && farmer.age % 20 == 0)
			sendGuiFocusState(true);
		if (farmer == null || farmer.isDead() || !farmer.isAlive() || farmer.isRemoved())
			MinecraftClient.getInstance().setScreen(null);
	}

	@Override
	public boolean shouldPause()
	{
		return false;
	}

	@Override
	public void removed()
	{
		sendGuiFocusState(false);
		super.removed();
	}

	private void sendGuiFocusState(boolean isOpen)
	{
		if (this.client == null || this.client.player == null || this.farmer == null)
			return;

		ClientPlayNetworking.send(new FrontierPayloads.SettlerGuiFocus(this.farmer.getUuid(), isOpen));
	}
}
