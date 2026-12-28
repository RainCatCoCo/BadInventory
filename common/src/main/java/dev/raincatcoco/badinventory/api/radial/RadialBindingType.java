package dev.raincatcoco.badinventory.api.radial;

import net.minecraft.resources.ResourceLocation;

/**
 * A binding-interface type attached to every registered radial. Built-in item and key-mapping
 * binding use this same entry point as third-party FUNCTION screens.
 */
public interface RadialBindingType {
    /** Stable identifier, unique in {@link RadialApi}'s binding-type registry. */
    ResourceLocation id();

    /** ITEM, KEY_MAPPING, or FUNCTION for a third-party supplied type/screen. */
    RadialBindingKind kind();

    /** Open or activate this binding UI for the clicked radial option. */
    void open(RadialBindingContext context);
}
