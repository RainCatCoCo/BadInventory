package dev.raincatcoco.badinventory.client;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.client.hud.SideBarHud;
import dev.raincatcoco.badinventory.mixin.KeyMappingAccessor;
import dev.raincatcoco.badinventory.net.ClearSelectionPayload;
import dev.raincatcoco.badinventory.platform.PlatformHolder;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.glfw.GLFW;

/**
 * Dev harness for the toggle-key gesture model ({@code -Dbadinventory.devGesture=true}):
 *
 * <ul>
 *   <li>the radial screen is set on the press itself (no delayed GUI call);</li>
 *   <li>nothing is drawn and the side bar stays visible until the 150 ms tap window passes;</li>
 *   <li>a release inside the window toggles the armed state and leaves no trace on screen;</li>
 *   <li>a release after the window selects the hovered slot.</li>
 * </ul>
 *
 * <p>The window is measured from the raw press time, so the harness always drives the press
 * through {@link ClientLoop} in the same tick and does the tap release immediately.</p>
 */
@EventBusSubscriber(modid = BadInventory.MOD_ID, value = Dist.CLIENT)
public final class DevGestureCheck {
    private static final int TARGET_SLOT = 5;

    private static int ticks;
    private static int wait;
    private static int phase;
    private static long longPressStartedAt;
    private static long revealedAfterMs = -1;

    private DevGestureCheck() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("badinventory.devGesture")) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        ticks++;
        if (wait > 0) {
            wait--;
            return;
        }
        if (phase == 0) {
            if (ticks < 250 || minecraft.screen != null || !ClientState.isBarAvailable()) {
                return;
            }
            PlatformHolder.get().sendToServer(new ClearSelectionPayload());
            next(1, 15);
        } else if (phase == 1) {
            if (ClientState.selected() != -1) {
                log("FAIL: the selection was not cleared before the gesture check (selected={})",
                        ClientState.selected());
                phase = 99;
                return;
            }
            // The very first screen open in a session pays the class-loading/init cost; give the
            // timing assertions a warm radial rather than charging that hitch to the tap window.
            RadialMenu.open();
            if (minecraft.screen instanceof RadialScreen first) {
                first.onClose();
            }
            next(2, 5);
        } else if (phase == 2) {
            boolean armedBefore = ClientState.isArmed();
            long beforePress = System.currentTimeMillis();
            pressToggleKey(minecraft);
            long pressMs = System.currentTimeMillis() - beforePress;
            log("gesture: press event handled in {} ms", pressMs);
            if (!(minecraft.screen instanceof RadialScreen radial)) {
                log("FAIL: the radial screen was not set on the press event itself");
                phase = 99;
                return;
            }
            check(true, "the radial screen opens on the press event itself (no delayed GUI call)");
            check(!radial.isRevealed(), "inside the tap window the radial is not revealed yet");
            check(!SideBarHud.replacedByRadial(minecraft.screen),
                    "inside the tap window the side bar is still drawn (other GUI not hidden)");
            radial.mouseClicked(radial.width / 2.0, radial.height / 2.0, GLFW.GLFW_MOUSE_BUTTON_LEFT);
            check(minecraft.screen == radial, "a click inside the tap window does not fire radial actions");
            releaseToggleKey(minecraft);
            check(minecraft.screen == null, "a release inside the tap window closes the invisible radial");
            check(ClientState.isArmed() == !armedBefore,
                    "a release inside the tap window toggles the armed state");
            longPressStartedAt = -1;
            next(3, 10);
        } else if (phase == 3) {
            pressToggleKey(minecraft);
            longPressStartedAt = System.currentTimeMillis();
            if (!(minecraft.screen instanceof RadialScreen radial)) {
                log("FAIL: the radial screen was not set on the long press event");
                phase = 99;
                return;
            }
            check(!radial.isRevealed(), "a fresh press starts hidden, even for a long press");
            next(4, 0);
        } else if (phase == 4) {
            if (!(minecraft.screen instanceof RadialScreen radial)) {
                log("FAIL: the radial closed while the key was still held");
                phase = 99;
                return;
            }
            if (!radial.isRevealed()) {
                return;
            }
            if (revealedAfterMs < 0) {
                revealedAfterMs = System.currentTimeMillis() - longPressStartedAt;
                check(revealedAfterMs >= ClientLoop.LONG_PRESS_MS - 20,
                        "the radial is revealed after the 150 ms window, not before ("
                                + revealedAfterMs + " ms)");
                check(SideBarHud.replacedByRadial(minecraft.screen),
                        "once revealed the radial replaces the side bar");
                double[] center = radial.devSlotCenter(TARGET_SLOT);
                radial.devSetMouse(center[0], center[1]);
            }
            releaseToggleKey(minecraft);
            next(5, 10);
        } else if (phase == 5) {
            check(minecraft.screen == null, "the long press closes the radial on release");
            check(ClientState.selected() == TARGET_SLOT,
                    "a release after the window selects the hovered slot (" + (TARGET_SLOT + 1) + ")");
            log("gesture checks finished");
            phase = 99;
        }
    }

    private static void pressToggleKey(Minecraft minecraft) {
        toggleKey(minecraft, GLFW.GLFW_PRESS);
    }

    private static void releaseToggleKey(Minecraft minecraft) {
        toggleKey(minecraft, GLFW.GLFW_RELEASE);
    }

    private static void toggleKey(Minecraft minecraft, int action) {
        KeyMapping toggle = Keybinds.toggle();
        int key = ((KeyMappingAccessor) (Object) toggle).badinventory$key().getValue();
        KeyboardHandler keyboard = minecraft.keyboardHandler;
        keyboard.keyPress(minecraft.getWindow().getWindow(), key, 0, action, 0);
    }

    private static void next(int newPhase, int ticksToWait) {
        phase = newPhase;
        wait = ticksToWait;
    }

    private static void check(boolean condition, String message) {
        log("{}: {}", condition ? "PASS" : "FAIL", message);
    }

    private static void log(String format, Object... args) {
        BadInventory.LOGGER.info("[devTest] " + format, args);
    }
}
