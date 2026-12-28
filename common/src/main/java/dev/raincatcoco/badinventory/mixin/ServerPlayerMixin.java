package dev.raincatcoco.badinventory.mixin;

import dev.raincatcoco.badinventory.core.BindingAccess;
import dev.raincatcoco.badinventory.core.BindingsHolder;
import dev.raincatcoco.badinventory.core.BorrowService;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps the bindings across death and respawn (a fresh ServerPlayer is created there). */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
    /** Q drops the borrowed stack, not whatever sits in the real hotbar slot. */
    @Inject(method = "drop(Z)Z", at = @At("HEAD"), cancellable = true)
    private void badinventory$dropBorrowed(boolean dropEntireStack, CallbackInfoReturnable<Boolean> cir) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        PlayerBindings bindings = BindingAccess.of(self);
        if (bindings == null) {
            return;
        }
        ItemStack borrowed = BorrowService.resolve(self, bindings);
        if (borrowed.isEmpty()) {
            return;
        }
        int count = dropEntireStack ? borrowed.getCount() : 1;
        ItemStack dropped = borrowed.copyWithCount(count);
        borrowed.shrink(count);
        self.drop(dropped, false, true);
        cir.setReturnValue(true);
    }

    /** Closing any container must put the player's own slots back. */
    @Inject(method = "doCloseContainer", at = @At("HEAD"))
    private void badinventory$resetPage(CallbackInfo ci) {
    }

    @Inject(method = "restoreFrom", at = @At("TAIL"))
    private void badinventory$copyBindings(ServerPlayer oldPlayer, boolean alive, CallbackInfo ci) {
        if (oldPlayer instanceof BindingsHolder oldHolder && (Object) this instanceof BindingsHolder self) {
            self.badinventory$bindings().copyFrom(oldHolder.badinventory$bindings());
        }
    }
}
