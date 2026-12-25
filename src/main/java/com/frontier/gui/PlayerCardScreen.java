package com.frontier.gui;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.frontier.Frontier;
import com.frontier.PlayerData;
import com.frontier.entities.settler.ArchitectEntity;
import com.frontier.entities.settler.FarmerEntity;
import com.frontier.entities.settler.LumberjackEntity;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.gui.util.CheckboxElement;
import com.frontier.gui.util.SideButtonElement;
import com.frontier.gui.util.TextUtil;
import com.frontier.gui.util.TextUtil.TextAlign;
import com.frontier.gui.util.TextureElement;
import com.frontier.regions.RegionManager;
import com.frontier.register.FrontierKeyBindings;
import com.frontier.settlements.Settlement;
import com.frontier.settlements.SettlementManager;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.CakeBlock;
import net.minecraft.block.CandleCakeBlock;
import net.minecraft.block.ChorusFlowerBlock;
import net.minecraft.block.ChorusPlantBlock;
import net.minecraft.block.CoralBlock;
import net.minecraft.block.CoralBlockBlock;
import net.minecraft.block.CoralFanBlock;
import net.minecraft.block.CoralParentBlock;
import net.minecraft.block.CoralWallFanBlock;
import net.minecraft.block.DeadCoralBlock;
import net.minecraft.block.DeadCoralFanBlock;
import net.minecraft.block.DeadCoralWallFanBlock;
import net.minecraft.block.FungusBlock;
import net.minecraft.block.GlowLichenBlock;
import net.minecraft.block.MushroomBlock;
import net.minecraft.block.MushroomPlantBlock;
import net.minecraft.block.NetherWartBlock;
import net.minecraft.block.PumpkinBlock;
import net.minecraft.block.SnifferEggBlock;
import net.minecraft.block.SweetBerryBushBlock;
import net.minecraft.block.TurtleEggBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.ArrowItem;
import net.minecraft.item.AxeItem;
import net.minecraft.item.BlockItem;
import net.minecraft.item.BoatItem;
import net.minecraft.item.BookItem;
import net.minecraft.item.BrushItem;
import net.minecraft.item.BucketItem;
import net.minecraft.item.CompassItem;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.EggItem;
import net.minecraft.item.ElytraItem;
import net.minecraft.item.EmptyMapItem;
import net.minecraft.item.EnchantedBookItem;
import net.minecraft.item.EnderEyeItem;
import net.minecraft.item.EnderPearlItem;
import net.minecraft.item.FilledMapItem;
import net.minecraft.item.FireChargeItem;
import net.minecraft.item.FireworkRocketItem;
import net.minecraft.item.FireworkStarItem;
import net.minecraft.item.FishingRodItem;
import net.minecraft.item.FlintAndSteelItem;
import net.minecraft.item.GoatHornItem;
import net.minecraft.item.HoeItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.KnowledgeBookItem;
import net.minecraft.item.LeadItem;
import net.minecraft.item.MinecartItem;
import net.minecraft.item.NameTagItem;
import net.minecraft.item.OnAStickItem;
import net.minecraft.item.PickaxeItem;
import net.minecraft.item.RangedWeaponItem;
import net.minecraft.item.SaddleItem;
import net.minecraft.item.ShearsItem;
import net.minecraft.item.ShieldItem;
import net.minecraft.item.ShovelItem;
import net.minecraft.item.SpyglassItem;
import net.minecraft.item.SwordItem;
import net.minecraft.item.TridentItem;
import net.minecraft.item.WritableBookItem;
import net.minecraft.item.WrittenBookItem;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.text.TextColor;
import net.minecraft.util.Colors;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;

public class PlayerCardScreen extends FrontierScreen
{
	private static final int UI_OFFSET_X = 0;
	private static final int UI_OFFSET_Y = 72;
	
	private static final Identifier BACKGROUND_TEXTURE = Identifier.of("minecraft", "textures/gui/demo_background.png");
	private static final int BACKGROUND_WIDTH = 256;
	private static final int BACKGROUND_HEIGHT = 338;

	private static final Identifier NAMEPLATE_TEXTURE = Identifier.of("minecraft", "social_interactions/background");
	private static final Identifier WINDOW_TEXTURE = Identifier.of("minecraft", "textures/gui/advancements/window.png");
	private static final Identifier WINDOW_BACKGROUND_TEXTURE = Identifier.of("minecraft", "advancements/title_box");
	
	private static final Identifier FACTION_TEXTURE = Identifier.of("minecraft", "textures/mob_effect/resistance.png");
	private static final Identifier RENOWN_TEXTURE = Identifier.of("minecraft", "textures/mob_effect/hero_of_the_village.png");
	//private static final Identifier REGION_TEXTURE = Identifier.of("minecraft", "textures/mob_effect/darkness.png");
	//private static final Identifier TERRITORY_TEXTURE = Identifier.of("minecraft", "textures/item/mojang_banner_pattern.png");
	private static final Identifier SEPARATOR_TEXTURE = Identifier.of("minecraft", "textures/gui/header_separator.png");

	private static final Identifier RELATIONS_TEXTURE = Identifier.of("minecraft", "textures/block/cartography_table_top.png");
	private static final Identifier RESOURCES_TEXTURE = Identifier.of("minecraft", "textures/block/barrel_side.png");
	private static final Identifier INFORMATION_TEXTURE = Identifier.of("minecraft", "textures/block/chiseled_bookshelf_occupied.png");
	private static final Identifier SETTLERS_TEXTURE = Identifier.of("minecraft", "textures/item/paper.png");
	private static final Identifier NOTIFICATION_TEXTURE = Identifier.of("minecraft", "icon/unseen_notification");
	private static final Identifier HEALTH_TEXTURE = Identifier.of("minecraft", "hud/heart/full");
	private static final Identifier HUNGER_TEXTURE = Identifier.of("minecraft", "hud/food_full");
	private static final Identifier MORALE_TEXTURE = Identifier.of("minecraft", "icon/accessibility");
	private static final Identifier SKILL_TEXTURE = Identifier.of("minecraft", "icon/search");
	private static final Identifier MORALE_BAR_BACKGROUND_TEXTURE = Identifier.of("minecraft", "boss_bar/yellow_background");
	private static final Identifier MORALE_BAR_PROGRESS_TEXTURE = Identifier.of("minecraft", "boss_bar/yellow_progress");
	
	private static final int ORANGE = 0xF74B03;
	private static final int SETTLER_COLUMNS = 3;
	private static final int SETTLER_CARD_WIDTH = 75;
	private static final int SETTLER_CARD_HEIGHT = 42;
	private static final int SETTLER_GRID_GAP_X = 5;
	private static final int SETTLER_GRID_GAP_Y = 8;
	private static final int SETTLER_GRID_START_X = 8;
	private static final int SETTLER_GRID_START_Y = 63;
	private static final int SETTLER_VISIBLE_ROWS = 3;
	private static final int SETTLER_SCROLLBAR_WIDTH = 1;
	private static final int SETTLER_SCROLLBAR_HEIGHT = SETTLER_VISIBLE_ROWS * SETTLER_CARD_HEIGHT + (SETTLER_VISIBLE_ROWS - 1) * SETTLER_GRID_GAP_Y;
	private static final Map<String, Identifier> PROFESSION_TEXTURES = Map.of
			(
			"Adventurer", Identifier.of("minecraft", "textures/item/spyglass.png"),
			"Denizen", Identifier.of("minecraft", "textures/item/compass_19.png"), 
			"Merchant", Identifier.of("minecraft", "textures/item/bundle_filled.png"), 
			"Commander", Identifier.of("minecraft", "textures/item/goat_horn.png"),
			"Leader", Identifier.of("minecraft", "textures/item/bell.png"), 
			"Outlaw", Identifier.of("minecraft", "textures/mob_effect/bad_omen.png"), 
			"Maverick", Identifier.of("minecraft", "textures/item/skull_pottery_sherd.png")
			);

	private int backgroundPosX;
	private int backgroundPosY;
	
	public enum Page { PLAYER, FACTION, BOUNTIES }
    private Page page;
    
    public enum Tab { RELATIONS, RESOURCES, STATISTICS, SETTLERS }
    private static Tab lastFactionTab = Tab.RELATIONS;
    private Tab tab;
    
    private List<TextureElement> textures = new ArrayList<>();
    private List<TextureElement> rectTextures = new ArrayList<>();
    
    private List<SideButtonElement> sideButtons = new ArrayList<>();
    private boolean[] sideButtonStates;
	
	private Text nameText;
	private Text factionText;
	private Text professionText;
	private Text renownText;
	private Text regionText;
	private Text territoryText;
	private Text directionText;
	private Text biomeNameText;
	
	private Text resourcesText1;
    private Text resourcesText2;
	private Text statisticsText;
	
	private ButtonWidget playerButton;
	private ButtonWidget bountyButton;
	private ButtonWidget factionButton;
	
	private static final int MAX_VISIBLE_ROWS = 6;
	private static final int ITEM_SIZE = 18;
	private static final int ITEMS_PER_ROW = 11;
	private static final int SCROLLBAR_HEIGHT = 116;
	private static final int SCROLLBAR_WIDTH = 2;
	List<ItemStack> structureInventory;
	private int scrollOffset = 0;
	private int settlerScrollOffset = 0;
	
	private List<ItemStack> filteredInventory = new ArrayList<>();
	private List<CheckboxElement> checkboxes = new ArrayList<>();
	private boolean[] checkboxStates;
	
	private static Identifier professionTexture;
	private Identifier skinTexture;
	
	PlayerEntity player;
	PlayerData playerData;

	public PlayerCardScreen(List<ItemStack> structureInventory)
	{
		super(Text.literal("Player Card Screen"));
		player = MinecraftClient.getInstance().player;
		playerData = PlayerData.players.get(player.getUuid());
		this.structureInventory = structureInventory;
		page = Page.PLAYER;
		tab = lastFactionTab;
	}

	@Override
	protected void init()
	{
		professionTexture = PROFESSION_TEXTURES.getOrDefault(playerData.getProfession(), Identifier.of("minecraft", "textures/item/barrier.png"));

		backgroundPosX = (this.width - BACKGROUND_WIDTH) / 2 + UI_OFFSET_X;
		backgroundPosY = (this.height - BACKGROUND_HEIGHT) / 2 + UI_OFFSET_Y;

		textures.add(new TextureElement(RENOWN_TEXTURE, backgroundPosX + 20, backgroundPosY + 28, 12, 12, "Renown", 1.0f, 1.0f));
		
		textures.add(new TextureElement(professionTexture, backgroundPosX + 214, backgroundPosY + 17, 12, 12, "Profession", 1.0f, 1.0f));
		textures.add(new TextureElement(FACTION_TEXTURE, backgroundPosX + 214, backgroundPosY + 28, 12, 12, "Faction", 1.0f, 1.0f));
		
		//textures.add(new TextureElement(REGION_TEXTURE, backgroundPosX + 25, backgroundPosY + 91, 10, 10, "Current Region", 1.0f, 1.0f));
		//textures.add(new TextureElement(TERRITORY_TEXTURE, backgroundPosX + 25, backgroundPosY + 105, 12, 12, "Current Territory", 1.0f, 1.0f));
		
		if (player != null && playerData != null)
		{			
			setSkinTexture(player);
			setRegionText(player);
			setTerritoryText(player, playerData);

			nameText = Text.literal(playerData.getName());
			factionText = Text.literal(playerData.getFaction());
			professionText = Text.literal(playerData.getProfession());
			renownText = Text.literal(playerData.getRenownAsString());
			directionText = Text.literal(RegionManager.getPlayerDirection(player.getBlockPos()));
			biomeNameText = Text.literal(RegionManager.getBiomeName(player)); // "Windswept Savanna Plateau" RegionManager.getBiomeName(player)
			
			updateButtons();
		}
	}
	
	private void updateButtons()
	{
		initializeMainButtons();
		
		switch (page)
		{
			case FACTION:
				initializeFactionButtons();
				break;
			case BOUNTIES:
				break;
			default:
				break;
		}
	}

	private void initializeMainButtons()
	{
		this.playerButton = ButtonWidget.builder(Text.literal("Player"), button ->
		{
			page = Page.PLAYER;
			updateButtons();
		}).dimensions(backgroundPosX + 0, backgroundPosY - 25, 80, 20).build();
		
		this.factionButton = ButtonWidget.builder(Text.literal("Faction"), button ->
		{
			page = Page.FACTION;
			updateButtons();
		}).dimensions(backgroundPosX + 84, backgroundPosY - 25, 80, 20).build();

		this.bountyButton = ButtonWidget.builder(Text.literal("Bounties"), button ->
		{
			page = Page.BOUNTIES;
			updateButtons();
		}).dimensions(backgroundPosX + 168, backgroundPosY - 25, 80, 20).build();

		addDrawableChild(playerButton);
		addDrawableChild(bountyButton);
		addDrawableChild(factionButton);
	}
	
	private void initializeFactionButtons()
	{
		float scaleX = 1.0f;
		float scaleY = 1.0f;
		
		sideButtons.clear();
		sideButtons.add(new SideButtonElement(backgroundPosX - 28, backgroundPosY + 10, "Faction Relations", RELATIONS_TEXTURE, Tab.RELATIONS, scaleX, scaleY));
		sideButtons.add(new SideButtonElement(backgroundPosX - 28, backgroundPosY + 40, "Faction Resources", RESOURCES_TEXTURE, Tab.RESOURCES, scaleX, scaleY));
		sideButtons.add(new SideButtonElement(backgroundPosX - 28, backgroundPosY + 70, "Faction Statistics", INFORMATION_TEXTURE, Tab.STATISTICS, scaleX, scaleY));
		sideButtons.add(new SideButtonElement(backgroundPosX - 28, backgroundPosY + 100, "Faction Settlers", SETTLERS_TEXTURE, Tab.SETTLERS, scaleX, scaleY));
		
		if (!playerData.getProfession().equals("Leader"))
		{
			sideButtons.get(1).setToolTip("Faction Resources - must be leader to view");
			sideButtons.get(2).setToolTip("Faction Statistics  - must be leader to view");
			sideButtons.get(3).setToolTip("Faction Settlers - must be leader to view");
			sideButtons.get(1).setActive(false);
			sideButtons.get(2).setActive(false);
			sideButtons.get(3).setActive(false);
			if (tab != Tab.RELATIONS)
				tab = Tab.RELATIONS;
		}
		
		if (sideButtonStates == null)
	    {
			sideButtonStates = new boolean[sideButtons.size()];
	    	saveCurrentTabToSideButtonStates();
	    }
		
		//initializeRelationsButtons();
		initializeResourcesButtons();
		//initializeStatisticsButtons();
	    loadSideButtonStates();
	}
	
	private void initializeResourcesButtons()
	{
		resourcesText1 = Text.literal("AVAILABLE RESOURCES").formatted(Formatting.BOLD);
	    resourcesText2 = Text.literal("(Town Hall / Warehouse / Barracks)");
	    statisticsText = Text.literal("FACTION STATISTICS").formatted(Formatting.BOLD);
	    
		float scale = 0.75f;
		checkboxes.clear();
	    checkboxes.add(new CheckboxElement(backgroundPosX + 13, backgroundPosY + 52, "All", scale));
	    checkboxes.add(new CheckboxElement(backgroundPosX + 13, backgroundPosY + 70, "Build", scale));
	    checkboxes.add(new CheckboxElement(backgroundPosX + 73, backgroundPosY + 52, "Tools", scale));
	    checkboxes.add(new CheckboxElement(backgroundPosX + 73, backgroundPosY + 70, "Combat", scale));
	    checkboxes.add(new CheckboxElement(backgroundPosX + 133, backgroundPosY + 52, "Food", scale));
	    checkboxes.add(new CheckboxElement(backgroundPosX + 133, backgroundPosY + 70, "Crops", scale));
	    checkboxes.add(new CheckboxElement(backgroundPosX + 193, backgroundPosY + 52, "Ores", scale));
	    checkboxes.add(new CheckboxElement(backgroundPosX + 193, backgroundPosY + 70, "Misc", scale));
	    
	    if (checkboxStates == null)
	    {
	    	checkboxStates = new boolean[checkboxes.size()];
	    	checkboxStates[0] = true;
	    }

	    loadCheckboxStates();
	    updateInventoryFilter();
	}
	
	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta)
	{
		FrontierScreenBackground.render(context, this.width, this.height);
		rectTextures.clear();
		context.drawTexture(BACKGROUND_TEXTURE, backgroundPosX, backgroundPosY, 0, 0, BACKGROUND_WIDTH, BACKGROUND_HEIGHT, BACKGROUND_WIDTH, BACKGROUND_HEIGHT);
		playerButton.active = true;
		factionButton.active = true;
		bountyButton.active = true;
		
		switch (page)
		{
			case PLAYER:
				renderPlayerPage(context, mouseX, mouseY);
				break;
			case FACTION:
				renderFactionPage(context, mouseX, mouseY);
				break;
			case BOUNTIES:
				renderBountiesPage(context, mouseX, mouseY);
				break;
			default:
				Frontier.LOGGER.error("PlayerCardScreen - No page found!");
				break;
		}
		
		if (this.playerData.getFaction().equalsIgnoreCase("N/A"))
			factionButton.visible = false;
		
		super.render(context, mouseX, mouseY, delta);
	}

	private void renderPlayerPage(DrawContext context, int mouseX, int mouseY)
	{
		playerButton.active = false;

		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		rectTextures.add(TextureElement.guiTexture(NAMEPLATE_TEXTURE, (backgroundPosX + 5), (backgroundPosY + 8), 238, 36, null, 1.0f, 1.15f));
		rectTextures.add(TextureElement.guiTexture(WINDOW_BACKGROUND_TEXTURE, (backgroundPosX + 9), (backgroundPosY + 60), 196, 16, null, 1.16f, 9.22f));
		rectTextures.add(new TextureElement(WINDOW_TEXTURE, (backgroundPosX + 8), (backgroundPosY + 53), 252, 140, 0, 0, 256, 256, null, 0.923f, 1.13f));
		for (TextureElement element : rectTextures)
			element.drawRect(context);
		RenderSystem.disableBlend();
		
		textures.forEach(element ->
		{
			element.draw(context);
			if (element.isMouseOver(mouseX, mouseY))
				TextUtil.renderTooltip(context, this.textRenderer, element.getToolTip(), mouseX, mouseY);
		});
		
		if (skinTexture != null)
			context.drawTexture(skinTexture, backgroundPosX + 22, backgroundPosY + 19, 8, 8, 8, 8, 64, 64);

		TextUtil.drawText(context, this.textRenderer, nameText, backgroundPosX + 36, backgroundPosY + 19);
		TextUtil.drawText(context, textRenderer, renownText, backgroundPosX + 36, backgroundPosY + 30, new Color(255, 255, 255).getRGB(), true, true, 145, TextAlign.LEFT);
		
		TextUtil.drawText(context, textRenderer, professionText, backgroundPosX + 213, backgroundPosY + 19, new Color(255, 255, 255).getRGB(), true, true, 145, TextAlign.RIGHT);
		TextUtil.drawText(context, textRenderer, factionText, backgroundPosX + 213, backgroundPosY + 30, new Color(255, 255, 255).getRGB(), true, true, 145, TextAlign.RIGHT);
		
		TextUtil.drawText(context, this.textRenderer, regionText, backgroundPosX + 27, backgroundPosY + 80, new Color(255, 255, 255).getRGB(), true, true, 145, TextAlign.LEFT, mouseX, mouseY, "Current Region");
		TextUtil.drawText(context, textRenderer, territoryText, backgroundPosX + 27, backgroundPosY + 95, new Color(255, 255, 255).getRGB(), true, true, 145, TextAlign.LEFT, mouseX, mouseY, "Current Territory");
		
		TextUtil.drawText(context, textRenderer, directionText, backgroundPosX + 225, backgroundPosY + 80, new Color(255, 255, 255).getRGB(), true, true, 145, TextAlign.RIGHT, mouseX, mouseY, "Current Region Location");
		TextUtil.drawText(context, textRenderer, biomeNameText, backgroundPosX + 225, backgroundPosY + 95, new Color(255, 255, 255).getRGB(), true, true, 85, TextAlign.RIGHT, mouseX, mouseY, "Current Biome");

		if (biomeNameText.getString().length() >= 16)
			context.drawTexture(SEPARATOR_TEXTURE, backgroundPosX + 27, backgroundPosY + 118, 0, 0, 194, 2, 32, 2);
		else
			context.drawTexture(SEPARATOR_TEXTURE, backgroundPosX + 27, backgroundPosY + 110, 0, 0, 194, 2, 32, 2);
	}

	private void renderFactionPage(DrawContext context, int mouseX, int mouseY)
	{
		factionButton.active = false;
		
		switch (tab)
		{
			case RELATIONS:
				break;
			case RESOURCES:
				renderResourcesPage(context, mouseX, mouseY);
				break;
			case STATISTICS:
				renderStatisticsPage(context);
				break;
			case SETTLERS:
				renderSettlersPage(context, mouseX, mouseY);
				break;
			default:
				break;
		}
		
		for (SideButtonElement sideButton : sideButtons)
		{
			sideButton.render(context, this.textRenderer);
			if (sideButton.isMouseOver(mouseX, mouseY))
				TextUtil.renderTooltip(context, this.textRenderer, sideButton.getToolTip(), mouseX, mouseY);
		}
	}
	
	private void renderResourcesPage(DrawContext context, int mouseX, int mouseY)
	{
		TextUtil.drawText(context, textRenderer, resourcesText1, backgroundPosX + 64, backgroundPosY + 20, new Color(255, 255, 255).getRGB(), true, true, 145, TextAlign.LEFT);
		TextUtil.drawText(context, textRenderer, resourcesText2, backgroundPosX + 33, backgroundPosY + 30, new Color(255, 255, 255).getRGB(), true, true, 200, TextAlign.LEFT);

		context.drawTexture(SEPARATOR_TEXTURE, (backgroundPosX + 10), (backgroundPosY + 90), 0, 0, 225, 2, 32, 2);
		
		rectTextures.add(TextureElement.guiTexture(NAMEPLATE_TEXTURE, (backgroundPosX + 5), (backgroundPosY + 8), 238, 36, null, 1.0f, 1.15f));
		for (TextureElement element : rectTextures)
		{
			element.drawRect(context);
			if (element.isMouseOver(mouseX, mouseY))
				TextUtil.renderTooltip(context, this.textRenderer, element.getToolTip(), mouseX, mouseY);
		}

		for (CheckboxElement checkbox : checkboxes)
			checkbox.render(context, this.textRenderer, mouseX, mouseY);

		int x = backgroundPosX + 10;
		int y = backgroundPosY + 95;

		if (filteredInventory != null)
		{
			filteredInventory.sort((itemStack1, itemStack2) -> Integer.compare(itemStack2.getCount(), itemStack1.getCount()));

			int totalItems = filteredInventory.size();

			for (int i = scrollOffset * ITEMS_PER_ROW; i < Math.min(totalItems, (scrollOffset + MAX_VISIBLE_ROWS) * ITEMS_PER_ROW); i++)
			{
				ItemStack itemStack = filteredInventory.get(i);
				if (itemStack != null && !itemStack.isEmpty())
				{
					context.drawItem(itemStack, x, y);

					int count = Math.min(itemStack.getCount(), 999);
					String countString = String.valueOf(count);

					context.getMatrices().push();
					context.getMatrices().translate(0, 0, 200);
					context.drawText(this.textRenderer, countString, x + ITEM_SIZE - this.textRenderer.getWidth(countString), y + ITEM_SIZE - this.textRenderer.fontHeight, Colors.WHITE, true);
					context.getMatrices().pop();

					if (mouseX >= x && mouseX < x + ITEM_SIZE && mouseY >= y && mouseY < y + ITEM_SIZE)
						context.drawItemTooltip(this.textRenderer, itemStack, mouseX, mouseY);
				}
				x += ITEM_SIZE + 3;
				if ((i + 1) % ITEMS_PER_ROW == 0)
				{
					x = backgroundPosX + 10;
					y += ITEM_SIZE + 2;
				}
			}
		}
		
		renderScrollbar(context);
	}
	
	private void renderBountiesPage(DrawContext context, int mouseX, int mouseY)
	{
		bountyButton.active = false;
	}

	private void renderStatisticsPage(DrawContext context)
	{
		Settlement settlement = SettlementManager.getSettlement(playerData.getFaction());
		TextUtil.drawText(context, textRenderer, statisticsText, backgroundPosX + 67, backgroundPosY + 20, new Color(255, 255, 255).getRGB(), true, true, 145, TextAlign.LEFT);
		context.drawTexture(SEPARATOR_TEXTURE, (backgroundPosX + 10), (backgroundPosY + 44), 0, 0, 225, 2, 32, 2);

		if (settlement == null)
		{
			TextUtil.drawText(context, textRenderer, Text.literal("No faction statistics available."), backgroundPosX + 26, backgroundPosY + 60, new Color(255, 255, 255).getRGB(), true, true, 200, TextAlign.LEFT);
			return;
		}

		Map<String, Integer> statistics = settlement.getStatistics() == null ? Map.of() : settlement.getStatistics();
		int leftX = backgroundPosX + 25;
		int rightX = backgroundPosX + 138;
		int topY = backgroundPosY + 58;

		drawStatisticColumn(context, "Population", new String[] { "Players", "Settlers", "Visitors", "Merchants" }, statistics, leftX, topY);
		drawStatisticColumn(context, "Infrastructure", new String[] { "Structures", "Housing", "Roads", "Graves" }, statistics, rightX, topY);
		drawStatisticColumn(context, "Economy", new String[] { "Trades", "Patrons", "Festivals", "Influence" }, statistics, leftX, topY + 80);
		drawStatisticColumn(context, "Security", new String[] { "Militia", "Towers", "Bounties", "Bandits" }, statistics, rightX, topY + 80);
	}

	private void drawStatisticColumn(DrawContext context, String title, String[] keys, Map<String, Integer> statistics, int x, int y)
	{
		TextUtil.drawText(context, textRenderer, Text.literal(title).formatted(Formatting.BOLD), x, y, new Color(255, 255, 255).getRGB(), true, true, 95, TextAlign.LEFT);

		for (int i = 0; i < keys.length; i++)
		{
			String key = keys[i];
			int rowY = y + 14 + i * 11;
			TextUtil.drawText(context, textRenderer, Text.literal(key + ": " + statistics.getOrDefault(key, 0)), x, rowY, new Color(255, 255, 255).getRGB(), true, true, 95, TextAlign.LEFT);
		}
	}

	private void renderSettlersPage(DrawContext context, int mouseX, int mouseY)
	{
		Settlement settlement = SettlementManager.getSettlement(playerData.getFaction());
		List<SettlerEntity> settlers = getLivingSettlers(settlement);
		Text titleText = Text.literal("FACTION SETTLERS").formatted(Formatting.BOLD);
		TextUtil.drawText(context, textRenderer, titleText, backgroundPosX + 70, backgroundPosY + 17, new Color(255, 255, 255).getRGB(), true, true, 145, TextAlign.LEFT);

		int averageMorale = getAverageMorale(settlers);
		TextureElement moraleIcon = TextureElement.guiTexture(MORALE_TEXTURE, backgroundPosX + 13, backgroundPosY + 36, 9, 9, "Overall Faction Morale", 1.0f, 1.0f);
		moraleIcon.drawRect(context);
		if (moraleIcon.isMouseOver(mouseX, mouseY))
			TextUtil.renderTooltip(context, this.textRenderer, moraleIcon.getToolTip(), mouseX, mouseY);

		drawMoraleBar(context, backgroundPosX + 27, backgroundPosY + 38, 166, averageMorale / 100.0f);
		TextUtil.drawText(context, textRenderer, Text.literal(averageMorale + "/100"), backgroundPosX + 238, backgroundPosY + 36, new Color(255, 255, 255).getRGB(), true, true, 45, TextAlign.RIGHT);
		context.drawTexture(SEPARATOR_TEXTURE, (backgroundPosX + 8), (backgroundPosY + 55), 0, 0, 231, 2, 32, 2);

		if (settlement == null)
		{
			TextUtil.drawText(context, textRenderer, Text.literal("No faction settlers available."), backgroundPosX + 26, backgroundPosY + 72, new Color(255, 255, 255).getRGB(), true, true, 200, TextAlign.LEFT);
			return;
		}

		if (settlers.isEmpty())
		{
			TextUtil.drawText(context, textRenderer, Text.literal("No Settlers to Display"), backgroundPosX + 123, backgroundPosY + 100, new Color(255, 255, 255).getRGB(), true, true, 120, TextAlign.CENTER);
			return;
		}

		updateSettlerScrollbar(settlers.size());
		int startIndex = settlerScrollOffset * SETTLER_COLUMNS;
		int visibleSettlers = Math.min(settlers.size() - startIndex, SETTLER_COLUMNS * SETTLER_VISIBLE_ROWS);
		for (int i = 0; i < visibleSettlers; i++)
		{
			int index = startIndex + i;
			int column = i % SETTLER_COLUMNS;
			int row = i / SETTLER_COLUMNS;
			int x = backgroundPosX + SETTLER_GRID_START_X + column * (SETTLER_CARD_WIDTH + SETTLER_GRID_GAP_X);
			int y = backgroundPosY + SETTLER_GRID_START_Y + row * (SETTLER_CARD_HEIGHT + SETTLER_GRID_GAP_Y);
			renderSettlerEntry(context, settlers.get(index), x, y, mouseX, mouseY);
		}

		renderSettlerScrollbar(context, settlers.size());
	}

	private List<SettlerEntity> getLivingSettlers(Settlement settlement)
	{
		List<SettlerEntity> settlers = new ArrayList<>();
		if (settlement == null)
			return settlers;

		for (SettlerEntity settler : settlement.getSettlers())
			if (settler != null && settler.isAlive() && !settler.isDead())
				settlers.add(settler);

		settlers.sort((first, second) -> first.getSettlerName().compareToIgnoreCase(second.getSettlerName()));
		return settlers;
	}

	private int getAverageMorale(List<SettlerEntity> settlers)
	{
		if (settlers.isEmpty())
			return 0;

		int totalMorale = 0;
		for (SettlerEntity settler : settlers)
			totalMorale += settler.getSettlerMorale();

		return Math.round(totalMorale / (float) settlers.size());
	}

	private void renderSettlerEntry(DrawContext context, SettlerEntity settler, int x, int y, int mouseX, int mouseY)
	{
		Identifier skin = getSettlerSkinTexture(settler);
		context.drawTexture(skin, x, y + 1, 8, 8, 8, 8, 64, 64);

		String profession = settler.getSettlerProfession();
		Identifier workTexture = HireSettlerScreen.getProfessionTexture(profession);
		if (workTexture != null)
		{
			TextureElement workIcon = new TextureElement(workTexture, x + 5, y + 4, 16, 16, profession, 0.5f, 0.5f);
			workIcon.draw(context);
			if (workIcon.isMouseOver(mouseX, mouseY))
				TextUtil.renderTooltip(context, textRenderer, profession, mouseX, mouseY);
		}

		String name = settler.getSettlerFirstName();
		TextUtil.drawText(context, textRenderer, Text.literal(name).formatted(Formatting.BOLD), x + 15, y + 1, new Color(255, 255, 255).getRGB(), true, true, 53, TextAlign.LEFT);

		String alertText = getAlertText(settler);
		if (alertText != null)
		{
			TextureElement alertIcon = TextureElement.guiTexture(NOTIFICATION_TEXTURE, x - 4, y - 3, 10, 10, alertText, 0.8f, 0.8f);
			alertIcon.draw(context);
			if (alertIcon.isMouseOver(mouseX, mouseY))
				TextUtil.renderTooltip(context, this.textRenderer, alertText, mouseX, mouseY);
		}

		String coordsText = "[" + settler.getBlockX() + ", " + settler.getBlockY() + ", " + settler.getBlockZ() + "]";
		float coordsScale = Math.min(1.0f, (float) SETTLER_CARD_WIDTH / textRenderer.getWidth(coordsText));
		context.getMatrices().push();
		context.getMatrices().translate(x, y + 12, 0);
		context.getMatrices().scale(coordsScale, coordsScale, 1.0f);
		context.drawText(textRenderer, coordsText, 0, 0, 0xFFE1E1E1, true);
		context.getMatrices().pop();

		int rightX = x + SETTLER_CARD_WIDTH / 2;
		int topY = y + 23;
		int bottomY = topY + 10;
		drawSettlerStat(context, HEALTH_TEXTURE, "Health", (int) Math.ceil((settler.getHealth() / 20.0f) * 100.0f), x, topY, mouseX, mouseY);
		drawSettlerStat(context, HUNGER_TEXTURE, "Hunger", settler.getSettlerHunger(), rightX, topY, mouseX, mouseY);
		drawSettlerStat(context, MORALE_TEXTURE, "Morale", settler.getSettlerMorale(), x, bottomY, mouseX, mouseY);
		drawSettlerStat(context, SKILL_TEXTURE, "Skill", settler.getSettlerSkill(), rightX, bottomY, mouseX, mouseY);
	}

	private Identifier getSettlerSkinTexture(SettlerEntity settler)
	{
		boolean isMale = settler.getSettlerGender().equals("Male");
		Identifier[] textures = settler.getTextures(isMale);
		if (textures != null && textures.length > 0)
			return textures[Math.floorMod(settler.getSettlerTexture(), textures.length)];

		return DefaultSkinHelper.getTexture();
	}

	private void drawSettlerStat(DrawContext context, Identifier icon, String tooltip, int value, int x, int y, int mouseX, int mouseY)
	{
		TextureElement iconElement = TextureElement.guiTexture(icon, x, y, 9, 9, tooltip, 0.85f, 0.85f);
		iconElement.drawRect(context);
		if (iconElement.isMouseOver(mouseX, mouseY))
			TextUtil.renderTooltip(context, this.textRenderer, tooltip, mouseX, mouseY);

		context.drawText(textRenderer, Integer.toString(value), x + 12, y, Colors.WHITE, true);
	}

	private void drawMoraleBar(DrawContext context, int x, int y, int width, float value)
	{
		int barHeight = 5;
		int barWidth = (int) (width * Math.max(0.0f, Math.min(1.0f, value)));
		context.drawGuiTexture(MORALE_BAR_BACKGROUND_TEXTURE, x, y, width, barHeight);
		context.drawGuiTexture(MORALE_BAR_PROGRESS_TEXTURE, width, barHeight, 0, 0, x, y, barWidth, barHeight);
	}

	private String getAlertText(SettlerEntity settler)
	{
		int alertCount = 0;
		String firstAlert = null;

		if (settler.needsClaimedBed())
		{
			alertCount++;
			firstAlert = "Needs Housing";
		}

		if (settler instanceof ArchitectEntity architect && architect.needsMaterials())
		{
			alertCount++;
			if (firstAlert == null)
				firstAlert = "Needs Materials";
		}

		if (settler.needsFood())
		{
			alertCount++;
			if (firstAlert == null)
				firstAlert = "Needs Food";
		}

		if (settler instanceof FarmerEntity farmer && farmer.needsUsableHoe())
		{
			alertCount++;
			if (firstAlert == null)
				firstAlert = "Needs Hoe";
		}

		if (settler instanceof LumberjackEntity lumberjack && lumberjack.needsUsableAxe())
		{
			alertCount++;
			if (firstAlert == null)
				firstAlert = "Needs Axe";
		}

		if (alertCount == 0)
			return null;

		return alertCount == 1 ? firstAlert : "Requires Attention";
	}

	private void updateSettlerScrollbar(int settlerCount)
	{
		int maxScroll = getMaxSettlerScroll(settlerCount);
		settlerScrollOffset = Math.max(0, Math.min(settlerScrollOffset, maxScroll));
	}

	private int getMaxSettlerScroll(int settlerCount)
	{
		int totalRows = (int) Math.ceil((double) settlerCount / SETTLER_COLUMNS);
		return Math.max(0, totalRows - SETTLER_VISIBLE_ROWS);
	}

	private void renderSettlerScrollbar(DrawContext context, int settlerCount)
	{
		int maxScroll = getMaxSettlerScroll(settlerCount);
		if (maxScroll <= 0)
			return;

		int totalRows = (int) Math.ceil((double) settlerCount / SETTLER_COLUMNS);
		int scrollbarHeight = Math.max(SETTLER_SCROLLBAR_HEIGHT * SETTLER_VISIBLE_ROWS / totalRows, 10);
		int scrollbarX = backgroundPosX + 243;
		int scrollbarY = backgroundPosY + SETTLER_GRID_START_Y + (SETTLER_SCROLLBAR_HEIGHT - scrollbarHeight) * settlerScrollOffset / maxScroll;
		context.fill(scrollbarX, scrollbarY, scrollbarX + SETTLER_SCROLLBAR_WIDTH, scrollbarY + scrollbarHeight, new Color(145, 145, 145).getRGB());
	}
	
	private void renderScrollbar(DrawContext context)
	{
		int totalItems = filteredInventory.size();
		int visibleItems = MAX_VISIBLE_ROWS * ITEMS_PER_ROW;
		int maxScroll = Math.max(0, (int) Math.ceil((double) totalItems / ITEMS_PER_ROW) - MAX_VISIBLE_ROWS);

		if (totalItems > visibleItems)
		{
			int scrollbarHeight = Math.max(SCROLLBAR_HEIGHT * visibleItems / totalItems, 10); // minimum scrollbar height
			int scrollbarX = backgroundPosX + 242;
			int scrollbarY = backgroundPosY + 95 + (SCROLLBAR_HEIGHT - scrollbarHeight) * scrollOffset / maxScroll;
			context.fill(scrollbarX, scrollbarY, scrollbarX + SCROLLBAR_WIDTH, scrollbarY + scrollbarHeight, new Color(145, 145, 145).getRGB());
		}
	}
	
	private void setSkinTexture(PlayerEntity player)
	{
		skinTexture = MinecraftClient.getInstance().getSkinProvider().getSkinTextures(player.getGameProfile()).texture();
	}

	private void setRegionText(PlayerEntity player)
	{
		if (player.getWorld().getRegistryKey().equals(World.OVERWORLD))
			regionText = Text.literal(RegionManager.getPlayerRegion(player.getBlockPos()));
		else if (player.getWorld().getRegistryKey().equals(World.NETHER))
			regionText = Text.literal("§kNetherworld");
		else if (player.getWorld().getRegistryKey().equals(World.END))
			regionText = Text.literal("The End");
		else
			regionText = Text.literal("Unknown Region");
	}

	private void setTerritoryText(PlayerEntity player, PlayerData playerData)
	{
		if (player.getWorld().getRegistryKey().equals(World.OVERWORLD))
		{
			String territory = SettlementManager.getSettlementTerritoryName(player.getBlockPos());
			if (SettlementManager.settlementExists(territory))
			{
				int playerReputation = playerData.getReputation(territory);
				territoryText = getFormattedTerritoryText(playerData, territory, playerReputation);
			}
			else
				territoryText = Text.literal(SettlementManager.getSettlementTerritoryName(player.getBlockPos())).formatted(Formatting.WHITE);
		}
		else if (player.getWorld().getRegistryKey().equals(World.NETHER))
			territoryText = Text.literal("§kNether");
		else if (player.getWorld().getRegistryKey().equals(World.END))
			territoryText = Text.literal("The End");
	}

	private Text getFormattedTerritoryText(PlayerData playerData, String territory, int playerReputation)
	{
		if (playerData.getProfession().equals("Leader") && playerData.getFaction().equals(territory))
			return Text.literal(territory).formatted(Formatting.BLUE);
		else if (playerReputation >= -10 && playerReputation <= 10)
			return Text.literal(territory).formatted(Formatting.WHITE);
		else if (playerReputation >= 11 && playerReputation <= 50)
			return Text.literal(territory).formatted(Formatting.GREEN);
		else if (playerReputation >= 51 && playerReputation <= 99)
			return Text.literal(territory).formatted(Formatting.DARK_AQUA);
		else if (playerReputation == 100)
			return Text.literal(territory).formatted(Formatting.BLUE);
		else if (playerReputation >= -11 && playerReputation <= -50)
			return Text.literal(territory).formatted(Formatting.YELLOW);
		else if (playerReputation >= -51 && playerReputation <= -99)
			return Text.literal(territory).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(ORANGE)));
		else if (playerReputation == -100)
			return Text.literal(territory).formatted(Formatting.RED);
		else
			return Text.literal(territory).formatted(Formatting.WHITE);
	}
	
	private void saveSideButtonStates()
    {
        for (int i = 0; i < sideButtons.size(); i++)
            sideButtonStates[i] = sideButtons.get(i).isFocused();
    }

    private void loadSideButtonStates()
    {
        if (sideButtonStates != null && sideButtonStates.length == sideButtons.size())
            for (int i = 0; i < sideButtons.size(); i++)
            	sideButtons.get(i).setFocused(sideButtonStates[i]);
    }

	private void saveCurrentTabToSideButtonStates()
	{
		for (int i = 0; i < sideButtons.size(); i++)
			sideButtonStates[i] = sideButtons.get(i).getTab() == tab;
	}
    
    private void saveCheckboxStates()
    {
        for (int i = 0; i < checkboxes.size(); i++)
            checkboxStates[i] = checkboxes.get(i).isChecked();
    }

    private void loadCheckboxStates()
    {
        if (checkboxStates != null && checkboxStates.length == checkboxes.size())
            for (int i = 0; i < checkboxes.size(); i++)
                checkboxes.get(i).setChecked(checkboxStates[i]);
    }
    
    private void updateScrollbar()
    {
        int totalItems = filteredInventory.size();
        int maxScroll = Math.max(0, (int) Math.ceil((double) totalItems / ITEMS_PER_ROW) - MAX_VISIBLE_ROWS);
        scrollOffset = Math.min(scrollOffset, maxScroll);
    }
    
    @Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount)
	{
		if (page == Page.FACTION && tab == Tab.SETTLERS)
		{
			Settlement settlement = SettlementManager.getSettlement(playerData.getFaction());
			int maxScroll = getMaxSettlerScroll(getLivingSettlers(settlement).size());
			if (verticalAmount > 0)
				settlerScrollOffset = Math.max(0, settlerScrollOffset - 1);
			else if (verticalAmount < 0)
				settlerScrollOffset = Math.min(maxScroll, settlerScrollOffset + 1);

			if (maxScroll > 0)
				return true;
		}

		int totalItems = filteredInventory.size();
		int maxScroll = Math.max(0, (int) Math.ceil((double) totalItems / ITEMS_PER_ROW) - MAX_VISIBLE_ROWS);

		if (verticalAmount > 0)
			scrollOffset = Math.max(0, scrollOffset - 1);
		else if (verticalAmount < 0)
			scrollOffset = Math.min(maxScroll, scrollOffset + 1);
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}
    
    @Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers)
	{
		if (FrontierKeyBindings.keyCharacterSheet.matchesKey(keyCode, scanCode))
		{
			this.close();
			return true;
		}

		return super.keyPressed(keyCode, scanCode, modifiers);
	}
    
    @Override
	public boolean mouseClicked(double mouseX, double mouseY, int button)
	{
    	for (SideButtonElement sideButton : sideButtons)
		{
			if (sideButton.isMouseOver((int) mouseX, (int) mouseY) && sideButton.isActive())
			{
				for (SideButtonElement btn : sideButtons)
					btn.setFocused(false);

				sideButton.setFocused(true);
				tab = sideButton.getTab();
				lastFactionTab = tab;
				
				saveSideButtonStates();
				return true;
			}
		}
		
		if (tab == Tab.RESOURCES)
		{
			for (CheckboxElement checkbox : checkboxes)
			{
				if (checkbox.isMouseOver((int) mouseX, (int) mouseY))
				{
					checkbox.toggle();
					if (checkbox != checkboxes.get(0) && checkbox.isChecked())
						checkboxes.get(0).setChecked(false);

					if (checkbox == checkboxes.get(0) && checkboxes.get(0).isChecked())
						for (int i = 1; i < checkboxes.size(); i++)
							checkboxes.get(i).setChecked(false);

					updateInventoryFilter();
					saveCheckboxStates();
					return true;
				}
			}
		}
		
		return super.mouseClicked(mouseX, mouseY, button);
	}
    
    private void updateInventoryFilter()
	{
	    filteredInventory.clear();
	    boolean allSelected = checkboxes.get(0).isChecked();
	    
	    if (allSelected)
	    {
	        filteredInventory.addAll(structureInventory);
	        return;
	    }

	    Set<String> selectedCategories = new HashSet<>();
	    if (checkboxes.get(1).isChecked())
	        selectedCategories.add("BUILD");
	    if (checkboxes.get(2).isChecked())
	        selectedCategories.add("TOOLS");
	    if (checkboxes.get(3).isChecked())
	        selectedCategories.add("COMBAT");
	    if (checkboxes.get(4).isChecked())
	        selectedCategories.add("FOOD");
	    if (checkboxes.get(5).isChecked())
	        selectedCategories.add("CROPS");
	    if (checkboxes.get(6).isChecked())
	        selectedCategories.add("ORES");
	    if (checkboxes.get(7).isChecked())
	        selectedCategories.add("MISC");

	    for (ItemStack itemStack : structureInventory)
	        if (selectedCategories.contains(getCategory(itemStack)))
	            filteredInventory.add(itemStack);
	    
	    if (filteredInventory.size() <= MAX_VISIBLE_ROWS * ITEMS_PER_ROW)
	        scrollOffset = 0;
	    
	    updateScrollbar();
	}
	
	private String getCategory(ItemStack itemStack)
	{
		Item item = itemStack.getItem();
		
		if (item instanceof BlockItem)
		{
	        Block block = ((BlockItem) item).getBlock();
	        
	        if (block.getDefaultState().isIn(BlockTags.RAILS) || item.equals(Items.STRING))
	            return "TOOLS";
	        
	        if (itemStack.isIn(ItemTags.VILLAGER_PLANTABLE_SEEDS)
	         || item.equals(Items.BEETROOT_SEEDS)
	         || item.equals(Items.MELON_SEEDS)
	         || item.equals(Items.PUMPKIN_SEEDS)
	         || item.equals(Items.TORCHFLOWER_SEEDS)
	         || item.equals(Items.WHEAT_SEEDS)
	         || item.equals(Items.BONE_BLOCK)
	         || item.equals(Items.NETHER_SPROUTS)
	         || block instanceof CoralBlock
	         || block instanceof CoralBlockBlock
	         || block instanceof CoralFanBlock
	         || block instanceof CoralParentBlock
	         || block instanceof CoralWallFanBlock
	         || block instanceof DeadCoralBlock
	         || block instanceof DeadCoralFanBlock
	         || block instanceof DeadCoralWallFanBlock
	         || block instanceof GlowLichenBlock
	         || block instanceof MushroomBlock
	         || block instanceof MushroomPlantBlock
	         || block instanceof SnifferEggBlock
	         || block instanceof TurtleEggBlock
	         || block instanceof ChorusFlowerBlock
	         || block instanceof ChorusPlantBlock
	         || block instanceof FungusBlock
	         || block instanceof NetherWartBlock)
	            return "CROPS";
	        
	        if (block instanceof CakeBlock
	         || block instanceof CandleCakeBlock
	         || block.equals(Blocks.MELON)
	         || block instanceof PumpkinBlock
	         || block instanceof SweetBerryBushBlock
	         || item.equals(Items.GLOW_BERRIES)
	         || item.equals(Items.CHORUS_FRUIT))
	            return "FOOD";
	        
	        if (block.getDefaultState().isIn(BlockTags.COAL_ORES)
	         || block.getDefaultState().isIn(BlockTags.COPPER_ORES)
	         || block.getDefaultState().isIn(BlockTags.IRON_ORES)
	         || block.getDefaultState().isIn(BlockTags.GOLD_ORES)
	         || block.getDefaultState().isIn(BlockTags.REDSTONE_ORES)
	         || block.getDefaultState().isIn(BlockTags.DIAMOND_ORES)
	         || block.getDefaultState().isIn(BlockTags.EMERALD_ORES)
	         || block.equals(Blocks.AMETHYST_BLOCK)
	         || block.equals(Blocks.AMETHYST_CLUSTER)
	         || block.equals(Blocks.BUDDING_AMETHYST)
	         || block.equals(Blocks.SMALL_AMETHYST_BUD)
	         || block.equals(Blocks.MEDIUM_AMETHYST_BUD)
	         || block.equals(Blocks.LARGE_AMETHYST_BUD)
	         || block.equals(Blocks.RAW_COPPER_BLOCK)
	         || block.equals(Blocks.RAW_IRON_BLOCK)
	         || block.equals(Blocks.RAW_GOLD_BLOCK)
	         || block.equals(Blocks.REDSTONE_BLOCK)
	         || block.equals(Blocks.NETHER_QUARTZ_ORE)
	         || item.equals(Items.REDSTONE))
	            return "ORES";
	        
	        return "BUILD";
	    }
		
	    if (itemStack.getItem() instanceof BlockItem)
	        return "BUILD";
	    
	    if (itemStack.getItem() instanceof ShovelItem 
	     || itemStack.getItem() instanceof AxeItem
	     || itemStack.getItem() instanceof PickaxeItem
	     || itemStack.getItem() instanceof FishingRodItem
	     || itemStack.getItem() instanceof OnAStickItem
	     || itemStack.getItem() instanceof HoeItem
	     || itemStack.getItem() instanceof ShearsItem
	     || itemStack.getItem() instanceof BucketItem
	     || itemStack.getItem() instanceof BrushItem
	     || itemStack.getItem() instanceof CompassItem
	     || itemStack.getItem() instanceof SpyglassItem
	     || itemStack.getItem() instanceof SaddleItem
	     || itemStack.getItem() instanceof EnderEyeItem
	     || itemStack.getItem() instanceof EnderPearlItem
	     || itemStack.getItem() instanceof FireworkRocketItem
	     || itemStack.getItem() instanceof FireworkStarItem
	     || itemStack.getItem() instanceof BoatItem
	     || itemStack.getItem() instanceof EmptyMapItem
	     || itemStack.getItem() instanceof FilledMapItem
	     || itemStack.getItem() instanceof FireChargeItem
	     || itemStack.getItem() instanceof FlintAndSteelItem
	     || itemStack.getItem() instanceof BookItem
	     || itemStack.getItem() instanceof EnchantedBookItem
	     || itemStack.getItem() instanceof KnowledgeBookItem
	     || itemStack.getItem() instanceof WritableBookItem
	     || itemStack.getItem() instanceof WrittenBookItem
	     || itemStack.getItem() instanceof ElytraItem
	     || itemStack.contains(DataComponentTypes.JUKEBOX_PLAYABLE)
	     || itemStack.getItem() instanceof GoatHornItem
	     || itemStack.getItem() instanceof MinecartItem
	     || itemStack.getItem() instanceof NameTagItem
	     || itemStack.getItem() instanceof LeadItem
	     || item.equals(Items.CLOCK)
	     || item.equals(Items.BONE_MEAL))
	        return "TOOLS";
	    
	    if (itemStack.getItem() instanceof SwordItem 
	     || itemStack.getItem() instanceof AxeItem
	     || itemStack.getItem() instanceof RangedWeaponItem
	     || itemStack.getItem() instanceof CrossbowItem
	     || itemStack.getItem() instanceof ArmorItem
	     || itemStack.getItem() instanceof TridentItem
	     || itemStack.getItem() instanceof ArrowItem
	     || itemStack.getItem() instanceof ShieldItem
	     || item.equals(Items.LEATHER_HORSE_ARMOR)
	     || item.equals(Items.IRON_HORSE_ARMOR)
	     || item.equals(Items.GOLDEN_HORSE_ARMOR)
	     || item.equals(Items.DIAMOND_HORSE_ARMOR))
	        return "COMBAT";

	    if (itemStack.contains(DataComponentTypes.FOOD)
	     || item.equals(Items.GLISTERING_MELON_SLICE)
	     || item.equals(Items.MILK_BUCKET)
	     || item.equals(Items.POPPED_CHORUS_FRUIT))
	        return "FOOD";

	    if (item.equals(Items.BONE) || itemStack.getItem() instanceof EggItem)
	    	return "CROPS";
	    
	    if (item.equals(Items.COAL)
		 || item.equals(Items.CHARCOAL)
		 || item.equals(Items.COPPER_INGOT)
		 || item.equals(Items.IRON_INGOT)
		 || item.equals(Items.GOLD_INGOT)
		 || item.equals(Items.DIAMOND)
		 || item.equals(Items.EMERALD)
		 || item.equals(Items.RAW_COPPER)
		 || item.equals(Items.RAW_IRON)
		 || item.equals(Items.RAW_GOLD)
		 || item.equals(Items.AMETHYST_SHARD)
		 || item.equals(Items.QUARTZ))
	    	return "ORES";
	    
	    return "MISC";
	}

	@Override
	public boolean shouldPause()
	{
		return false;
	}
}
