package dev.raincatcoco.badinventory.mixin;

import dev.raincatcoco.badinventory.core.BindingAccess;
import dev.raincatcoco.badinventory.core.BindingsHolder;
import dev.raincatcoco.badinventory.core.BorrowService;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The core of the borrowed-stack mechanism: the main hand reports the bound inventory stack.
 * Everything reading getItemBySlot (use, placement, attack, attributes, rendering) follows it,
 * while the vanilla hotbar keeps showing its own contents.
 *
 * <p>Also carries the bindings on the player and persists them with the player data.</p>
 */
@Mixin(Player.class)
public abstract class PlayerMixin implements BindingsHolder {
    @Unique
    private static final String BADINVENTORY_KEY = "BadInventory";

    @Unique
    private final PlayerBindings badinventory$bindings = new PlayerBindings();

    @Override
    public PlayerBindings badinventory$bindings() {
        return badinventory$bindings;
    }

    @Inject(method = "getItemBySlot", at = @At("HEAD"), cancellable = true)
    private void badinventory$borrowMainHand(EquipmentSlot slot, CallbackInfoReturnable<ItemStack> cir) {
        if (slot != EquipmentSlot.MAINHAND) {
            return;
        }
        Player self = (Player) (Object) this;
        PlayerBindings bindings = BindingAccess.of(self);
        if (bindings == null) {
            return;
        }
        ItemStack borrowed = BorrowService.resolve(self, bindings);
        if (!borrowed.isEmpty()) {
            cir.setReturnValue(borrowed);
        }
    }

    @Inject(method = "getDestroySpeed", at = @At("HEAD"), cancellable = true)
    private void badinventory$digSpeed(BlockState state, CallbackInfoReturnable<Float> cir) {
        Player self = (Player) (Object) this;
        PlayerBindings bindings = BindingAccess.of(self);
        if (bindings == null) {
            return;
        }
        ItemStack borrowed = BorrowService.resolve(self, bindings);
        if (!borrowed.isEmpty()) {
            cir.setReturnValue(borrowed.getDestroySpeed(state));
        }
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void badinventory$save(CompoundTag tag, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer serverPlayer) {
            tag.put(BADINVENTORY_KEY, badinventory$bindings.save(serverPlayer.registryAccess()));
        }
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void badinventory$load(CompoundTag tag, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer serverPlayer && tag.contains(BADINVENTORY_KEY)) {
            badinventory$bindings.load(tag.getCompound(BADINVENTORY_KEY), serverPlayer.registryAccess());
        }
    }
}
