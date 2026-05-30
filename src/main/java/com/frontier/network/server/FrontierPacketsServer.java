package com.frontier.network.server;

public class FrontierPacketsServer
{
	public static void registerHandlers()
	{
		SettlementPacketsServer.register();
		ArchitectPacketsServer.register();
		SettlerPacketsServer.register();
		BlueprintPacketsServer.register();
	}
}
