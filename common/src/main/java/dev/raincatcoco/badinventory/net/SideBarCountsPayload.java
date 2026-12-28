package dev.raincatcoco.badinventory.net;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: how many of each bound item the player actually owns, unified view included.
 *
 * <p>The client cannot compute this on its own: a carried backpack's contents are not synced to the
 * client by Sophisticated Backpacks until its own GUI is opened, so the side bar counters have to
 * come from the server (see ADR-0013).</p>
 */
public record SideBarCountsPayload(int[] counts) implements CustomPacketPayload {
    public static final Type<SideBarCountsPayload> ID =
            new Type<>(ResourceLocation.fromNamespaceAndPath(BadInventory.MOD_ID, "sidebar_counts"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SideBarCountsPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                int[] values = payload.counts();
                for (int i = 0; i < PlayerBindings.SLOT_COUNT; i++) {
                    buffer.writeVarInt(i < values.length ? Math.max(0, values[i]) : 0);
                }
            },
            buffer -> {
                int[] values = new int[PlayerBindings.SLOT_COUNT];
                for (int i = 0; i < values.length; i++) {
                    values[i] = buffer.readVarInt();
                }
                return new SideBarCountsPayload(values);
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
