package dev.raincatcoco.badinventory.api.radial;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Context handed to a radial's {@link RadialSelectionType} when the selection is applied by
 * releasing the radial shortcut (or an equivalent programmatic selection).
 */
public record RadialSelectionContext(Minecraft minecraft, Screen owner, Radial radial, int optionIndex) {
    /** The selected option in {@link #radial()}, or null when the index is empty. */
    public RadialOption option() {
        return this.radial == null ? null : this.radial.option(this.optionIndex);
    }
}
