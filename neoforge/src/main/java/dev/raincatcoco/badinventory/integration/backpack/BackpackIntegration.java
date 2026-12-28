package dev.raincatcoco.badinventory.integration.backpack;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.api.InventoryMergeApi;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/**
 * Entry point for the Sophisticated Backpacks integration.
 *
 * <p>Everything that touches Sophisticated Backpacks types lives in {@link BackpackStorage}; this
 * class only runs when the mod is actually installed, so a missing mod never causes a
 * {@code NoClassDefFoundError}.</p>
 */
public final class BackpackIntegration {
    public static final String MOD_ID = "sophisticatedbackpacks";
    private static BackpackStorage storage;
    private static InventoryMergeApi.Registration registration;
    private static boolean ready;

    private BackpackIntegration() {
    }

    public static void init() {
        if (!ModList.get().isLoaded(MOD_ID)) {
            BadInventory.LOGGER.info("Sophisticated Backpacks not installed: unified inventory stays off");
            return;
        }
        try {
            storage = new BackpackStorage();
            registration = InventoryMergeApi.registerLocal(storage, 0);
            ready = true;
            BadInventory.LOGGER.info("Sophisticated Backpacks detected: qualifying backpacks join the inventory");
        } catch (Throwable t) {
            BadInventory.LOGGER.warn("Sophisticated Backpacks integration failed to start: {}", t.toString());
        }
    }

    /** Drops the cached view (upgrade changes are not otherwise observable in time for tests). */
    public static void invalidate() {
        if (storage != null) {
            storage.invalidate();
        }
    }


    /**
     * The single backpack the player is wearing, if any.
     *
     * <p>Sophisticated Backpacks knows which backpack it renders on the player's back (curios /
     * accessories / armour slot); that is the one we use. Backpacks carried in the main inventory are
     * deliberately ignored, as is any second backpack.</p>
     */
    public static ItemStack equipped(net.minecraft.world.entity.player.Player player) {
        var rendered = net.p3pp3rf1y.sophisticatedbackpacks.util.PlayerInventoryProvider.get()
                .getBackpackFromRendered(player);
        if (rendered.isPresent()) {
            ItemStack stack = rendered.get().getBackpack();
            if (!stack.isEmpty() && stack.getItem() instanceof net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackItem) {
                return stack;
            }
        }
        // Fallback for slots the renderer does not cover: the first backpack SB reports outside the
        // main inventory.
        final ItemStack[] found = {ItemStack.EMPTY};
        net.p3pp3rf1y.sophisticatedbackpacks.util.PlayerInventoryProvider.get().runOnBackpacks(player,
                (stack, identifier, handlerName, slot) -> {
                    if (Boolean.getBoolean("badinventory.devTest")) {
                        BadInventory.LOGGER.info("[devTest] backpack slot: id={} handler={} slot={} stack={}",
                                identifier, handlerName, slot, stack);
                    }
                    if (stack.isEmpty()
                            || !(stack.getItem() instanceof net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackItem)) {
                        return false;
                    }
                    if (net.p3pp3rf1y.sophisticatedbackpacks.util.PlayerInventoryProvider.MAIN_INVENTORY
                            .equals(identifier)) {
                        return false;
                    }
                    found[0] = stack;
                    return true;
                });
        return found[0];
    }

    /** Persists borrowed-item consumption even when nothing resolves the side bar for a while. */
    public static void tick(ServerPlayer player) {
        if (ready) {
            InventoryMergeApi.flushLocal(player.getInventory());
        }
    }
}
