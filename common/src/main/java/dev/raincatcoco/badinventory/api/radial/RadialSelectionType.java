package dev.raincatcoco.badinventory.api.radial;

import net.minecraft.resources.ResourceLocation;

/**
 * The selected-option execution method attached to every radial. Implement this interface (for
 * example as an {@link RadialSelectionKind#EXTERNAL} method), declare a unique id, register the
 * instance with {@link RadialApi#registerSelectionType}, then pass it when registering the radial.
 */
public interface RadialSelectionType {
    /** Stable identifier, unique in {@link RadialApi}'s selection-type registry. */
    ResourceLocation id();

    /** ITEM, KEY_MAPPING, or EXTERNAL for a third-party supplied method. */
    RadialSelectionKind kind();

    /** Execute the selected option. The radial screen is still open until the caller closes it. */
    void execute(RadialSelectionContext context);
}
