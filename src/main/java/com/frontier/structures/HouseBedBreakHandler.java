package com.frontier.structures;

import com.frontier.settlements.Settlement;
import com.frontier.settlements.SettlementManager;
import com.frontier.structures.settlement.House;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.block.BedBlock;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public class HouseBedBreakHandler
{
	private static boolean handlingBreak;

	public static void register()
	{
		PlayerBlockBreakEvents.BEFORE.register(HouseBedBreakHandler::beforeBlockBreak);
	}

	private static boolean beforeBlockBreak(World world, PlayerEntity player, BlockPos pos, BlockState state, net.minecraft.block.entity.BlockEntity blockEntity)
	{
		if (world.isClient || handlingBreak || !(world instanceof ServerWorld serverWorld) || !(state.getBlock() instanceof BedBlock))
			return true;

		House house = findHouseManagingBed(serverWorld, pos);
		if (house == null)
			return true;

		handlingBreak = true;
		try
		{
			if (!house.breakBedWithOriginalDrop(serverWorld, pos, state, !player.isCreative()))
				return true;

			SettlementManager.saveSettlements(serverWorld.getServer());
			return false;
		}
		finally
		{
			handlingBreak = false;
		}
	}

	private static House findHouseManagingBed(ServerWorld world, BlockPos pos)
	{
		for (Settlement settlement : SettlementManager.getSettlements().values())
		{
			for (Structure structure : settlement.getStructures())
			{
				if (!(structure instanceof House house) || !house.isActive() || !house.isConstructed())
					continue;

				if (house.hasRememberedOriginalBed(world, pos))
					return house;
			}
		}

		return null;
	}
}
