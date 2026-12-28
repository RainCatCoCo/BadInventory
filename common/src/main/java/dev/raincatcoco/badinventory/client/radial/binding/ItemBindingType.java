package dev.raincatcoco.badinventory.client.radial.binding;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.api.radial.RadialBindingContext;
import dev.raincatcoco.badinventory.api.radial.RadialBindingKind;
import dev.raincatcoco.badinventory.api.radial.RadialBindingType;
import dev.raincatcoco.badinventory.client.RadialScreen;
import net.minecraft.resources.ResourceLocation;

/** The original dynamic inventory/JEI item picker as a registered binding-interface type. */
public final class ItemBindingType implements RadialBindingType {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(
            BadInventory.MOD_ID, "item");

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Override
    public RadialBindingKind kind() {
        return RadialBindingKind.ITEM;
    }

    @Override
    public void open(RadialBindingContext context) {
        if (context.owner() instanceof RadialScreen screen) {
            screen.openItemBinding(context.optionIndex());
        }
    }
}
