package dev.raincatcoco.badinventory.net;

import dev.raincatcoco.badinventory.BadInventory;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Client to server: bind a side slot to an item identity instead of an inventory slot. Used by the
 * creative inventory, where the hovered stack does not exist in the player's inventory.
 */
public record BindItemPayload(int sideIndex, ItemStack stack) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<BindItemPayload> ID =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(BadInventory.MOD_ID, "bind_item"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BindItemPayload> CODEC =
            CustomPacketPayload.codec(BindItemPayload::write, BindItemPayload::new);

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(sideIndex);
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, stack);
    }

    private BindItemPayload(RegistryFriendlyByteBuf buffer) {
        this(buffer.readVarInt(), ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
