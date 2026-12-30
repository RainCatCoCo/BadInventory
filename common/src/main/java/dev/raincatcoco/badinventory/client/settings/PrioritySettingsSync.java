package dev.raincatcoco.badinventory.client.settings;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.api.InventoryMergeApi;
import dev.raincatcoco.badinventory.api.InventoryMergeConfig;
import dev.raincatcoco.badinventory.net.PrioritySettingsPayload;
import dev.raincatcoco.badinventory.platform.PlatformHolder;
import net.minecraft.client.Minecraft;

/** Pushes the current player priority overrides from the settings screen to the authoritative server. */
public final class PrioritySettingsSync {
    private PrioritySettingsSync() {
    }

    public static void localChanged() {
        InventoryMergeApi.reloadConfig();
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.getConnection() == null) {
            return;
        }
        try {
            PlatformHolder.get().sendToServer(new PrioritySettingsPayload(InventoryMergeConfig.overridesJson()));
        } catch (RuntimeException unavailable) {
            BadInventory.LOGGER.debug("Could not send priority settings: {}", unavailable.toString());
        }
    }

    /** Server thread: validates, saves and reloads the overrides carried by a client payload. */
    public static void applyFromClient(String json) {
        if (!InventoryMergeConfig.applyOverridesJson(json)) {
            BadInventory.LOGGER.warn("Ignored malformed inventory priority settings payload");
            return;
        }
        InventoryMergeApi.reloadConfig();
    }
}
