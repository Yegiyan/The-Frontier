package com.frontier.network;

import com.frontier.Frontier;

import net.minecraft.util.Identifier;

public final class FrontierPacketIds
{
	public static final Identifier CREATE_SETTLEMENT_ID = new Identifier(Frontier.MOD_ID, "create_settlement");
	public static final Identifier ABANDON_SETTLEMENT_ID = new Identifier(Frontier.MOD_ID, "abandon_settlement");

	public static final Identifier SETTLEMENT_RESOURCES_REQUEST_ARCHITECT_ID = new Identifier(Frontier.MOD_ID, "settlement_resources_request_architect");
	public static final Identifier SETTLEMENT_RESOURCES_REQUEST_PLAYER_ID = new Identifier(Frontier.MOD_ID, "settlement_resources_request_player");
	public static final Identifier SETTLER_NEEDS_REQUEST_ID = new Identifier(Frontier.MOD_ID, "settler_needs_request");

	public static final Identifier SETTLEMENT_RESOURCES_RESPONSE_ARCHITECT_ID = new Identifier(Frontier.MOD_ID, "settlement_resources_response_architect");
	public static final Identifier SETTLEMENT_RESOURCES_RESPONSE_PLAYER_ID = new Identifier(Frontier.MOD_ID, "settlement_resources_response_player");
	public static final Identifier SETTLER_NEEDS_RESPONSE_ID = new Identifier(Frontier.MOD_ID, "settler_needs_response");

	public static final Identifier BUY_BLUEPRINT_ID = new Identifier(Frontier.MOD_ID, "build_structure");
	public static final Identifier UPGRADE_STRUCTURE_ID = new Identifier(Frontier.MOD_ID, "upgrade_structure");
	public static final Identifier REPAIR_STRUCTURE_ID = new Identifier(Frontier.MOD_ID, "repair_structure");
	public static final Identifier TOGGLE_ARCHITECT_AUTO_REPAIR_ID = new Identifier(Frontier.MOD_ID, "toggle_architect_auto_repair");
	public static final Identifier SETTLER_GUI_FOCUS_ID = new Identifier(Frontier.MOD_ID, "settler_gui_focus");

	public static final Identifier SYNC_SETTLER_INVENTORY_ID = new Identifier(Frontier.MOD_ID, "sync_settler_inventory");
	public static final Identifier HIRE_SETTLER_ID = new Identifier(Frontier.MOD_ID, "hire_settler");

	public static final Identifier BLUEPRINT_PLACEMENT_ID = new Identifier(Frontier.MOD_ID, "blueprint_placement");

	private FrontierPacketIds()
	{
	}
}
