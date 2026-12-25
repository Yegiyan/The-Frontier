package com.frontier.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.frontier.entities.settler.SettlerEntity;
import com.frontier.network.FrontierPayloads;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Item;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

abstract class ProfessionScreen<T extends SettlerEntity> extends FrontierScreen
{
	public static final int UI_OFFSET_X = 0;
	public static final int UI_OFFSET_Y = ArchitectScreen.UI_OFFSET_Y;

	private static final Identifier BACKGROUND_TEXTURE = Identifier.of("minecraft", "textures/gui/demo_background.png");
	static final Identifier NAMEPLATE_TEXTURE = Identifier.of("minecraft", "social_interactions/background");
	private static final Identifier SKILL_BACKGROUND = Identifier.of("minecraft", "boss_bar/pink_background");
	private static final Identifier SKILL_PROGRESS = Identifier.of("minecraft", "boss_bar/pink_progress");
	static final Identifier SLOT_TEXTURE = Identifier.of("minecraft", "textures/gui/container/generic_54.png");
	static final Identifier SEPARATOR_TEXTURE = Identifier.of("minecraft", "textures/gui/header_separator.png");
	public static final int BACKGROUND_WIDTH = ArchitectScreen.BACKGROUND_WIDTH;
	public static final int BACKGROUND_HEIGHT = ArchitectScreen.BACKGROUND_HEIGHT;
	// Only the top 166 rows of the 256px demo texture contain the panel.
	private static final int PANEL_HEIGHT = 166;

	private static final int TEXT = 0xFF404040;
	private static final int UNLOCKED = 0xFF285D22;
	private static final int NEXT = 0xFF794900;
	protected static final int MAX_SKILL = 100;
	private static final int SLOT_Y = 120;

	protected record Milestone(int skill, ItemStack icon, String title, String description) {}
	protected record Stat(String label, String value, String tooltip) {}

	protected final T settler;
	private final String skillName;
	private final ItemStack icon;
	private final List<Milestone> milestones;
	private final List<Text> xpHelp;
	private int backgroundPosX;
	private int backgroundPosY;
	private int textureHeight;
	private int displayedSkill = -1;
	private List<Stat> stats;
	private WorkTaskList tasks;

	protected ProfessionScreen(T settler, String skillName, Item icon, List<Milestone> milestones, List<Text> xpRewards)
	{
		super(Text.literal(skillName));
		this.settler = settler;
		this.skillName = skillName;
		this.icon = icon.getDefaultStack();
		this.milestones = milestones;
		this.xpHelp = new ArrayList<>();
		xpHelp.add(Text.literal(skillName + " XP").formatted(Formatting.YELLOW));
		xpHelp.addAll(xpRewards);
		xpHelp.add(Text.empty());
		xpHelp.add(Text.literal("Bottle o' Enchanting").formatted(Formatting.YELLOW));
		xpHelp.add(Text.literal("Direct hit ").append(Text.literal("+1 skill").formatted(Formatting.GREEN)));
	}

	protected abstract List<Stat> createStats(int skill);

	ProfessionScreen<T> openTaskList()
	{
		tasks = new WorkTaskList(settler);
		return this;
	}

	protected static String seconds(int ticks)
	{
		return String.format(Locale.ROOT, "%.2f s", ticks / 20.0);
	}

	protected static Text xpLine(String action, int xp, int bonus)
	{
		var line = Text.literal(action + " ").append(Text.literal("+" + xp).formatted(Formatting.GREEN));
		if (bonus > 0)
			line.append(Text.literal(" (+" + bonus + " on success)").formatted(Formatting.GRAY));
		return line;
	}

	protected static String percent(float chance)
	{
		int tenths = Math.round(chance * 1000);
		return tenths % 10 == 0 ? tenths / 10 + "%" : tenths / 10 + "." + tenths % 10 + "%";
	}

	@Override
	protected void init()
	{
		backgroundPosX = ((this.width - BACKGROUND_WIDTH) / 2) + UI_OFFSET_X;
		backgroundPosY = Math.max(26, ((this.height - BACKGROUND_HEIGHT) / 2) + UI_OFFSET_Y);
		textureHeight = Math.min(BACKGROUND_HEIGHT, (height - backgroundPosY - 1) * 256 / PANEL_HEIGHT);
		sendGuiFocusState(true);

		ButtonWidget cardButton = ButtonWidget.builder(Text.literal(settler.getSettlerFirstName()), button ->
		{
			MinecraftClient.getInstance().setScreen(new SettlerCardScreen(settler));
		}).dimensions(backgroundPosX, backgroundPosY - 25, 80, 20).build();

		ButtonWidget professionButton = ButtonWidget.builder(Text.literal("Profession"), button ->
		{
			tasks = null;
			clearAndInit();
		}).dimensions(backgroundPosX + 84, backgroundPosY - 25, 80, 20).build();
		professionButton.active = tasks != null;

		ButtonWidget taskButton = ButtonWidget.builder(Text.literal("Task List"), button ->
		{
			openTaskList();
			clearAndInit();
		}).dimensions(backgroundPosX + 168, backgroundPosY - 25, 80, 20).build();
		taskButton.active = tasks == null;

		addDrawableChild(cardButton);
		addDrawableChild(professionButton);
		addDrawableChild(taskButton);
		if (tasks != null)
			tasks.init(this::addDrawableChild, textRenderer, backgroundPosX, backgroundPosY);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount)
	{
		if (tasks != null && tasks.scroll(mouseX - backgroundPosX, mouseY - backgroundPosY,
			verticalAmount != 0 ? verticalAmount : horizontalAmount))
			return true;
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta)
	{
		if (tasks == null && (stats == null || displayedSkill != settler.getSettlerSkill()))
		{
			displayedSkill = settler.getSettlerSkill();
			stats = createStats(displayedSkill);
		}

		FrontierScreenBackground.render(context, this.width, this.height);
		context.drawTexture(BACKGROUND_TEXTURE, backgroundPosX, backgroundPosY, 0, 0, BACKGROUND_WIDTH, textureHeight, BACKGROUND_WIDTH, textureHeight);
		int x = mouseX - backgroundPosX;
		int y = mouseY - backgroundPosY;
		context.getMatrices().push();
		context.getMatrices().translate(backgroundPosX, backgroundPosY, 0);
		Stat hoveredStat = null;
		if (tasks != null)
			tasks.draw(context, textRenderer, icon, skillName);
		else
		{
			drawSkill(context);
			hoveredStat = drawStats(context, x, y);
			drawMilestones(context, x, y);
		}
		context.getMatrices().pop();
		super.render(context, mouseX, mouseY, delta);

		if (hoveredStat != null)
			context.drawOrderedTooltip(textRenderer, textRenderer.wrapLines(Text.literal(hoveredStat.tooltip()), 140), mouseX, mouseY);
		else if (tasks == null && ((x >= 5 && x < 243 && y >= 8 && y < 44) || (x >= 140 && x < 234 && y >= 100 && y < 115)))
			context.drawTooltip(textRenderer, xpHelp, mouseX, mouseY);
	}

	private void drawSkill(DrawContext context)
	{
		context.drawGuiTexture(NAMEPLATE_TEXTURE, 5, 8, 238, 36);
		context.drawItem(icon, 17, 18);
		context.drawText(textRenderer, skillName, 44, 18, 0xFFFFFFFF, true);
		String skill = "Skill " + displayedSkill + " / " + MAX_SKILL;
		context.drawText(textRenderer, skill, 226 - textRenderer.getWidth(skill), 18, 0xFFFFFFFF, true);
		context.drawGuiTexture(SKILL_BACKGROUND, 44, 29, 182, 5);
		int filled = 182 * displayedSkill / MAX_SKILL;
		if (filled > 0)
			context.drawGuiTexture(SKILL_PROGRESS, 182, 5, 0, 0, 44, 29, filled, 5);
	}

	private Stat drawStats(DrawContext context, int mouseX, int mouseY)
	{
		Stat hovered = null;
		int rows = stats.size() / 2;
		int spacing = rows == 3 ? 14 : 11;
		int firstY = rows == 3 ? 52 : 50;
		context.fill(122, 51, 123, 90, 0xFF999999);
		context.fill(123, 51, 124, 90, 0xFFEAEAEA);
		for (int i = 0; i < stats.size(); i++)
		{
			Stat stat = stats.get(i);
			int x = i < rows ? 15 : 131;
			int y = firstY + (i % rows) * spacing;
			if (mouseX >= x && mouseX < x + 103 && mouseY >= y - 1 && mouseY < y - 1 + spacing)
				hovered = stat;

			context.drawText(textRenderer, stat.label(), x, y, TEXT, false);
			context.drawText(textRenderer, stat.value(), x + 102 - textRenderer.getWidth(stat.value()), y, 0xFF202020, false);
		}
		return hovered;
	}

	private void drawMilestones(DrawContext context, int mouseX, int mouseY)
	{
		context.drawTexture(SEPARATOR_TEXTURE, 10, 96, 0, 0, 225, 2, 32, 2);
		context.drawText(textRenderer, "Milestones", 15, 104, TEXT, false);
		String xp = SettlerEntity.SKILL_XP_PER_DISPLAY_POINT + " XP per point";
		context.drawText(textRenderer, xp, 233 - textRenderer.getWidth(xp), 104, TEXT, false);

		// Keep the first and last slots aligned across professions.
		int spacing = 198 / (milestones.size() - 1);
		int hoverPadding = Math.min(4, (spacing - 18) / 2);
		Milestone next = null;
		Milestone hovered = null;
		for (int i = 0; i < milestones.size(); i++)
		{
			Milestone milestone = milestones.get(i);
			boolean unlocked = displayedSkill >= milestone.skill();
			if (!unlocked && next == null)
				next = milestone;

			int x = 16 + i * spacing;
			if (mouseX >= x - hoverPadding && mouseX < x + 18 + hoverPadding && mouseY >= SLOT_Y - 4 && mouseY < SLOT_Y + 34)
				hovered = milestone;

			if (i > 0)
				context.fill(x - spacing + 18, SLOT_Y + 8, x, SLOT_Y + 10, unlocked ? UNLOCKED : 0xFF929292);
			context.drawTexture(SLOT_TEXTURE, x, SLOT_Y, 25, 35, 18, 18);
			context.drawItem(milestone.icon(), x + 1, SLOT_Y + 1);
			if (milestone == hovered || milestone == next)
				context.drawBorder(x - 1, SLOT_Y - 1, 20, 20, milestone == hovered ? 0xFFFFFFFF : 0xFFFFBB22);
			if (!unlocked && milestone != next && milestone != hovered)
			{
				context.getMatrices().push();
				context.getMatrices().translate(0, 0, 200);
				context.fill(x + 1, SLOT_Y + 1, x + 17, SLOT_Y + 17, 0x778B8B8B);
				context.getMatrices().pop();
			}

			String skill = String.valueOf(milestone.skill());
			int color = unlocked ? UNLOCKED : milestone == next ? NEXT : TEXT;
			context.drawText(textRenderer, skill, x + 9 - textRenderer.getWidth(skill) / 2, SLOT_Y + 23, color, false);
		}

		Milestone preview = hovered != null ? hovered : next != null ? next : milestones.getLast();
		boolean unlocked = displayedSkill >= preview.skill();
		String status = unlocked ? "Unlocked at " : preview == next ? "Next at " : "Requires ";
		status += preview.skill();
		context.drawTexture(SEPARATOR_TEXTURE, 10, 158, 0, 0, 225, 2, 32, 2);
		context.drawText(textRenderer, Text.literal(preview.title()).formatted(Formatting.BOLD), 15, 168, TEXT, false);
		context.drawText(textRenderer, status, 233 - textRenderer.getWidth(status), 168, unlocked ? UNLOCKED : NEXT, false);
		context.drawTextWrapped(textRenderer, Text.literal(preview.description()), 15, 182, 218, TEXT);
	}

	@Override
	public void tick()
	{
		super.tick();
		if (!settler.isAlive() || settler.isRemoved())
			MinecraftClient.getInstance().setScreen(null);
		else if (settler.age % 20 == 0)
		{
			// Equipment can change without a skill change.
			stats = null;
			sendGuiFocusState(true);
		}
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
		if (this.client == null || this.client.player == null)
			return;

		ClientPlayNetworking.send(new FrontierPayloads.SettlerGuiFocus(this.settler.getUuid(), isOpen));
	}
}
