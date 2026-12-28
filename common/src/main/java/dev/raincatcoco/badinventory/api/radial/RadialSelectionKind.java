package dev.raincatcoco.badinventory.api.radial;

/** The origin of a radial's selected-option executor. */
public enum RadialSelectionKind {
    /** Select a side-hotbar slot and borrow/use the item it refers to. */
    ITEM,
    /** Directly activate the selected option's key mapping. */
    KEY_MAPPING,
    /** A method supplied, declared and registered by another mod. */
    EXTERNAL
}
