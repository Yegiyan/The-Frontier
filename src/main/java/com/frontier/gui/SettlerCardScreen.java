package com.frontier.gui;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.frontier.entities.settler.ArchitectEntity;
import com.frontier.entities.settler.FarmerEntity;
import com.frontier.entities.settler.LumberjackEntity;
import com.frontier.gui.util.CheckboxElement;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.gui.util.TextUtil;
import com.frontier.gui.util.TextureElement;
import com.frontier.gui.util.TextUtil.TextAlign;
import com.frontier.network.FrontierPayloads;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

public class SettlerCardScreen extends FrontierScreen
{
    public static final int UI_OFFSET_X = 0;
    public static final int UI_OFFSET_Y = 40;

    private static final Identifier BACKGROUND_TEXTURE = Identifier.of("minecraft", "textures/gui/demo_background.png");
    public static final int BACKGROUND_WIDTH = 256;
    public static final int BACKGROUND_HEIGHT = 250;

    private static final Identifier NAMEPLATE_TEXTURE = Identifier.of("minecraft", "social_interactions/background");
    private static final Identifier SLOT_TEXTURE = Identifier.of("minecraft", "textures/gui/container/generic_54.png");
    private static final Identifier PROFESSION_TEXTURE = Identifier.of("minecraft", "textures/item/writable_book.png");
    private static final Identifier NOTIFICATION_TEXTURE = Identifier.of("minecraft", "icon/unseen_notification");
    
    private static final Identifier SEPARATOR_TEXTURE = Identifier.of("minecraft", "textures/gui/header_separator.png");
    private static final Identifier HEALTH_TEXTURE = Identifier.of("minecraft", "hud/heart/full");
    private static final Identifier HUNGER_TEXTURE = Identifier.of("minecraft", "hud/food_full");
    private static final Identifier MORALE_TEXTURE = Identifier.of("minecraft", "icon/accessibility");
    private static final Identifier SKILL_TEXTURE = Identifier.of("minecraft", "icon/search");
    private static final Identifier HEALTH_BAR_BACKGROUND_TEXTURE = Identifier.of("minecraft", "boss_bar/red_background");
    private static final Identifier HEALTH_BAR_PROGRESS_TEXTURE = Identifier.of("minecraft", "boss_bar/red_progress");
    private static final Identifier HUNGER_BAR_BACKGROUND_TEXTURE = Identifier.of("minecraft", "boss_bar/white_background");
    private static final Identifier HUNGER_BAR_PROGRESS_TEXTURE = Identifier.of("minecraft", "boss_bar/white_progress");
    private static final Identifier MORALE_BAR_BACKGROUND_TEXTURE = Identifier.of("minecraft", "boss_bar/yellow_background");
    private static final Identifier MORALE_BAR_PROGRESS_TEXTURE = Identifier.of("minecraft", "boss_bar/yellow_progress");
    private static final Identifier SKILL_BAR_BACKGROUND_TEXTURE = Identifier.of("minecraft", "boss_bar/pink_background");
    private static final Identifier SKILL_BAR_PROGRESS_TEXTURE = Identifier.of("minecraft", "boss_bar/pink_progress");

    private static final int MAX_VISIBLE_NOTIFICATIONS = 9;
    private static final int NOTIFICATION_GRID_COLUMNS = 3;
    private static final int NOTIFICATION_GRID_GAP = 3;
    private static final int NOTIFICATION_AREA_X_OFFSET = 174;
    private static final int NOTIFICATION_AREA_Y_OFFSET = 101;
    private static final int NOTIFICATION_AREA_WIDTH = 68;
    private static final int NOTIFICATION_AREA_HEIGHT = 54;
    private static final int NOTIFICATION_TEXTURE_SIZE = 10;
    private static final int SMALL_NOTIFICATION_SIZE = 16;
    private static final int LARGE_NOTIFICATION_SIZE = 24;
    private static final int NOTIFICATION_SCROLLBAR_WIDTH = 2;
    private static final int NOTIFICATION_SCROLLBAR_HEIGHT = NOTIFICATION_AREA_HEIGHT;
    private static final int NOTIFICATION_SCROLLBAR_X_OFFSET = NOTIFICATION_AREA_X_OFFSET + 67;
    private static final int NOTIFICATION_SCROLLBAR_MIN_HEIGHT = 10;
    private static final int NOTIFICATION_HOVER_COLOR = 0xFFFFF050;

    List<TextureElement> textures = new ArrayList<>();
    List<TextureElement> barTextures = new ArrayList<>();
    
    private int backgroundPosX;
    private int backgroundPosY;

    private ButtonWidget cardButton;
    private ButtonWidget taskButton;
    private ButtonWidget professionButton;
    private CheckboxElement autoRepairCheckbox;
    private CheckboxElement farmNormalPlotsCheckbox;
    private CheckboxElement farmCustomPlotsCheckbox;
    private boolean toggleMenu = false;
    private int notificationScrollOffset = 0;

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

    static SettlerCardScreen forTaskList(SettlerEntity settler)
    {
        SettlerCardScreen screen = new SettlerCardScreen(settler);
        screen.toggleMenu = true;
        return screen;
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

        barTextures.add(TextureElement.guiTexture(NAMEPLATE_TEXTURE, (backgroundPosX + 5), (backgroundPosY + 8), 238, 36, null, 1.0f, 1.0f));
        
        textures.add(new TextureElement(PROFESSION_TEXTURE, (backgroundPosX + 216), (backgroundPosY + 20), 12, 12, "Profession", 0.9f, 0.9f));
        barTextures.add(TextureElement.guiTexture(HEALTH_TEXTURE, (backgroundPosX + 14), (backgroundPosY + 49), 9, 9, "Health (" + (int) settler.getHealth() + " / 20)", 1.0f, 1.0f));
        barTextures.add(TextureElement.guiTexture(HUNGER_TEXTURE, (backgroundPosX + 14), (backgroundPosY + 59), 9, 9, "Hunger", 1.0f, 1.0f));
        barTextures.add(TextureElement.guiTexture(MORALE_TEXTURE, (backgroundPosX + 14), (backgroundPosY + 69), 9, 9, "Morale", 0.91f, 0.91f));
        barTextures.add(TextureElement.guiTexture(SKILL_TEXTURE, (backgroundPosX + 14), (backgroundPosY + 78), 9, 9, "Skill", 0.9f, 0.9f));

        boolean isMale = settler.getSettlerGender().equals("Male");
        Identifier[] settlerTextures = settler.getTextures(isMale);

        if (settlerTextures != null && settlerTextures.length > 0)
        {
            int textureIndex = Math.floorMod(settler.getSettlerTexture(), settlerTextures.length);
            skinTexture = settlerTextures[textureIndex];
        }
        else
            skinTexture = DefaultSkinHelper.getTexture();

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
        	this.professionButton = ButtonWidget.builder(Text.literal("Profession"), button ->
        	{
				ClientPlayNetworking.send(new FrontierPayloads.SettlementResourcesRequestArchitect(settler.getUuid(), settler.getSettlerFaction()));
        	}).dimensions(backgroundPosX + 84, backgroundPosY - 25, 80, 20).build();
        	addDrawableChild(professionButton);
        	this.autoRepairCheckbox = new CheckboxElement(backgroundPosX + 16, backgroundPosY + 38, "Auto Repair", 0.50f);
        }
        else if (settler instanceof FarmerEntity farmer)
        {
        	this.professionButton = ButtonWidget.builder(Text.literal("Profession"), button ->
        	{
        		MinecraftClient.getInstance().setScreen(new FarmerScreen(farmer));
        	}).dimensions(backgroundPosX + 84, backgroundPosY - 25, 80, 20).build();
        	addDrawableChild(professionButton);
        	this.farmNormalPlotsCheckbox = new CheckboxElement(backgroundPosX + 16, backgroundPosY + 38, "Farm on Normal Plots", 0.50f);
        	this.farmCustomPlotsCheckbox = new CheckboxElement(backgroundPosX + 16, backgroundPosY + 56, "Farm on Custom Plots", 0.50f);
        }
        else if (settler instanceof LumberjackEntity lumberjack)
        {
            this.professionButton = ButtonWidget.builder(Text.literal("Profession"), button ->
                MinecraftClient.getInstance().setScreen(new LumberjackScreen(lumberjack))
            ).dimensions(backgroundPosX + 84, backgroundPosY - 25, 80, 20).build();
            addDrawableChild(professionButton);
        }

        addDrawableChild(cardButton);
        addDrawableChild(taskButton);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) 
    {
        FrontierScreenBackground.render(context, this.width, this.height);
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
            else if (settler instanceof FarmerEntity farmer)
            {
            	if (farmNormalPlotsCheckbox != null)
            	{
            		farmNormalPlotsCheckbox.setChecked(farmer.shouldFarmNormalPlots());
            		farmNormalPlotsCheckbox.render(context, textRenderer);
            	}

            	if (farmCustomPlotsCheckbox != null)
            	{
            		farmCustomPlotsCheckbox.setChecked(farmer.shouldFarmCustomPlots());
            		farmCustomPlotsCheckbox.render(context, textRenderer);
            	}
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
        int barWidth = (int) (182 * Math.max(0.0f, Math.min(1.0f, value)));
        
        context.drawGuiTexture(getBarBackgroundTexture(barIndex), x, y, 182, barHeight);
        context.drawGuiTexture(getBarProgressTexture(barIndex), 182, barHeight, 0, 0, x, y, barWidth, barHeight);
    }

    private Identifier getBarBackgroundTexture(int barIndex)
    {
    	return switch (barIndex)
    	{
    		case 4 -> HEALTH_BAR_BACKGROUND_TEXTURE;
    		case 12 -> HUNGER_BAR_BACKGROUND_TEXTURE;
    		case 8 -> MORALE_BAR_BACKGROUND_TEXTURE;
    		case 6 -> SKILL_BAR_BACKGROUND_TEXTURE;
    		default -> HEALTH_BAR_BACKGROUND_TEXTURE;
    	};
    }

    private Identifier getBarProgressTexture(int barIndex)
    {
    	return switch (barIndex)
    	{
    		case 4 -> HEALTH_BAR_PROGRESS_TEXTURE;
    		case 12 -> HUNGER_BAR_PROGRESS_TEXTURE;
    		case 8 -> MORALE_BAR_PROGRESS_TEXTURE;
    		case 6 -> SKILL_BAR_PROGRESS_TEXTURE;
    		default -> HEALTH_BAR_PROGRESS_TEXTURE;
    	};
    }

    @Override
    public void tick()
    {
        super.tick();
        if (this.settler == null)
        {
        	MinecraftClient.getInstance().setScreen(null);
        	return;
        }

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

			ClientPlayNetworking.send(new FrontierPayloads.ToggleArchitectAutoRepair(architect.getUuid(), architect.getSettlerFaction(), autoRepairEnabled));
    		return true;
    	}

    	if (toggleMenu && settler instanceof FarmerEntity farmer)
    	{
    		if (farmNormalPlotsCheckbox != null && farmNormalPlotsCheckbox.isMouseOver((int) mouseX, (int) mouseY))
    		{
    			boolean farmNormalPlots = !farmer.shouldFarmNormalPlots();
    			farmNormalPlotsCheckbox.setChecked(farmNormalPlots);
    			farmer.setFarmNormalPlots(farmNormalPlots);
    			ClientPlayNetworking.send(new FrontierPayloads.ToggleFarmerFarmPlotTypes(farmer.getUuid(), farmer.getSettlerFaction(), farmNormalPlots, farmer.shouldFarmCustomPlots()));
    			return true;
    		}

    		if (farmCustomPlotsCheckbox != null && farmCustomPlotsCheckbox.isMouseOver((int) mouseX, (int) mouseY))
    		{
    			boolean farmCustomPlots = !farmer.shouldFarmCustomPlots();
    			farmCustomPlotsCheckbox.setChecked(farmCustomPlots);
    			farmer.setFarmCustomPlots(farmCustomPlots);
    			ClientPlayNetworking.send(new FrontierPayloads.ToggleFarmerFarmPlotTypes(farmer.getUuid(), farmer.getSettlerFaction(), farmer.shouldFarmNormalPlots(), farmCustomPlots));
    			return true;
    		}
    	}

    	return super.mouseClicked(mouseX, mouseY, button);
    }

    private boolean hasMaterialNeed()
    {
    	return settler instanceof ArchitectEntity architect && architect.needsMaterials();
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

        // notifications.add(new NotificationEntry("Test alert", NotificationAction.NONE));

    	if (hasMaterialNeed())
    		notifications.add(new NotificationEntry(getNotificationTooltip(), NotificationAction.OPEN_NEEDS));
    	if (hasBedNeed())
    		notifications.add(new NotificationEntry("Needs a bed to claim", NotificationAction.NONE));
    	if (settler.needsFood())
    		notifications.add(new NotificationEntry("Needs food", NotificationAction.NONE));
		if (hasHoeNeed())
			notifications.add(new NotificationEntry(((FarmerEntity) settler).getHoeNeedTooltip(), NotificationAction.NONE));
		if (hasAxeNeed())
			notifications.add(new NotificationEntry(((LumberjackEntity) settler).getAxeNeedTooltip(), NotificationAction.NONE));

    	return notifications;
    }

	private boolean hasHoeNeed()
	{
		return settler instanceof FarmerEntity farmer && farmer.needsUsableHoe();
	}

	private boolean hasAxeNeed()
	{
		return settler instanceof LumberjackEntity lumberjack && lumberjack.needsUsableAxe();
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
    	updateNotificationScrollbar(notifications.size());

    	int startIndex = getNotificationStartIndex();
    	int visibleNotificationCount = Math.min(MAX_VISIBLE_NOTIFICATIONS, notifications.size() - startIndex);
    	for (int i = 0; i < visibleNotificationCount; i++)
    	{
    		NotificationEntry notification = notifications.get(startIndex + i);
    		TextureElement notificationTexture = createNotificationTexture(notification, i, visibleNotificationCount);
    		notificationTexture.draw(context);
    		if (notification.isClickable() && notificationTexture.isMouseOver(mouseX, mouseY))
    			renderNotificationHoverHighlight(context, notificationTexture);
    		if (notificationTexture.isMouseOver(mouseX, mouseY))
    			TextUtil.renderTooltip(context, this.textRenderer, notificationTexture.getToolTip(), mouseX, mouseY);
    	}

    	renderNotificationScrollbar(context, notifications.size());
    }

    private NotificationEntry getClickedNotification(int mouseX, int mouseY)
    {
    	List<NotificationEntry> notifications = getNotifications();
    	updateNotificationScrollbar(notifications.size());

    	int startIndex = getNotificationStartIndex();
    	int visibleNotificationCount = Math.min(MAX_VISIBLE_NOTIFICATIONS, notifications.size() - startIndex);
    	for (int i = 0; i < visibleNotificationCount; i++)
    	{
    		NotificationEntry notification = notifications.get(startIndex + i);
    		if (notification.isClickable() && createNotificationTexture(notification, i, visibleNotificationCount).isMouseOver(mouseX, mouseY))
    			return notification;
    	}

    	return null;
    }

    private TextureElement createNotificationTexture(NotificationEntry notification, int index, int notificationCount)
    {
    	int scaledSize = getNotificationSize(notificationCount);
    	int columns = getNotificationColumnCount(notificationCount);
    	int rows = MathHelper.ceil((float) notificationCount / columns);
    	int row = index / columns;
    	int column = index % columns;
    	int columnsInRow = row == rows - 1 ? notificationCount - (row * columns) : columns;
    	int rowWidth = getNotificationGroupSize(columnsInRow, scaledSize);
    	int groupHeight = getNotificationGroupSize(rows, scaledSize);
    	int areaX = backgroundPosX + NOTIFICATION_AREA_X_OFFSET;
    	int areaY = backgroundPosY + NOTIFICATION_AREA_Y_OFFSET;
    	int x = areaX + ((NOTIFICATION_AREA_WIDTH - rowWidth) / 2) + (column * (scaledSize + NOTIFICATION_GRID_GAP));
    	int y = areaY + ((NOTIFICATION_AREA_HEIGHT - groupHeight) / 2) + (row * (scaledSize + NOTIFICATION_GRID_GAP));
    	float scale = scaledSize / (float) NOTIFICATION_TEXTURE_SIZE;

    	return TextureElement.guiTexture(NOTIFICATION_TEXTURE, x, y, NOTIFICATION_TEXTURE_SIZE, NOTIFICATION_TEXTURE_SIZE, notification.tooltip, scale, scale);
    }

    private void renderNotificationHoverHighlight(DrawContext context, TextureElement notificationTexture)
    {
    	int x = notificationTexture.getX() - 1;
    	int y = notificationTexture.getY() - 1;
    	int width = notificationTexture.getScaledWidth() + 2;
    	int height = notificationTexture.getScaledHeight() + 2;
    	context.fill(x, y, x + width, y + 1, NOTIFICATION_HOVER_COLOR);
    	context.fill(x, y + height - 1, x + width, y + height, NOTIFICATION_HOVER_COLOR);
    	context.fill(x, y, x + 1, y + height, NOTIFICATION_HOVER_COLOR);
    	context.fill(x + width - 1, y, x + width, y + height, NOTIFICATION_HOVER_COLOR);
    }

    private int getNotificationSize(int notificationCount)
    {
    	return notificationCount >= 3 ? SMALL_NOTIFICATION_SIZE : LARGE_NOTIFICATION_SIZE;
    }

    private int getNotificationColumnCount(int notificationCount)
    {
    	if (notificationCount == 4)
    		return 2;

    	return Math.min(notificationCount, NOTIFICATION_GRID_COLUMNS);
    }

    private int getNotificationGroupSize(int itemCount, int itemSize)
    {
    	if (itemCount <= 0)
    		return 0;

    	return itemCount * itemSize + (itemCount - 1) * NOTIFICATION_GRID_GAP;
    }

    private void renderNotificationScrollbar(DrawContext context, int notificationCount)
    {
    	int totalRows = getNotificationRowCount(notificationCount);
    	int maxScroll = getMaxNotificationScroll(notificationCount);
    	if (maxScroll <= 0)
    		return;

    	int visibleRows = Math.min(totalRows, MAX_VISIBLE_NOTIFICATIONS / NOTIFICATION_GRID_COLUMNS);
    	int scrollbarHeight = Math.max(NOTIFICATION_SCROLLBAR_HEIGHT * visibleRows / totalRows, NOTIFICATION_SCROLLBAR_MIN_HEIGHT);
    	int scrollbarX = backgroundPosX + NOTIFICATION_SCROLLBAR_X_OFFSET;
    	int scrollbarY = backgroundPosY + NOTIFICATION_AREA_Y_OFFSET + (NOTIFICATION_SCROLLBAR_HEIGHT - scrollbarHeight) * notificationScrollOffset / maxScroll;
    	context.fill(scrollbarX, scrollbarY, scrollbarX + NOTIFICATION_SCROLLBAR_WIDTH, scrollbarY + scrollbarHeight, new Color(145, 145, 145).getRGB());
    }

    private void updateNotificationScrollbar(int notificationCount)
    {
    	notificationScrollOffset = MathHelper.clamp(notificationScrollOffset, 0, getMaxNotificationScroll(notificationCount));
    }

    private int getNotificationStartIndex()
    {
    	return notificationScrollOffset * NOTIFICATION_GRID_COLUMNS;
    }

    private int getMaxNotificationScroll(int notificationCount)
    {
    	int visibleRows = MAX_VISIBLE_NOTIFICATIONS / NOTIFICATION_GRID_COLUMNS;
    	return Math.max(0, getNotificationRowCount(notificationCount) - visibleRows);
    }

    private int getNotificationRowCount(int notificationCount)
    {
    	return MathHelper.ceil((float) notificationCount / NOTIFICATION_GRID_COLUMNS);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount)
    {
    	if (!toggleMenu && isMouseOverNotificationArea((int) mouseX, (int) mouseY))
    	{
    		int maxScroll = getMaxNotificationScroll(getNotifications().size());
    		if (verticalAmount > 0)
    			notificationScrollOffset = Math.max(0, notificationScrollOffset - 1);
    		else if (verticalAmount < 0)
    			notificationScrollOffset = Math.min(maxScroll, notificationScrollOffset + 1);

    		if (maxScroll > 0)
    			return true;
    	}

    	return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private boolean isMouseOverNotificationArea(int mouseX, int mouseY)
    {
    	int x = backgroundPosX + NOTIFICATION_AREA_X_OFFSET;
    	int y = backgroundPosY + NOTIFICATION_AREA_Y_OFFSET;
    	int scrollbarX = backgroundPosX + NOTIFICATION_SCROLLBAR_X_OFFSET;
    	return mouseX >= x
    		&& mouseX < scrollbarX + NOTIFICATION_SCROLLBAR_WIDTH
    		&& mouseY >= y
    		&& mouseY < y + NOTIFICATION_AREA_HEIGHT;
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

		ClientPlayNetworking.send(new FrontierPayloads.SettlerNeedsRequest(settler.getUuid(), settler.getSettlerFaction()));
    }
    
    private void sendGuiFocusState(boolean isOpen)
    {
    	if (this.client == null || this.client.player == null || this.settler == null)
    		return;
    	
		ClientPlayNetworking.send(new FrontierPayloads.SettlerGuiFocus(this.settler.getUuid(), isOpen));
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

    	private boolean isClickable()
    	{
    		return action != NotificationAction.NONE;
    	}
    }
}
