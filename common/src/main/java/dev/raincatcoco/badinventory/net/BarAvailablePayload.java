package dev.raincatcoco.badinventory.net;

import dev.raincatcoco.badinventory.BadInventory;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record BarAvailablePayload(boolean available) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<BarAvailablePayload> ID =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(BadInventory.MOD_ID, "bar_available"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BarAvailablePayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.BOOL, BarAvailablePayload::available, BarAvailablePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
