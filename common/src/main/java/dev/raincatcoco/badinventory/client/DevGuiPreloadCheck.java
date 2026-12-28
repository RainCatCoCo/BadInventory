package dev.raincatcoco.badinventory.client;

import dev.raincatcoco.badinventory.BadInventory;
import net.minecraft.client.Minecraft;

import java.util.List;

/**
 * Dev-only contract checks for client GUI preloading ({@code -Dbadinventory.devGuiPreload=true}).
 * It stays package-private: this is an implementation warm-up, not a public extension API.
 */
final class DevGuiPreloadCheck {
    private static boolean ran;
    private static boolean probeInitialized;

    private static final class InitializationProbe {
        static {
            probeInitialized = true;
        }
    }

    private DevGuiPreloadCheck() {
    }

    static void tick(Minecraft client) {
        if (ran || client.player == null || !Boolean.getBoolean("badinventory.devTest")
                || !Boolean.getBoolean("badinventory.devGuiPreload")) {
            return;
        }
        ran = true;
        run(client);
    }

    private static void run(Minecraft client) {
        GuiPreloadManager live = ClientLoop.GUI_PRELOAD;
        check(live.state() == GuiPreloadManager.State.COMPLETED
                        && live.failedSteps() == 0 && live.successfulSteps() == live.totalSteps()
                        && live.successfulSteps() > 0,
                "gui preload: the built-in asset and class-loading steps run once on world entry ("
                        + live.successfulSteps() + "/" + live.totalSteps() + " in "
                        + live.elapsedMillis() + " ms)");
        check(!live.changedScreen(),
                "gui preload: no preload step changes the active screen or opens a backpack/menu GUI");
        Class<?> loaded = ScreenClassPreload.load(InitializationProbe.class);
        check(loaded == InitializationProbe.class && !probeInitialized,
                "gui preload: the shared class preload loads bytecode without running a static initializer or constructing a screen");

        int[] calls = new int[3];
        List<GuiPreloadStep> steps = List.of(
                step("fake-a", () -> calls[0]++),
                step("fake-failure", () -> {
                    calls[1]++;
                    throw new IllegalStateException("intentional dev failure");
                }),
                step("fake-b", () -> calls[2]++));
        GuiPreloadManager enabled = new GuiPreloadManager(steps, () -> true);
        enabled.onJoin();
        check(enabled.state() == GuiPreloadManager.State.PENDING && calls[0] == 0,
                "gui preload: joining arms the plan but does not run it on the network thread");
        enabled.tick(client);
        check(enabled.state() == GuiPreloadManager.State.COMPLETED
                        && enabled.successfulSteps() == 2 && enabled.failedSteps() == 1
                        && calls[0] == 1 && calls[1] == 1 && calls[2] == 1,
                "gui preload: each step runs once and one failing step does not stop the others");
        enabled.tick(client);
        check(calls[0] == 1 && calls[1] == 1 && calls[2] == 1,
                "gui preload: repeated client ticks do not repeat a completed warm-up");
        enabled.onDisconnect();
        enabled.onJoin();
        enabled.tick(client);
        check(calls[0] == 2 && calls[1] == 2 && calls[2] == 2,
                "gui preload: disconnecting resets the plan so the next world warms again");

        int[] disabledCalls = {0};
        GuiPreloadManager disabled = new GuiPreloadManager(
                List.of(step("disabled", () -> disabledCalls[0]++)), () -> false);
        disabled.onJoin();
        disabled.tick(client);
        check(disabled.state() == GuiPreloadManager.State.DISABLED && disabledCalls[0] == 0
                        && disabled.successfulSteps() == 0,
                "gui preload: the guiPreload=false config path skips every warm-up step");

        int[] emptyPlayer = {0};
        GuiPreloadManager waiting = new GuiPreloadManager(
                List.of(step("waiting", () -> emptyPlayer[0]++)), () -> true);
        waiting.onJoin();
        // onJoin may run before the loader has installed client.player; tick keeps it pending.
        if (client.player == null) {
            waiting.tick(client);
            check(waiting.state() == GuiPreloadManager.State.PENDING && emptyPlayer[0] == 0,
                    "gui preload: a pending plan waits until the client player exists");
        }
    }

    private static GuiPreloadStep step(String id, Runnable action) {
        return new GuiPreloadStep() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public void preload(Minecraft client) {
                action.run();
            }
        };
    }

    private static void check(boolean condition, String message) {
        BadInventory.LOGGER.info("[devTest] {}: {}", condition ? "PASS" : "FAIL", message);
    }
}
