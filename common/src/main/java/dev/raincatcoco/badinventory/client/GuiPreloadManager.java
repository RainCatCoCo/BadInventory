package dev.raincatcoco.badinventory.client;

import dev.raincatcoco.badinventory.BadInventory;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Runs the built-in GUI warm-up steps once, on the client tick after entering a world.
 *
 * <p>The manager owns only scheduling, the configuration switch and failure isolation; each
 * step owns its own warm-up behavior. It is package-private on purpose and is not a public
 * extension point. It never sends network traffic, so a server that does not have the mod keeps
 * working in its normal degraded state.</p>
 */
final class GuiPreloadManager {
    enum State {
        IDLE,
        PENDING,
        COMPLETED,
        DISABLED
    }

    private final List<GuiPreloadStep> steps;
    private final BooleanSupplier enabled;
    private State state = State.IDLE;
    private int successfulSteps;
    private int failedSteps;
    private long elapsedMillis;
    private boolean changedScreen;

    GuiPreloadManager(List<GuiPreloadStep> steps, BooleanSupplier enabled) {
        this.steps = List.copyOf(Objects.requireNonNull(steps, "steps"));
        this.enabled = Objects.requireNonNull(enabled, "enabled");
    }

    static GuiPreloadManager builtIn() {
        return new GuiPreloadManager(
                List.of(new GuiAssetPreloadStep(), new GuiClassPreloadStep()),
                ClientConfig::guiPreloadEnabled);
    }

    /** Marks a new world session; the actual warm-up waits for the first client tick. */
    void onJoin() {
        successfulSteps = 0;
        failedSteps = 0;
        elapsedMillis = 0L;
        changedScreen = false;
        if (!enabled.getAsBoolean()) {
            state = State.DISABLED;
            BadInventory.LOGGER.info("Client GUI preload disabled by badinventory-client.json (guiPreload=false)");
            return;
        }
        state = State.PENDING;
    }

    /** Runs the plan on the render/client thread, once the client player exists. */
    void tick(Minecraft client) {
        if (state != State.PENDING || client.player == null) {
            return;
        }
        state = State.COMPLETED;
        long started = System.nanoTime();
        Object screenBefore = client.screen;
        for (GuiPreloadStep step : steps) {
            try {
                step.preload(client);
                successfulSteps++;
            } catch (Throwable failure) {
                failedSteps++;
                BadInventory.LOGGER.warn("Client GUI preload step '{}' failed: {}",
                        step.id(), failure.toString());
            }
        }
        changedScreen = client.screen != screenBefore;
        elapsedMillis = (System.nanoTime() - started) / 1_000_000L;
        BadInventory.LOGGER.info("Client GUI preload completed: {}/{} steps in {} ms ({} failed)",
                successfulSteps, steps.size(), elapsedMillis, failedSteps);
    }

    /** Makes the next join run again, after the previous world's objects have gone. */
    void onDisconnect() {
        state = State.IDLE;
        successfulSteps = 0;
        failedSteps = 0;
        elapsedMillis = 0L;
        changedScreen = false;
    }

    State state() {
        return state;
    }

    int successfulSteps() {
        return successfulSteps;
    }

    int failedSteps() {
        return failedSteps;
    }

    int totalSteps() {
        return steps.size();
    }

    long elapsedMillis() {
        return elapsedMillis;
    }

    /** Whether any step changed the active screen while it ran; preload steps must never do so. */
    boolean changedScreen() {
        return changedScreen;
    }
}
