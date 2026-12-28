package dev.raincatcoco.badinventory.api.radial;

import net.minecraft.client.gui.GuiGraphics;

/**
 * Draws the icon/display of one radial option. The pose origin is the option's slot centre and
 * the pose is already scaled by the current selection animation; use coordinates around zero.
 */
@FunctionalInterface
public interface RadialOptionRenderer {
    void render(GuiGraphics graphics, int slotSize, boolean highlighted, float partialTick);
}
