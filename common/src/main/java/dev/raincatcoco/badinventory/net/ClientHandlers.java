package dev.raincatcoco.badinventory.net;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.client.ClientState;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;

/** Client-side payload handling shared by both loaders. */
public final class ClientHandlers {
    private ClientHandlers() {
    }

    public static void onBarAvailable(boolean available) {
        if (Boolean.getBoolean("badinventory.forceDegraded")) {
            return;
        }
        ClientState.setBarAvailable(available);
    }

    public static void onBindingsSync(int revision, int selected, CompoundTag data, HolderLookup.Provider registries) {
        if (Boolean.getBoolean("badinventory.forceDegraded")) {
            return;
        }
        ClientState.applySync(revision, selected, data, registries);
    }

    public static void onSideBarCounts(int[] counts) {
        dev.raincatcoco.badinventory.core.SyncedCounts.apply(counts);
    }

    public static void logUnavailableHint() {
        BadInventory.LOGGER.info("[devTest] degraded hint shown (server without Bad Inventory)");
    }
}
