package com.frontier.gui;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

import com.frontier.Frontier;
import com.frontier.PlayerData;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.gui.util.TextUtil;
import com.frontier.gui.util.TextUtil.TextAlign;
import com.frontier.gui.util.TextureElement;
import com.frontier.network.FrontierPayloads;
import com.frontier.util.FrontierUtil;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

public class HireSettlerScreen extends FrontierScreen
{
	public static final int UI_OFFSET_X = 0;
    public static final int UI_OFFSET_Y = 60;
    
    private static final Identifier BACKGROUND_TEXTURE = Identifier.of("minecraft", "textures/gui/demo_background.png");
    public static final int BACKGROUND_WIDTH = 256;
    public static final int BACKGROUND_HEIGHT = 285;
	
    private static final Identifier NAMEPLATE_TEXTURE = Identifier.of("minecraft", "social_interactions/background");
    private static final Identifier SEPARATOR_TEXTURE = Identifier.of("minecraft", "textures/gui/header_separator.png");
    private static final Identifier HEALTH_ICON_TEXTURE = Identifier.of("minecraft", "hud/heart/full");
    private static final Identifier HUNGER_ICON_TEXTURE = Identifier.of("minecraft", "hud/food_full");
    private static final Identifier MORALE_ICON_TEXTURE = Identifier.of("minecraft", "icon/accessibility");
    private static final Identifier SKILL_ICON_TEXTURE = Identifier.of("minecraft", "icon/search");
    private static final Identifier HEALTH_BAR_BACKGROUND_TEXTURE = Identifier.of("minecraft", "boss_bar/red_background");
    private static final Identifier HEALTH_BAR_PROGRESS_TEXTURE = Identifier.of("minecraft", "boss_bar/red_progress");
    private static final Identifier HUNGER_BAR_BACKGROUND_TEXTURE = Identifier.of("minecraft", "boss_bar/white_background");
    private static final Identifier HUNGER_BAR_PROGRESS_TEXTURE = Identifier.of("minecraft", "boss_bar/white_progress");
    private static final Identifier MORALE_BAR_BACKGROUND_TEXTURE = Identifier.of("minecraft", "boss_bar/yellow_background");
    private static final Identifier MORALE_BAR_PROGRESS_TEXTURE = Identifier.of("minecraft", "boss_bar/yellow_progress");
    private static final Identifier SKILL_BAR_BACKGROUND_TEXTURE = Identifier.of("minecraft", "boss_bar/purple_background");
    private static final Identifier SKILL_BAR_PROGRESS_TEXTURE = Identifier.of("minecraft", "boss_bar/purple_progress");
    private static final Identifier HANGINGSIGN_TEXTURE = Identifier.of("minecraft", "textures/gui/hanging_signs/spruce.png");
    private static final Identifier EMERALD_TEXTURE = Identifier.of("minecraft", "textures/item/emerald.png");
    
    private static final Identifier ARCHITECT_TEXTURE = Identifier.of("minecraft", "textures/item/clock_48.png");
    private static final Identifier COURIER_TEXTURE = Identifier.of("minecraft", "textures/item/written_book.png");
    private static final Identifier DELIVERER_TEXTURE = Identifier.of("minecraft", "textures/item/chest_minecart.png");
    private static final Identifier INNKEEPER_TEXTURE = Identifier.of("minecraft", "textures/item/candle.png");
    private static final Identifier MERCHANT_TEXTURE = Identifier.of("minecraft", "textures/item/bundle_filled.png");
    private static final Identifier PRIEST_TEXTURE = Identifier.of("minecraft", "textures/item/light.png");
    
    private static final Identifier ARCHER_TEXTURE = Identifier.of("minecraft", "textures/item/bow_pulling_2.png");
    private static final Identifier CLERIC_TEXTURE = Identifier.of("minecraft", "textures/mob_effect/health_boost.png");
    private static final Identifier KNIGHT_TEXTURE = Identifier.of("minecraft", "textures/item/iron_sword.png");
    
    private static final Identifier FARMER_TEXTURE = Identifier.of("minecraft", "textures/item/iron_hoe.png");
    private static final Identifier FISHERMAN_TEXTURE = Identifier.of("minecraft", "textures/item/fishing_rod.png");
    private static final Identifier FORAGER_TEXTURE = Identifier.of("minecraft", "textures/item/sweet_berries.png");
    private static final Identifier HUNTER_TEXTURE = Identifier.of("minecraft", "textures/item/rabbit_foot.png");
    private static final Identifier LUMBERJACK_TEXTURE = Identifier.of("minecraft", "textures/item/iron_axe.png");
    private static final Identifier MINER_TEXTURE = Identifier.of("minecraft", "textures/item/iron_pickaxe.png");
    
    private static final Identifier ALCHEMIST_TEXTURE = Identifier.of("minecraft", "textures/item/brewing_stand.png");
    private static final Identifier ARCANIST_TEXTURE = Identifier.of("minecraft", "textures/item/amethyst_shard.png");
    private static final Identifier BLACKSMITH_TEXTURE = Identifier.of("minecraft", "textures/item/netherite_scrap.png");
    private static final Identifier CARTOGRAPHER_TEXTURE = Identifier.of("minecraft", "textures/item/filled_map.png");
    private static final Identifier FLETCHER_TEXTURE = Identifier.of("minecraft", "textures/item/arrow.png");
    private static final Identifier TANNER_TEXTURE = Identifier.of("minecraft", "textures/item/leather.png");
    
    private static final Identifier BEEKEEPER_TEXTURE = Identifier.of("minecraft", "textures/item/honey_bottle.png");
    private static final Identifier POULTRYMAN_TEXTURE = Identifier.of("minecraft", "textures/item/chicken.png");
    private static final Identifier COWHAND_TEXTURE = Identifier.of("minecraft", "textures/item/beef.png");
    private static final Identifier SWINEHERD_TEXTURE = Identifier.of("minecraft", "textures/item/porkchop.png");
    private static final Identifier SHEPHERD_TEXTURE = Identifier.of("minecraft", "textures/item/mutton.png");
    private static final Identifier STABLEHAND_TEXTURE = Identifier.of("minecraft", "textures/item/saddle.png");
    
    private static final Identifier BAKER_TEXTURE = Identifier.of("minecraft", "textures/item/cake.png");
    private static final Identifier COOK_TEXTURE = Identifier.of("minecraft", "textures/item/beetroot_soup.png");
    private static final Identifier GREENGROCER_TEXTURE = Identifier.of("minecraft", "textures/item/apple.png");
    private static final Identifier CARPENTER_TEXTURE = Identifier.of("minecraft", "textures/item/brush.png");
    private static final Identifier MASON_TEXTURE = Identifier.of("minecraft", "textures/item/brick.png");

    static Identifier getProfessionTexture(String profession)
    {
        return switch (profession)
        {
            case "Architect" -> ARCHITECT_TEXTURE;
            case "Farmer" -> FARMER_TEXTURE;
            case "Lumberjack" -> LUMBERJACK_TEXTURE;
            default -> null;
        };
    }
    
    
    private List<TextureElement> mainTextures = new ArrayList<>();
    private List<TextureElement> barTextures = new ArrayList<>();
    private List<TextureElement> governingTextures = new ArrayList<>();
    private List<TextureElement> militaryTextures = new ArrayList<>();
    private List<TextureElement> laboringTextures = new ArrayList<>();
    private List<TextureElement> craftingTextures = new ArrayList<>();
    private List<TextureElement> ranchingTextures = new ArrayList<>();
    private List<TextureElement> artisanTextures = new ArrayList<>();
    
    private int backgroundPosX;
    private int backgroundPosY;
    
    public enum Page { MAIN, GOVERNING, MILITARY, LABORING, CRAFTING, RANCHING, ARTISAN }
    private Page page;
    
    public enum Hire
    {
        NONE(0), ARCHITECT(5), COURIER(8), DELIVERER(4),  INNKEEPER(12), MERCHANT(10), PRIEST(6),
        ARCHER(4), CLERIC(10), KNIGHT(6),
        FARMER(4), FISHERMAN(5), FORAGER(3), HUNTER(3), LUMBERJACK(4),  MINER(8),
        ALCHEMIST(12), ARCANIST(10), BLACKSMITH(8), CARTOGRAPHER(10), FLETCHER(6), TANNER(8),
        BEEKEEPER(8), COWHAND(4), POULTRYMAN(6), SHEPHERD(8), STABLEHAND(14), SWINEHERD(4), 
        BAKER(6), COOK(8), GREENGROCER(4), CARPENTER(8), MASON(10);

        private int value;
        Hire(int value) { this.value = value; }
        public int getValue() { return value; }
        public void setValue(int value) { this.value = value; }
        public void updateValue(int value) { this.value = FrontierUtil.clamp(this.value + value, 1, 100); }
        public MutableText getText() { return Text.literal(String.valueOf(value)); }
    }
    private Hire hire;
    
    private ButtonWidget infoButton;
    
    private ButtonWidget governingButton;
    private ButtonWidget militiaButton;
    private ButtonWidget laboringButton;
    private ButtonWidget craftingButton;
    private ButtonWidget ranchingButton;
    private ButtonWidget artisanButton;
    
    private ButtonWidget hireButton;
    private ButtonWidget hireArchitectButton;
    private ButtonWidget hireCourierButton;
    private ButtonWidget hireDelivererButton;
    private ButtonWidget hireInnkeeperButton;
    private ButtonWidget hireMerchantButton;
    private ButtonWidget hirePriestButton;
    
    private ButtonWidget hireFarmerButton;
    private ButtonWidget hireFishermanButton;
    private ButtonWidget hireForagerButton;
    private ButtonWidget hireHunterButton;
    private ButtonWidget hireLumberjackButton;
    private ButtonWidget hireMinerButton;
    
    private ButtonWidget hireAlchemistButton;
    private ButtonWidget hireArcanistButton;
    private ButtonWidget hireBlacksmithButton;
    private ButtonWidget hireCartographerButton;
    private ButtonWidget hireFletcherButton;
    private ButtonWidget hireTannerButton;
    
    private ButtonWidget hireBeekeeperButton;
    private ButtonWidget hireCowhandButton;
    private ButtonWidget hirePoultrymanButton;
    private ButtonWidget hireShepherdButton;
    private ButtonWidget hireStablehandButton;
    private ButtonWidget hireSwineherdButton;
    
    private ButtonWidget hireBakerButton;
    private ButtonWidget hireCookButton;
    private ButtonWidget hireGreengrocerButton;
    private ButtonWidget hireCarpenterButton;
    private ButtonWidget hireMasonButton;
    
    private ButtonWidget hireArcherButton;
    private ButtonWidget hireClericButton;
    private ButtonWidget hireKnightButton;
    
    private Text priceText;
    private Text titleText1;
    private Text titleText2;
    
    private Text nameText;
    private Text expertiseText;
    
    private Text healthText;
    private Text hungerText;
    private Text moraleText;
    private Text skillText;

    private Text architectWarning;
    
    private SettlerEntity settler;
    private Identifier skinTexture;
    private static Identifier expertiseTexture;
    private String expertise;
    
    PlayerEntity player;
    int playerEmeralds;
    
	public HireSettlerScreen(SettlerEntity settler)
	{
		super(Text.literal("Hire Settler Screen"));
		this.settler = settler;
		this.expertise = settler.getSettlerExpertise();
		this.page = Page.MAIN;
		setExpertiseTexture(expertise);
		
		this.player = MinecraftClient.getInstance().player;
		this.playerEmeralds = 0;
	}

	@Override
	protected void init()
	{
		backgroundPosX = ((this.width - BACKGROUND_WIDTH) / 2) + UI_OFFSET_X;
		backgroundPosY = ((this.height - BACKGROUND_HEIGHT) / 2) + UI_OFFSET_Y;
		
		nameText = Text.literal(settler.getSettlerName());
		expertiseText = Text.literal(formatExpertiseText(expertise));

		healthText = Text.literal(String.format("%.0f", (settler.getHealth() / 20.0f) * 100));
		hungerText = Text.literal(String.valueOf(settler.getSettlerHunger()));
		moraleText = Text.literal(String.valueOf(settler.getSettlerMorale()));
		skillText = Text.literal(String.valueOf(settler.getSettlerSkill()));

		priceText = Text.literal("0");
		architectWarning = Text.literal("");
		
		updateButtons();
	}

	private void updateButtons()
	{
		this.clearChildren();
		clearTextureLists();
		setupTextures();
		initializeInfoButton();
		
		if (this.player == null)
			this.player = MinecraftClient.getInstance().player;
		if (this.player != null)
			this.playerEmeralds = countEmeralds(this.player);
		
		switch (page)
		{
			case MAIN:
				setupMainPage();
				break;
			case GOVERNING:
				setupGoverningPage();
				break;
			case MILITARY:
				setupMilitaryPage();
				break;
			case LABORING:
				setupLaboringPage();
				break;
			case CRAFTING:
				setupCraftingPage();
				break;
			case RANCHING:
				setupRanchingPage();
				break;
			case ARTISAN:
				setupArtisanPage();
				break;
			default:
				break;
		}

		if (hire == Hire.NONE)
			priceText = Text.literal("0");

		initializeHireButton();
        addDrawableChild(hireButton);
		addDrawableChild(infoButton);
	}

	private void initializeInfoButton()
	{
		infoButton = ButtonWidget.builder(Text.literal(settler.getSettlerFirstName()), button ->
		{
			page = Page.MAIN;
			updateButtons();
		}).dimensions(backgroundPosX + 0, backgroundPosY - 25, 80, 20).build();
		infoButton.active = true;
	}

	private void setupMainPage()
	{
		hire = Hire.NONE;
		setupBarTextures();
		setupPortrait();
		initializeMainPageButtons();
	}

	private void clearTextureLists()
	{
		mainTextures.clear();
		barTextures.clear();
		governingTextures.clear();
		militaryTextures.clear();
		laboringTextures.clear();
		craftingTextures.clear();
		ranchingTextures.clear();
		artisanTextures.clear();
	}

	private void setupTextures()
	{
		barTextures.add(TextureElement.guiTexture(NAMEPLATE_TEXTURE, (backgroundPosX + 5), (backgroundPosY + 8), 238, 36, null, 1.0f, 1.0f));
		mainTextures.add(new TextureElement(expertiseTexture, (backgroundPosX + 214), (backgroundPosY + 18), 12, 12, "Expertise", 1.2f, 1.2f));

		governingTextures.add(new TextureElement(ARCHITECT_TEXTURE, (backgroundPosX + 7), (backgroundPosY + 120), 16, 16, "Sells blueprints and can construct or maintain buildings", 1.0f, 1.0f));
		governingTextures.add(new TextureElement(COURIER_TEXTURE, (backgroundPosX + 87), (backgroundPosY + 120), 16, 16, "Sends requests or demands to other settlements", 1.0f, 1.0f));
		governingTextures.add(new TextureElement(DELIVERER_TEXTURE, (backgroundPosX + 167), (backgroundPosY + 120), 16, 16, "Disperses settlement supplies to other settlers", 1.0f, 1.0f));
		governingTextures.add(new TextureElement(INNKEEPER_TEXTURE, (backgroundPosX + 7), (backgroundPosY + 150), 16, 16, "Provides shelter and rest for foreigners", 1.0f, 1.0f));
		governingTextures.add(new TextureElement(MERCHANT_TEXTURE, (backgroundPosX + 87), (backgroundPosY + 150), 16, 16, "Exports your settlement goods to foreigners", 1.0f, 1.0f));
		governingTextures.add(new TextureElement(PRIEST_TEXTURE, (backgroundPosX + 167), (backgroundPosY + 150), 16, 16, "Tends to the cemetery and provides decursing services", 1.0f, 1.0f));
		
		militaryTextures.add(new TextureElement(ARCHER_TEXTURE, (backgroundPosX + 7), (backgroundPosY + 120), 16, 16, "Ranged fighter that wears leather armor", 1.0f, 1.0f));
		militaryTextures.add(new TextureElement(CLERIC_TEXTURE, (backgroundPosX + 87), (backgroundPosY + 120), 16, 16, "Medic that heals allies in and out of combat", 1.0f, 1.0f));
		militaryTextures.add(new TextureElement(KNIGHT_TEXTURE, (backgroundPosX + 167), (backgroundPosY + 120), 16, 16, "Melee fighter that wears leather or heavy armor", 1.0f, 1.0f));
		
		laboringTextures.add(new TextureElement(FARMER_TEXTURE, (backgroundPosX + 7), (backgroundPosY + 120), 16, 16, "Plants and harvests various types of crops", 1.0f, 1.0f));
		laboringTextures.add(new TextureElement(LUMBERJACK_TEXTURE, (backgroundPosX + 87), (backgroundPosY + 120), 16, 16, "Finds and cuts down trees for lumber", 1.0f, 1.0f));
		laboringTextures.add(new TextureElement(MINER_TEXTURE, (backgroundPosX + 167), (backgroundPosY + 120), 16, 16, "DIGGY DIGGY HOLE, I'M DIGGING A HOLE", 1.0f, 1.0f));
		laboringTextures.add(new TextureElement(FISHERMAN_TEXTURE, (backgroundPosX + 7), (backgroundPosY + 150), 16, 16, "Catches fish and oddities found in the water", 1.0f, 1.0f));
		laboringTextures.add(new TextureElement(HUNTER_TEXTURE, (backgroundPosX + 87), (backgroundPosY + 150), 16, 16, "Hunts for animals to kill or lead back", 1.0f, 1.0f));
		laboringTextures.add(new TextureElement(FORAGER_TEXTURE, (backgroundPosX + 167), (backgroundPosY + 150), 16, 16, "Searches for seeds, fruits, and vegetables", 1.0f, 1.0f));
		
		craftingTextures.add(new TextureElement(ALCHEMIST_TEXTURE, (backgroundPosX + 7), (backgroundPosY + 120), 16, 16, "Sells alchemy ingredients and potions", 1.0f, 1.0f));
		craftingTextures.add(new TextureElement(ARCANIST_TEXTURE, (backgroundPosX + 87), (backgroundPosY + 120), 16, 16, "Sells enchanting items and gear", 1.0f, 1.0f));
		craftingTextures.add(new TextureElement(BLACKSMITH_TEXTURE, (backgroundPosX + 167), (backgroundPosY + 120), 16, 16, "Sells tools, armor, and weapons", 1.0f, 1.0f));
		craftingTextures.add(new TextureElement(CARTOGRAPHER_TEXTURE, (backgroundPosX + 7), (backgroundPosY + 150), 16, 16, "Creates empty and treasure maps", 1.0f, 1.0f));
		craftingTextures.add(new TextureElement(FLETCHER_TEXTURE, (backgroundPosX + 87), (backgroundPosY + 150), 16, 16, "Sells bows, arrows, and fletching items", 1.0f, 1.0f));
		craftingTextures.add(new TextureElement(TANNER_TEXTURE, (backgroundPosX + 167), (backgroundPosY + 150), 16, 16, "Sells leather and stable items", 1.0f, 1.0f));	
		
		ranchingTextures.add(new TextureElement(BEEKEEPER_TEXTURE, (backgroundPosX + 7), (backgroundPosY + 120), 16, 16, "OH GOD NO, NOT THE BEES", 1.0f, 1.0f));
		ranchingTextures.add(new TextureElement(COWHAND_TEXTURE, (backgroundPosX + 87), (backgroundPosY + 120), 16, 16, "Raises cows for their meat and leather", 1.0f, 1.0f));
		ranchingTextures.add(new TextureElement(POULTRYMAN_TEXTURE, (backgroundPosX + 167), (backgroundPosY + 120), 16, 16, "Raises chickens for their meat and eggs", 1.0f, 1.0f));
		ranchingTextures.add(new TextureElement(SHEPHERD_TEXTURE, (backgroundPosX + 7), (backgroundPosY + 150), 16, 16, "Raises sheep for their wool and mutton", 1.0f, 1.0f));
		ranchingTextures.add(new TextureElement(STABLEHAND_TEXTURE, (backgroundPosX + 87), (backgroundPosY + 150), 16, 16, "Raises donkeys, mules, camels, horses, and wolves", 1.0f, 1.0f));
		ranchingTextures.add(new TextureElement(SWINEHERD_TEXTURE, (backgroundPosX + 167), (backgroundPosY + 150), 16, 16, "Raises pigs for their meat", 1.0f, 1.0f));
		
		artisanTextures.add(new TextureElement(BAKER_TEXTURE, (backgroundPosX + 7), (backgroundPosY + 120), 16, 16, "Bakes bread, cookies, and cakes", 1.0f, 1.0f));
		artisanTextures.add(new TextureElement(COOK_TEXTURE, (backgroundPosX + 87), (backgroundPosY + 120), 16, 16, "Cooks a variety of meat and soups", 1.0f, 1.0f));
		artisanTextures.add(new TextureElement(GREENGROCER_TEXTURE, (backgroundPosX + 167), (backgroundPosY + 120), 16, 16, "Prepares fresh fruits and vegetables", 1.0f, 1.0f));
		artisanTextures.add(new TextureElement(CARPENTER_TEXTURE, (backgroundPosX + 7), (backgroundPosY + 150), 16, 16, "Sells a variety of wooden items and blocks", 1.0f, 1.0f));
		artisanTextures.add(new TextureElement(MASON_TEXTURE, (backgroundPosX + 87), (backgroundPosY + 150), 16, 16, "Sells a variety of stone blocks and brick", 1.0f, 1.0f));
	}

	private void setupBarTextures()
	{
		barTextures.add(TextureElement.guiTexture(HEALTH_ICON_TEXTURE, (backgroundPosX + 14), (backgroundPosY + 51), 9, 9, "Health (" + (int) settler.getHealth() + " / 20)", 1.0f, 1.0f));
		barTextures.add(TextureElement.guiTexture(HUNGER_ICON_TEXTURE, (backgroundPosX + 14), (backgroundPosY + 64), 9, 9, "Hunger", 1.0f, 1.0f));
		barTextures.add(TextureElement.guiTexture(MORALE_ICON_TEXTURE, (backgroundPosX + 14), (backgroundPosY + 75), 9, 9, "Morale", 1.0f, 1.0f));
		barTextures.add(TextureElement.guiTexture(SKILL_ICON_TEXTURE, (backgroundPosX + 14), (backgroundPosY + 87), 9, 9, "Skill (in field of expertise)", 1.0f, 1.0f));
	}

	private void setupPortrait()
	{
		boolean isMale = settler.getSettlerGender().equals("Male");
		Identifier[] textures = settler.getTextures(isMale);

		if (textures != null && textures.length > 0)
		{
			int textureIndex = Math.floorMod(settler.getSettlerTexture(), textures.length);
			skinTexture = textures[textureIndex];
		}
		else
			skinTexture = DefaultSkinHelper.getTexture();
	}

	private void initializeMainPageButtons()
	{
		infoButton.active = false;
		governingButton = ButtonWidget.builder(Text.literal("Governing"), button ->
		{
			page = Page.GOVERNING;
			updateButtons();
		}).dimensions(backgroundPosX + 10, backgroundPosY + 125, 65, 20).build();
		
		militiaButton = ButtonWidget.builder(Text.literal("Military"), button ->
		{
			page = Page.MILITARY;
			updateButtons();
		}).dimensions(backgroundPosX + 10, backgroundPosY + 155, 65, 20).build();
		
		laboringButton = ButtonWidget.builder(Text.literal("Laboring"), button ->
		{
			page = Page.LABORING;
			updateButtons();
		}).dimensions(backgroundPosX + 90, backgroundPosY + 125, 65, 20).build();
		
		craftingButton = ButtonWidget.builder(Text.literal("Crafting"), button ->
		{
			page = Page.CRAFTING;
			updateButtons();
		}).dimensions(backgroundPosX + 90, backgroundPosY + 155, 65, 20).build();
		
		ranchingButton = ButtonWidget.builder(Text.literal("Ranching"), button ->
		{
			page = Page.RANCHING;
			updateButtons();
		}).dimensions(backgroundPosX + 170, backgroundPosY + 125, 65, 20).build();
		
		artisanButton = ButtonWidget.builder(Text.literal("Artisan"), button ->
		{
			page = Page.ARTISAN;
			updateButtons();
		}).dimensions(backgroundPosX + 170, backgroundPosY + 155, 65, 20).build();
		
		addDrawableChild(governingButton);
		addDrawableChild(militiaButton);
		addDrawableChild(laboringButton);
		addDrawableChild(craftingButton);
		addDrawableChild(ranchingButton);
		addDrawableChild(artisanButton);
	}
	
	private void initializeHireButton()
	{
        hireButton = ButtonWidget.builder(Text.literal("Hire"), button ->
        {
            if (this.player == null || this.settler == null)
            	return;

            PlayerData playerData = PlayerData.players.get(this.player.getUuid());
            if (this.player != null && playerData != null && this.settler != null)
            {
                ClientPlayNetworking.send(new FrontierPayloads.HireSettler(
                    hire.toString(),
                    playerData.getFaction(),
                    settler.getSettlerFirstName(),
                    settler.getSettlerLastName(),
                    settler.getSettlerName(),
                    settler.getSettlerGender(),
                    settler.getSettlerExpertise(),
                    settler.getSettlerHunger(),
                    settler.getSettlerMorale(),
                    settler.getSettlerSkill(),
                    settler.getUuid(),
                    settler.getBlockPos(),
                    getEffectiveHireCost(hire)
                ));
                MinecraftClient.getInstance().setScreen(null);
            }
        }).dimensions(backgroundPosX + 180, backgroundPosY + 55, 45, 20).build();
    }

	private void setupGoverningPage()
	{
		titleText1 = Text.literal("Governing personnel will help you build and manage your settlement.");
		titleText2 = Text.literal("As the leader you can optionally fulfill the role of architects and deliverers.");
		
		hireArchitectButton = ButtonWidget.builder(Text.literal("Architect"), button ->
		{
			hire = Hire.ARCHITECT;
			priceText = getHirePriceText(Hire.ARCHITECT);
		}).dimensions(backgroundPosX + 10, backgroundPosY + 125, 65, 20).build();
		
		hireCourierButton = ButtonWidget.builder(Text.literal("Courier"), button ->
		{
			hire = Hire.COURIER;
			priceText = getHirePriceText(Hire.COURIER);
		}).dimensions(backgroundPosX + 90, backgroundPosY + 125, 65, 20).build();
		
		hireDelivererButton = ButtonWidget.builder(Text.literal("Deliverer"), button ->
		{
			hire = Hire.DELIVERER;
			priceText = getHirePriceText(Hire.DELIVERER);
		}).dimensions(backgroundPosX + 170, backgroundPosY + 125, 65, 20).build();
		
		hireInnkeeperButton = ButtonWidget.builder(Text.literal("Innkeeper"), button ->
		{
			hire = Hire.INNKEEPER;
			priceText = getHirePriceText(Hire.INNKEEPER);
		}).dimensions(backgroundPosX + 10, backgroundPosY + 155, 65, 20).build();
		
		hireMerchantButton = ButtonWidget.builder(Text.literal("Merchant"), button ->
		{
			hire = Hire.MERCHANT;
			priceText = getHirePriceText(Hire.MERCHANT);
		}).dimensions(backgroundPosX + 90, backgroundPosY + 155, 65, 20).build();
		
		hirePriestButton = ButtonWidget.builder(Text.literal("Priest"), button ->
		{
			hire = Hire.PRIEST;
			priceText = getHirePriceText(Hire.PRIEST);
		}).dimensions(backgroundPosX + 170, backgroundPosY + 155, 65, 20).build();
		
		addDrawableChild(hireArchitectButton);
		addDrawableChild(hireCourierButton);
		addDrawableChild(hireDelivererButton);
		addDrawableChild(hireInnkeeperButton);
		addDrawableChild(hireMerchantButton);
		addDrawableChild(hirePriestButton);
	}

	private void setupMilitaryPage()
	{
		titleText1 = Text.literal("Military units will guard, patrol, and defend your settlement and its inhabitants.");
		titleText2 = Text.literal("They will also follow their leader and enact raids on your enemies. Make sure they're armed!");

		hireArcherButton = ButtonWidget.builder(Text.literal("Archer"), button ->
		{
			hire = Hire.ARCHER;
			priceText = getHirePriceText(Hire.ARCHER);
		}).dimensions(backgroundPosX + 10, backgroundPosY + 125, 65, 20).build();
		
		hireClericButton = ButtonWidget.builder(Text.literal("Cleric"), button ->
		{
			hire = Hire.CLERIC;
			priceText = getHirePriceText(Hire.CLERIC);
		}).dimensions(backgroundPosX + 90, backgroundPosY + 125, 65, 20).build();
		
		hireKnightButton = ButtonWidget.builder(Text.literal("Knight"), button ->
		{
			hire = Hire.KNIGHT;
			priceText = getHirePriceText(Hire.KNIGHT);
		}).dimensions(backgroundPosX + 170, backgroundPosY + 125, 65, 20).build();

		addDrawableChild(hireArcherButton);
		addDrawableChild(hireClericButton);
		addDrawableChild(hireKnightButton);
	}
	
	private void setupLaboringPage()
	{
		titleText1 = Text.literal("Labor workers are the backbone of your settlement and perform the most crucial tasks.");
		titleText2 = Text.literal("They ensure a stable supply of resources such as building materials, crafting items, and food.");
		
		hireFarmerButton = ButtonWidget.builder(Text.literal("Farmer"), button ->
		{
			hire = Hire.FARMER;
			priceText = getHirePriceText(Hire.FARMER);
		}).dimensions(backgroundPosX + 10, backgroundPosY + 125, 65, 20).build();
		
		hireLumberjackButton = ButtonWidget.builder(Text.literal("Lumberjack"), button ->
		{
			hire = Hire.LUMBERJACK;
			priceText = getHirePriceText(Hire.LUMBERJACK);
		}).dimensions(backgroundPosX + 90, backgroundPosY + 125, 65, 20).build();
		
		hireMinerButton = ButtonWidget.builder(Text.literal("Miner"), button ->
		{
			hire = Hire.MINER;
			priceText = getHirePriceText(Hire.MINER);
		}).dimensions(backgroundPosX + 170, backgroundPosY + 125, 65, 20).build();
		
		hireFishermanButton = ButtonWidget.builder(Text.literal("Fisherman"), button ->
		{
			hire = Hire.FISHERMAN;
			priceText = getHirePriceText(Hire.FISHERMAN);
		}).dimensions(backgroundPosX + 10, backgroundPosY + 155, 65, 20).build();
		
		hireHunterButton = ButtonWidget.builder(Text.literal("Hunter"), button ->
		{
			hire = Hire.HUNTER;
			priceText = getHirePriceText(Hire.HUNTER);
		}).dimensions(backgroundPosX + 90, backgroundPosY + 155, 65, 20).build();
		
		hireForagerButton = ButtonWidget.builder(Text.literal("Forager"), button ->
		{
			hire = Hire.FORAGER;
			priceText = getHirePriceText(Hire.FORAGER);
		}).dimensions(backgroundPosX + 170, backgroundPosY + 155, 65, 20).build();
		
		addDrawableChild(hireFarmerButton);
		addDrawableChild(hireFishermanButton);
		addDrawableChild(hireForagerButton);
		addDrawableChild(hireHunterButton);
		addDrawableChild(hireLumberjackButton);
		addDrawableChild(hireMinerButton);
	}
	
	private void setupCraftingPage()
	{
		titleText1 = Text.literal("Crafting settlers are responsible for creating your settlements gear and venture items.");
		titleText2 = Text.literal("These can range from armor to potions to treasure maps and more.");
		
		hireAlchemistButton = ButtonWidget.builder(Text.literal("Alchemist"), button ->
		{
			hire = Hire.ALCHEMIST;
			priceText = getHirePriceText(Hire.ALCHEMIST);
		}).dimensions(backgroundPosX + 10, backgroundPosY + 125, 65, 20).build();
		
		hireArcanistButton = ButtonWidget.builder(Text.literal("Arcanist"), button ->
		{
			hire = Hire.ARCANIST;
			priceText = getHirePriceText(Hire.ARCANIST);
		}).dimensions(backgroundPosX + 90, backgroundPosY + 125, 65, 20).build();
		
		hireBlacksmithButton = ButtonWidget.builder(Text.literal("Blacksmith"), button ->
		{
			hire = Hire.BLACKSMITH;
			priceText = getHirePriceText(Hire.BLACKSMITH);
		}).dimensions(backgroundPosX + 170, backgroundPosY + 125, 65, 20).build();
		
		hireCartographerButton = ButtonWidget.builder(Text.literal("Cartographer"), button ->
		{
			hire = Hire.CARTOGRAPHER;
			priceText = getHirePriceText(Hire.CARTOGRAPHER);
		}).dimensions(backgroundPosX + 10, backgroundPosY + 155, 65, 20).build();
		
		hireFletcherButton = ButtonWidget.builder(Text.literal("Fletcher"), button ->
		{
			hire = Hire.FLETCHER;
			priceText = getHirePriceText(Hire.FLETCHER);
		}).dimensions(backgroundPosX + 90, backgroundPosY + 155, 65, 20).build();

		hireTannerButton = ButtonWidget.builder(Text.literal("Tanner"), button ->
		{
			hire = Hire.TANNER;
			priceText = getHirePriceText(Hire.TANNER);
		}).dimensions(backgroundPosX + 170, backgroundPosY + 155, 65, 20).build();
		
		addDrawableChild(hireAlchemistButton);
		addDrawableChild(hireArcanistButton);
		addDrawableChild(hireBlacksmithButton);
		addDrawableChild(hireCartographerButton);
		addDrawableChild(hireFletcherButton);
		addDrawableChild(hireTannerButton);
	}
	
	private void setupRanchingPage()
	{
		titleText1 = Text.literal("Ranchers are responsible for the bees and animals in your settlement.");
		titleText2 = Text.literal("They'll produce your honey, meat, wool, and leather pelts.");
		
		hireBeekeeperButton = ButtonWidget.builder(Text.literal("Beekeeper"), button ->
		{
			hire = Hire.BEEKEEPER;
			priceText = getHirePriceText(Hire.BEEKEEPER);
		}).dimensions(backgroundPosX + 10, backgroundPosY + 125, 65, 20).build();
		
		hireCowhandButton = ButtonWidget.builder(Text.literal("Cowhand"), button ->
		{
			hire = Hire.COWHAND;
			priceText = getHirePriceText(Hire.COWHAND);
		}).dimensions(backgroundPosX + 90, backgroundPosY + 125, 65, 20).build();
		
		hirePoultrymanButton = ButtonWidget.builder(Text.literal("Poultryman"), button ->
		{
			hire = Hire.POULTRYMAN;
			priceText = getHirePriceText(Hire.POULTRYMAN);
		}).dimensions(backgroundPosX + 170, backgroundPosY + 125, 65, 20).build();
		
		hireShepherdButton = ButtonWidget.builder(Text.literal("Shepherd"), button ->
		{
			hire = Hire.SHEPHERD;
			priceText = getHirePriceText(Hire.SHEPHERD);
		}).dimensions(backgroundPosX + 10, backgroundPosY + 155, 65, 20).build();
		
		hireStablehandButton = ButtonWidget.builder(Text.literal("Stablehand"), button ->
		{
			hire = Hire.STABLEHAND;
			priceText = getHirePriceText(Hire.STABLEHAND);
		}).dimensions(backgroundPosX + 90, backgroundPosY + 155, 65, 20).build();
		
		hireSwineherdButton = ButtonWidget.builder(Text.literal("Swineherd"), button ->
		{
			hire = Hire.SWINEHERD;
			priceText = getHirePriceText(Hire.SWINEHERD);
		}).dimensions(backgroundPosX + 170, backgroundPosY + 155, 65, 20).build();
		
		addDrawableChild(hireBeekeeperButton);
		addDrawableChild(hireCowhandButton);
		addDrawableChild(hirePoultrymanButton);
		addDrawableChild(hireShepherdButton);
		addDrawableChild(hireStablehandButton);
		addDrawableChild(hireSwineherdButton);
	}
	
	private  void setupArtisanPage()
	{
		titleText1 = Text.literal("Artisan settlers will create a variety of interesting wares for your settlement.");
		titleText2 = Text.literal("These can range from exotic food items to elegant building materials.");
		
		hireBakerButton = ButtonWidget.builder(Text.literal("Baker"), button ->
		{
			hire = Hire.BAKER;
			priceText = getHirePriceText(Hire.BAKER);
		}).dimensions(backgroundPosX + 10, backgroundPosY + 125, 65, 20).build();
		
		hireCookButton = ButtonWidget.builder(Text.literal("Cook"), button ->
		{
			hire = Hire.COOK;
			priceText = getHirePriceText(Hire.COOK);
		}).dimensions(backgroundPosX + 90, backgroundPosY + 125, 65, 20).build();
		
		hireGreengrocerButton = ButtonWidget.builder(Text.literal("Greengrocer"), button ->
		{
			hire = Hire.GREENGROCER;
			priceText = getHirePriceText(Hire.GREENGROCER);
		}).dimensions(backgroundPosX + 170, backgroundPosY + 125, 65, 20).build();
		
		hireCarpenterButton = ButtonWidget.builder(Text.literal("Carpenter"), button ->
		{
			hire = Hire.CARPENTER;
			priceText = getHirePriceText(Hire.CARPENTER);
		}).dimensions(backgroundPosX + 10, backgroundPosY + 155, 65, 20).build();
		
		hireMasonButton = ButtonWidget.builder(Text.literal("Mason"), button ->
		{
			hire = Hire.MASON;
			priceText = getHirePriceText(Hire.MASON);
		}).dimensions(backgroundPosX + 90, backgroundPosY + 155, 65, 20).build();
		
		addDrawableChild(hireBakerButton);
		addDrawableChild(hireCookButton);
		addDrawableChild(hireGreengrocerButton);
		addDrawableChild(hireCarpenterButton);
		addDrawableChild(hireMasonButton);
	}
	
	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta)
	{
		if (this.player == null)
			this.player = MinecraftClient.getInstance().player;
		if (this.player != null)
			this.playerEmeralds = countEmeralds(this.player);

		FrontierScreenBackground.render(context, this.width, this.height);
		context.drawTexture(BACKGROUND_TEXTURE, backgroundPosX, backgroundPosY, 0, 0, BACKGROUND_WIDTH, BACKGROUND_HEIGHT, BACKGROUND_WIDTH, BACKGROUND_HEIGHT);

		if (page == Page.MAIN)
			hireButton.visible = false;
		else
			hireButton.visible = true;
		
		if (page != Page.MAIN && hire != Hire.NONE && this.playerEmeralds >= getEffectiveHireCost(hire))
			hireButton.active = true;
		else
			hireButton.active = false;

		super.render(context, mouseX, mouseY, delta);
		
		if (page != Page.MAIN)
		{
			TextUtil.drawText(context, textRenderer, titleText1, backgroundPosX + 12, backgroundPosY + 16, new Color(255, 255, 255).getRGB(), true, true, 145, TextAlign.LEFT);
			TextUtil.drawText(context, textRenderer, titleText2, backgroundPosX + 12, backgroundPosY + 62, new Color(255, 255, 255).getRGB(), true, true, 145, TextAlign.LEFT);
			context.drawTexture(SEPARATOR_TEXTURE, (backgroundPosX + 10), (backgroundPosY + 110), 0, 0, 225, 2, 32, 2);

			context.drawTexture(HANGINGSIGN_TEXTURE, (backgroundPosX + 175), (backgroundPosY + 16), 0, 0, 55, 32, 54, 32);
			context.drawTexture(EMERALD_TEXTURE, (backgroundPosX + 207), (backgroundPosY + 30), 0, 0, 16, 16, 16, 16);
		}
		
		switch (page)
		{
			case MAIN:
				renderMainPage(context, mouseX, mouseY);
				break;
			case GOVERNING:
				renderGoverningPage(context, mouseX, mouseY);
				break;
			case MILITARY:
				renderMilitaryPage(context, mouseX, mouseY);
				break;
			case LABORING:
				renderLaboringPage(context, mouseX, mouseY);
				break;
			case CRAFTING:
				renderCraftingPage(context, mouseX, mouseY);
				break;
			case RANCHING:
				renderRanchingPage(context, mouseX, mouseY);
				break;
			case ARTISAN:
				renderArtisanPage(context, mouseX, mouseY);
				break;
		}
	}

	private void renderMainPage(DrawContext context, int mouseX, int mouseY)
	{
		context.drawTexture(SEPARATOR_TEXTURE, (backgroundPosX + 10), (backgroundPosY + 110), 0, 0, 225, 2, 32, 2);

		for (TextureElement element : barTextures)
		{
			element.drawRect(context);
			if (element.isMouseOver(mouseX, mouseY))
				TextUtil.renderTooltip(context, this.textRenderer, element.getToolTip(), mouseX, mouseY);
		}

		for (TextureElement element : mainTextures)
		{
			element.draw(context);
			if (element.isMouseOver(mouseX, mouseY))
				TextUtil.renderTooltip(context, this.textRenderer, element.getToolTip(), mouseX, mouseY);
		}

		context.drawTexture(skinTexture, (backgroundPosX + 20), (backgroundPosY + 22), 8, 8, 8, 8, 64, 64);

		context.drawText(this.textRenderer, nameText, (backgroundPosX + 35), (backgroundPosY + 22), new Color(255, 255, 255).getRGB(), true);
		TextUtil.drawText(context, textRenderer, expertiseText, backgroundPosX + 211, backgroundPosY + 22, new Color(70, 150, 25).getRGB(), true, true, 140, TextAlign.RIGHT);
		
		context.drawText(this.textRenderer, healthText, (backgroundPosX + 218), (backgroundPosY + 52), new Color(65, 65, 65).getRGB(), false);
		context.drawText(this.textRenderer, hungerText, (backgroundPosX + 218), (backgroundPosY + 64), new Color(65, 65, 65).getRGB(), false);
		context.drawText(this.textRenderer, moraleText, (backgroundPosX + 218), (backgroundPosY + 76), new Color(65, 65, 65).getRGB(), false);
		context.drawText(this.textRenderer, skillText, (backgroundPosX + 218), (backgroundPosY + 88), new Color(65, 65, 65).getRGB(), false);

		drawBar(context, backgroundPosX + 29, backgroundPosY + 53, settler.getHealth() / 20.0f, 4);
		drawBar(context, backgroundPosX + 29, backgroundPosY + 65, settler.getSettlerHunger() / 100.0f, 12);
		drawBar(context, backgroundPosX + 29, backgroundPosY + 77, settler.getSettlerMorale() / 100.0f, 8);
		drawBar(context, backgroundPosX + 29, backgroundPosY + 89, settler.getSettlerSkill() / 100.0f, 6);
	}

	private void renderGoverningPage(DrawContext context, int mouseX, int mouseY)
	{
		hireArchitectButton.active = (hire != Hire.ARCHITECT);
		hireCourierButton.active = (hire != Hire.COURIER);
		hireDelivererButton.active = (hire != Hire.DELIVERER);
		hireInnkeeperButton.active = (hire != Hire.INNKEEPER);
		hireMerchantButton.active = (hire != Hire.MERCHANT);
		hirePriestButton.active = (hire != Hire.PRIEST);

		if (hireArchitectButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.ARCHITECT);
		else if (hireCourierButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.COURIER);
		else if (hireDelivererButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.DELIVERER);
		else if (hireInnkeeperButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.INNKEEPER);
		else if (hireMerchantButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.MERCHANT);
		else if (hirePriestButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.PRIEST);
		else
		    priceText = getHirePriceText(hire);

		if (hireArchitectButton.isFocused())
			architectWarning = Text.literal("Lives in Town Hall");
		else
			architectWarning = Text.literal("");
		
		TextUtil.drawText(context, this.textRenderer, architectWarning, backgroundPosX + 205, backgroundPosY + 82, new Color(90, 90, 90).getRGB(), false, true, 60, TextAlign.CENTER);
		
		for (TextureElement element : governingTextures)
		{
			element.draw(context);
			if (element.isMouseOver(mouseX, mouseY))
				TextUtil.renderTooltip(context, this.textRenderer, element.getToolTip(), mouseX, mouseY);
		}

		drawPriceText(context);
	}

	private void renderMilitaryPage(DrawContext context, int mouseX, int mouseY)
	{
		hireArcherButton.active = (hire != Hire.ARCHER);
		hireClericButton.active = (hire != Hire.CLERIC);
		hireKnightButton.active = (hire != Hire.KNIGHT);

		if (hireArcherButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.ARCHER);
		else if (hireClericButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.CLERIC);
		else if (hireKnightButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.KNIGHT);
		else
			priceText = getHirePriceText(hire);

		for (TextureElement element : militaryTextures)
		{
			element.draw(context);
			if (element.isMouseOver(mouseX, mouseY))
				TextUtil.renderTooltip(context, this.textRenderer, element.getToolTip(), mouseX, mouseY);
		}

		drawPriceText(context);
	}

    private void renderLaboringPage(DrawContext context, int mouseX, int mouseY)
    {
		hireFarmerButton.active = (hire != Hire.FARMER);
		hireFishermanButton.active = (hire != Hire.FISHERMAN);
		hireForagerButton.active = (hire != Hire.FORAGER);
		hireHunterButton.active = (hire != Hire.HUNTER);
		hireLumberjackButton.active = (hire != Hire.LUMBERJACK);
		hireMinerButton.active = (hire != Hire.MINER);

		if (hireFarmerButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.FARMER);
		else if (hireFishermanButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.FISHERMAN);
		else if (hireForagerButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.FORAGER);
		else if (hireHunterButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.HUNTER);
		else if (hireLumberjackButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.LUMBERJACK);
		else if (hireMinerButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.MINER);
		else
			priceText = getHirePriceText(hire);

		for (TextureElement element : laboringTextures)
		{
			element.draw(context);
			if (element.isMouseOver(mouseX, mouseY))
				TextUtil.renderTooltip(context, this.textRenderer, element.getToolTip(), mouseX, mouseY);
		}

		drawPriceText(context);
    }

    private void renderCraftingPage(DrawContext context, int mouseX, int mouseY)
    {
		hireAlchemistButton.active = (hire != Hire.ALCHEMIST);
		hireArcanistButton.active = (hire != Hire.ARCANIST);
		hireBlacksmithButton.active = (hire != Hire.BLACKSMITH);
		hireCartographerButton.active = (hire != Hire.CARTOGRAPHER);
		hireFletcherButton.active = (hire != Hire.FLETCHER);
		hireTannerButton.active = (hire != Hire.TANNER);

		if (hireAlchemistButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.ALCHEMIST);
		else if (hireArcanistButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.ARCANIST);
		else if (hireBlacksmithButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.BLACKSMITH);
		else if (hireCartographerButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.CARTOGRAPHER);
		else if (hireFletcherButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.FLETCHER);
		else if (hireTannerButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.TANNER);
		else
			priceText = getHirePriceText(hire);

		for (TextureElement element : craftingTextures)
		{
			element.draw(context);
			if (element.isMouseOver(mouseX, mouseY))
				TextUtil.renderTooltip(context, this.textRenderer, element.getToolTip(), mouseX, mouseY);
		}

		drawPriceText(context);
    }

    private void renderRanchingPage(DrawContext context, int mouseX, int mouseY)
    {
		hireBeekeeperButton.active = (hire != Hire.BEEKEEPER);
		hireCowhandButton.active = (hire != Hire.COWHAND);
		hirePoultrymanButton.active = (hire != Hire.POULTRYMAN);
		hireShepherdButton.active = (hire != Hire.SHEPHERD);
		hireStablehandButton.active = (hire != Hire.STABLEHAND);
		hireSwineherdButton.active = (hire != Hire.SWINEHERD);
		
		if (hireBeekeeperButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.BEEKEEPER);
		else if (hireCowhandButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.COWHAND);
		else if (hirePoultrymanButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.POULTRYMAN);
		else if (hireShepherdButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.SHEPHERD);
		else if (hireStablehandButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.STABLEHAND);
		else if (hireSwineherdButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.SWINEHERD);
		else
			priceText = getHirePriceText(hire);

		for (TextureElement element : ranchingTextures)
		{
			element.draw(context);
			if (element.isMouseOver(mouseX, mouseY))
				TextUtil.renderTooltip(context, this.textRenderer, element.getToolTip(), mouseX, mouseY);
		}

		drawPriceText(context);
    }

    private void renderArtisanPage(DrawContext context, int mouseX, int mouseY)
    {
		hireBakerButton.active = (hire != Hire.BAKER);
		hireCookButton.active = (hire != Hire.COOK);
		hireGreengrocerButton.active = (hire != Hire.GREENGROCER);
		hireCarpenterButton.active = (hire != Hire.CARPENTER);
		hireMasonButton.active = (hire != Hire.MASON);

		if (hireBakerButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.BAKER);
		else if (hireCookButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.COOK);
		else if (hireGreengrocerButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.GREENGROCER);
		else if (hireCarpenterButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.CARPENTER);
		else if (hireMasonButton.isMouseOver(mouseX, mouseY))
		    priceText = getFormattedPriceText(Hire.MASON);
		else
			priceText = getHirePriceText(hire);

		for (TextureElement element : artisanTextures)
		{
			element.draw(context);
			if (element.isMouseOver(mouseX, mouseY))
				TextUtil.renderTooltip(context, this.textRenderer, element.getToolTip(), mouseX, mouseY);
		}

		drawPriceText(context);
    }

    private  void drawPriceText(DrawContext context)
    {
    	if (this.playerEmeralds < getEffectiveHireCost(hire))
			TextUtil.drawText(context, this.textRenderer, priceText, backgroundPosX + 204, backgroundPosY + 34, new Color(235, 50, 30).getRGB(), true, true, 200, TextAlign.RIGHT);
		else
			TextUtil.drawText(context, this.textRenderer, priceText, backgroundPosX + 204, backgroundPosY + 34, new Color(255, 255, 255).getRGB(), true, true, 200, TextAlign.RIGHT);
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
    
	private String formatExpertiseText(String str)
	{
		if (str == null || str.isEmpty())
			return "";
		return str.substring(0, 1).toUpperCase() + str.substring(1).toLowerCase();
	}
    
    private void setExpertiseTexture(String expertise)
	{
		if (expertise == null)
		{
			expertiseTexture = Identifier.of("minecraft", "textures/item/glass_bottle.png");
			Frontier.LOGGER.error("HireSettlerScreen() - Missing settler expertise!");
			return;
		}

		switch (expertise)
		{
			case "GOVERNING":
				expertiseTexture = Identifier.of("minecraft", "textures/item/writable_book.png");
				break;
			case "LABORING":
				expertiseTexture = Identifier.of("minecraft", "textures/item/wheat.png");
				break;
			case "ARTISAN":
				expertiseTexture = Identifier.of("minecraft", "textures/item/clay_ball.png");
				break;
			case "CRAFTING":
				expertiseTexture = Identifier.of("minecraft", "textures/item/flint.png");
				break;
			case "RANCHING":
				expertiseTexture = Identifier.of("minecraft", "textures/item/lead.png");
				break;
			case "MILITARY":
				expertiseTexture = Identifier.of("minecraft", "textures/item/chainmail_chestplate.png");
				break;
			case "NOVICE":
				expertiseTexture = Identifier.of("minecraft", "textures/item/glass_bottle.png");
				break;
			default:
				expertiseTexture = Identifier.of("minecraft", "textures/item/glass_bottle.png");
				Frontier.LOGGER.error("HireSettlerScreen() - Invalid settler expertise!");
				break;
		}
	}
    
    private int countEmeralds(PlayerEntity player)
    {
        int emeraldCount = 0;
        for (ItemStack stack : player.getInventory().main)
            if (stack.getItem() == Items.EMERALD)
                emeraldCount += stack.getCount();
        return emeraldCount;
    }
    
    private Text getFormattedPriceText(Hire hire)
    {
        if (this.playerEmeralds >= getEffectiveHireCost(hire))
            return getHirePriceText(hire).formatted(Formatting.GRAY);
        else 
            return getHirePriceText(hire).formatted(Formatting.RED);
    }

    private int getEffectiveHireCost(Hire hire)
    {
    	return this.player != null && this.player.isCreative() ? 0 : hire.getValue();
    }

    private MutableText getHirePriceText(Hire hire)
    {
    	return Text.literal(String.valueOf(getEffectiveHireCost(hire)));
    }
    
    @Override
    public boolean shouldPause() 
    {
    	return false;
    }
}
