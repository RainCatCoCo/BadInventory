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
        if (!stack.isEmpty()) {
            if (stack != borrowed) {
                if (!player.getInventory().add(stack)) {
                    player.drop(stack, false);
                }
            }
        }
        ci.cancel();
    }
}
