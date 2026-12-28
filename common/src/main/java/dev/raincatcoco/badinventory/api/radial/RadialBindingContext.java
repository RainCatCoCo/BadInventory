package dev.raincatcoco.badinventory.api.radial;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Context handed to a {@link RadialBindingType} when an option is left-clicked to bind it.
 *
 * @param minecraft the active client
 * @param owner the radial screen that received the click (a {@code Screen})
 * @param radial the radial whose option is being bound
 * @param optionIndex zero-based clockwise option index in that radial
 */
public record RadialBindingContext(Minecraft minecraft, Screen owner, Radial radial, int optionIndex) {
}
