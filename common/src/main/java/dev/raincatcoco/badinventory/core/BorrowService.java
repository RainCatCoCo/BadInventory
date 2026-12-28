package dev.raincatcoco.badinventory.core;

import dev.raincatcoco.badinventory.api.InventoryMergeApi;
import dev.raincatcoco.badinventory.api.LocalInventorySource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Resolves which real inventory stack should act as the player's main hand.
 *
 * <p>Fixed source-tier order: vanilla inventory first, then local sources (ascending configured
 * priority, registration order on ties), then remote token sources. Lower tiers are only consulted
 * when higher tiers cannot supply the item. Within vanilla inventory, fewest items first and ties
 * broken by the higher slot index; within a local source, the fewest-items stack is chosen. The
 * returned stack is the live object stored in the source, so vanilla consumption, durability and
 * enchantments apply to it directly.</p>
 */
public final class BorrowService {
    private BorrowService() {
    }

    public static ItemStack resolve(Player player, PlayerBindings bindings) {
        int selected = bindings.selected();
        if (selected < 0) {
            return ItemStack.EMPTY;
        }
        ItemStack reference = bindings.get(selected);
        if (reference.isEmpty()) {
            return ItemStack.EMPTY;
        }
        // Writing back is a server concern; the client only reads its synced copy.
        if (!player.level().isClientSide()) {
            InventoryMergeApi.flushLocal(player.getInventory());
        }
        ItemStack borrowed = findBest(player.getInventory(), reference);
        if (!borrowed.isEmpty()) {
            bindings.markBorrowed(selected, bindings.revision());
            return borrowed;
        }
        // The vanilla inventory and the backpack are exhausted: a remote store (an ME network) may
        // still hand out a stack of its own, which goes straight into the hand - nothing is pulled
        // into the inventory first.
        if (!player.level().isClientSide()) {
            ItemStack remote = InventoryMergeApi.remoteHand(player, reference);
            if (!remote.isEmpty()) {
                bindings.markBorrowed(selected, bindings.revision());
                return remote;
            }
        }
        // The client cannot look inside a backpack, so right after joining a world its own scan finds
        // nothing even though the server knows the player owns the item. Trust the synced count and
        // hand out the identity copy so the borrowed main hand works without opening the backpack.
        if (player.level().isClientSide() && SyncedCounts.valid() && SyncedCounts.get(selected) > 0) {
            bindings.markBorrowed(selected, bindings.revision());
            return reference.copyWithCount(1);
        }
        // Creative ghost: the player bound an item that the inventory does not hold, so hand out a
        // fresh copy each time. Vanilla consumes that copy; the inventory never changes.
        if (player.isCreative()) {
            bindings.markBorrowed(selected, bindings.revision());
            return reference.copyWithCount(1);
        }
        return ItemStack.EMPTY;
    }

    /** Client-side variant of {@link #resolve} for a specific slot (no Player instance needed). */
    public static ItemStack resolveFor(Inventory inventory, PlayerBindings bindings, int slot) {
        ItemStack reference = bindings.get(slot);
        if (reference.isEmpty()) {
            return ItemStack.EMPTY;
        }
        return findBest(inventory, reference);
    }

    /** Client-side variant of {@link #count} that respects instance-bound tools. */
    public static int countFor(Inventory inventory, PlayerBindings bindings, int slot) {
        ItemStack reference = bindings.get(slot);
        if (reference.isEmpty()) {
            return 0;
        }
        return count(inventory, reference);
    }

    public static ItemStack findBest(Inventory inventory, ItemStack reference) {
        ItemStack best = ItemStack.EMPTY;
        int bestSlot = -1;
        for (int i = 0; i < 36; i++) {
            ItemStack candidate = inventory.getItem(i);
            if (candidate.isEmpty() || !ItemStack.isSameItemSameComponents(candidate, reference)) {
                continue;
            }
            if (best.isEmpty()
                    || candidate.getCount() < best.getCount()
                    || (candidate.getCount() == best.getCount() && i > bestSlot)) {
                best = candidate;
                bestSlot = i;
            }
        }
        // Fixed tier order: a vanilla stack always beats extra storage, regardless of stack size.
        if (!best.isEmpty()) {
            return best;
        }
        // Local sources are consulted in ascending priority (smaller number = higher priority).
        // The first applicable source that has a matching live stack wins outright; only remote
        // token sources (handled by resolve) come after every local source.
        for (LocalInventorySource source : InventoryMergeApi.localSources()) {
            if (!source.applies(inventory)) {
                continue;
            }
            ItemStack bestLocal = ItemStack.EMPTY;
            for (ItemStack candidate : source.borrowable(inventory)) {
                if (candidate.isEmpty() || !ItemStack.isSameItemSameComponents(candidate, reference)) {
                    continue;
                }
                if (bestLocal.isEmpty() || candidate.getCount() < bestLocal.getCount()) {
                    bestLocal = candidate;
                }
            }
            if (!bestLocal.isEmpty()) {
                return bestLocal;
            }
        }
        return ItemStack.EMPTY;
    }

    public static int count(Inventory inventory, ItemStack reference) {
        if (reference.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, reference)) {
                total = addSaturated(total, stack.getCount());
            }
        }
        for (ItemStack stack : InventoryMergeApi.stacks(inventory)) {
            if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, reference)) {
                total = addSaturated(total, stack.getCount());
            }
        }
        return total;
    }

    /**
     * All twelve side counts with one unified-storage query. Calling count() per slot scanned the
     * ME network and copied its whole item list twelve times every server tick.
     */
    public static int[] countAll(Inventory inventory, PlayerBindings bindings) {
        int[] totals = new int[PlayerBindings.SLOT_COUNT];
        for (int i = 0; i < 36; i++) {
            addStackCounts(totals, bindings, inventory.getItem(i));
        }
        for (ItemStack stack : InventoryMergeApi.stacks(inventory)) {
            addStackCounts(totals, bindings, stack);
        }
        return totals;
    }

    private static void addStackCounts(int[] totals, PlayerBindings bindings, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        for (int slot = 0; slot < totals.length; slot++) {
            ItemStack reference = bindings.get(slot);
            if (!reference.isEmpty() && ItemStack.isSameItemSameComponents(stack, reference)) {
                totals[slot] = addSaturated(totals[slot], stack.getCount());
            }
        }
    }

    private static int addSaturated(int total, int amount) {
        long sum = (long) total + amount;
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0L, sum));
    }

    /** Index of the given stack inside the inventory, or -1. Used to sync the borrowed slot. */
    public static int indexOf(Inventory inventory, ItemStack stack) {
        for (int i = 0; i < 36; i++) {
            if (inventory.getItem(i) == stack) {
                return i;
            }
        }
        return -1;
    }
}
