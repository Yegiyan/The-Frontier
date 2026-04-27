package com.frontier.structures.settlement;

import com.frontier.Frontier;
import com.frontier.settlements.SettlementManager;
import com.frontier.structures.Structure;
import com.frontier.structures.StructureType;

import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

public class House extends Structure
{
    public House(String name, String faction, BlockPos position, Direction facing)
    {
        super(name, faction, getHouseType(name), position, facing);
        SettlementManager.updateStatistic(faction, "Housing", 1);
        this.setMaxTier(1);
    }
    
    @Override
	protected void update(ServerWorld world)
	{
		//Frontier.LOGGER.info(getName() + " of " + getFaction() + " is updating!");
	}

    @Override
    protected void onConstruction(ServerWorld world)
    {
    	this.setName(getDisplayName());
    	setActive(true);
    	SettlementManager.saveSettlements(world.getServer());
    	Frontier.LOGGER.info("Constructed " + this.getName() + " at (" + position + ")");
    }

    private static StructureType getHouseType(String name)
    {
    	if (name == null)
    		return StructureType.HOUSE_TINY;

    	return switch (name.toUpperCase())
    	{
    		case "HOUSE_SMALL" -> StructureType.HOUSE_SMALL;
    		case "HOUSE_MEDIUM" -> StructureType.HOUSE_MEDIUM;
    		case "HOUSE_LARGE" -> StructureType.HOUSE_LARGE;
    		case "HOUSE", "HOUSE_TINY" -> StructureType.HOUSE_TINY;
    		default -> StructureType.HOUSE_TINY;
    	};
    }

    private String getDisplayName()
    {
    	return switch (getType())
    	{
    		case HOUSE_SMALL -> "House Small";
    		case HOUSE_MEDIUM -> "House Medium";
    		case HOUSE_LARGE -> "House Large";
    		case HOUSE, HOUSE_TINY -> "House Tiny";
    		default -> "House";
    	};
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
