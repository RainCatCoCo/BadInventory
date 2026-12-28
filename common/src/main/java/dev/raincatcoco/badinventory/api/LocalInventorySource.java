package dev.raincatcoco.badinventory.api;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * A local-mode inventory source: its {@link #stacks} are live, mod-owned stacks that can be used
 * as the main-hand stack directly. This is the Sophisticated Backpacks model.
 *
 * <p>Consumption and durability changes land in the live object. {@link #flush(Inventory)} must
 * mark the underlying storage dirty/saved, and {@link #swapBorrowed} lets the hand-swap path
 * replace a live stack without copying it. A local source never supplies the hand through a
 * remote token.</p>
 */
public interface LocalInventorySource extends InventoryMergeSource {
    @Override
    default InventoryMergeMode mode() {
        return InventoryMergeMode.LOCAL;
    }

    /**
     * The subset of {@link #stacks} that may become the main hand as is. Every entry has to be the
     * live object the store persists; stores without special caveats can keep this default.
     */
    default List<ItemStack> borrowable(Inventory inventory) {
        return stacks(inventory);
    }

    /**
     * Target-aware counterpart of {@link #borrowable(Inventory)}. The default keeps the same
     * relationship as the aggregate path: what target-specific {@link #stacks} exposes may be
     * borrowed. Sources with a different rule override this.
     */
    default List<ItemStack> borrowable(Inventory inventory, InventoryMergeTarget target) {
        return stacks(inventory, target);
    }

    /** Persists in-place mutations (count / durability) of live stacks handed out earlier. */
    default void flush(Inventory inventory) {
    }

    /**
     * Persists in-place mutations of the live stacks belonging to one target. The default is a
     * no-op: it must not fall back to flushing every target offered by the source.
     */
    default void flush(Inventory inventory, InventoryMergeTarget target) {
    }

    /**
     * Replaces one exact live stack previously returned by {@link #borrowable}. Used by the
     * hand-swap path so an item in extra storage can move to the offhand without handing the
     * storage's live stack object to vanilla's ordinary inventory write-back.
     *
     * @return true when the exact stack was found and replaced; false leaves everything unchanged.
     */
    default boolean swapBorrowed(Inventory inventory, ItemStack borrowed, ItemStack replacement) {
        return false;
    }

    /**
     * Target-aware counterpart of {@link #swapBorrowed(Inventory, ItemStack, ItemStack)}. The
     * default refuses the swap instead of falling back to the aggregate source.
     */
    default boolean swapBorrowed(Inventory inventory, InventoryMergeTarget target,
                                 ItemStack borrowed, ItemStack replacement) {
        return false;
    }
}
