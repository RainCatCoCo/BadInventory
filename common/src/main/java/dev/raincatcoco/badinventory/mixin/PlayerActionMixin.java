package dev.raincatcoco.badinventory.mixin;

import dev.raincatcoco.badinventory.core.HandSwap;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The F key does not go through {@code LivingEntity#swapHandItems}; the server swaps the hands
 * inline in {@code handlePlayerAction}. Intercept the packet before that so the side bar binding
 * takes part in the swap.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public class PlayerActionMixin {
    @Inject(method = "handlePlayerAction", at = @At("HEAD"), cancellable = true)
    private void badinventory$handlePlayerAction(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        if (packet.getAction() != ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND) {
            return;
        }
        ServerPlayer player = ((ServerGamePacketListenerImpl) (Object) this).player;
        if (player == null || player.isSpectator()) {
            return;
        }
        if (HandSwap.trySwap(player)) {
            player.stopUsingItem();
            ci.cancel();
        }
    }
}
