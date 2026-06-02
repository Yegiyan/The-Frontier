package com.frontier.gui;

import net.minecraft.client.gui.DrawContext;

final class FrontierScreenBackground
{
	private static final int DIM_COLOR = 0x80000000;

	private FrontierScreenBackground()
	{
	}

	static void render(DrawContext context, int width, int height)
	{
		context.fill(0, 0, width, height, DIM_COLOR);
	}
}
