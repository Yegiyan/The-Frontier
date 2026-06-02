package com.frontier.gui.util;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

public class CheckboxElement
{
	private static final Identifier CHECKBOX_TEXTURE = Identifier.of("minecraft", "widget/checkbox");
	private static final Identifier CHECKBOX_HIGHLIGHTED_TEXTURE = Identifier.of("minecraft", "widget/checkbox_highlighted");
	private static final Identifier CHECKBOX_SELECTED_TEXTURE = Identifier.of("minecraft", "widget/checkbox_selected");
	private static final Identifier CHECKBOX_SELECTED_HIGHLIGHTED_TEXTURE = Identifier.of("minecraft", "widget/checkbox_selected_highlighted");
	private static final int SIZE = 20;
	
	private int x, y;
	private boolean checked;
	private String label;
	private float scale;

	public CheckboxElement(int x, int y, String label, float scale)
	{
		this.x = x;
		this.y = y;
		this.label = label;
		this.checked = false;
		this.scale = scale;
	}

	public void render(DrawContext context, TextRenderer textRenderer)
	{
		render(context, textRenderer, Integer.MIN_VALUE, Integer.MIN_VALUE);
	}

	public void render(DrawContext context, TextRenderer textRenderer, int mouseX, int mouseY)
	{
		int scaledSize = (int) (SIZE * scale);
		boolean hovered = isMouseOver(mouseX, mouseY);
		Identifier texture = getTexture(hovered);
		context.getMatrices().push();
		context.getMatrices().translate(x, y, 0);
		context.getMatrices().scale(scale, scale, 1);
		context.drawGuiTexture(texture, 0, 0, SIZE, SIZE);
		context.getMatrices().pop();
		context.getMatrices().push();
		context.getMatrices().translate(x + scaledSize + 4, y + 4, 0);
		context.getMatrices().scale(scale, scale, 1);
		context.drawText(textRenderer, label, 0, 0, 0xFFFFFF, true);
		context.getMatrices().pop();
	}

	private Identifier getTexture(boolean hovered)
	{
		if (checked)
			return hovered ? CHECKBOX_SELECTED_HIGHLIGHTED_TEXTURE : CHECKBOX_SELECTED_TEXTURE;
		return hovered ? CHECKBOX_HIGHLIGHTED_TEXTURE : CHECKBOX_TEXTURE;
	}

	public boolean isMouseOver(int mouseX, int mouseY)
	{
		int scaledSize = (int) (SIZE * scale);
		return mouseX >= x && mouseX <= x + scaledSize && mouseY >= y && mouseY <= y + scaledSize;
	}

	public void toggle() {
		this.checked = !this.checked;
	}
	
	public void setChecked(boolean checked) {
		this.checked = checked;
	}

	public boolean isChecked() {
		return checked;
	}

	public String getLabel() {
		return label;
	}
}
