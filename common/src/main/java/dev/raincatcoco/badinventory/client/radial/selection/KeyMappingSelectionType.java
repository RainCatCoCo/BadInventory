package dev.raincatcoco.badinventory.client.radial.selection;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.api.radial.RadialKeyMappings;
import dev.raincatcoco.badinventory.api.radial.RadialOption;
import dev.raincatcoco.badinventory.api.radial.RadialSelectionContext;
import dev.raincatcoco.badinventory.api.radial.RadialSelectionKind;
import dev.raincatcoco.badinventory.api.radial.RadialSelectionType;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.ResourceLocation;

/**
 * Built-in selected-option method for mapping wheels: directly activates the selected
 * {@link RadialOption#keyMapping()} instead of synthesising a physical key event.
 */
public final class KeyMappingSelectionType implements RadialSelectionType {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(
            BadInventory.MOD_ID, "key_mapping");

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Override
    public RadialSelectionKind kind() {
        return RadialSelectionKind.KEY_MAPPING;
    }

    @Override
    public void execute(RadialSelectionContext context) {
        RadialOption option = context.option();
        KeyMapping mapping = option == null ? null : option.keyMapping();
        if (mapping != null) {
            RadialKeyMappings.activate(mapping);
        }
    }
}
