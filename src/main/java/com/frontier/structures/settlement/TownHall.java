package com.frontier.structures.settlement;

import java.util.Arrays;

import com.frontier.Frontier;
import com.frontier.settlements.SettlementManager;
import com.frontier.structures.Structure;
import com.frontier.structures.StructureType;

import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

public class TownHall extends Structure
{

	public TownHall(String name, String faction, BlockPos position, Direction facing)
	{
		super(name, faction, StructureType.TOWNHALL, position, facing);
		this.setMaxTier(4);
	}

	@Override
	protected void update(ServerWorld world)
	{
		// getInventoryManager().getStructureInventory(world)
		// Frontier.LOGGER.info(getName() + " inventory: " + getStructureInventory(world));
		
		//BlockPos centerGroundPos = getCenterGroundBlockPos();
	    //Frontier.LOGGER.info(getName() + " center ground position: " + centerGroundPos);
	}

	@Override
	protected void onConstruction(ServerWorld world)
	{
		if ("TOWNHALL".equals(this.getName()))
			this.setName("Town Hall");
		setActive(true);
		SettlementManager.requestDeferredSave(world.getServer(), 100);
		Frontier.LOGGER.info("Constructed " + this.getName() + " at (" + position + ")");
	}

	@Override
	protected void onUpgrade()
	{
		Frontier.LOGGER.info("Upgraded " + this.getName() + " to tier " + tier + " at " + position);
	}

	@Override
	protected void onRemove()
	{
		setActive(false);
	}

	public void printStructureSize()
    {
        int[] size = getStructureSize();
        Frontier.LOGGER.info("Structure size: " + Arrays.toString(size));
    }
}
