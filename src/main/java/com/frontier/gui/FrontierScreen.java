package com.frontier.gui;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

abstract class FrontierScreen extends Screen
{
	protected FrontierScreen(Text title)
	{
		super(title);
	}

	@Override
	public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta)
	{
	}
}
