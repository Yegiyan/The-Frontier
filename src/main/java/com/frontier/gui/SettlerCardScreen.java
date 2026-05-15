package com.frontier.gui;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.frontier.entities.settler.ArchitectEntity;
import com.frontier.entities.settler.FarmerEntity;
import com.frontier.gui.util.CheckboxElement;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.goals.architect.ArchitectState;
import com.frontier.gui.util.TextUtil;
import com.frontier.gui.util.TextureElement;
import com.frontier.gui.util.TextUtil.TextAlign;
import com.frontier.network.FrontierPacketsServer;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;

import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

public class SettlerCardScreen extends Screen
{
    public static final int UI_OFFSET_X = 0;
    public static final int UI_OFFSET_Y = 40;

    private static final Identifier BACKGROUND_TEXTURE = new Identifier("minecraft", "textures/gui/demo_background.png");
    public static final int BACKGROUND_WIDTH = 256;
    public static final int BACKGROUND_HEIGHT = 250;

    private static final Identifier NAMEPLATE_TEXTURE = new Identifier("minecraft", "textures/gui/social_interactions.png");
    private static final Identifier SLOT_TEXTURE = new Identifier("minecraft", "textures/gui/container/generic_54.png");
    private static final Identifier PROFESSION_TEXTURE = new Identifier("minecraft", "textures/item/writable_book.png");
    private static final Identifier NOTIFICATION_TEXTURE = new Identifier("minecraft", "textures/gui/unseen_notification.png");
    
    private static final Identifier SEPARATOR_TEXTURE = new Identifier("minecraft", "textures/gui/header_separator.png");
    private static final Identifier BARS_TEXTURE = new Identifier("minecraft", "textures/gui/bars.png");
    
    private static final Identifier HEALTH_TEXTURE = new Identifier("minecraft", "textures/gui/icons.png");
    private static final Identifier HUNGER_TEXTURE = new Identifier("minecraft", "textures/gui/icons.png");
    private static final Identifier MORALE_TEXTURE = new Identifier("minecraft", "textures/gui/icons.png");
    private static final Identifier SKILL_TEXTURE = new Identifier("minecraft", "textures/gui/icons.png");
    private static final int MAX_VISIBLE_NOTIFICATIONS = 9;
    private static final int NOTIFICATION_GRID_COLUMNS = 3;
    private static final int NOTIFICATION_GRID_GAP = 2;
    private static final int SINGLE_NOTIFICATION_X_OFFSET = 197;
    private static final int SINGLE_NOTIFICATION_Y_OFFSET = 114;

    List<TextureElement> textures = new ArrayList<>();
    List<TextureElement> barTextures = new ArrayList<>();
    
    private int backgroundPosX;
    private int backgroundPosY;

    private ButtonWidget cardButton;
    private ButtonWidget taskButton;
    private ButtonWidget architectButton;
    private CheckboxElement autoRepairCheckbox;
    private boolean toggleMenu = false;

    MinecraftProfileTexture portrait;
    Identifier skinTexture;

    private Text nameText;
    private String notificationTooltip = "Needs materials";
    private Text professionText;
    
    private Text healthText;
    private Text hungerText;
    private Text moraleText;
    private Text skillText;

    private SettlerEntity settler;
    private SimpleInventory inventory;

    public SettlerCardScreen(SettlerEntity settler)
    {
        super(Text.literal("Settler Card Screen"));
        this.settler = settler;
        this.inventory = settler.getInventory();
    }

    @Override
    protected void init()
    {
        backgroundPosX = ((this.width - BACKGROUND_WIDTH) / 2) + UI_OFFSET_X;
        backgroundPosY = ((this.height - BACKGROUND_HEIGHT) / 2) + UI_OFFSET_Y;
        sendGuiFocusState(true);
        textures.clear();
        barTextures.clear();
        if (hasMaterialNeed())
        	requestNotificationTooltip();

        barTextures.add(new TextureElement(NAMEPLATE_TEXTURE, (backgroundPosX + 5), (backgroundPosY + 8), 238, 36, 0, 0, 256, 256, null, 1.0f, 1.0f));
        
        textures.add(new TextureElement(PROFESSION_TEXTURE, (backgroundPosX + 216), (backgroundPosY + 20), 12, 12, "Profession", 1.0f, 1.0f));
        barTextures.add(new TextureElement(HEALTH_TEXTURE, (backgroundPosX + 14), (backgroundPosY + 48), 9, 9, 53, 0, 256, 256, "Health (" + (int) settler.getHealth() + " / 20)", 1.0f, 1.0f));
        barTextures.add(new TextureElement(HUNGER_TEXTURE, (backgroundPosX + 14), (backgroundPosY + 59), 9, 8, 53, 28, 256, 256, "Hunger", 1.0f, 1.0f));
        barTextures.add(new TextureElement(MORALE_TEXTURE, (backgroundPosX + 14), (backgroundPosY + 68), 9, 9, 161, 0, 256, 256, "Morale", 1.0f, 1.0f));
        barTextures.add(new TextureElement(SKILL_TEXTURE, (backgroundPosX + 14), (backgroundPosY + 78), 9, 9, 89, 0, 256, 256, "Skill", 1.0f, 1.0f));

        boolean isMale = settler.getSettlerGender().equals("Male");
        Identifier[] textures = settler.getTextures(isMale);
        int textureIndex = settler.getSettlerTexture();

        if (textures != null && textures.length > 0)
            skinTexture = textures[textureIndex];
        else
            skinTexture = DefaultSkinHelper.getTexture(settler.getUuid());

        nameText = Text.literal(settler.getSettlerFirstName() + " " + settler.getSettlerLastName());
        professionText = Text.literal(settler.getSettlerProfession());

        healthText = Text.literal(String.format("%.0f", (settler.getHealth() / 20.0f) * 100));
        hungerText = Text.literal(String.valueOf(settler.getSettlerHunger()));
        moraleText = Text.literal(String.valueOf(settler.getSettlerMorale()));
        skillText = Text.literal(String.valueOf(settler.getSettlerSkill()));

        this.cardButton = ButtonWidget.builder(Text.literal(settler.getSettlerFirstName()), button -> { toggleMenu = false; }).dimensions(backgroundPosX + 0, backgroundPosY - 25, 80, 20).build();
        this.taskButton = ButtonWidget.builder(Text.literal("Task List"), button -> { toggleMenu = true; }).dimensions(backgroundPosX + 168, backgroundPosY - 25, 80, 20).build();
        
        if (settler.getSettlerProfession().equals("Architect"))
        {
        	this.architectButton = ButtonWidget.builder(Text.literal("Profession"), button ->
        	{
        		PacketByteBuf passedData = new PacketByteBuf(Unpooled.buffer());
        		passedData.writeUuid(settler.getUuid());
                passedData.writeString(settler.getSettlerFaction());
        		ClientPlayNetworking.send(FrontierPacketsServer.SETTLEMENT_RESOURCES_REQUEST_ARCHITECT_ID, passedData);
        	}).dimensions(backgroundPosX + 84, backgroundPosY - 25, 80, 20).build();
        	addDrawableChild(architectButton);
        	this.autoRepairCheckbox = new CheckboxElement(backgroundPosX + 16, backgroundPosY + 38, "Auto Repair", 0.50f);
        }

        addDrawableChild(cardButton);
        addDrawableChild(taskButton);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) 
    {
        this.renderBackground(context);
        context.drawTexture(BACKGROUND_TEXTURE, backgroundPosX, backgroundPosY, 0, 0, BACKGROUND_WIDTH, BACKGROUND_HEIGHT, BACKGROUND_WIDTH, BACKGROUND_HEIGHT);

        if (toggleMenu)
        {
            cardButton.active = true;
            taskButton.active = false;

            if (settler instanceof ArchitectEntity architect)
            {
            	if (autoRepairCheckbox != null)
            		autoRepairCheckbox.setChecked(architect.isAutoRepairEnabled());

            	//TextUtil.drawText(context, textRenderer, Text.literal("TASKS").formatted(), backgroundPosX + 14, backgroundPosY + 16, new Color(255, 255, 255).getRGB(), true, true, 140, TextAlign.LEFT);
            	autoRepairCheckbox.render(context, textRenderer);
            }
        }

        else
        {
            cardButton.active = false;
            taskButton.active = true;

            int inventoryStartX = backgroundPosX + 11;
            int inventoryStartY = backgroundPosY + 102;
            for (int i = 0; i < inventory.size(); i++)
            {
                ItemStack stack = inventory.getStack(i);
                int slotX = inventoryStartX + (i % 9) * 18;
                int slotY = inventoryStartY + (i / 9) * 18;
                drawSlot(stack, slotX, slotY, context);
            }
            
            for (TextureElement element : barTextures)
            {
                element.drawRect(context);
                if (element.isMouseOver(mouseX, mouseY))
                	TextUtil.renderTooltip(context, this.textRenderer, element.getToolTip(), mouseX, mouseY);
            }
            
            for (TextureElement element : textures)
            {
                element.draw(context);
                if (element.isMouseOver(mouseX, mouseY))
                	TextUtil.renderTooltip(context, this.textRenderer, element.getToolTip(), mouseX, mouseY);
            }

            if (hasNotifications())
            {
            	renderNotifications(context, mouseX, mouseY);
            }
            
            context.drawTexture(skinTexture, (backgroundPosX + 20), (backgroundPosY + 22), 8, 8, 8, 8, 64, 64);

            context.drawText(this.textRenderer, nameText, (backgroundPosX + 35), (backgroundPosY + 22), new Color(255, 255, 255).getRGB(), true);
            TextUtil.drawText(context, textRenderer, professionText, backgroundPosX + 212, backgroundPosY + 22, new Color(255, 255, 255).getRGB(), true, true, 145, TextAlign.RIGHT);
            
            drawBar(context, backgroundPosX + 29, backgroundPosY + 50, settler.getHealth() / 20.0f, 4);
            drawBar(context, backgroundPosX + 29, backgroundPosY + 60, settler.getSettlerHunger() / 100.0f, 12);
            drawBar(context, backgroundPosX + 29, backgroundPosY + 70, settler.getSettlerMorale() / 100.0f, 8);
            drawBar(context, backgroundPosX + 29, backgroundPosY + 80, settler.getSettlerSkill() / 100.0f, 6);
            
            hungerText = Text.literal(String.valueOf(settler.getSettlerHunger()));
            moraleText = Text.literal(String.valueOf(settler.getSettlerMorale()));
            context.drawText(this.textRenderer, healthText, (backgroundPosX + 218), (backgroundPosY + 49), new Color(65, 65, 65).getRGB(), false);
            context.drawText(this.textRenderer, hungerText, (backgroundPosX + 218), (backgroundPosY + 59), new Color(65, 65, 65).getRGB(), false);
            context.drawText(this.textRenderer, moraleText, (backgroundPosX + 218), (backgroundPosY + 69), new Color(65, 65, 65).getRGB(), false);
            context.drawText(this.textRenderer, skillText, (backgroundPosX + 218), (backgroundPosY + 79), new Color(65, 65, 65).getRGB(), false);
            
            context.drawTexture(SEPARATOR_TEXTURE, (backgroundPosX + 10), (backgroundPosY + 93), 0, 0, 225, 2, 32, 2);
        }

        super.render(context, mouseX, mouseY, delta);
    }

    private void drawSlot(ItemStack stack, int x, int y, DrawContext context)
    {
        context.drawTexture(SLOT_TEXTURE, x - 1, y - 1, 25, 35, 18, 18);
        if (!stack.isEmpty())
        {
            context.drawItem(stack, x, y);
            context.drawItemInSlot(textRenderer, stack, x, y);
        }
    }

    private void drawBar(DrawContext context, int x, int y, float value, int barIndex)
    {
        int barHeight = 5;
        int barWidth = (int) (182 * value);
        
        context.drawTexture(BARS_TEXTURE, x, y, 0, 5 * barIndex, 182, barHeight);
        context.drawTexture(BARS_TEXTURE, x, y, 0, 5 * (barIndex + 1), barWidth, barHeight);
    }

    @Override
    public void tick()
    {
        super.tick();
        if (this.settler != null && this.settler.isAlive() && this.settler.age % 20 == 0)
        {
        	sendGuiFocusState(true);
        	if (!toggleMenu && hasMaterialNeed())
        		requestNotificationTooltip();
        }
        if (this.settler.isDead() || !this.settler.isAlive() || this.settler.isRemoved())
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

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button)
    {
    	NotificationEntry clickedNotification = getClickedNotification((int) mouseX, (int) mouseY);
    	if (!toggleMenu && clickedNotification != null)
    	{
    		openNotification(clickedNotification);
    		return true;
    	}

    	if (toggleMenu && autoRepairCheckbox != null && settler instanceof ArchitectEntity architect && autoRepairCheckbox.isMouseOver((int) mouseX, (int) mouseY))
    	{
    		boolean autoRepairEnabled = !architect.isAutoRepairEnabled();
    		autoRepairCheckbox.setChecked(autoRepairEnabled);
    		architect.setAutoRepairEnabled(autoRepairEnabled);

    		PacketByteBuf passedData = new PacketByteBuf(Unpooled.buffer());
    		passedData.writeUuid(architect.getUuid());
    		passedData.writeString(architect.getSettlerFaction());
    		passedData.writeBoolean(autoRepairEnabled);
    		ClientPlayNetworking.send(FrontierPacketsServer.TOGGLE_ARCHITECT_AUTO_REPAIR_ID, passedData);
    		return true;
    	}

    	return super.mouseClicked(mouseX, mouseY, button);
    }

    private boolean hasMaterialNeed()
    {
    	return settler instanceof ArchitectEntity architect && architect.getState() == ArchitectState.GATHER_MATERIALS;
    }

    private boolean hasBedNeed()
    {
    	return settler.needsClaimedBed();
    }

    private boolean hasNotifications()
    {
    	return !getNotifications().isEmpty();
    }

    private List<NotificationEntry> getNotifications()
    {
    	List<NotificationEntry> notifications = new ArrayList<>();

    	if (hasMaterialNeed())
    		notifications.add(new NotificationEntry(getNotificationTooltip(), NotificationAction.OPEN_NEEDS));
    	if (hasBedNeed())
    		notifications.add(new NotificationEntry("Needs a bed to claim", NotificationAction.NONE));
    	if (settler.needsFood())
    		notifications.add(new NotificationEntry("Needs food", NotificationAction.NONE));
		if (hasHoeNeed())
			notifications.add(new NotificationEntry(((FarmerEntity) settler).getHoeNeedTooltip(), NotificationAction.NONE));

    	return notifications;
    }

	private boolean hasHoeNeed()
	{
		return settler instanceof FarmerEntity farmer && farmer.needsUsableHoe();
	}

    private String getNotificationTooltip()
    {
    	if (hasMaterialNeed())
    		return notificationTooltip;

    	return "Needs attention!";
    }

    public void setNotificationNeed(UUID settlerUUID, String structureName, String structureState)
	{
		if (!settler.getUuid().equals(settlerUUID))
			return;

		String action = switch (structureState)
		{
			case "Constructing" -> "construct";
			case "Repairing" -> "repair";
			case "Upgrading" -> "upgrade";
			default -> "gather materials";
		};

		if (structureName != null && !structureName.isBlank() && !"gather materials".equals(action))
			notificationTooltip = "Needs materials to " + action + " " + structureName;
		else
			notificationTooltip = "Needs materials";
	}

    private void renderNotifications(DrawContext context, int mouseX, int mouseY)
    {
    	List<NotificationEntry> notifications = getNotifications();
    	for (int i = 0; i < Math.min(notifications.size(), MAX_VISIBLE_NOTIFICATIONS); i++)
    	{
    		TextureElement notificationTexture = createNotificationTexture(notifications.get(i), i, notifications.size());
    		notificationTexture.draw(context);
    		if (notificationTexture.isMouseOver(mouseX, mouseY))
    			TextUtil.renderTooltip(context, this.textRenderer, notificationTexture.getToolTip(), mouseX, mouseY);
    	}
    }

    private NotificationEntry getClickedNotification(int mouseX, int mouseY)
    {
    	List<NotificationEntry> notifications = getNotifications();
    	for (int i = 0; i < Math.min(notifications.size(), MAX_VISIBLE_NOTIFICATIONS); i++)
    	{
    		NotificationEntry notification = notifications.get(i);
    		if (createNotificationTexture(notification, i, notifications.size()).isMouseOver(mouseX, mouseY))
    			return notification;
    	}

    	return null;
    }

    private TextureElement createNotificationTexture(NotificationEntry notification, int index, int notificationCount)
    {
    	if (notificationCount <= 1)
    		return new TextureElement(NOTIFICATION_TEXTURE, backgroundPosX + SINGLE_NOTIFICATION_X_OFFSET, backgroundPosY + SINGLE_NOTIFICATION_Y_OFFSET, 12, 12, notification.tooltip, 2.0f, 2.0f);

    	float scale = getNotificationScale(notificationCount);
    	int scaledSize = (int) (12 * scale);
    	int cellSize = scaledSize + NOTIFICATION_GRID_GAP;
    	int column = index % NOTIFICATION_GRID_COLUMNS;
    	int row = index / NOTIFICATION_GRID_COLUMNS;
    	int x = backgroundPosX + SINGLE_NOTIFICATION_X_OFFSET + (column * cellSize);
    	int y = backgroundPosY + SINGLE_NOTIFICATION_Y_OFFSET + (row * cellSize);

    	return new TextureElement(NOTIFICATION_TEXTURE, x, y, 12, 12, notification.tooltip, scale, scale);
    }

    private float getNotificationScale(int notificationCount)
    {
    	if (notificationCount <= 4)
    		return 1.0f;
    	if (notificationCount <= 6)
    		return 0.85f;
    	return 0.75f;
    }

    private void openNotification(NotificationEntry notification)
    {
    	if (notification.action == NotificationAction.OPEN_NEEDS)
    		MinecraftClient.getInstance().setScreen(new SettlerNeedsScreen(settler));
    }

    private void requestNotificationTooltip()
    {
    	if (this.client == null || this.client.player == null || this.settler == null)
    		return;

    	PacketByteBuf passedData = new PacketByteBuf(Unpooled.buffer());
    	passedData.writeUuid(settler.getUuid());
    	passedData.writeString(settler.getSettlerFaction());
    	ClientPlayNetworking.send(FrontierPacketsServer.SETTLER_NEEDS_REQUEST_ID, passedData);
    }
    
    private void sendGuiFocusState(boolean isOpen)
    {
    	if (this.client == null || this.client.player == null || this.settler == null)
    		return;
    	
    	PacketByteBuf passedData = new PacketByteBuf(Unpooled.buffer());
    	passedData.writeUuid(this.settler.getUuid());
    	passedData.writeBoolean(isOpen);
    	ClientPlayNetworking.send(FrontierPacketsServer.SETTLER_GUI_FOCUS_ID, passedData);
    }

    private enum NotificationAction
    {
    	OPEN_NEEDS,
    	NONE
    }

    private static class NotificationEntry
    {
    	private final String tooltip;
    	private final NotificationAction action;

    	private NotificationEntry(String tooltip, NotificationAction action)
    	{
    		this.tooltip = tooltip;
    		this.action = action;
    	}
    }
}
