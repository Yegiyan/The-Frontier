package com.frontier.pathing;

import net.minecraft.util.math.BlockPos;

record SettlerPathRequest(BlockPos start, BlockPos target, int distance, int nodeBudget, int boundsPadding)
{
}
