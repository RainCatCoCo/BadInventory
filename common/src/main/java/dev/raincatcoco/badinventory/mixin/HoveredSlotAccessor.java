package dev.raincatcoco.badinventory.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads the protected hovered slot so subclasses (InventoryScreen) can reuse the binding logic. */
@Mixin(AbstractContainerScreen.class)
public interface HoveredSlotAccessor {
    @Accessor("hoveredSlot")
    Slot badinventory$hoveredSlot();

    @Accessor("leftPos")
    int badinventory$leftPos();

    @Accessor("topPos")
    int badinventory$topPos();

    @Accessor("imageWidth")
    int badinventory$imageWidth();
}
