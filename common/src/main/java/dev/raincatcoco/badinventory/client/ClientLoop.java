package dev.raincatcoco.badinventory.client;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.net.HelloPayload;
import dev.raincatcoco.badinventory.platform.PlatformHolder;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Client-side input state machine and availability hint. Loader glue only forwards the
 * lifecycle events and the end-of-client-tick callback here.
 */
public final class ClientLoop {
    /** Client-only warm-up of the built-in GUI after joining a world; no server involvement. */
    static final GuiPreloadManager GUI_PRELOAD = GuiPreloadManager.builtIn();

    private static boolean lastExtraApplies;
    private static int lastExtraStacks = -1;
    /** A press is a long press from the start; releasing faster than this makes it a tap. */
    public static final long LONG_PRESS_MS = 150L;

    private static long pressStartMs = -1L;
    /** Raw press time of the toggle key, recorded by the keyboard mixin (ticks may come late). */
    private static long pendingPressAt = -1L;
    /** True once this press has opened the radial. */
    private static boolean radialOpened;
    private static boolean armedBeforePress;
    private static boolean waitingForRelease;
    private static boolean lastKeyDown;
    private static int unavailableTicks;
    private static int helloRetryTicks;
    private static int helloRetries;
    private static boolean hintShown;
    /** Dev only: pretend a mapping is held so the "keep moving" path can be tested. */
    private static final java.util.Map<KeyMapping, Boolean> DEV_HELD = new java.util.concurrent.ConcurrentHashMap<>();

    private ClientLoop() {
    }

    /**
     * Poll GLFW directly instead of {@link KeyMapping#isDown()}: the mapping's state is cleared by
     * the game whenever screens open/close, which used to make the radial unreachable.
     */
    private static boolean isTogglePhysicallyDown(Minecraft client) {
        try {
            KeyMapping toggle = Keybinds.toggle();
            if (toggle == null) {
                return false;
            }
            Boolean forced = DEV_HELD.get(toggle);
            if (forced != null) {
                return forced;
            }
            return ClientInputSettings.toggleComboPhysicallyHeld();
        } catch (Throwable failure) {
            BadInventory.LOGGER.warn("[input] physical key polling failed", failure);
            return false;
        }
    }

    /** Public for the settings screen's "hold the opening combo" guard. */
    public static boolean physicallyHeldToggle() {
        return isTogglePhysicallyDown(Minecraft.getInstance());
    }


    /**
     * Keeps the player moving while the radial is open.
     *
     * <p>Opening any screen calls {@code KeyMapping.releaseAll()}, so every held key reports "up"
     * and the local player stops. The radial is meant to be used while running, so the movement
     * mappings are re-read from the physical keyboard every tick until it closes. Vanilla's
     * {@code LocalPlayer#aiStep} keeps calling {@code input.tick()}, so the impulses follow.</p>
     */
    private static void refreshHeldMovementKeys(Minecraft client) {
        if (!(client.screen instanceof RadialScreen)) {
            return;
        }
        KeyMapping[] movement = {
                client.options.keyUp, client.options.keyDown, client.options.keyLeft,
                client.options.keyRight, client.options.keyJump, client.options.keyShift,
                client.options.keySprint
        };
        long window = client.getWindow().getWindow();
        for (KeyMapping mapping : movement) {
            if (mapping == null) {
                continue;
            }
            try {
                int key = ((dev.raincatcoco.badinventory.mixin.KeyMappingAccessor) (Object) mapping)
                        .badinventory$key().getValue();
                boolean down = physicallyHeld(mapping);
                if (mapping.isDown() != down) {
                    mapping.setDown(down);
                    if (Boolean.getBoolean("badinventory.devTest")) {
                        BadInventory.LOGGER.info("[devTest] radial keeps movement key {} {}",
                                mapping.getName(), down ? "down" : "up");
                    }
                }
            } catch (Throwable ignored) {
                return;
            }
        }
    }

    /** True when the key bound to {@code mapping} is physically held (dev overrides included). */
    public static boolean physicallyHeld(KeyMapping mapping) {
        if (mapping == null) {
            return false;
        }
        Boolean forced = DEV_HELD.get(mapping);
        if (forced != null) {
            return forced;
        }
        try {
            com.mojang.blaze3d.platform.InputConstants.Key key =
                    ((dev.raincatcoco.badinventory.mixin.KeyMappingAccessor) (Object) mapping)
                            .badinventory$key();
            long window = Minecraft.getInstance().getWindow().getWindow();
            if (key.getType() == com.mojang.blaze3d.platform.InputConstants.Type.MOUSE) {
                return org.lwjgl.glfw.GLFW.glfwGetMouseButton(window, key.getValue())
                        == org.lwjgl.glfw.GLFW.GLFW_PRESS;
            }
            return com.mojang.blaze3d.platform.InputConstants.isKeyDown(window, key.getValue());
        } catch (Throwable failure) {
            return false;
        }
    }

    /** Dev only: forces a movement mapping's physical state (see DevRadialMoveCheck). */
    public static void devForceHeld(KeyMapping mapping, boolean down) {
        if (mapping == null) {
            return;
        }
        if (down) {
            DEV_HELD.put(mapping, Boolean.TRUE);
        } else {
            DEV_HELD.remove(mapping);
        }
    }

    /**
     * The toggle key physically went down while no screen was open (called from the keyboard
     * mixin). The radial screen is set right here, so the GUI call is not delayed to the next
     * client tick; only its drawing and the side bar hiding wait for the tap window (ADR-0029).
     */
    public static void onToggleKeyPress(Minecraft client) {
        long now = System.currentTimeMillis();
        pendingPressAt = now;
        if (client.player == null || client.screen != null || !ClientState.isBarAvailable()
                || Keybinds.toggle() == null || pressStartMs >= 0) {
            return;
        }
        pressStartMs = now;
        armedBeforePress = ClientState.isArmed();
        long beforeOpen = System.currentTimeMillis();
        radialOpened = RadialMenu.open(now);
        if (Boolean.getBoolean("badinventory.devTest")) {
            BadInventory.LOGGER.info("[devTest] press, radial opens immediately (opened={}, openMs={})",
                    radialOpened, System.currentTimeMillis() - beforeOpen);
        }
    }

    /**
     * The toggle key was released inside the tap window: the radial never drew anything, so just
     * flip the armed state captured at the press. Called by {@code RadialScreen#keyReleased}.
     */
    public static void onTapRelease(long heldMs) {
        ClientState.setArmed(!armedBeforePress);
        if (Boolean.getBoolean("badinventory.devTest")) {
            BadInventory.LOGGER.info("[devTest] tap held={}ms armed={}", heldMs, ClientState.isArmed());
        }
    }

    public static void onRadialClosed() {
        pressStartMs = -1L;
        pendingPressAt = -1L;
        radialOpened = false;
        // Closed while the key is still held (mouse pick, ESC, ...): do not reopen on the next tick.
        if (isTogglePhysicallyDown(Minecraft.getInstance())) {
            waitingForRelease = true;
            BadInventory.LOGGER.info("[input] radial closed while the key is held: waiting for release");
        }
    }

    public static void onJoin(Minecraft client) {
        ClientState.reset();
        GUI_PRELOAD.onJoin();
        unavailableTicks = 0;
        hintShown = false;
        waitingForRelease = false;
        pressStartMs = -1L;
        pendingPressAt = -1L;
        radialOpened = false;
        PlatformHolder.get().sendToServer(new HelloPayload());
        helloRetries = 0;
        helloRetryTicks = 0;
        if (Boolean.getBoolean("badinventory.devTest") && !Boolean.getBoolean("badinventory.devNoScript")) {
            DevScript.begin();
        }
    }

    public static void onDisconnect() {
        dev.raincatcoco.badinventory.api.radial.RadialKeyMappings.releaseSyntheticHolds();
        ClientState.reset();
        GUI_PRELOAD.onDisconnect();
        dev.raincatcoco.badinventory.core.SyncedCounts.reset();
        hintShown = false;
        unavailableTicks = 0;
        pressStartMs = -1L;
        pendingPressAt = -1L;
        radialOpened = false;
    }

    public static void tick(Minecraft client) {
        dev.raincatcoco.badinventory.api.radial.RadialKeyMappings.endClientTick();
        GUI_PRELOAD.tick(client);
        DevGuiPreloadCheck.tick(client);
        if (Boolean.getBoolean("badinventory.devTest") && !Boolean.getBoolean("badinventory.devNoScript")) {
            DevScript.tick(client);
        }        if (client.player == null) {
            return;
        }
        if (Boolean.getBoolean("badinventory.devTest")) {
            // Does the client's own copy of a carried backpack have contents? The inventory pages
            // are built client-side, so this has to be true for the unified UI to work.
            var inventory = client.player.getInventory();
            boolean applies = dev.raincatcoco.badinventory.api.InventoryMergeApi.applies(inventory);
            int stacks = dev.raincatcoco.badinventory.api.InventoryMergeApi.stacks(inventory).size();
            if (applies != lastExtraApplies || stacks != lastExtraStacks) {
                lastExtraApplies = applies;
                lastExtraStacks = stacks;
                BadInventory.LOGGER.info("[devTest] client unified view: applies={} extraStacks={}",
                        applies, stacks);
            }
        }
        if (!ClientState.isBarAvailable()) {
            pendingPressAt = -1L;
            // Keep asking until an ack arrives: a big mod pack can keep the integrated server busy
            // for a minute after joining, and a single lost hello must not disable the mod.
            if (++helloRetryTicks >= 40) {
                helloRetryTicks = 0;
                helloRetries++;
                PlatformHolder.get().sendToServer(new HelloPayload());
                BadInventory.LOGGER.info("No bar ack yet, hello retry {}", helloRetries);
            }
            // Fifteen seconds before telling the player the server lacks the mod: the old three
            // seconds fired while the server thread was still loading recipes.
            if (++unavailableTicks == 300 && !hintShown && ClientConfig.hintEnabled()) {
                hintShown = true;
                client.player.displayClientMessage(
                        Component.translatable("message.badinventory.no_server"), false);
                BadInventory.LOGGER.info("No bar ack after {} retries: showing the degraded hint",
                        helloRetries);
            }
            return;
        }
        KeyMapping toggle = Keybinds.toggle();
        if (toggle == null) {
            return;
        }
        refreshHeldMovementKeys(client);
        if (client.screen != null) {
            // The radial owns the key while it is open; do not treat its release as a toggle.
            pressStartMs = -1L;
            pendingPressAt = -1L;
            return;
        }
        boolean down = isTogglePhysicallyDown(client);
        long now = System.currentTimeMillis();
        if (down != lastKeyDown) {
            lastKeyDown = down;
            BadInventory.LOGGER.info("[input] toggle key {} mappingDown={} physicalDown={} armed={}",
                    down ? "down" : "up", toggle.isDown(), isTogglePhysicallyDown(client),
                    ClientState.isArmed());
        }
        if (waitingForRelease) {
            // The radial just closed while the key was still held: swallow the rest of this press.
            if (!down) {
                waitingForRelease = false;
                pressStartMs = -1L;
                radialOpened = false;
            } else {
                pressStartMs = -1L;
                return;
            }
        }
        if (down) {
            if (pressStartMs < 0) {
                // Open the screen on the press itself. Only the drawing and the side bar hiding
                // wait for the tap window to pass (see RadialScreen#render), so a tap never shows
                // anything while a long press gets its radial at the 150 ms mark without an extra
                // tick or GUI-render delay.
                long pressedAt = pendingPressAt >= 0 ? pendingPressAt : now;
                pendingPressAt = -1L;
                pressStartMs = pressedAt;
                armedBeforePress = ClientState.isArmed();
                radialOpened = RadialMenu.open(pressedAt);
                if (Boolean.getBoolean("badinventory.devTest")) {
                    BadInventory.LOGGER.info("[devTest] press, radial opens immediately (opened={})",
                            radialOpened);
                }
            }
        } else if (pressStartMs >= 0) {
            long held = now - pressStartMs;
            pressStartMs = -1L;
            pendingPressAt = -1L;
            if (!radialOpened && held < LONG_PRESS_MS) {
                // No screen could be opened (bar unavailable, another screen busy): a short press is
                // still a tap.
                ClientState.setArmed(!armedBeforePress);
                if (Boolean.getBoolean("badinventory.devTest")) {
                    BadInventory.LOGGER.info("[devTest] tap held={}ms armed={}", held, ClientState.isArmed());
                }
            }
            radialOpened = false;
        }
    }
}
