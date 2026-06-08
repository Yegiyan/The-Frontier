package com.frontier.items;

import java.util.HashMap;
import java.util.Map;
import org.lwjgl.glfw.GLFW;

import com.frontier.Frontier;
import com.frontier.PlayerData;
import com.frontier.blueprint.BlueprintState;
import com.frontier.blueprint.BlueprintStateManager;
import com.frontier.gui.BlueprintScreen;
import com.frontier.renderers.ForcefieldRenderer;
import com.frontier.settlements.Settlement;
import com.frontier.settlements.SettlementManager;
import com.frontier.structures.BlockStateHelper;
import com.frontier.structures.Structure;
import com.frontier.structures.StructureSerializer;
import com.frontier.structures.StructureType;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

public class BlueprintItem extends Item
{
	private static Map<String, String> blueprintNameMap = new HashMap<>();

	public BlueprintItem(Settings settings) // AND REGISTER DOWN BELOW FOR TIER 0 STRUCTURE SIZES IN getBlueprintNbt() !!!
	{
		super(settings);
		blueprintNameMap.put("Blueprint: Town Hall", "TOWNHALL");
		blueprintNameMap.put("Blueprint: Warehouse", "WAREHOUSE");
		blueprintNameMap.put("Blueprint: House Small", "HOUSE_SMALL");
		blueprintNameMap.put("Blueprint: House Medium", "HOUSE_MEDIUM");
		blueprintNameMap.put("Blueprint: House Large", "HOUSE_LARGE");
		blueprintNameMap.put("Blueprint: Farm", "FARM");
	}

	public static void register()
	{
		WorldRenderEvents.LAST.register(context ->
		{
			MatrixStack matrixStack = context.matrixStack();
			MinecraftClient client = MinecraftClient.getInstance();
			long windowHandle = client.getWindow().getHandle();
			PlayerEntity player = client.player;
			PlayerData playerData = PlayerData.players.get(player.getUuid());

			if (player != null && playerData != null && playerData.isLeader())
			{
				BlueprintState blueprintState = BlueprintStateManager.getOrCreateBlueprintState(player);
				ItemStack itemStackInHand = player.getMainHandStack();

				if (itemStackInHand != null && itemStackInHand.getItem() instanceof BlueprintItem)
				{
					String blueprintName = itemStackInHand.getName().getString();
					blueprintState.setName(blueprintNameMap.getOrDefault(blueprintName, "NULL"));
				}

				if (GLFW.glfwGetKey(windowHandle, GLFW.GLFW_KEY_ESCAPE) == GLFW.GLFW_PRESS && blueprintState.isPlacing() && !blueprintState.isInspecting())
					blueprintState.setInspecting(true);

				if (matrixStack != null && blueprintState.isPlacing())
				{
					if (!(client.currentScreen instanceof BlueprintScreen) && blueprintState.isPlacing() && !blueprintState.isInspecting())
						client.setScreen(new BlueprintScreen(blueprintState));

					if (blueprintState.isPlacing())
					{
						BlockPos placementPos = blueprintState.getPreviewPos();
						int minSizeX = blueprintState.getMinSizeX();
						int minSizeY = blueprintState.getMinSizeY();
						int minSizeZ = blueprintState.getMinSizeZ();
						
						ForcefieldRenderer.drawForcefieldAtPosition(client, matrixStack, placementPos, minSizeX, minSizeY, minSizeZ, context.camera());
					}
				}
			}
		});
	}

	@Override
	public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand)
	{
	    BlueprintState blueprintState = BlueprintStateManager.getOrCreateBlueprintState(player);
	    ItemStack itemStackInHand = player.getStackInHand(hand);
	    PlayerData playerData = PlayerData.players.get(player.getUuid());

	    if (!world.isClient)
	    {
	        HitResult hitResult = player.raycast(5.0D, 0.0F, false);

	        if (!playerData.isLeader())
	            return new TypedActionResult<>(ActionResult.FAIL, itemStackInHand);
	        
	        String blueprintName = itemStackInHand.getName().getString();
	        boolean isTownHall = "Blueprint: Town Hall".equals(blueprintName);
	        
	        // check if player's settlement has active Town Hall (if the blueprint is not a Town Hall)
	        if (!isTownHall && !hasTownHall(playerData.getFaction())) {
	            if (player instanceof ServerPlayerEntity serverPlayer) {
	                Frontier.sendMessage(serverPlayer, "A Town Hall must be constructed before using other blueprints!", Formatting.RED);
	            }
	            return new TypedActionResult<>(ActionResult.FAIL, itemStackInHand);
	        }
	        
	        // check if blueprint is the same
	        if (blueprintState.isPlacing() && blueprintState.getActiveBlueprint() != itemStackInHand.getItem())
	        {
	            Frontier.sendMessage((ServerPlayerEntity) player, "Confirm or cancel previous blueprint placement first before trying to place another one!", Formatting.RED);
	            return new TypedActionResult<>(ActionResult.FAIL, itemStackInHand);
	        }

	        if (hitResult.getType() == HitResult.Type.MISS)
	        {
	            blueprintState.setInspecting(false);
	            return new TypedActionResult<>(ActionResult.SUCCESS, itemStackInHand);
	        }
	    }

	    return new TypedActionResult<>(ActionResult.PASS, itemStackInHand);
	}

	@Override
	public ActionResult useOnBlock(ItemUsageContext context)
	{
		PlayerEntity player = context.getPlayer();
		if (player != null)
		{
			PlayerData playerData = PlayerData.players.get(player.getUuid());
			if (!playerData.isLeader())
			{
				return ActionResult.FAIL;
			}

			BlueprintState blueprintState = BlueprintStateManager.getOrCreateBlueprintState(player);
			ItemStack itemStackInHand = player.getMainHandStack();

			if (itemStackInHand.getItem() instanceof BlueprintItem)
			{
				Item blueprintItem = itemStackInHand.getItem();
				String blueprintName = itemStackInHand.getName().getString();
				boolean isTownHall = "Blueprint: Town Hall".equals(blueprintName);
				boolean isFarm = "Blueprint: Farm".equals(blueprintName);
				
				if (!isTownHall && !hasTownHall(playerData.getFaction()))
				{
					if (!context.getWorld().isClient && player instanceof ServerPlayerEntity serverPlayer)
						Frontier.sendMessage(serverPlayer, "A Town Hall must be constructed before using other blueprints!", Formatting.RED);
					return ActionResult.FAIL;
				}

				if (isFarm)
				{
					if (!context.getWorld().isClient && player instanceof ServerPlayerEntity serverPlayer)
						Frontier.sendMessage(serverPlayer, "Place the farm blueprint in an item frame touching a farm plot to designate it.", Formatting.YELLOW);
					return ActionResult.SUCCESS;
				}

				// check if the player is trying to place a different blueprint before confirming the previous one
				if (blueprintState.isPlacing() && blueprintState.getActiveBlueprint() != blueprintItem)
				{
					if (!context.getWorld().isClient)
						if (player instanceof ServerPlayerEntity serverPlayer)
							Frontier.sendMessage(serverPlayer, "Confirm or cancel previous blueprint placement first before trying to place another one!",
									Formatting.RED);
					return ActionResult.FAIL;
				}

				BlockPos blockPos = context.getBlockPos();
				Direction facing = player.getHorizontalFacing().getOpposite();
				blueprintState.setFacing(facing);

				String structureName = getStructureName(itemStackInHand.getName().getString());
				if (structureName == null || !StructureSerializer.structureExists(structureName, 0))
				{
					if (!context.getWorld().isClient && player instanceof ServerPlayerEntity serverPlayer)
						Frontier.sendMessage(serverPlayer, "That blueprint does not have a structure file yet!", Formatting.RED);
					return ActionResult.FAIL;
				}

				// set active blueprint when placing
				blueprintState.setActiveBlueprint(blueprintItem);
				applyCenteredPlacement(structureName, blockPos, facing, blueprintState);

				blueprintState.setInspecting(false);
				blueprintState.setPlacing(true);
				return ActionResult.SUCCESS;
			}
		}

		return ActionResult.FAIL;
	}

	private void applyCenteredPlacement(String structureName, BlockPos centerPos, Direction facing, BlueprintState blueprintState)
	{
		if (structureName == null)
		{
			Frontier.LOGGER.error("No structure size found for blueprint!");
			blueprintState.setPlacementPos(centerPos);
			blueprintState.setPreviewPos(centerPos);
			return;
		}

		int[] structureSize = StructureSerializer.getStructureSize(structureName, 0);
		int centerX = structureSize[0] / 2;
		int centerZ = structureSize[2] / 2;
		BlockPos centerOffset = BlockStateHelper.rotateAroundCenter(new BlockPos(centerX, 0, centerZ), facing, centerX, centerZ);
		BlockPos origin = centerPos.subtract(centerOffset);
		RotatedFootprint footprint = getRotatedFootprint(structureSize[0], structureSize[2], facing);

		blueprintState.setPlacementPos(origin);
		blueprintState.setPreviewPos(origin.add(footprint.minX, 0, footprint.minZ));
		blueprintState.setMinSizeX(footprint.sizeX());
		blueprintState.setMinSizeY(structureSize[1]);
		blueprintState.setMinSizeZ(footprint.sizeZ());
	}

	private static String getStructureName(String itemName)
	{
		switch (itemName)
		{
			case "Blueprint: Town Hall":
				return "townhall";
			case "Blueprint: Warehouse":
				return "warehouse";
			case "Blueprint: House Small":
				return "house_small";
			case "Blueprint: House Medium":
				return "house_medium";
			case "Blueprint: House Large":
				return "house_large";
			default:
				return null;
		}
	}

	private static RotatedFootprint getRotatedFootprint(int sizeX, int sizeZ, Direction facing)
	{
		int centerX = sizeX / 2;
		int centerZ = sizeZ / 2;
		int minX = Integer.MAX_VALUE;
		int minZ = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE;
		int maxZ = Integer.MIN_VALUE;

		int[] xValues = { 0, sizeX - 1 };
		int[] zValues = { 0, sizeZ - 1 };
		for (int x : xValues)
		{
			for (int z : zValues)
			{
				BlockPos rotatedPos = BlockStateHelper.rotateAroundCenter(new BlockPos(x, 0, z), facing, centerX, centerZ);
				minX = Math.min(minX, rotatedPos.getX());
				minZ = Math.min(minZ, rotatedPos.getZ());
				maxX = Math.max(maxX, rotatedPos.getX());
				maxZ = Math.max(maxZ, rotatedPos.getZ());
			}
		}

		return new RotatedFootprint(minX, minZ, maxX, maxZ);
	}

	private static class RotatedFootprint
	{
		private final int minX;
		private final int minZ;
		private final int maxX;
		private final int maxZ;

		private RotatedFootprint(int minX, int minZ, int maxX, int maxZ)
		{
			this.minX = minX;
			this.minZ = minZ;
			this.maxX = maxX;
			this.maxZ = maxZ;
		}

		private int sizeX()
		{
			return maxX - minX + 1;
		}

		private int sizeZ()
		{
			return maxZ - minZ + 1;
		}
	}
	
	public boolean hasTownHall(String settlementName)
	{
		if (!SettlementManager.settlementExists(settlementName))
			return false;

		Settlement settlement = SettlementManager.getSettlement(settlementName);
		for (Structure structure : settlement.getStructures())
			if (structure.getType() == StructureType.TOWNHALL && structure.isActive())
				return true;
		
		return false;
	}
}
