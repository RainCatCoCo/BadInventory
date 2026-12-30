package dev.raincatcoco.badinventory.core;

import dev.raincatcoco.badinventory.api.InventoryMergeApi;
import dev.raincatcoco.badinventory.api.InventoryMergeConfig;
import dev.raincatcoco.badinventory.api.LocalInventorySource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Resolves which real inventory stack should act as the player's main hand.
 *
 * <p>The three tiers (vanilla inventory, local sources, remote token sources) follow the player's
 * configurable tier priorities; default order is vanilla, local, remote, with lower values first.
 * Inside a tier, vanilla picks the fewest-items stack (ties: higher slot index), local sources
 * use ascending source priority, and a remote source supplies its first token. The returned stack
 * is live so vanilla consumption, durability and enchantments apply directly.</p>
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
        Candidate candidate = findBestCandidate(player.getInventory(), reference);
        boolean remoteFirst = candidate == null
                || InventoryMergeConfig.tierBefore(InventoryMergeConfig.TIER_REMOTE, candidate.tier);
        // A remote store (an ME network) may hand out a token straight into the hand. It is tried
        // first only when the player's tier order puts remote above the best local candidate.
        if (!player.level().isClientSide() && remoteFirst) {
            ItemStack remote = InventoryMergeApi.remoteHand(player, reference);
            if (!remote.isEmpty()) {
                bindings.markBorrowed(selected, bindings.revision());
                return remote;
            }
        }
        if (candidate != null) {
            if (player.level().isClientSide() && clientNeedsIdentityProxy(candidate, player.isCreative())) {
                // Remote supply and hidden local sources are server-only. The server may choose
                // one of them even though this client found a lower-tier visible stack, so hand
                // out the bound identity copy instead of the local inventory stack. Otherwise
                // client-side use/render would act on the inventory item while the server
                // consumes the higher-priority source.
                bindings.markBorrowed(selected, bindings.revision());
                return reference.copyWithCount(1);
            }
            bindings.markBorrowed(selected, bindings.revision());
            return candidate.stack;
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
        Candidate candidate = findBestCandidate(inventory, reference);
        if (candidate == null) {
            return ItemStack.EMPTY;
        }
        // Same tier-order rule as resolve(): HUD/radial display must not resolve to a lower-tier
        // visible stack when the player put an opaque local/remote source ahead of it.
        if (clientNeedsIdentityProxy(candidate,
                inventory.player != null && inventory.player.isCreative())) {
            return reference.copyWithCount(1);
        }
        return candidate.stack;
    }

    /**
     * Whether a client-visible candidate must be replaced by the bound identity copy because the
     * server may resolve the same slot from a source the client cannot inspect:
     *
     * <ul>
     *   <li>local sources (worn backpacks) and remote stores (ME) are not readable on the client;</li>
     *   <li>any non-vanilla candidate can also come from a different local/remote source order;</li>
     *   <li>if local or remote ranks ahead of vanilla, a visible vanilla candidate is only the
     *       server's fallback when those higher tiers have no matching stock.</li>
     * </ul>
     *
     * A plain vanilla candidate with the default vanilla-first order keeps returning the live
     * inventory stack, preserving the original client prediction path.
     */
    private static boolean clientNeedsIdentityProxy(Candidate candidate, boolean creative) {
        if (!InventoryMergeConfig.TIER_VANILLA.equals(candidate.tier)) {
            return true;
        }
        return InventoryMergeConfig.tierBefore(InventoryMergeConfig.TIER_LOCAL,
                InventoryMergeConfig.TIER_VANILLA)
                || (!creative && InventoryMergeConfig.tierBefore(InventoryMergeConfig.TIER_REMOTE,
                InventoryMergeConfig.TIER_VANILLA));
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
        Candidate candidate = findBestCandidate(inventory, reference);
        return candidate == null ? ItemStack.EMPTY : candidate.stack;
    }

    private record Candidate(ItemStack stack, String tier) {
    }

    private static Candidate findBestCandidate(Inventory inventory, ItemStack reference) {
        Candidate best = null;
        ItemStack vanilla = bestVanilla(inventory, reference);
        if (!vanilla.isEmpty()) {
            best = new Candidate(vanilla, InventoryMergeConfig.TIER_VANILLA);
        }
        ItemStack local = bestLocal(inventory, reference);
        if (!local.isEmpty()) {
            Candidate candidate = new Candidate(local, InventoryMergeConfig.TIER_LOCAL);
            if (best == null || InventoryMergeConfig.tierBefore(candidate.tier, best.tier)) {
                best = candidate;
            }
        }
        return best;
    }

    private static ItemStack bestVanilla(Inventory inventory, ItemStack reference) {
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
        if (!best.isEmpty()) {
            return best;
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack bestLocal(Inventory inventory, ItemStack reference) {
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
