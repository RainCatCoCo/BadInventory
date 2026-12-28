package dev.raincatcoco.badinventory.integration.backpack;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.client.ClientLoop;
import dev.raincatcoco.badinventory.client.Keybinds;
import dev.raincatcoco.badinventory.client.RadialScreen;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Dev harness for "a held key must not reopen the radial"
 * ({@code -Dbadinventory.devRadialGuard=true}).
 *
 * <p>Holds the toggle key, opens the radial, closes it while the key is still held, and checks that
 * it stays closed until the key is released and pressed again.</p>
 */
@EventBusSubscriber(modid = BadInventory.MOD_ID, value = Dist.CLIENT)
public final class DevRadialGuardCheck {
    private static int ticks;
    private static int phase;

    private DevRadialGuardCheck() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("badinventory.devRadialGuard")) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        ticks++;
        switch (phase) {
            case 0 -> {
                if (ticks > 200) {
                    phase = 1;
                    ClientLoop.devForceHeld(Keybinds.toggle(), true);
                    BadInventory.LOGGER.info("[devTest] radial guard: holding the toggle key");
                }
            }
            case 1 -> {
                // Give the client loop a few ticks to open the radial.
                if (ticks > 210) {
                    phase = 2;
                    boolean opened = minecraft.screen instanceof RadialScreen;
                    BadInventory.LOGGER.info("[devTest] {}: the radial opened on the press (opened={})",
                            opened ? "PASS" : "FAIL", opened);
                    if (opened) {
                        ((RadialScreen) minecraft.screen).onClose();
                    }
                }
            }
            case 2 -> {
                if (ticks > 225) {
                    phase = 3;
                    boolean stillClosed = !(minecraft.screen instanceof RadialScreen);
                    BadInventory.LOGGER.info("[devTest] {}: no reopen while the key stays held (open={})",
                            stillClosed ? "PASS" : "FAIL", minecraft.screen != null);
                    ClientLoop.devForceHeld(Keybinds.toggle(), false);
                }
            }
            case 3 -> {
                if (ticks > 240) {
                    phase = 4;
                    ClientLoop.devForceHeld(Keybinds.toggle(), true);
                }
            }
            case 4 -> {
                if (ticks > 252) {
                    phase = 5;
                    boolean reopened = minecraft.screen instanceof RadialScreen;
                    BadInventory.LOGGER.info("[devTest] {}: a fresh press opens it again (open={})",
                            reopened ? "PASS" : "FAIL", reopened);
                    if (reopened) {
                        ((RadialScreen) minecraft.screen).onClose();
                    }
                    ClientLoop.devForceHeld(Keybinds.toggle(), false);
                }
            }
            default -> {
            }
        }
    }
}
