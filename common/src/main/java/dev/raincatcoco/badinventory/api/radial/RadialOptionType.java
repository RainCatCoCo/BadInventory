package dev.raincatcoco.badinventory.api.radial;

/** What a radial option represents. */
public enum RadialOptionType {
    /** A side-bar / inventory-backed item slot. */
    ITEM_SLOT,
    /** A client key mapping, activated as a mapping click. */
    KEY_MAPPING,
    /** Any other action with a caller-provided display and callback. */
    OTHER
}
