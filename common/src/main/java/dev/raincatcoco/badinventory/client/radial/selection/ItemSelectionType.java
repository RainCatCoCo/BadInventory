package dev.raincatcoco.badinventory.client.radial.selection;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.api.radial.RadialSelectionContext;
import dev.raincatcoco.badinventory.api.radial.RadialSelectionKind;
import dev.raincatcoco.badinventory.api.radial.RadialSelectionType;
import dev.raincatcoco.badinventory.client.RadialScreen;
import dev.raincatcoco.badinventory.client.ClientState;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import dev.raincatcoco.badinventory.net.SelectSlotPayload;
import dev.raincatcoco.badinventory.platform.PlatformHolder;
import net.minecraft.resources.ResourceLocation;

/**
 * Built-in selected-option method for item wheels: selects the side-hotbar slot at the selected
 * option index through the same payload path the original item wheel used.
 */
public final class ItemSelectionType implements RadialSelectionType {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(
            BadInventory.MOD_ID, "item");

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Override
    public RadialSelectionKind kind() {
        return RadialSelectionKind.ITEM;
    }

    @Override
    public void execute(RadialSelectionContext context) {
        if (context.owner() instanceof RadialScreen screen) {
            screen.selectItemSlot(context.optionIndex());
            return;
        }
        // A locked direct-execute side bar has no Screen to hand to the executor. Keep the same
        // selection payload path here so an ITEM-selection GRAPHIC radial can still be activated
        // from F1..F12.
        int slot = context.optionIndex();
        if (slot >= 0 && slot < PlayerBindings.SLOT_COUNT) {
            PlatformHolder.get().sendToServer(new SelectSlotPayload(slot));
            ClientState.selectOptimistically(slot);
        }
    }
}
