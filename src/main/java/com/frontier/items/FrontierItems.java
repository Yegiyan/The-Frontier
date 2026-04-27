package com.frontier.items;

import com.frontier.Frontier;

import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public class FrontierItems
{
	public static final Item SETTLEMENT_CHARTER = register(new Item(new Item.Settings().maxCount(1)), "settlement_charter");
	public static final Item BLUEPRINT_TOWNHALL = register(new BlueprintItem(new Item.Settings().maxCount(1)), "blueprint_townhall");
	public static final Item BLUEPRINT_WAREHOUSE = register(new BlueprintItem(new Item.Settings().maxCount(1)), "blueprint_warehouse");
	public static final Item BLUEPRINT_HOUSE_TINY = register(new BlueprintItem(new Item.Settings().maxCount(1)), "blueprint_house_tiny");
	public static final Item BLUEPRINT_HOUSE_SMALL = register(new BlueprintItem(new Item.Settings().maxCount(1)), "blueprint_house_small");
	public static final Item BLUEPRINT_HOUSE_MEDIUM = register(new BlueprintItem(new Item.Settings().maxCount(1)), "blueprint_house_medium");
	public static final Item BLUEPRINT_HOUSE_LARGE = register(new BlueprintItem(new Item.Settings().maxCount(1)), "blueprint_house_large");
	
	public static void initialize() {}
	
	public static Item register(Item item, String id)
	{
		Identifier itemID = Identifier.of(Frontier.MOD_ID, id);
		Item registeredItem = Registry.register(Registries.ITEM, itemID, item);
		return registeredItem;
	}
	
	public static boolean isItemStackable(Item item)
	{
        return item.getMaxCount() > 1;
    }
}
