package com.frontier.structures.settlement;

import com.frontier.Frontier;
import com.frontier.settlements.SettlementManager;
import com.frontier.structures.Structure;
import com.frontier.structures.StructureType;

import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

public class Warehouse extends Structure
{
    public Warehouse(String name, String faction, BlockPos position, Direction facing)
    {
		super(name, faction, StructureType.WAREHOUSE, position, facing);
		this.setMaxTier(4);
    }
    
    @Override
	protected void update(ServerWorld world)
	{
    	// getInventoryManager().getStructureInventory(world)
		//Frontier.LOGGER.info(getName() + " of " + getFaction() + " is updating!");
	}

    @Override
    protected void onConstruction(ServerWorld world)
    {
    	if ("WAREHOUSE".equals(this.getName()))
    		this.setName("Warehouse");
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
}
