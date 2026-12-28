package dev.raincatcoco.badinventory.client.radial.binding;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.api.radial.RadialBindingContext;
import dev.raincatcoco.badinventory.api.radial.RadialBindingKind;
import dev.raincatcoco.badinventory.api.radial.RadialBindingType;
import dev.raincatcoco.badinventory.client.RadialScreen;
import net.minecraft.resources.ResourceLocation;

/** The new per-screen key-mapping grid binding interface. */
public final class KeyMappingBindingType implements RadialBindingType {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(
            BadInventory.MOD_ID, "key_mapping");

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Override
    public RadialBindingKind kind() {
        return RadialBindingKind.KEY_MAPPING;
    }

    @Override
    public void open(RadialBindingContext context) {
        if (context.owner() instanceof RadialScreen screen) {
            screen.openKeyMappingBinding(context.optionIndex());
        }
    }
}
