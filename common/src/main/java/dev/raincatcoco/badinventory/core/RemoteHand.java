package dev.raincatcoco.badinventory.core;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * State machine behind a stack the main hand uses although a remote store owns it.
 *
 * <p>A token is handed out for free and paid for on use: vanilla consumes the token in place, and
 * the next tick's {@link #settle} pulls exactly one item from the store (charging whatever the
 * store charges). Three rules keep that from turning into a leak:</p>
 *
 * <ul>
 *   <li><b>A use is always booked.</b> If the token disappeared, the store is asked for the item
 *       even when the player has just deselected the slot - otherwise deselecting right after a
 *       use would hand out a free item.</li>
 *   <li><b>Only a still-wanted binding gets a new token.</b> Once the slot is deselected or points
 *       at something else, nothing more is pulled. (The original bug: the dropped token's
 *       reference survived, so every other tick looked like "consumed while selected" and pulled
 *       the item again until the network was empty.)</li>
 *   <li><b>An unused token is dropped for free.</b> Nothing was extracted for it, so switching or
 *       deselecting before use costs nothing.</li>
 * </ul>
 *
 * <p>Deliberately free of Minecraft state beyond the two stacks, so the dev checks can drive it
 * directly with a counting {@link Puller}.</p>
 */
public final class RemoteHand {
    /** Extracts and pays for one item; empty when the store cannot provide it. */
    public interface Puller {
        ItemStack pull(Player player, ItemStack reference);
    }

    /** The token the hand uses (count 1); empty while nothing is handed out. */
    private ItemStack stack = ItemStack.EMPTY;
    /**
     * What was promised: the item still owed to the store once the token is used, or the identity
     * of the unused token. Empty means nothing is handed out and nothing is owed.
     */
    private ItemStack reference = ItemStack.EMPTY;

    /** The stack the main hand should use, or empty. */
    public ItemStack hand(ItemStack wanted, boolean canPull) {
        if (!stack.isEmpty()) {
            if (!canPull) {
                // The terminal lost power/range or disappeared after the token was handed out. An
                // unused token may be withdrawn for free; it must not be consumed after backing is
                // gone.
                stack = ItemStack.EMPTY;
                reference = ItemStack.EMPTY;
                return ItemStack.EMPTY;
            }
            if (ItemStack.isSameItemSameComponents(stack, wanted)) {
                return stack;
            }
            // The selection changed: an unused token is simply dropped.
            stack = ItemStack.EMPTY;
            reference = ItemStack.EMPTY;
        }
        if (!reference.isEmpty()) {
            // The last use has not been booked yet; settle() will do it next tick.
            return ItemStack.EMPTY;
        }
        if (wanted.isEmpty() || !canPull) {
            return ItemStack.EMPTY;
        }
        reference = wanted.copyWithCount(1);
        stack = reference.copyWithCount(1);
        return stack;
    }

    /** Books what vanilla consumed - once per server tick, after the hand was read. */
    public void settle(Puller puller, Player player, ItemStack wanted) {
        boolean stillWanted = !wanted.isEmpty() && !reference.isEmpty()
                && ItemStack.isSameItemSameComponents(wanted, reference);
        if (!stack.isEmpty()) {
            if (!stillWanted) {
                // Deselected or switched before use: nothing was consumed, nothing to book.
                stack = ItemStack.EMPTY;
                reference = ItemStack.EMPTY;
            }
            return;
        }
        if (reference.isEmpty()) {
            return;
        }
        ItemStack used = reference;
        ItemStack next = puller.pull(player, used);
        if (next.isEmpty()) {
            // The item was already consumed, so the debt stays until a pull succeeds. Clearing it
            // here allowed repeated free use by moving the terminal before settlement.
            reference = used;
            return;
        }
        reference = ItemStack.EMPTY;
        if (stillWanted) {
            reference = used;
            stack = next;
        }
    }

    /** Discards only an unused token; an already-consumed item's debt is kept. */
    public void discardToken() {
        if (!stack.isEmpty()) {
            stack = ItemStack.EMPTY;
            reference = ItemStack.EMPTY;
        }
    }

    public boolean isIdle() {
        return stack.isEmpty() && reference.isEmpty();
    }

    public boolean hasDebt() {
        return stack.isEmpty() && !reference.isEmpty();
    }
}
