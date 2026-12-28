package dev.raincatcoco.badinventory.core;

import dev.raincatcoco.badinventory.api.InventoryMergeApi;
import dev.raincatcoco.badinventory.net.ServerHandlers;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Hand-swap adaptation shared by the packet handler and the generic living-entity swap hook.
 *
 * <p>With a non-empty side slot selected the borrowed stack goes to the offhand and the old offhand
 * item becomes the new binding (its own inventory slot receives the borrowed stack's place). The
 * new binding goes through {@link Bindable}: if the offhand item may not be bound the whole swap is
 * refused and vanilla handles the key, so the F key cannot smuggle tools in through the back door.
 * Creative ghosts have no real stack: the binding still changes, but the offhand receives
 * nothing.</p>
 */
public final class HandSwap {
    private HandSwap() {
    }

    /** Returns true when the swap was handled and vanilla should skip its own logic. */
    public static boolean trySwap(ServerPlayer player) {
        PlayerBindings bindings = BindingAccess.of(player);
        if (bindings == null) {
            return false;
        }
        int selected = bindings.selected();
        if (selected < 0 || bindings.get(selected).isEmpty()) {
            return false;
        }
        ItemStack borrowed = BorrowService.resolve(player, bindings);
        if (borrowed.isEmpty()) {
            // The binding exists but has no real stack right now (for example its last item was
            // just consumed or moved away). The visible main hand is vanilla again, so do the
            // plain hotbar/offhand swap here instead of letting the write-back hook misread it.
            vanillaHotbarSwap(player, bindings, player.getOffhandItem().copy());
            return true;
        }
        ItemStack oldOffhand = player.getOffhandItem().copy();
        if (!oldOffhand.isEmpty() && !Bindable.canBind(oldOffhand)) {
            // Not bindable: the side bar stays out of it entirely and the key does what the player
            // expects without one - swap the selected vanilla hotbar slot with the offhand. Doing it
            // here matters because the main hand currently reports the borrowed stack.
            if (Boolean.getBoolean("badinventory.devTest")) {
                dev.raincatcoco.badinventory.BadInventory.LOGGER.info(
                        "[devTest] swap refused: offhand {} is not bindable ({}), plain hotbar swap",
                        oldOffhand.getHoverName().getString(), Bindable.refusal(oldOffhand));
            }
            vanillaHotbarSwap(player, bindings, oldOffhand);
            return true;
        }
        boolean ghost = CreativeGhosts.isGhost(player, bindings, selected);
        if (ghost) {
            // Close the old baseline before changing which item the selection points at, then open
            // a new baseline only if the new selection is still a ghost.
            CreativeGhosts.leave(player);
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            setBinding(bindings, selected, oldOffhand);
            CreativeGhosts.enter(player, bindings);
        } else {
            Inventory inventory = player.getInventory();
            int slot = BorrowService.indexOf(inventory, borrowed);
            if (slot >= 0) {
                inventory.setItem(slot, oldOffhand);
            } else if (!InventoryMergeApi.swapBorrowed(inventory, borrowed, oldOffhand.copy())) {
                // A remote token cannot be moved by vanilla: doing so materialises the unresolved
                // token into the real offhand. Refuse this swap instead of corrupting storage state.
                if (Boolean.getBoolean("badinventory.devTest")) {
                    dev.raincatcoco.badinventory.BadInventory.LOGGER.info(
                            "[devTest] swap refused: borrowed stack is not in the local inventory");
                }
                return true;
            }
            player.setItemInHand(InteractionHand.OFF_HAND, borrowed);
            setBinding(bindings, selected, oldOffhand);
        }
        ServerHandlers.sync(player, bindings);
        if (Boolean.getBoolean("badinventory.devTest")) {
            dev.raincatcoco.badinventory.BadInventory.LOGGER.info(
                    "[devTest] swap hands: ghost={} offhand={}", ghost,
                    player.getOffhandItem().getHoverName().getString());
        }
        return true;
    }

    private static void vanillaHotbarSwap(ServerPlayer player, PlayerBindings bindings, ItemStack oldOffhand) {
        int hotbar = player.getInventory().selected;
        ItemStack hotbarStack = player.getInventory().getItem(hotbar);
        player.getInventory().setItem(hotbar, oldOffhand);
        player.setItemInHand(InteractionHand.OFF_HAND, hotbarStack);
        ServerHandlers.sync(player, bindings);
    }

    private static void setBinding(PlayerBindings bindings, int selected, ItemStack oldOffhand) {
        if (oldOffhand.isEmpty()) {
            bindings.clear(selected);
        } else {
            bindings.bindWithSwap(selected, oldOffhand);
        }
    }
}
