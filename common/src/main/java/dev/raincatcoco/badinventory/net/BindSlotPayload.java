package dev.raincatcoco.badinventory.net;

import dev.raincatcoco.badinventory.BadInventory;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: bind the item found in the player's main inventory slot {@code inventorySlot}
 * (0-35) to side slot {@code sideIndex}.
 */
public record BindSlotPayload(int sideIndex, int inventorySlot) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<BindSlotPayload> ID =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(BadInventory.MOD_ID, "bind_slot"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BindSlotPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BindSlotPayload::sideIndex,
            ByteBufCodecs.VAR_INT, BindSlotPayload::inventorySlot,
            BindSlotPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
