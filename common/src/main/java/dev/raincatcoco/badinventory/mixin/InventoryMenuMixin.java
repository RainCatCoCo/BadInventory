package dev.raincatcoco.badinventory.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Server side: forgetting the session when the inventory closes releases its state. */
@Mixin(InventoryMenu.class)
public abstract class InventoryMenuMixin {
    @Inject(method = "removed", at = @At("HEAD"))
    private void badinventory$onRemoved(Player player, CallbackInfo ci) {
        if (player instanceof ServerPlayer serverPlayer) {
            dev.raincatcoco.badinventory.net.ServerHandlers.onInventoryClosed(serverPlayer);
        }
    }
}
