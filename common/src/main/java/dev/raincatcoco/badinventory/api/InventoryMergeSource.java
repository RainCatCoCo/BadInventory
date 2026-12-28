package dev.raincatcoco.badinventory.api;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;

/**
 * Common contract of a source whose stock joins the owned-count view and the side-bar borrowing
 * pipeline. Implement {@link LocalInventorySource} or {@link RemoteInventorySource} according to
 * how the source can provide an item; the mode is fixed for the lifetime of the source.
 */
public interface InventoryMergeSource {
    /**
     * Stable identifier used in the priority configuration and for registration diagnostics.
     * It must be unique within a mode and should not change between runs (override it with a
     * namespaced id such as {@code mymod:backpack}); the default is the implementation class name.
     * The ids {@code sophisticatedbackpacks} (local) and {@code me} (remote) are reserved for the
     * built-in high-priority sources.
     */
    default String id() {
        return getClass().getName();
    }

    /** The source's borrowing model. */
    InventoryMergeMode mode();

    /**
     * Cheap check for whether this source currently has anything to contribute for the player's
     * inventory. Called often by HUD/server paths and should be cached where necessary.
     */
    boolean applies(Inventory inventory);

    /**
     * All stock visible through this source, for counting and picker/display purposes. Local
     * sources return their live stacks; remote sources may return copies or aggregate views. The
     * returned list must not be modified by callers.
     */
    List<ItemStack> stacks(Inventory inventory);

    /**
     * Inspect one stack as a potential medium/trigger item for this source. Return present data
     * when the stack is structurally this source's item (even when it is missing requirements);
     * empty when the stack is not such an item. This is a pure item-data query: it does not decide
     * whether the player currently has a live source ({@link #applies(Inventory)} does that).
     */
    default Optional<InventoryMergeItemData> inspectItem(ItemStack stack) {
        return Optional.empty();
    }

    /**
     * Whether this one concrete target currently applies to the player, without falling back to
     * every target this source offers. Sources that put a target in
     * {@link InventoryMergeItemData#target()} must override this along with
     * {@link #stacks(Inventory, InventoryMergeTarget)}; the default reports no target support.
     */
    default boolean applies(Inventory inventory, InventoryMergeTarget target) {
        return false;
    }

    /**
     * Stock belonging to one concrete target only. The default reports no target support; a source
     * that emits targets overrides this together with
     * {@link #applies(Inventory, InventoryMergeTarget)}.
     */
    default List<ItemStack> stacks(Inventory inventory, InventoryMergeTarget target) {
        return List.of();
    }

    /** Drops per-player state when a player disconnects. */
    default void forgetPlayer(Player player) {
    }
}
