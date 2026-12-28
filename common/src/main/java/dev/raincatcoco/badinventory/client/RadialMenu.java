package dev.raincatcoco.badinventory.client;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.api.radial.RadialApi;
import dev.raincatcoco.badinventory.client.radial.BuiltInRadials;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Opens the clock-face radial. */
public final class RadialMenu {
    private RadialMenu() {
    }

    /** Returns true when the radial screen is now open. */
    public static boolean open() {
        return open(System.currentTimeMillis());
    }

    /**
     * Opens the radial with the raw press time. The screen is set right away (no delayed GUI call);
     * only its drawing waits for the tap window to pass, timed from this press.
     */
    public static boolean open(long pressedAtMs) {
        BuiltInRadials.register();
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            BadInventory.LOGGER.info("[input] radial rejected: not in a world");
            return false;
        }
        if (minecraft.screen != null) {
            BadInventory.LOGGER.info("[input] radial rejected: screen={}", describe(minecraft.screen));
            return false;
        }
        if (!ClientState.isBarAvailable()) {
            BadInventory.LOGGER.info("[input] radial rejected: server has no Bad Inventory");
            return false;
        }
        if (RadialApi.groups().stream().noneMatch(group -> !group.radials().isEmpty())) {
            BadInventory.LOGGER.info("[input] radial rejected: no radial is registered");
            return false;
        }
        minecraft.setScreen(new RadialScreen(pressedAtMs));
        BadInventory.LOGGER.info("[input] radial opened");
        return true;
    }

    private static String describe(Screen screen) {
        return screen == null ? "null" : screen.getClass().getSimpleName();
    }
}
