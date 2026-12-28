package dev.raincatcoco.badinventory.api.radial;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * The state passed to a {@link RadialOption} action.
 *
 * @param minecraft the active client
 * @param screen the radial screen that is handling the input
 * @param radial the radial containing the option
 * @param optionIndex zero-based clockwise option index (0 is the 1 o'clock slot)
 * @param interaction which non-selection input reached the option action; SELECT is only a
 *                    programmatic compatibility value (screen selection uses
 *                    {@link RadialSelectionContext})
 */
public record RadialActionContext(Minecraft minecraft, Screen screen, Radial radial,
                                  int optionIndex, RadialOptionInteraction interaction) {
    /** Close the radial screen currently handling the interaction. */
    public void close() {
        if (this.screen != null && this.minecraft.screen == this.screen) {
            this.screen.onClose();
        }
    }
}
