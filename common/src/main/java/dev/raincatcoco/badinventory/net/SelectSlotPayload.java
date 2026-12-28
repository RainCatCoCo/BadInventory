package dev.raincatcoco.badinventory.net;

import dev.raincatcoco.badinventory.BadInventory;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client to server: the player picked side slot {@code index} (or -1 to clear the selection). */
public record SelectSlotPayload(int index) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SelectSlotPayload> ID =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(BadInventory.MOD_ID, "select_slot"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SelectSlotPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, SelectSlotPayload::index, SelectSlotPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
