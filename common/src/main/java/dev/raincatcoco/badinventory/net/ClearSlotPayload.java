package dev.raincatcoco.badinventory.net;

import dev.raincatcoco.badinventory.BadInventory;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client to server: clear a single side slot. */
public record ClearSlotPayload(int sideIndex) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<ClearSlotPayload> ID =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(BadInventory.MOD_ID, "clear_slot"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ClearSlotPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, ClearSlotPayload::sideIndex, ClearSlotPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
