package dev.raincatcoco.badinventory.integration.me;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.api.InventoryMergeApi;
import net.neoforged.fml.ModList;

/**
 * Entry point for the Applied Energistics 2 integration.
 *
 * <p>Only runs when AE2 is installed; every AE2 type lives in {@link MeStorage}, so a missing mod
 * never causes a {@code NoClassDefFoundError}. The ME network registers as a remote-mode merge
 * source through the public API; the backpack is an independent local-mode source, so either or
 * both can feed the side bar.</p>
 */
public final class MeIntegration {
    public static final String MOD_ID = "ae2";
    public static final String ADDON_ID = "ae2importexportcard";

    private static MeStorage storage;
    private static InventoryMergeApi.Registration registration;
    private static boolean ready;
    private static boolean curiosLoaded;

    private MeIntegration() {
    }

    public static void init() {
        if (!ModList.get().isLoaded(MOD_ID)) {
            return;
        }
        if (!ModList.get().isLoaded(ADDON_ID)) {
            BadInventory.LOGGER.info("AE2 present without the import/export card addon: ME storage stays off");
            return;
        }
        try {
            curiosLoaded = ModList.get().isLoaded("curios");
            storage = new MeStorage();
            registration = InventoryMergeApi.registerRemote(storage, 0);
            ready = true;
            BadInventory.LOGGER.info(
                    "AE2 detected: a linked wireless terminal with import+export cards feeds the inventory");
            if (curiosLoaded) {
                BadInventory.LOGGER.info(
                        "Curios detected: equipped accessory slots are included in ME terminal scans");
            }
        } catch (Throwable t) {
            BadInventory.LOGGER.warn("AE2 integration failed to start: {}", t.toString());
        }
    }

    public static boolean ready() {
        return ready;
    }

    /** Equipped Curios stacks for terminal discovery; empty when Curios is absent. */
    static java.util.List<MeTerminals.LocatedStack> curioStacks(net.minecraft.world.entity.player.Player player) {
        if (!ready || !curiosLoaded) {
            return java.util.List.of();
        }
        try {
            return CuriosSlotQuery.stacks(player);
        } catch (Throwable failure) {
            // Curios stays optional: a broken/incompatible version must not break the whole ME source.
            curiosLoaded = false;
            BadInventory.LOGGER.warn("Curios accessory scan failed and was disabled: {}", failure.toString());
            return java.util.List.of();
        }
    }
}
