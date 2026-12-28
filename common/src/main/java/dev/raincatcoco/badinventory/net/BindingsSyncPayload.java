package dev.raincatcoco.badinventory.net;

import dev.raincatcoco.badinventory.BadInventory;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: the full set of bindings plus the selected slot. */
public record BindingsSyncPayload(int revision, int selected, CompoundTag bindings) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<BindingsSyncPayload> ID =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(BadInventory.MOD_ID, "bindings_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BindingsSyncPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BindingsSyncPayload::revision,
            ByteBufCodecs.VAR_INT, BindingsSyncPayload::selected,
            ByteBufCodecs.COMPOUND_TAG, BindingsSyncPayload::bindings,
            BindingsSyncPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
