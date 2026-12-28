package dev.raincatcoco.badinventory.client;

import dev.raincatcoco.badinventory.BadInventory;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/**
 * Dev-only input script ({@code -Dbadinventory.devTest=true}) that feeds synthetic key presses
 * through {@link KeyboardHandler#keyPress}, the same entry point GLFW uses. Lets the F-key mask
 * and CapsLock state machine be verified without a human at the keyboard.
 */
public final class DevScript {
    private static final int F4 = GLFW.GLFW_KEY_F4;
    private static final int F5 = GLFW.GLFW_KEY_F5;
    private static final int CAPS = GLFW.GLFW_KEY_CAPS_LOCK;

    private static long start = -1;
    private static int step;
    private static boolean ready;
    private static boolean fpsLogged;
    private static boolean respawnRequested;
    private static int guiStep;
    private static int shotsBeforePlainF2;

    private DevScript() {
    }

    public static void begin() {
        start = -1;
        step = 0;
        ready = false;
        fpsLogged = false;
        respawnRequested = false;
        firstHoldStep = 0;
        f3Step = 0;
        deselectStep = 0;
        guiStep = 0;
        shotsBeforePlainF2 = 0;
        perfSwitched = false;
        perfRestored = false;
        perfDone = false;
        DevPerf.begin();
    }

    public static void tick(Minecraft minecraft) {
        if (minecraft.player == null) {
            return;
        }
        if (Boolean.getBoolean("badinventory.devCreative") || Boolean.getBoolean("badinventory.devSwap")) {
            // The creative ghost scenario is driven from the server side; keep the input script out.
            return;
        }
        if (minecraft.screen instanceof net.minecraft.client.gui.screens.DeathScreen) {
            if (!respawnRequested) {
                respawnRequested = true;
                BadInventory.LOGGER.info("[devTest] on a death screen, requesting respawn");
            }
            minecraft.player.connection.send(new net.minecraft.network.protocol.game.ServerboundClientCommandPacket(
                    net.minecraft.network.protocol.game.ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
            return;
        }
        // The world is still behind a loading screen for a while; keys only reach the game after it closes.
        if (!ready) {
            if (minecraft.screen != null) {
                return;
            }
            ready = true;
            start = System.currentTimeMillis();
            BadInventory.LOGGER.info("[devTest] world ready, starting input script");
        }
        long elapsed = System.currentTimeMillis() - start;
        if (Boolean.getBoolean("badinventory.devPerf")) {
            runPerf(elapsed);
            return;
        }
        if (Boolean.getBoolean("badinventory.devWheel")) {
            runWheelCheck(minecraft, elapsed);
            return;
        }
        if (Boolean.getBoolean("badinventory.devDeselect")) {
            runDeselectCheck(minecraft, elapsed);
            return;
        }
        if (Boolean.getBoolean("badinventory.devF3Check")) {
            runF3Check(minecraft, elapsed);
            return;
        }
        if (Boolean.getBoolean("badinventory.devFirstHold")) {
            runFirstHold(minecraft, elapsed);
            return;
        }
        KeyboardHandler keyboard = minecraft.keyboardHandler;
        long window = minecraft.getWindow().getWindow();

        if (step == 0 && elapsed > 1500) {
            step++;
            BadInventory.LOGGER.info("[devTest] step 1: F4 while disarmed (expect no selection)");
            press(keyboard, window, F4);
            release(keyboard, window, F4);
        }
        if (step == 1 && elapsed > 3000) {
            step++;
            BadInventory.LOGGER.info("[devTest] step 2: tap CapsLock to arm");
            press(keyboard, window, CAPS);
        }
        if (step == 2 && elapsed > 3060) {
            step++;
            release(keyboard, window, CAPS);
        }
        if (step == 3 && elapsed > 5000) {
            step++;
            BadInventory.LOGGER.info("[devTest] step 3: F5 while armed (expect select -> 4)");
            press(keyboard, window, F5);
            release(keyboard, window, F5);
        }
        if (step == 4 && elapsed > 7000) {
            step++;
            BadInventory.LOGGER.info("[devTest] step 4: tap CapsLock to disarm");
            press(keyboard, window, CAPS);
        }
        if (step == 5 && elapsed > 7060) {
            step++;
            release(keyboard, window, CAPS);
        }
        if (step == 6 && elapsed > 9000) {
            step++;
            BadInventory.LOGGER.info("[devTest] step 5: F5 while disarmed (expect no selection)");
            press(keyboard, window, F5);
            release(keyboard, window, F5);
        }
        if (step == 7 && elapsed > 11000) {
            step++;
            BadInventory.LOGGER.info("[devTest] step 6: hold CapsLock to open the radial");
            press(keyboard, window, CAPS);
        }
        if (step == 8 && elapsed > 13000) {
            step++;
            BadInventory.LOGGER.info("[devTest] radial mouse: middle-click slot 6 to bind");
            mouse(minecraft, 5, radial -> radial.mouseClicked(radial.width / 2.0, radial.height / 2.0,
                    GLFW.GLFW_MOUSE_BUTTON_MIDDLE));
        }
        if (step == 9 && elapsed > 15500) {
            step++;
            BadInventory.LOGGER.info("[devTest] radial mouse: right-click slot 6 to clear");
            mouse(minecraft, 5, radial -> radial.mouseClicked(radial.width / 2.0, radial.height / 2.0,
                    GLFW.GLFW_MOUSE_BUTTON_RIGHT));
        }
        if (step == 10 && elapsed > 17500) {
            step++;
            BadInventory.LOGGER.info("[devTest] radial mouse: right-click outside to arm clear-all");
            mouse(minecraft, -1, radial -> radial.mouseClicked(2, 2, GLFW.GLFW_MOUSE_BUTTON_RIGHT));
        }
        if (step == 11 && elapsed > 18000) {
            step++;
            BadInventory.LOGGER.info("[devTest] radial mouse: right-click center to clear all");
            mouse(minecraft, -1, radial -> radial.mouseClicked(radial.width / 2.0, radial.height / 2.0,
                    GLFW.GLFW_MOUSE_BUTTON_RIGHT));
            release(keyboard, window, CAPS);
        }
        if (step == 12 && elapsed > 21500) {
            step++;
            BadInventory.LOGGER.info("[devTest] input script finished, screen={}",
                    minecraft.screen == null ? "null" : minecraft.screen.getClass().getSimpleName());
        }
        if (step == 13 && elapsed > 23500) {
            step++;
            BadInventory.LOGGER.info("[devTest] input script done");
        }
        if (step == 14 && elapsed > 25000) {
            step++;
            BadInventory.LOGGER.info("[devTest] GUI assignment: open inventory");
            minecraft.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(minecraft.player));
        }
        if (step == 15 && elapsed > 26500) {
            step++;
            if (minecraft.screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> container) {
                net.minecraft.world.inventory.Slot target = null;
                net.minecraft.world.inventory.Slot fallback = null;
                for (net.minecraft.world.inventory.Slot slot : container.getMenu().slots) {
                    if (slot.container != minecraft.player.getInventory() || !slot.hasItem()
                            || slot.getContainerSlot() < 0 || slot.getContainerSlot() >= 36) {
                        continue;
                    }
                    if (fallback == null) {
                        fallback = slot;
                    }
                    if (slot.index == 9) {
                        target = slot;
                        break;
                    }
                }
                if (target == null) {
                    target = fallback;
                }
                if (target != null) {
                    // Screen-level path: this is what F1/F3-F12 reach once vanilla has passed the key on.
                    BadInventory.LOGGER.info("[devTest] GUI assignment: screen keyPressed F4 over {}", target);
                    DevHover.override = target;
                    container.keyPressed(F4, 0, 0);
                    DevHover.override = null;
                    // Real path for F2: GLFW -> KeyboardHandler#keyPress, the method vanilla grabs the
                    // screenshot in. It returns before the screen sees the key, so driving
                    // container.keyPressed directly would never catch a regression here.
                    // Side slot 2 is cleared first so the binding is observable afterwards.
                    dev.raincatcoco.badinventory.platform.PlatformHolder.get().sendToServer(
                            new dev.raincatcoco.badinventory.net.ClearSlotPayload(1));
                    shotsBeforePlainF2 = screenshotCount(minecraft);
                    BadInventory.LOGGER.info("[devTest] GUI assignment: real F2 press over {}", target);
                    DevHover.override = target;
                    keyboard.keyPress(window, GLFW.GLFW_KEY_F2, 0, GLFW.GLFW_PRESS, 0);
                    keyboard.keyPress(window, GLFW.GLFW_KEY_F2, 0, GLFW.GLFW_RELEASE, 0);
                    DevHover.override = null;
                } else {
                    BadInventory.LOGGER.info("[devTest] GUI assignment: target slot not found");
                }
            }
        }
        if (step >= 16 && guiStep == 0 && elapsed > 28500) {
            guiStep = 1;
            int afterPlain = screenshotCount(minecraft);
            check(afterPlain == shotsBeforePlainF2, "plain F2 in a GUI takes no screenshot (before="
                    + shotsBeforePlainF2 + " after=" + afterPlain + ")");
            check(!ClientState.bindings().isEmpty(1), "plain F2 in a GUI binds the hovered slot to side slot 2");
            BadInventory.LOGGER.info("[devTest] GUI assignment: real Shift+F2 over the hovered slot");
            keyboard.keyPress(window, GLFW.GLFW_KEY_F2, 0, GLFW.GLFW_PRESS, GLFW.GLFW_MOD_SHIFT);
            keyboard.keyPress(window, GLFW.GLFW_KEY_F2, 0, GLFW.GLFW_RELEASE, 0);
        }
        if (guiStep == 1 && elapsed > 30500) {
            guiStep = 2;
            int afterShift = screenshotCount(minecraft);
            check(afterShift == shotsBeforePlainF2 + 1, "Shift+F2 in a GUI still screenshots (before="
                    + shotsBeforePlainF2 + " after=" + afterShift + ")");

            // JEI path: stand in for "cursor over the recipe list" and press F3. The bridge is what
            // the JEI plugin fills; the dev override only replaces JEI's own hover lookup.
            badinventoryJeiCheck(minecraft, keyboard, window);
        }
        if (guiStep == 2 && elapsed > 32500) {
            guiStep = 3;
            check(ClientState.bindings().get(2).is(net.minecraft.world.item.Items.EMERALD),
                    "F3 over a JEI ingredient binds it by identity (side slot 3)");
            dev.raincatcoco.badinventory.client.jei.HoveredItemBridge.devOverride(
                    net.minecraft.world.item.ItemStack.EMPTY);
        }
        if (step == 16 && elapsed > 32000) {
            step++;
            BadInventory.LOGGER.info("[devTest] GUI screenshot window closed");
            minecraft.setScreen(null);
        }
        if (step == 17 && elapsed > 34000) {
            step++;
            BadInventory.LOGGER.info("[devTest] center-cancel test: open radial and release at the center");
            press(keyboard, window, CAPS);
        }
        if (step == 18 && elapsed > 36200) {
            step++;
            if (minecraft.screen instanceof RadialScreen radial) {
                radial.devSetHovered(-1);
            }
            release(keyboard, window, CAPS);
        }
        if (step == 19 && elapsed > 39000) {
            step++;
            BadInventory.LOGGER.info("[devTest] center-cancel test finished, screen={}",
                    minecraft.screen == null ? "null" : minecraft.screen.getClass().getSimpleName());
        }
        if (step == 21 && elapsed > 45000) {
            step++;
            if (minecraft.player != null) {
                BadInventory.LOGGER.info("[devTest] disconnecting cleanly so the server saves player data");
                minecraft.getConnection().getConnection()
                        .disconnect(net.minecraft.network.chat.Component.literal("badinventory dev test"));
            }
        }
        if (step == 20 && elapsed > 41000) {
            step++;
            if (Boolean.getBoolean("badinventory.devPersist") && minecraft.getSingleplayerServer() != null) {
                minecraft.getSingleplayerServer().saveEverything(false, true, true);
                BadInventory.LOGGER.info("[devTest] world saved (persistence test)");
            }
        }
        if (!fpsLogged && elapsed > 6000 && minecraft.screen == null) {
            fpsLogged = true;
            int bound = 0;
            for (int i = 0; i < dev.raincatcoco.badinventory.core.PlayerBindings.SLOT_COUNT; i++) {
                if (!ClientState.bindings().isEmpty(i)) {
                    bound++;
                }
            }
            BadInventory.LOGGER.info("[devTest] fps report: fps={} boundSlots={}", minecraft.getFps(), bound);
        }
    }

    private static boolean perfSwitched;
    private static boolean perfRestored;
    private static boolean perfDone;

    private static int firstHoldStep;

    /**
     * Two long presses in a row with no short press in between. The radial consumes the key
     * release, so this reproduces the "the second long press needs a tap first" report.
     */
    private static void runFirstHold(Minecraft minecraft, long elapsed) {
        KeyboardHandler keyboard = minecraft.keyboardHandler;
        long window = minecraft.getWindow().getWindow();
        if (firstHoldStep == 0 && elapsed > 600) {
            firstHoldStep = 1;
            BadInventory.LOGGER.info("[devTest] radial-cycle 1: press and hold");
            press(keyboard, window, CAPS);
        }
        if (firstHoldStep == 1 && elapsed > 1600) {
            firstHoldStep = 2;
            BadInventory.LOGGER.info("[devTest] radial-cycle 1: screen={}",
                    minecraft.screen == null ? "null" : minecraft.screen.getClass().getSimpleName());
            release(keyboard, window, CAPS);
        }
        if (firstHoldStep == 2 && elapsed > 2200) {
            firstHoldStep = 3;
            BadInventory.LOGGER.info("[devTest] radial-cycle 1 closed: screen={}",
                    minecraft.screen == null ? "null" : minecraft.screen.getClass().getSimpleName());
        }
        if (firstHoldStep == 3 && elapsed > 3000) {
            firstHoldStep = 4;
            BadInventory.LOGGER.info("[devTest] radial-cycle 2: press and hold (no tap in between)");
            press(keyboard, window, CAPS);
        }
        if (firstHoldStep == 4 && elapsed > 4000) {
            firstHoldStep = 5;
            BadInventory.LOGGER.info("[devTest] radial-cycle 2: screen={}",
                    minecraft.screen == null ? "null" : minecraft.screen.getClass().getSimpleName());
        }
        if (firstHoldStep == 5 && elapsed > 4600) {
            firstHoldStep = 6;
            release(keyboard, window, CAPS);
            BadInventory.LOGGER.info("[devTest] radial-cycle done, armed={}", ClientState.isArmed());
        }
    }

    private static int f3Step;

    /** Checks that F3 is swallowed while armed and works again once disarmed. */
    private static void runF3Check(Minecraft minecraft, long elapsed) {
        KeyboardHandler keyboard = minecraft.keyboardHandler;
        long window = minecraft.getWindow().getWindow();
        if (f3Step == 0 && elapsed > 600) {
            f3Step = 1;
            press(keyboard, window, CAPS);
        }
        if (f3Step == 1 && elapsed > 680) {
            f3Step = 2;
            release(keyboard, window, CAPS);
        }
        if (f3Step == 2 && elapsed > 1100) {
            f3Step = 3;
            BadInventory.LOGGER.info("[devTest] f3-check: armed={}", ClientState.isArmed());
            press(keyboard, window, GLFW.GLFW_KEY_F3);
        }
        if (f3Step == 3 && elapsed > 1250) {
            f3Step = 4;
            release(keyboard, window, GLFW.GLFW_KEY_F3);
        }
        if (f3Step == 4 && elapsed > 1600) {
            f3Step = 5;
            BadInventory.LOGGER.info("[devTest] f3-check: while armed debugScreen={}",
                    minecraft.getDebugOverlay().showDebugScreen());
            press(keyboard, window, CAPS);
        }
        if (f3Step == 5 && elapsed > 1680) {
            f3Step = 6;
            release(keyboard, window, CAPS);
        }
        if (f3Step == 6 && elapsed > 2100) {
            f3Step = 7;
            BadInventory.LOGGER.info("[devTest] f3-check: disarmed={}", !ClientState.isArmed());
            press(keyboard, window, GLFW.GLFW_KEY_F3);
        }
        if (f3Step == 7 && elapsed > 2250) {
            f3Step = 8;
            release(keyboard, window, GLFW.GLFW_KEY_F3);
        }
        if (f3Step == 8 && elapsed > 2600) {
            f3Step = 9;
            BadInventory.LOGGER.info("[devTest] f3-check: while disarmed debugScreen={}",
                    minecraft.getDebugOverlay().showDebugScreen());
        }
    }

    private static int deselectStep;

    /** Opens the radial and left-clicks its centre: the selection must clear (main hand vanilla). */
    private static void runDeselectCheck(Minecraft minecraft, long elapsed) {
        KeyboardHandler keyboard = minecraft.keyboardHandler;
        long window = minecraft.getWindow().getWindow();
        if (deselectStep == 0 && elapsed > 600) {
            deselectStep = 1;
            press(keyboard, window, CAPS);
        }
        if (deselectStep == 1 && elapsed > 1400) {
            deselectStep = 2;
            BadInventory.LOGGER.info("[devTest] deselect-check: screen={} selectedBefore={}",
                    minecraft.screen == null ? "null" : minecraft.screen.getClass().getSimpleName(),
                    ClientState.selected());
            mouse(minecraft, -1, radial -> radial.mouseClicked(radial.width / 2.0, radial.height / 2.0,
                    GLFW.GLFW_MOUSE_BUTTON_LEFT));
        }
        if (deselectStep == 2 && elapsed > 1700) {
            deselectStep = 3;
            BadInventory.LOGGER.info("[devTest] deselect-check: still-held screen={} (expect null)",
                    minecraft.screen == null ? "null" : minecraft.screen.getClass().getSimpleName());
        }
        if (deselectStep == 3 && elapsed > 2000) {
            deselectStep = 4;
            BadInventory.LOGGER.info("[devTest] deselect-check: selectedAfter={} screen={}",
                    ClientState.selected(),
                    minecraft.screen == null ? "null" : minecraft.screen.getClass().getSimpleName());
            release(keyboard, window, CAPS);
        }
    }

    private static int wheelStep;

    /** Opens the radial, scrolls twice in the centre (should land on slot 2), then releases. */
    private static void runWheelCheck(Minecraft minecraft, long elapsed) {
        KeyboardHandler keyboard = minecraft.keyboardHandler;
        long window = minecraft.getWindow().getWindow();
        if (wheelStep == 0 && elapsed > 600) {
            wheelStep = 1;
            press(keyboard, window, CAPS);
        }
        if (wheelStep == 1 && elapsed > 1200) {
            wheelStep = 2;
            if (minecraft.screen instanceof RadialScreen radial) {
                radial.mouseScrolled(radial.width / 2.0, radial.height / 2.0, 0, 1);
                radial.mouseScrolled(radial.width / 2.0, radial.height / 2.0, 0, 1);
                BadInventory.LOGGER.info("[devTest] wheel-check: wheelSlot={}", radial.devWheelSlot());
            } else {
                BadInventory.LOGGER.info("[devTest] wheel-check: radial missing, screen={}",
                        minecraft.screen == null ? "null" : minecraft.screen.getClass().getSimpleName());
            }
        }
        if (wheelStep == 2 && elapsed > 1500) {
            wheelStep = 3;
            release(keyboard, window, CAPS);
        }
        if (wheelStep == 3 && elapsed > 2200) {
            wheelStep = 4;
            BadInventory.LOGGER.info("[devTest] wheel-check: selectedAfter={}", ClientState.selected());
        }
    }

    private static void runPerf(long elapsed) {        if (elapsed > 20000 && !perfSwitched) {
            perfSwitched = true;
            DevPerf.hidden = true;
            DevPerf.switchPhase("B (side bar hidden)");
        }
        if (elapsed > 40000 && !perfRestored) {
            perfRestored = true;
            DevPerf.hidden = false;
            DevPerf.switchPhase("C (side bar visible again)");
        }
        if (elapsed > 60000 && !perfDone) {
            perfDone = true;
            DevPerf.switchPhase("done");
            BadInventory.LOGGER.info("[devTest] perf run finished");
        }
    }

    private static void mouse(Minecraft minecraft, int hovered, java.util.function.Consumer<RadialScreen> action) {
        if (minecraft.screen instanceof RadialScreen radial) {
            if (hovered >= 0) {
                radial.devSetHovered(hovered);
            }
            action.accept(radial);
        }
    }

    /** Drives the JEI binding path: the cursor stands in for a hovered recipe ingredient. */
    private static void badinventoryJeiCheck(Minecraft minecraft, KeyboardHandler keyboard, long window) {
        BadInventory.LOGGER.info("[devTest] GUI assignment: real F3 over a JEI ingredient");
        dev.raincatcoco.badinventory.client.jei.HoveredItemBridge.devOverride(
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD));
        dev.raincatcoco.badinventory.platform.PlatformHolder.get().sendToServer(
                new dev.raincatcoco.badinventory.net.ClearSlotPayload(2));
        keyboard.keyPress(window, GLFW.GLFW_KEY_F3, 0, GLFW.GLFW_PRESS, 0);
        keyboard.keyPress(window, GLFW.GLFW_KEY_F3, 0, GLFW.GLFW_RELEASE, 0);
    }

    private static void press(KeyboardHandler keyboard, long window, int key) {
        keyboard.keyPress(window, key, 0, GLFW.GLFW_PRESS, 0);
    }    private static void release(KeyboardHandler keyboard, long window, int key) {
        keyboard.keyPress(window, key, 0, GLFW.GLFW_RELEASE, 0);
    }

    /** PNGs in the run directory's screenshots folder, used to prove F2 did (not) screenshot. */
    private static int screenshotCount(Minecraft minecraft) {
        java.nio.file.Path dir = minecraft.gameDirectory.toPath().resolve("screenshots");
        if (!java.nio.file.Files.isDirectory(dir)) {
            return 0;
        }
        try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.list(dir)) {
            return (int) files.filter(path -> path.toString().endsWith(".png")).count();
        } catch (java.io.IOException e) {
            BadInventory.LOGGER.warn("[devTest] cannot list screenshots: {}", e.toString());
            return -1;
        }
    }

    private static void check(boolean condition, String message) {
        BadInventory.LOGGER.info("[devTest] {}: {}", condition ? "PASS" : "FAIL", message);
    }
}
