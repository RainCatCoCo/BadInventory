package dev.raincatcoco.badinventory.mixin;

import dev.raincatcoco.badinventory.core.HandSwap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Generic hand swap (used by some entity paths). The player F key goes through the packet handler
 * instead; see {@link PlayerActionMixin}. Both delegate to the same {@link HandSwap} logic.
 */
@Mixin(LivingEntity.class)
public class SwapHandsMixin {
    @Inject(method = "swapHandItems", at = @At("HEAD"), cancellable = true)
    private void badinventory$swapHands(CallbackInfo ci) {
        if (!((Object) this instanceof ServerPlayer player)) {
            return;
        }
        if (HandSwap.trySwap(player)) {
            ci.cancel();
        }
    }
}
