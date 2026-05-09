package com.frontier.gui;

import java.awt.Color;

import com.frontier.PlayerData;
import com.frontier.blueprint.BlueprintState;
import com.frontier.network.FrontierPacketsServer;

import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

public class BlueprintScreen extends Screen 
{
    private static final int MIN_STRUCTURE_NAME_LENGTH = 3;
    private static final int MAX_STRUCTURE_NAME_LENGTH = 16;
	public static final int UI_OFFSET_X = 0;
    public static final int UI_OFFSET_Y = 15;
    
	private static final Identifier BACKGROUND_TEXTURE = new Identifier("minecraft", "textures/gui/demo_background.png");
	public static final int BACKGROUND_WIDTH = 310;
    public static final int BACKGROUND_HEIGHT = 205;
    
    private int backgroundPosX;
    private int backgroundPosY;
	
    private Text titleText;
    private Text tip1Text;
    private Text tip2Text;
    private Text tip3Text;
    
    private ButtonWidget confirmButton;
    private ButtonWidget inspectButton;
    private ButtonWidget cancelButton;
    private TextFieldWidget nameField;

    BlueprintState blueprintState;
    
    public BlueprintScreen(BlueprintState blueprintState)
    {
        super(Text.literal("Blueprint Screen"));
        this.blueprintState = blueprintState;
    }
    
	@Override
    protected void init() 
    {
		backgroundPosX = ((this.width - BACKGROUND_WIDTH) / 2) + UI_OFFSET_X;
        backgroundPosY = ((this.height - BACKGROUND_HEIGHT) / 2) + UI_OFFSET_Y;
        
        titleText = Text.literal("Confirm Blueprint Placement").formatted(Formatting.BOLD).formatted(Formatting.UNDERLINE);
        tip1Text = Text.literal("Blue bounding box is the tier 0 size of the structure");
        tip2Text = Text.literal("Inspecting will allow you to view your placement");
        tip3Text = Text.literal("Right click the blueprint to come back to this menu");

        nameField = new TextFieldWidget(this.textRenderer, backgroundPosX + 91, backgroundPosY + 31, 128, 16, Text.literal("Structure Name"));
        nameField.setMaxLength(MAX_STRUCTURE_NAME_LENGTH);
        nameField.setText(getInitialStructureName());
        nameField.setChangedListener((text) ->
        {
            blueprintState.setStructureName(text);
            updateConfirmButtonState();
        });

        this.confirmButton = ButtonWidget.builder(Text.literal("Confirm"), button ->
        {
            PlayerEntity player = MinecraftClient.getInstance().player;
            PlayerData playerData = PlayerData.players.get(player.getUuid());

            PacketByteBuf passedData = new PacketByteBuf(Unpooled.buffer());
            passedData.writeString(playerData.getFaction());
            passedData.writeString(blueprintState.getName());
            passedData.writeString(nameField.getText());
            passedData.writeBlockPos(blueprintState.getPlacementPos());
            passedData.writeEnumConstant(blueprintState.getFacing());
            ClientPlayNetworking.send(FrontierPacketsServer.BLUEPRINT_PLACEMENT_ID, passedData);
            
            blueprintState.reset();
            MinecraftClient.getInstance().setScreen(null);
        }).dimensions(backgroundPosX + 232, backgroundPosY + 105, 60, 20).build();
        
        this.inspectButton = ButtonWidget.builder(Text.literal("Inspect"), button ->
        {
        	blueprintState.setInspecting(true);
            MinecraftClient.getInstance().setScreen(null);
        }).dimensions(backgroundPosX + 120, backgroundPosY + 105, 60, 20).build();
        
        this.cancelButton = ButtonWidget.builder(Text.literal("Cancel"), button ->
        {
        	blueprintState.reset();
            MinecraftClient.getInstance().setScreen(null);
        }).dimensions(backgroundPosX + 8, backgroundPosY + 105, 60, 20).build();

        updateConfirmButtonState();
        
        addDrawableChild(nameField);
        addDrawableChild(confirmButton);
        addDrawableChild(inspectButton);
        addDrawableChild(cancelButton);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) 
    {
        this.renderBackground(context);
        context.drawTexture(BACKGROUND_TEXTURE, backgroundPosX, backgroundPosY, 0, 0, BACKGROUND_WIDTH, BACKGROUND_HEIGHT, BACKGROUND_WIDTH, BACKGROUND_HEIGHT);

        context.drawText(this.textRenderer, titleText, (backgroundPosX + 68), (backgroundPosY + 10), new Color(255, 255, 255).getRGB(), true);
        context.drawText(this.textRenderer, tip1Text, (backgroundPosX + 16), (backgroundPosY + 55), new Color(80, 80, 80).getRGB(), false);
        context.drawText(this.textRenderer, tip2Text, (backgroundPosX + 31), (backgroundPosY + 70), new Color(80, 80, 80).getRGB(), false);
        context.drawText(this.textRenderer, tip3Text, (backgroundPosX + 23), (backgroundPosY + 85), new Color(80, 80, 80).getRGB(), false);
        context.drawText(this.textRenderer, Text.literal("Name:"), (backgroundPosX + 59), (backgroundPosY + 35), new Color(80, 80, 80).getRGB(), false);
        
        super.render(context, mouseX, mouseY, delta);
    }

    private String getInitialStructureName()
    {
        String structureName = blueprintState.getStructureName();
        return structureName == null || structureName.isEmpty() ? getDefaultStructureName(blueprintState.getName()) : structureName;
    }

    private void updateConfirmButtonState()
    {
        if (confirmButton == null || nameField == null)
            return;

        confirmButton.active = nameField.getText().trim().length() >= MIN_STRUCTURE_NAME_LENGTH;
        confirmButton.setTooltip(confirmButton.active ? null : Tooltip.of(Text.literal("Structure name requires at least 3 characters!")));
    }

    private String getDefaultStructureName(String blueprintName)
    {
        if (blueprintName == null)
            return "";

        return switch (blueprintName)
        {
            case "TOWNHALL" -> "Town Hall";
            case "WAREHOUSE" -> "Warehouse";
            case "HOUSE", "HOUSE_TINY" -> "House Tiny";
            case "HOUSE_SMALL" -> "House Small";
            case "HOUSE_MEDIUM" -> "House Medium";
            case "HOUSE_LARGE" -> "House Large";
            default -> formatStructureName(blueprintName);
        };
    }

    private String formatStructureName(String name)
    {
        String[] words = name.toLowerCase().split("_");
        StringBuilder displayName = new StringBuilder();
        for (String word : words)
        {
            if (word.isEmpty())
                continue;
            if (displayName.length() > 0)
                displayName.append(" ");
            displayName.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return displayName.toString();
    }
    
    @Override
    public boolean shouldPause() 
    {
    	return false;
    }
}
