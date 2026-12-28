package dev.raincatcoco.badinventory.client;

import net.minecraft.client.KeyMapping;

/**
 * The side bar toggle key. Constructed by the loader glue (each loader registers its own
 * KeyMapping instance) and read by the shared radial screen.
 */
public final class Keybinds {
    public static KeyMapping toggle;

    private Keybinds() {
    }

    public static KeyMapping toggle() {
        return toggle;
    }
}
