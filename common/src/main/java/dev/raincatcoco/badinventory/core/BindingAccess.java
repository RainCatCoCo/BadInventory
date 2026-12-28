package dev.raincatcoco.badinventory.core;

import net.minecraft.world.entity.player.Player;

/**
 * Resolves the bindings for a player without touching loader or client-only classes:
 * the server player carries its own copy, the client uses the mirror updated by packets.
 */
public final class BindingAccess {
    private static PlayerBindings clientBindings = new PlayerBindings();

    private BindingAccess() {
    }

    public static void setClientBindings(PlayerBindings bindings) {
        clientBindings = bindings;
    }

    public static PlayerBindings clientBindings() {
        return clientBindings;
    }

    public static PlayerBindings of(Player player) {
        // The client player also implements BindingsHolder, but its copy is only the packet mirror.
        if (player.level().isClientSide()) {
            return clientBindings;
        }
        if (player instanceof BindingsHolder holder) {
            return holder.badinventory$bindings();
        }
        return null;
    }
}
