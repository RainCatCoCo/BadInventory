package dev.raincatcoco.badinventory.api.radial;

/** The display type of a radial option. */
public enum RadialOptionType {
    /**
     * Legacy value retained for source compatibility only. Item-slot options created by
     * {@link RadialOption#itemSlot} now report {@link #GRAPHIC}; their current icon stack is
     * still available through {@link RadialOption#itemStack()}.
     */
    @Deprecated
    ITEM_SLOT,
    /**
     * Legacy value retained for source compatibility only. Key-mapping options created by the
     * {@code RadialOption.keyMapping(...)} factories now report {@link #TEXT}; their mapping is
     * still available through {@link RadialOption#keyMapping()}.
     */
    @Deprecated
    KEY_MAPPING,
    /** Text display: caller text, or the category/function lines of a key-mapping option. */
    TEXT,
    /** Graphic display: a PNG texture, or the icon stack of an item-slot option. */
    GRAPHIC,
    /** Any other action with a caller-provided display and callback. */
    OTHER
}
