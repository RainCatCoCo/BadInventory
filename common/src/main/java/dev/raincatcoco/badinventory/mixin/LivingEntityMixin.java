package dev.raincatcoco.badinventory.mixin;

import dev.raincatcoco.badinventory.core.BindingAccess;
import dev.raincatcoco.badinventory.core.BorrowService;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While a borrowed stack is the main hand, vanilla's write-back would put use products
 * (empty bucket, glass bottle, bowl) into the real hotbar slot. Redirect them into the
 * main inventory instead and keep the hotbar untouched.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Inject(method = "setItemInHand", at = @At("HEAD"), cancellable = true)
    private void badinventory$redirectProduct(InteractionHand hand, ItemStack stack, CallbackInfo ci) {
        if (hand != InteractionHand.MAIN_HAND || !((Object) this instanceof Player player)) {
            return;
        }
        PlayerBindings bindings = BindingAccess.of(player);
        if (bindings == null) {
            return;
        }
        int selected = bindings.selected();
        if (selected < 0 || bindings.get(selected).isEmpty()) {
            return;
        }
        // The marker distinguishes a selected binding that actually supplied the main hand from a
        // selected binding whose item was never owned (where vanilla writes must pass through). It
        // stays set for this selection until a bind/select revision invalidates it, so vanilla's
        // occasional EMPTY double-write after consuming the last item is intercepted both times.
        boolean wasBorrowed = bindings.wasBorrowed(selected, bindings.revision());
        ItemStack borrowed = BorrowService.resolve(player, bindings);
        if (!wasBorrowed && borrowed.isEmpty()) {
            return;
        }
        // The selected binding can still be non-empty after its last real item was consumed. Do not
        // ask BorrowService for a replacement here: when nothing is left it returns EMPTY, and that
        // used to let vanilla write the EMPTY/product stack into the real selected hotbar slot.
        if (!stack.isEmpty() && stack != borrowed) {
            ItemStack reference = bindings.get(selected);
            if (!borrowed.isEmpty() && stack.is(borrowed.getItem())
                    && stack.getCount() <= borrowed.getCount()) {
                // The same borrowed stack came back as another object (for example a use that
                // copied before returning, or a non-consuming use). Mirror its count/components
                // into the live borrowed stack instead of adding it as a second stack - otherwise
                // a non-consuming use would create a fake item in the inventory.
                borrowed.setCount(stack.getCount());
                borrowed.applyComponents(stack.getComponentsPatch());
            } else if (borrowed.isEmpty()
                    && ItemStack.isSameItemSameComponents(stack, reference)) {
                // The real borrowed stack is already gone. A same-item write-back is not a use
                // product, so adding it would again create an item out of nothing.
            } else if (!player.getInventory().add(stack)) {
                // A genuine product (bucket, bottle, bowl ...) goes to the inventory as before.
                player.drop(stack, false);
            }
        }
        ci.cancel();
    }
}
