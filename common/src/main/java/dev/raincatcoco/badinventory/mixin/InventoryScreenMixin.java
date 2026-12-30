package dev.raincatcoco.badinventory.mixin;

import dev.raincatcoco.badinventory.client.HoverBinder;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The player inventory screen overrides keyPressed, so it needs its own hook. */
@Mixin(InventoryScreen.class)
public abstract class InventoryScreenMixin {
    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void badinventory$bindKeyPressed(int keyCode, int scanCode, int modifiers,
                                             CallbackInfoReturnable<Boolean> cir) {
        var hovered = ((HoveredSlotAccessor) this).badinventory$hoveredSlot();
        if (HoverBinder.quickBind(hovered, keyCode)) {
            cir.setReturnValue(true);
            return;
        }
        if (HoverBinder.tryBind(hovered, keyCode, modifiers)) {
            cir.setReturnValue(true);
        }
    }
}
