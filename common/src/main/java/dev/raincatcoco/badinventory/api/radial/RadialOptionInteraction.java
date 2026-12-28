package dev.raincatcoco.badinventory.api.radial;

/** How a radial option action is invoked (selection has its own {@link RadialSelectionType}). */
public enum RadialOptionInteraction {
    /**
     * Legacy programmatic value. The redesigned screen sends a released shortcut to the radial's
     * {@link RadialSelectionType}, not to the option action.
     */
    SELECT,
    LEFT_CLICK,
    RIGHT_CLICK,
    MIDDLE_CLICK
}
