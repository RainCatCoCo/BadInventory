package dev.raincatcoco.badinventory.net;

import dev.raincatcoco.badinventory.BadInventory;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client to server: replace the player-facing inventory-priority overrides (JSON snapshot). */
public record PrioritySettingsPayload(String json) implements CustomPacketPayload {
    public static final Type<PrioritySettingsPayload> ID =
            new Type<>(ResourceLocation.fromNamespaceAndPath(BadInventory.MOD_ID, "priority_settings"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PrioritySettingsPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, PrioritySettingsPayload::json,
                    PrioritySettingsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
