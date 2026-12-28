package dev.raincatcoco.badinventory.api.radial;

/** The three binding-interface categories understood by the radial framework. */
public enum RadialBindingKind {
    /** Existing dynamic item picker backed by inventory / recipe-viewer bookmarks. */
    ITEM,
    /** Key-mapping chooser listing every mapping registered in the current client. */
    KEY_MAPPING,
    /** A binding type and its screen written and owned by another mod. */
    FUNCTION
}
