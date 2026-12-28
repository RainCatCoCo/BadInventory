package dev.raincatcoco.badinventory.client;

import net.minecraft.client.Minecraft;

/**
 * One independent piece of client-only GUI warm-up work.
 *
 * <p>This is deliberately package-private: it is an internal seam between the built-in GUI code
 * and {@link GuiPreloadManager}, not a public extension API. A new warm-up unit can be added by
 * implementing this interface and adding it to the manager's step list.</p>
 */
interface GuiPreloadStep {
    /** Short stable name used in the preload result log. */
    String id();

    /** Runs on the client thread after a player has entered a world. */
    void preload(Minecraft client);
}
