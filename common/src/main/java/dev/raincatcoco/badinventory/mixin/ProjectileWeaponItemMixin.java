package dev.raincatcoco.badinventory.mixin;

import dev.raincatcoco.badinventory.api.InventoryMergeApi;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Local inventory sources (for example a backpack) hand the bow/crossbow a live stack as
 * ammunition. Vanilla consumes it by splitting that stack in place inside
 * {@link ProjectileWeaponItem#useAmmo}. Persist the changed local stack right here instead of
 * waiting for the next side-bar resolution/tick; otherwise a later cache rebuild in the same
 * tick could hand out the pre-consumption stack again and make local arrows effectively infinite.
 */
@Mixin(ProjectileWeaponItem.class)
public abstract class ProjectileWeaponItemMixin {
    @Inject(method = "useAmmo", at = @At("RETURN"))
    private static void badinventory$flushLocalAmmo(ItemStack weapon, ItemStack ammo, LivingEntity user,
                                                    boolean extraProjectile,
                                                    CallbackInfoReturnable<ItemStack> cir) {
        if (user instanceof Player player && !player.level().isClientSide()) {
            InventoryMergeApi.flushLocal(player.getInventory());
        }
    }
}
