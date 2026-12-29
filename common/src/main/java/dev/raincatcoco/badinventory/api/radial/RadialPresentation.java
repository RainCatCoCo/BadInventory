package dev.raincatcoco.badinventory.api.radial;

/**
 * How a radial's twelve option positions are presented.
 *
 * <p>{@link #SLOT} is the original item-slot presentation. {@link #SECTOR} is a text-first
 * presentation that omits slot textures and selection frames, outlines a highlighted 30° sector
 * while the selection wedge is closed, places numbers at the inner edge, and renders
 * {@link RadialOption#labelLines()} inside every sector and in the dead zone. {@link #GRAPHIC}
 * uses the same sector layout as {@link #SECTOR}, but draws a
 * {@link RadialOptionType#GRAPHIC} option's image in its sector instead of text.</p>
 *
 * <p>{@code SLOT} and {@code GRAPHIC} radials can be locked onto the side bar with a middle
 * click in the dead zone. {@code SECTOR} radials cannot.</p>
 */
public enum RadialPresentation {
    /** Item-slot presentation: slot textures, selection frames and icons. */
    SLOT,
    /** Text-first sectors (for example the key-mapping wheel); not lockable onto the side bar. */
    SECTOR,
    /** Text-like sectors whose GRAPHIC options draw images; lockable onto the side bar. */
    GRAPHIC
}
