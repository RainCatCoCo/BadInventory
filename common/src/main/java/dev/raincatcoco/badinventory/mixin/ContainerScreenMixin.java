package dev.raincatcoco.badinventory.mixin;

import dev.raincatcoco.badinventory.client.HoverBinder;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hovering a slot and pressing an F key binds that item to the named side slot; Z binds it to the
 * side slot that is currently selected.
 */
@Mixin(AbstractContainerScreen.class)
public abstract class ContainerScreenMixin {
    @Shadow
    protected Slot hoveredSlot;

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void badinventory$bindKeyPressed(int keyCode, int scanCode, int modifiers,
                                             CallbackInfoReturnable<Boolean> cir) {
        if (HoverBinder.quickBind(this.hoveredSlot, keyCode)) {
            cir.setReturnValue(true);
            return;
        }
        if (HoverBinder.tryBind(this.hoveredSlot, keyCode, modifiers)) {
            cir.setReturnValue(true);
        }
    }
}
