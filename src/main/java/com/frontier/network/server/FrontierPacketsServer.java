package com.frontier.network.server;

import com.frontier.network.FrontierPayloads;

public class FrontierPacketsServer
{
	public static void registerHandlers()
	{
		FrontierPayloads.register();
		SettlementPacketsServer.register();
		ArchitectPacketsServer.register();
		SettlerPacketsServer.register();
		BlueprintPacketsServer.register();
	}
}
