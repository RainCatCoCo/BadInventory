package dev.raincatcoco.badinventory.client;

import net.minecraft.world.inventory.Slot;

/** Dev-only: lets the input script point the container screen at a slot without a real cursor. */
public final class DevHover {
    public static Slot override;

    private DevHover() {
    }
}
