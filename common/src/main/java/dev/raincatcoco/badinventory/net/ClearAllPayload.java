package dev.raincatcoco.badinventory.net;

import dev.raincatcoco.badinventory.BadInventory;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client to server: clear every side slot. */
public record ClearAllPayload() implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<ClearAllPayload> ID =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(BadInventory.MOD_ID, "clear_all"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ClearAllPayload> CODEC =
            StreamCodec.unit(new ClearAllPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
