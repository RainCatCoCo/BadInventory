package dev.raincatcoco.badinventory.net;

import dev.raincatcoco.badinventory.BadInventory;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client to server: drop the selected side slot so the main hand is fully vanilla again. */
public record ClearSelectionPayload() implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<ClearSelectionPayload> ID =
            new CustomPacketPayload.Type<>(
                    ResourceLocation.fromNamespaceAndPath(BadInventory.MOD_ID, "clear_selection"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ClearSelectionPayload> CODEC =
            StreamCodec.unit(new ClearSelectionPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
