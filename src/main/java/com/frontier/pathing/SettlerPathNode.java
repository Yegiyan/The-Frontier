package com.frontier.pathing;

import net.minecraft.util.math.BlockPos;

class SettlerPathNode
{
	final BlockPos pos;
	SettlerPathNode parent;
	double cost;
	final double heuristic;
	boolean closed;
	int order;

	SettlerPathNode(BlockPos pos, SettlerPathNode parent, double cost, double heuristic, int order)
	{
		this.pos = pos;
		this.parent = parent;
		this.cost = cost;
		this.heuristic = heuristic;
		this.order = order;
	}

	double score()
	{
		return cost + heuristic;
	}
}
