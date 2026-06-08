package com.frontier.renderers;

import com.frontier.items.BlueprintItem;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

public class BlueprintItemFrameLabelRenderer
{
	public static Text getBlueprintLabel(ItemFrameEntity itemFrame)
	{
		if (!isBlueprintFrame(itemFrame))
			return null;

		return getStructureLabel(itemFrame.getHeldItemStack());
	}

	private static boolean isBlueprintFrame(ItemFrameEntity itemFrame)
	{
		return isBlueprintFrame(itemFrame.getHeldItemStack());
	}

	public static boolean isBlueprintFrame(ItemStack heldStack)
	{
		return !heldStack.isEmpty() && heldStack.getItem() instanceof BlueprintItem;
	}

	private static Text getStructureLabel(ItemStack heldStack)
	{
		String itemName = heldStack.getName().getString();
		return Text.literal(stripBlueprintPrefix(itemName));
	}

	private static String stripBlueprintPrefix(String itemName)
	{
		if (itemName == null)
			return "";

		return itemName.replaceFirst("^\\s*Blueprint\\s*:\\s*", "");
	}
}
