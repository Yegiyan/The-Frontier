package com.frontier.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.frontier.entities.settler.FarmerEntity;
import com.frontier.entities.settler.SettlerEntity;
import com.frontier.entities.settler.WorkTask;
import com.frontier.entities.settler.WorkTask.Action;
import com.frontier.network.FrontierPayloads;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.CheckboxWidget;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

final class WorkTaskList
{
	private static final int TEXT = 0xFF404040;
	private static final int VISIBLE_SLOTS = 10;
	private static final int FIRST_ROW = 50;
	private static final int SECOND_ROW = 106;
	private static final int PLOT_Y = 181;
	private static final int NORMAL_X = 15;
	private static final int DESIGNATED_X = 119;
	private static final Text NORMAL = Text.literal("Normal Plots");
	private static final Text DESIGNATED = Text.literal("Designated Plots");
	private static final Identifier CHECKED = Identifier.of("minecraft", "widget/checkbox_selected");
	private static final Identifier UNCHECKED = Identifier.of("minecraft", "widget/checkbox");

	private final SettlerEntity settler;
	private final Row first;
	private final Row second;

	WorkTaskList(SettlerEntity settler)
	{
		this.settler = settler;
		if (settler instanceof FarmerEntity)
		{
			first = new Row("Plant", Action.PLANT);
			second = new Row("Harvest", Action.HARVEST);
		}
		else
		{
			first = new Row("Chop", Action.CHOP);
			second = new Row("Replant", Action.REPLANT);
		}
	}

	void init(Consumer<PressableWidget> add, TextRenderer font, int x, int y)
	{
		int spacing = Math.max(20, Math.min(24, 220 / Math.max(first.tasks.size(), second.tasks.size())));
		first.addButtons(add, x, y + FIRST_ROW, spacing);
		second.addButtons(add, x, y + SECOND_ROW, spacing);

		if (settler instanceof FarmerEntity farmer)
		{
			add.accept(plotCheckbox(font, x + NORMAL_X, y + PLOT_Y, NORMAL, farmer.shouldFarmNormalPlots(),
				(button, checked) -> setPlots(farmer, checked, farmer.shouldFarmCustomPlots())));
			add.accept(plotCheckbox(font, x + DESIGNATED_X, y + PLOT_Y, DESIGNATED, farmer.shouldFarmCustomPlots(),
				(button, checked) -> setPlots(farmer, farmer.shouldFarmNormalPlots(), checked)));
		}
	}

	private static CheckboxWidget plotCheckbox(TextRenderer font, int x, int y, Text label, boolean checked, CheckboxWidget.Callback callback)
	{
		// Draw the label separately without vanilla's shadow, keeping narration and the full click area.
		CheckboxWidget box = CheckboxWidget.builder(Text.empty(), font).pos(x, y).checked(checked).callback(callback).build();
		box.setMessage(label);
		box.setWidth(CheckboxWidget.getCheckboxSize(font) + 4 + font.getWidth(label));
		return box;
	}

	boolean scroll(double x, double y, double amount)
	{
		if (x < 5 || x >= 243 || amount == 0)
			return false;

		int step = amount > 0 ? -1 : 1;
		if (y >= FIRST_ROW && y < FIRST_ROW + 48)
			return first.shift(step);
		if (y >= SECOND_ROW && y < SECOND_ROW + 48)
			return second.shift(step);
		return false;
	}

	private static void setPlots(FarmerEntity farmer, boolean normal, boolean custom)
	{
		farmer.setFarmNormalPlots(normal);
		farmer.setFarmCustomPlots(custom);
		ClientPlayNetworking.send(new FrontierPayloads.ToggleFarmerFarmPlotTypes(farmer.getUuid(), farmer.getSettlerFaction(), normal, custom));
	}

	void draw(DrawContext context, TextRenderer font, ItemStack icon, String skillName)
	{
		context.drawGuiTexture(ProfessionScreen.NAMEPLATE_TEXTURE, 5, 8, 238, 36);
		context.drawItem(icon, 17, 18);
		context.drawText(font, skillName + " tasks", 43, 17, 0xFFFFFFFF, true);
		context.drawText(font, "Click an item to toggle its task.", 43, 27, 0xFFCCCCCC, true);
		first.drawHeading(context, font, FIRST_ROW);
		second.drawHeading(context, font, SECOND_ROW);
		context.drawTexture(ProfessionScreen.SEPARATOR_TEXTURE, 10, 99, 0, 0, 225, 2, 32, 2);
		context.drawTexture(ProfessionScreen.SEPARATOR_TEXTURE, 10, 156, 0, 0, 225, 2, 32, 2);
		boolean farming = settler instanceof FarmerEntity;
		context.drawText(font, Text.literal(farming ? "Farm plots" : "After chopping").formatted(Formatting.BOLD), 15, 165, TEXT, false);
		if (farming)
		{
			int size = CheckboxWidget.getCheckboxSize(font);
			int y = PLOT_Y + size / 2 - font.fontHeight / 2;
			context.drawText(font, NORMAL, NORMAL_X + size + 4, y, TEXT, false);
			context.drawText(font, DESIGNATED, DESIGNATED_X + size + 4, y, TEXT, false);
		}
		else
			context.drawTextWrapped(font, Text.literal("Replanting requires a matching sapling and a clear spot at the tree's base."), 15, 179, 218, TEXT);
	}

	private final class Row
	{
		private final String label;
		private final List<WorkTask> tasks;

		private final List<TaskButton> buttons = new ArrayList<>();
		private ButtonWidget left;
		private ButtonWidget right;
		private int offset;

		Row(String label, Action action)
		{
			this.label = label;
			tasks = WorkTask.forAction(action);
		}

		void addButtons(Consumer<PressableWidget> add, int x, int y, int spacing)
		{
			buttons.clear();
			int slots = tasks.size();
			int start = x + 14;
			if (slots > 11)
			{
				slots = VISIBLE_SLOTS;
				start = x + 24;
				left = ButtonWidget.builder(Text.literal("<"), button -> shift(-1)).dimensions(x + 7, y + 20, 14, 18).build();
				right = ButtonWidget.builder(Text.literal(">"), button -> shift(1)).dimensions(x + 227, y + 20, 14, 18).build();
				add.accept(left);
				add.accept(right);
			}

			for (int i = 0; i < slots; i++)
			{
				TaskButton button = new TaskButton(start + spacing * i, y + 12);
				buttons.add(button);
				add.accept(button);
			}
			updateButtons();
		}

		boolean shift(int step)
		{
			if (left == null)
				return false;

			int next = Math.clamp(offset + step, 0, tasks.size() - buttons.size());
			if (next == offset)
				return false;
			offset = next;
			updateButtons();
			return true;
		}

		private void updateButtons()
		{
			if (left != null)
			{
				left.active = offset > 0;
				right.active = offset + buttons.size() < tasks.size();
			}
			for (int i = 0; i < buttons.size(); i++)
				buttons.get(i).bind(tasks.get(offset + i), label);
		}

		void drawHeading(DrawContext context, TextRenderer font, int y)
		{
			int enabled = 0;
			for (WorkTask task : tasks)
				if (settler.isTaskEnabled(task))
					enabled++;

			String count = enabled + " / " + tasks.size() + " enabled";
			context.drawText(font, Text.literal(label).formatted(Formatting.BOLD), 15, y, TEXT, false);
			context.drawText(font, count, 233 - font.getWidth(count), y, TEXT, false);
		}
	}

	private static Text taskName(WorkTask task)
	{
		return switch (task.key())
		{
			case "HARVEST_MELON_STEM" -> Text.literal("seeds from melon stems");
			case "HARVEST_PUMPKIN_STEM" -> Text.literal("seeds from pumpkin stems");
			default -> task.item().getName();
		};
	}

	private void toggle(WorkTask task)
	{
		boolean enabled = !settler.isTaskEnabled(task);
		settler.setTaskEnabled(task, enabled);
		ClientPlayNetworking.send(new FrontierPayloads.SetWorkTask(settler.getUuid(), task.key(), enabled));
	}

	private final class TaskButton extends ButtonWidget
	{
		private WorkTask task;
		private ItemStack stack;
		private boolean checked;

		TaskButton(int x, int y)
		{
			super(x, y, 20, 34, Text.empty(), button -> toggle(((TaskButton) button).task), DEFAULT_NARRATION_SUPPLIER);
		}

		void bind(WorkTask task, String label)
		{
			this.task = task;
			stack = task.item().getDefaultStack();
			setMessage(Text.literal(label + " ").append(taskName(task)));
			setTooltip(null);
		}

		@Override
		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta)
		{
			if (getTooltip() == null || checked != settler.isTaskEnabled(task))
			{
				checked = settler.isTaskEnabled(task);
				var tooltip = getMessage().copy().append("\n");
				var id = Registries.ITEM.getId(task.item());
				if (!id.getNamespace().equals("minecraft"))
					tooltip.append(Text.literal(id.getNamespace() + "\n").formatted(Formatting.GRAY));
				tooltip.append(Text.literal(checked ? "Click to disable" : "Click to enable").formatted(Formatting.YELLOW));
				setTooltip(Tooltip.of(tooltip));
			}

			int x = getX() + 1;
			int y = getY() + 1;
			context.drawTexture(ProfessionScreen.SLOT_TEXTURE, x, y, 25, 35, 18, 18);
			context.drawItem(stack, x + 1, y + 1);

			if (!checked)
			{
				context.getMatrices().push();
				context.getMatrices().translate(0, 0, 200);
				context.fill(x + 1, y + 1, x + 17, y + 17, 0x998B8B8B);
				context.getMatrices().pop();
			}
			if (isHovered() || isFocused())
				context.drawBorder(x - 1, y - 1, 20, 20, 0xFFFFFFFF);
			context.drawGuiTexture(checked ? CHECKED : UNCHECKED, x + 3, y + 20, 12, 12);
		}
	}
}
