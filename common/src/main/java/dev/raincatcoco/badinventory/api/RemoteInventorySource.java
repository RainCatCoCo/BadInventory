package dev.raincatcoco.badinventory.api;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * A remote-mode inventory source: {@link #stacks} reports stock counts only, and the main hand is
 * supplied through a store-owned token that is paid for after use. This is the ME network model.
 *
 * <p>Remote stacks are never handed out directly (they may be freshly built copies). Hand supply
 * has three rules: {@link #remoteHand} may hand out a token, vanilla may consume that token in
 * place, and {@link #settleHand} is called every server tick to book what disappeared and refill
 * the token. Changing or clearing the selection drops an unused token without charging.</p>
 */
public interface RemoteInventorySource extends InventoryMergeSource {
    @Override
    default InventoryMergeMode mode() {
        return InventoryMergeMode.REMOTE;
    }

    /**
     * A stack the main hand may use although this source owns it, or empty when no token can be
     * issued. Default: no direct hand supply.
     */
    default ItemStack remoteHand(Player player, ItemStack reference) {
        return ItemStack.EMPTY;
    }

    /**
     * Target-aware counterpart of {@link #remoteHand(Player, ItemStack)}: a token paid for from the
     * concrete target only. The default cannot supply a targeted hand.
     */
    default ItemStack remoteHand(Player player, ItemStack reference, InventoryMergeTarget target) {
        return ItemStack.EMPTY;
    }

    /**
     * Called once per server tick with the currently selected binding ({@code reference} is empty
     * when nothing is selected). A source that handed a token out through {@link #remoteHand}
     * books whatever vanilla consumed from it here. If this source also issues target-aware
     * tokens, its untargeted settlement must include those target debts as well, otherwise a
     * caller using only the global tick path can leave a consumed target token unbooked.
     */
    default void settleHand(Player player, ItemStack reference) {
    }

    /**
     * Books consumption of a token issued through the target-aware {@link #remoteHand}. Must not
     * settle tokens belonging to any other target. The default does nothing.
     */
    default void settleHand(Player player, ItemStack reference, InventoryMergeTarget target) {
    }
}
