package dev.raincatcoco.badinventory.api.radial;

/**
 * How a radial's twelve option positions are presented.
 *
 * <p>{@link #SLOT} is the original item-slot presentation. {@link #SECTOR} is a text-first
 * presentation that omits slot textures and selection frames, outlines a highlighted 30° sector
 * while the selection wedge is closed, places numbers at the inner edge, and renders
 * {@link RadialOption#labelLines()} inside every sector and in the dead zone.</p>
 */
public enum RadialPresentation {
    SLOT,
    SECTOR
}
