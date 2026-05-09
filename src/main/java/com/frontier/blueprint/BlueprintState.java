package com.frontier.blueprint;

import net.minecraft.item.Item;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

public class BlueprintState
{
	private BlockPos placementPos = BlockPos.ORIGIN;
	private BlockPos previewPos = BlockPos.ORIGIN;
	private int minSizeX = 0, minSizeY = 0, minSizeZ = 0;
	private boolean isPlacing = false, isInspecting = false;
	private Item activeBlueprint;
	private String name = "NULL";
	private String structureName = "";
	private Direction facing = Direction.NORTH;

	public void reset()
	{
	    this.setPlacementPos(BlockPos.ORIGIN);
	    this.setPreviewPos(BlockPos.ORIGIN);
	    this.setMinSizeX(0);
	    this.setMinSizeY(0);
	    this.setMinSizeZ(0);
	    this.setPlacing(false);
	    this.setInspecting(false);
	    this.activeBlueprint = null;
	    this.setName("NULL");
	    this.setStructureName("");
	    this.setFacing(Direction.NORTH);
	}
	
	public BlockPos getPlacementPos() {
		return placementPos;
	}

	public void setPlacementPos(BlockPos placementPos) {
		this.placementPos = placementPos;
	}

	public BlockPos getPreviewPos() {
		return previewPos;
	}

	public void setPreviewPos(BlockPos previewPos) {
		this.previewPos = previewPos;
	}

	public boolean isPlacing() {
		return isPlacing;
	}

	public void setPlacing(boolean placing) {
		isPlacing = placing;
	}

	public boolean isInspecting() {
		return isInspecting;
	}

	public void setInspecting(boolean inspecting) {
		isInspecting = inspecting;
	}

	public int getMinSizeX() {
		return minSizeX;
	}

	public void setMinSizeX(int minSizeX) {
		this.minSizeX = minSizeX;
	}

	public int getMinSizeY() {
		return minSizeY;
	}

	public void setMinSizeY(int minSizeY) {
		this.minSizeY = minSizeY;
	}

	public int getMinSizeZ() {
		return minSizeZ;
	}

	public void setMinSizeZ(int minSizeZ) {
		this.minSizeZ = minSizeZ;
	}

	public Item getActiveBlueprint() {
        return activeBlueprint;
    }

    public void setActiveBlueprint(Item activeBlueprint) {
        this.activeBlueprint = activeBlueprint;
    }
	
	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getStructureName() {
		return structureName;
	}

	public void setStructureName(String structureName) {
		this.structureName = structureName;
	}
	
	public Direction getFacing() {
	    return facing;
	}
	
	public void setFacing(Direction facing) {
	    this.facing = facing;
	}
}
