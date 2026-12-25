package com.frontier.network;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.frontier.Frontier;
import com.frontier.settlements.Blueprint;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.item.ItemStack;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

public final class FrontierPayloads
{
	private static boolean registered;

	private FrontierPayloads()
	{
	}

	public static void register()
	{
		if (registered)
			return;

		registered = true;

		PayloadTypeRegistry.playC2S().register(CreateSettlement.ID, CreateSettlement.CODEC);
		PayloadTypeRegistry.playC2S().register(AbandonSettlement.ID, AbandonSettlement.CODEC);
		PayloadTypeRegistry.playC2S().register(SettlementResourcesRequestArchitect.ID, SettlementResourcesRequestArchitect.CODEC);
		PayloadTypeRegistry.playC2S().register(SettlementResourcesRequestPlayer.ID, SettlementResourcesRequestPlayer.CODEC);
		PayloadTypeRegistry.playC2S().register(SettlerGuiFocus.ID, SettlerGuiFocus.CODEC);
		PayloadTypeRegistry.playC2S().register(SyncSettlerInventory.ID, SyncSettlerInventory.CODEC);
		PayloadTypeRegistry.playC2S().register(HireSettler.ID, HireSettler.CODEC);
		PayloadTypeRegistry.playC2S().register(SettlerNeedsRequest.ID, SettlerNeedsRequest.CODEC);
		PayloadTypeRegistry.playC2S().register(UpgradeStructure.ID, UpgradeStructure.CODEC);
		PayloadTypeRegistry.playC2S().register(RepairStructure.ID, RepairStructure.CODEC);
		PayloadTypeRegistry.playC2S().register(ToggleArchitectAutoRepair.ID, ToggleArchitectAutoRepair.CODEC);
		PayloadTypeRegistry.playC2S().register(ToggleFarmerFarmPlotTypes.ID, ToggleFarmerFarmPlotTypes.CODEC);
		PayloadTypeRegistry.playC2S().register(SetWorkTask.ID, SetWorkTask.CODEC);
		PayloadTypeRegistry.playC2S().register(BuyBlueprint.ID, BuyBlueprint.CODEC);
		PayloadTypeRegistry.playC2S().register(BlueprintPlacement.ID, BlueprintPlacement.CODEC);

		PayloadTypeRegistry.playS2C().register(SettlementResourcesResponseArchitect.ID, SettlementResourcesResponseArchitect.CODEC);
		PayloadTypeRegistry.playS2C().register(SettlementResourcesResponsePlayer.ID, SettlementResourcesResponsePlayer.CODEC);
		PayloadTypeRegistry.playS2C().register(SyncSettlerInventory.ID, SyncSettlerInventory.CODEC);
		PayloadTypeRegistry.playS2C().register(SettlerNeedsResponse.ID, SettlerNeedsResponse.CODEC);
	}

	private static Identifier id(String path)
	{
		return Identifier.of(Frontier.MOD_ID, path);
	}

	private static List<ItemStack> readItemStacks(RegistryByteBuf buf)
	{
		int size = buf.readVarInt();
		List<ItemStack> stacks = new ArrayList<>(size);
		for (int i = 0; i < size; i++)
			stacks.add(ItemStack.OPTIONAL_PACKET_CODEC.decode(buf));
		return stacks;
	}

	private static void writeItemStacks(RegistryByteBuf buf, List<ItemStack> stacks)
	{
		buf.writeVarInt(stacks.size());
		for (ItemStack stack : stacks)
			ItemStack.OPTIONAL_PACKET_CODEC.encode(buf, stack);
	}

	private static List<SettlerNeed> readSettlerNeeds(RegistryByteBuf buf)
	{
		int size = buf.readVarInt();
		List<SettlerNeed> needs = new ArrayList<>(size);
		for (int i = 0; i < size; i++)
			needs.add(new SettlerNeed(ItemStack.PACKET_CODEC.decode(buf), buf.readVarInt(), buf.readVarInt()));
		return needs;
	}

	private static void writeSettlerNeeds(RegistryByteBuf buf, List<SettlerNeed> needs)
	{
		buf.writeVarInt(needs.size());
		for (SettlerNeed need : needs)
		{
			ItemStack.PACKET_CODEC.encode(buf, need.stack());
			buf.writeVarInt(need.count());
			buf.writeVarInt(need.neededCount());
		}
	}

	public record CreateSettlement(String factionName) implements CustomPayload
	{
		public static final CustomPayload.Id<CreateSettlement> ID = new CustomPayload.Id<>(id("create_settlement"));
		public static final PacketCodec<RegistryByteBuf, CreateSettlement> CODEC = CustomPayload.codecOf(CreateSettlement::write, CreateSettlement::new);

		private CreateSettlement(RegistryByteBuf buf)
		{
			this(buf.readString(32767));
		}

		private void write(RegistryByteBuf buf)
		{
			buf.writeString(factionName);
		}

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId()
		{
			return ID;
		}
	}

	public record AbandonSettlement(String factionName) implements CustomPayload
	{
		public static final CustomPayload.Id<AbandonSettlement> ID = new CustomPayload.Id<>(id("abandon_settlement"));
		public static final PacketCodec<RegistryByteBuf, AbandonSettlement> CODEC = CustomPayload.codecOf(AbandonSettlement::write, AbandonSettlement::new);

		private AbandonSettlement(RegistryByteBuf buf)
		{
			this(buf.readString(32767));
		}

		private void write(RegistryByteBuf buf)
		{
			buf.writeString(factionName);
		}

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId()
		{
			return ID;
		}
	}

	public record SettlementResourcesRequestArchitect(UUID settlerUuid, String settlerFaction) implements CustomPayload
	{
		public static final CustomPayload.Id<SettlementResourcesRequestArchitect> ID = new CustomPayload.Id<>(id("settlement_resources_request_architect"));
		public static final PacketCodec<RegistryByteBuf, SettlementResourcesRequestArchitect> CODEC = CustomPayload.codecOf(SettlementResourcesRequestArchitect::write, SettlementResourcesRequestArchitect::new);

		private SettlementResourcesRequestArchitect(RegistryByteBuf buf)
		{
			this(buf.readUuid(), buf.readString(32767));
		}

		private void write(RegistryByteBuf buf)
		{
			buf.writeUuid(settlerUuid);
			buf.writeString(settlerFaction);
		}

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId()
		{
			return ID;
		}
	}

	public record SettlementResourcesRequestPlayer() implements CustomPayload
	{
		public static final SettlementResourcesRequestPlayer INSTANCE = new SettlementResourcesRequestPlayer();
		public static final CustomPayload.Id<SettlementResourcesRequestPlayer> ID = new CustomPayload.Id<>(id("settlement_resources_request_player"));
		public static final PacketCodec<RegistryByteBuf, SettlementResourcesRequestPlayer> CODEC = PacketCodec.unit(INSTANCE);

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId()
		{
			return ID;
		}
	}

	public record SettlementResourcesResponseArchitect(UUID settlerUuid, String settlerFaction, List<ItemStack> structureInventory) implements CustomPayload
	{
		public static final CustomPayload.Id<SettlementResourcesResponseArchitect> ID = new CustomPayload.Id<>(id("settlement_resources_response_architect"));
		public static final PacketCodec<RegistryByteBuf, SettlementResourcesResponseArchitect> CODEC = CustomPayload.codecOf(SettlementResourcesResponseArchitect::write, SettlementResourcesResponseArchitect::new);

		private SettlementResourcesResponseArchitect(RegistryByteBuf buf)
		{
			this(buf.readUuid(), buf.readString(32767), readItemStacks(buf));
		}

		private void write(RegistryByteBuf buf)
		{
			buf.writeUuid(settlerUuid);
			buf.writeString(settlerFaction);
			writeItemStacks(buf, structureInventory);
		}

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId()
		{
			return ID;
		}
	}

	public record SettlementResourcesResponsePlayer(List<ItemStack> structureInventory) implements CustomPayload
	{
		public static final CustomPayload.Id<SettlementResourcesResponsePlayer> ID = new CustomPayload.Id<>(id("settlement_resources_response_player"));
		public static final PacketCodec<RegistryByteBuf, SettlementResourcesResponsePlayer> CODEC = CustomPayload.codecOf(SettlementResourcesResponsePlayer::write, SettlementResourcesResponsePlayer::new);

		private SettlementResourcesResponsePlayer(RegistryByteBuf buf)
		{
			this(readItemStacks(buf));
		}

		private void write(RegistryByteBuf buf)
		{
			writeItemStacks(buf, structureInventory);
		}

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId()
		{
			return ID;
		}
	}

	public record SettlerGuiFocus(UUID settlerUuid, boolean open) implements CustomPayload
	{
		public static final CustomPayload.Id<SettlerGuiFocus> ID = new CustomPayload.Id<>(id("settler_gui_focus"));
		public static final PacketCodec<RegistryByteBuf, SettlerGuiFocus> CODEC = CustomPayload.codecOf(SettlerGuiFocus::write, SettlerGuiFocus::new);

		private SettlerGuiFocus(RegistryByteBuf buf)
		{
			this(buf.readUuid(), buf.readBoolean());
		}

		private void write(RegistryByteBuf buf)
		{
			buf.writeUuid(settlerUuid);
			buf.writeBoolean(open);
		}

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId()
		{
			return ID;
		}
	}

	public record SyncSettlerInventory(int entityId, List<ItemStack> inventory) implements CustomPayload
	{
		public static final CustomPayload.Id<SyncSettlerInventory> ID = new CustomPayload.Id<>(id("sync_settler_inventory"));
		public static final PacketCodec<RegistryByteBuf, SyncSettlerInventory> CODEC = CustomPayload.codecOf(SyncSettlerInventory::write, SyncSettlerInventory::new);

		private SyncSettlerInventory(RegistryByteBuf buf)
		{
			this(buf.readInt(), readItemStacks(buf));
		}

		private void write(RegistryByteBuf buf)
		{
			buf.writeInt(entityId);
			writeItemStacks(buf, inventory);
		}

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId()
		{
			return ID;
		}
	}

	public record HireSettler(String profession, String faction, String firstName, String lastName, String name, String gender, String expertise, int hunger, int morale, int skill, UUID uuid, BlockPos pos, int cost) implements CustomPayload
	{
		public static final CustomPayload.Id<HireSettler> ID = new CustomPayload.Id<>(id("hire_settler"));
		public static final PacketCodec<RegistryByteBuf, HireSettler> CODEC = CustomPayload.codecOf(HireSettler::write, HireSettler::new);

		private HireSettler(RegistryByteBuf buf)
		{
			this(
				buf.readString(32767),
				buf.readString(32767),
				buf.readString(32767),
				buf.readString(32767),
				buf.readString(32767),
				buf.readString(32767),
				buf.readString(32767),
				buf.readInt(),
				buf.readInt(),
				buf.readInt(),
				buf.readUuid(),
				buf.readBlockPos(),
				buf.readInt()
			);
		}

		private void write(RegistryByteBuf buf)
		{
			buf.writeString(profession);
			buf.writeString(faction);
			buf.writeString(firstName);
			buf.writeString(lastName);
			buf.writeString(name);
			buf.writeString(gender);
			buf.writeString(expertise);
			buf.writeInt(hunger);
			buf.writeInt(morale);
			buf.writeInt(skill);
			buf.writeUuid(uuid);
			buf.writeBlockPos(pos);
			buf.writeInt(cost);
		}

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId()
		{
			return ID;
		}
	}

	public record SettlerNeed(ItemStack stack, int count, int neededCount)
	{
	}

	public record SettlerNeedsRequest(UUID settlerUuid, String settlerFaction) implements CustomPayload
	{
		public static final CustomPayload.Id<SettlerNeedsRequest> ID = new CustomPayload.Id<>(id("settler_needs_request"));
		public static final PacketCodec<RegistryByteBuf, SettlerNeedsRequest> CODEC = CustomPayload.codecOf(SettlerNeedsRequest::write, SettlerNeedsRequest::new);

		private SettlerNeedsRequest(RegistryByteBuf buf)
		{
			this(buf.readUuid(), buf.readString(32767));
		}

		private void write(RegistryByteBuf buf)
		{
			buf.writeUuid(settlerUuid);
			buf.writeString(settlerFaction);
		}

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId()
		{
			return ID;
		}
	}

	public record SettlerNeedsResponse(UUID settlerUuid, String structureName, String structureCoords, String structureState, List<SettlerNeed> missingMaterials) implements CustomPayload
	{
		public static final CustomPayload.Id<SettlerNeedsResponse> ID = new CustomPayload.Id<>(id("settler_needs_response"));
		public static final PacketCodec<RegistryByteBuf, SettlerNeedsResponse> CODEC = CustomPayload.codecOf(SettlerNeedsResponse::write, SettlerNeedsResponse::new);

		private SettlerNeedsResponse(RegistryByteBuf buf)
		{
			this(buf.readUuid(), buf.readString(32767), buf.readString(32767), buf.readString(32767), readSettlerNeeds(buf));
		}

		private void write(RegistryByteBuf buf)
		{
			buf.writeUuid(settlerUuid);
			buf.writeString(structureName);
			buf.writeString(structureCoords);
			buf.writeString(structureState);
			writeSettlerNeeds(buf, missingMaterials);
		}

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId()
		{
			return ID;
		}
	}

	public record UpgradeStructure(UUID structureUuid, UUID preferredArchitectUuid) implements CustomPayload
	{
		public static final CustomPayload.Id<UpgradeStructure> ID = new CustomPayload.Id<>(id("upgrade_structure"));
		public static final PacketCodec<RegistryByteBuf, UpgradeStructure> CODEC = CustomPayload.codecOf(UpgradeStructure::write, UpgradeStructure::new);

		private UpgradeStructure(RegistryByteBuf buf)
		{
			this(buf.readUuid(), buf.readUuid());
		}

		private void write(RegistryByteBuf buf)
		{
			buf.writeUuid(structureUuid);
			buf.writeUuid(preferredArchitectUuid);
		}

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId()
		{
			return ID;
		}
	}

	public record RepairStructure(UUID structureUuid, UUID preferredArchitectUuid) implements CustomPayload
	{
		public static final CustomPayload.Id<RepairStructure> ID = new CustomPayload.Id<>(id("repair_structure"));
		public static final PacketCodec<RegistryByteBuf, RepairStructure> CODEC = CustomPayload.codecOf(RepairStructure::write, RepairStructure::new);

		private RepairStructure(RegistryByteBuf buf)
		{
			this(buf.readUuid(), buf.readUuid());
		}

		private void write(RegistryByteBuf buf)
		{
			buf.writeUuid(structureUuid);
			buf.writeUuid(preferredArchitectUuid);
		}

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId()
		{
			return ID;
		}
	}

	public record ToggleArchitectAutoRepair(UUID architectUuid, String architectFaction, boolean autoRepairEnabled) implements CustomPayload
	{
		public static final CustomPayload.Id<ToggleArchitectAutoRepair> ID = new CustomPayload.Id<>(id("toggle_architect_auto_repair"));
		public static final PacketCodec<RegistryByteBuf, ToggleArchitectAutoRepair> CODEC = CustomPayload.codecOf(ToggleArchitectAutoRepair::write, ToggleArchitectAutoRepair::new);

		private ToggleArchitectAutoRepair(RegistryByteBuf buf)
		{
			this(buf.readUuid(), buf.readString(32767), buf.readBoolean());
		}

		private void write(RegistryByteBuf buf)
		{
			buf.writeUuid(architectUuid);
			buf.writeString(architectFaction);
			buf.writeBoolean(autoRepairEnabled);
		}

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId()
		{
			return ID;
		}
	}

	public record SetWorkTask(UUID settlerUuid, String taskKey, boolean enabled) implements CustomPayload
	{
		public static final CustomPayload.Id<SetWorkTask> ID = new CustomPayload.Id<>(id("set_work_task"));
		public static final PacketCodec<RegistryByteBuf, SetWorkTask> CODEC = CustomPayload.codecOf(SetWorkTask::write, SetWorkTask::new);

		private SetWorkTask(RegistryByteBuf buf)
		{
			this(buf.readUuid(), buf.readString(512), buf.readBoolean());
		}

		private void write(RegistryByteBuf buf)
		{
			buf.writeUuid(settlerUuid);
			buf.writeString(taskKey, 512);
			buf.writeBoolean(enabled);
		}

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId()
		{
			return ID;
		}
	}

	public record ToggleFarmerFarmPlotTypes(UUID farmerUuid, String farmerFaction, boolean farmNormalPlots, boolean farmCustomPlots) implements CustomPayload
	{
		public static final CustomPayload.Id<ToggleFarmerFarmPlotTypes> ID = new CustomPayload.Id<>(id("toggle_farmer_farm_plot_types"));
		public static final PacketCodec<RegistryByteBuf, ToggleFarmerFarmPlotTypes> CODEC = CustomPayload.codecOf(ToggleFarmerFarmPlotTypes::write, ToggleFarmerFarmPlotTypes::new);

		private ToggleFarmerFarmPlotTypes(RegistryByteBuf buf)
		{
			this(buf.readUuid(), buf.readString(32767), buf.readBoolean(), buf.readBoolean());
		}

		private void write(RegistryByteBuf buf)
		{
			buf.writeUuid(farmerUuid);
			buf.writeString(farmerFaction);
			buf.writeBoolean(farmNormalPlots);
			buf.writeBoolean(farmCustomPlots);
		}

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId()
		{
			return ID;
		}
	}

	public record BuyBlueprint(int cost, Blueprint blueprint) implements CustomPayload
	{
		public static final CustomPayload.Id<BuyBlueprint> ID = new CustomPayload.Id<>(id("build_structure"));
		public static final PacketCodec<RegistryByteBuf, BuyBlueprint> CODEC = CustomPayload.codecOf(BuyBlueprint::write, BuyBlueprint::new);

		private BuyBlueprint(RegistryByteBuf buf)
		{
			this(buf.readInt(), buf.readEnumConstant(Blueprint.class));
		}

		private void write(RegistryByteBuf buf)
		{
			buf.writeInt(cost);
			buf.writeEnumConstant(blueprint);
		}

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId()
		{
			return ID;
		}
	}

	public record BlueprintPlacement(String faction, String blueprintName, String structureName, BlockPos placementPos, Direction facing) implements CustomPayload
	{
		public static final CustomPayload.Id<BlueprintPlacement> ID = new CustomPayload.Id<>(id("blueprint_placement"));
		public static final PacketCodec<RegistryByteBuf, BlueprintPlacement> CODEC = CustomPayload.codecOf(BlueprintPlacement::write, BlueprintPlacement::new);

		private BlueprintPlacement(RegistryByteBuf buf)
		{
			this(buf.readString(32767), buf.readString(32767), buf.readString(16), buf.readBlockPos(), buf.readEnumConstant(Direction.class));
		}

		private void write(RegistryByteBuf buf)
		{
			buf.writeString(faction);
			buf.writeString(blueprintName);
			buf.writeString(structureName);
			buf.writeBlockPos(placementPos);
			buf.writeEnumConstant(facing);
		}

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId()
		{
			return ID;
		}
	}
}
