package dev.raincatcoco.badinventory.integration.backpack;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.client.ClientLoop;
import dev.raincatcoco.badinventory.client.RadialMenu;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Dev harness for "the radial does not stop the player" ({@code -Dbadinventory.devRadialMove=true}).
 *
 * <p>Opens the radial, pretends the forward key is held, and checks that the player actually
 * moved while the screen was open.</p>
 */
@EventBusSubscriber(modid = BadInventory.MOD_ID, value = Dist.CLIENT)
public final class DevRadialMoveCheck {
    private static int ticks;
    private static int phase;
    private static double startX;
    private static double startZ;

    private DevRadialMoveCheck() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("badinventory.devRadialMove")) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        ticks++;
        if (phase == 0 && ticks > 200) {
            phase = 1;
            RadialMenu.open();
            ClientLoop.devForceHeld(minecraft.options.keyUp, true);
            startX = minecraft.player.getX();
            startZ = minecraft.player.getZ();
            BadInventory.LOGGER.info("[devTest] radial move: opened radial and forced forward key");
        } else if (phase == 1 && ticks > 260) {
            phase = 2;
            double moved = Math.hypot(minecraft.player.getX() - startX, minecraft.player.getZ() - startZ);
            boolean radialOpen = minecraft.screen != null;
            minecraft.setScreen(null);
            ClientLoop.devForceHeld(minecraft.options.keyUp, false);
            BadInventory.LOGGER.info("[devTest] {}: the player keeps moving while the radial is open"
                            + " (moved={}, radialWasOpen={})",
                    moved > 0.25 ? "PASS" : "FAIL", String.format("%.2f", moved), radialOpen);
        }
    }
}
