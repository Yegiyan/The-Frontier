package com.frontier.goals.farmer;

public enum FarmerState
{
	IDLE,               // default state, no specific task
	IDLE_IN_HOME,       // inside the home with their claimed bed
	GOING_HOME,         // actively navigating to their owned home
	GOING_TO_TOWNHALL,  // actively navigating to the town hall
	IDLE_IN_TOWNHALL,   // inside the town hall and wandering/interacting
	GATHER_TOOLS,       // gathering or crafting required farming tools
	GATHER_SEEDS,       // gathering seeds before farm work
	GOING_TO_FARM,      // navigating to an assigned farm
	TILL_SOIL,          // preparing farmland
	PLANT_CROPS,        // planting crops
	HARVEST_CROPS,      // harvesting mature crops
	DEPOSIT_CROPS,      // returning harvested crops to storage
	INSPECT_CROPS       // walking the farm and checking growing crops
}
