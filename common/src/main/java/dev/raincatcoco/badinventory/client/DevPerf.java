package dev.raincatcoco.badinventory.client;

import dev.raincatcoco.badinventory.BadInventory;

/**
 * Dev-only frame-time sampler for the "does the side bar cost frame time" question.
 * Measures the interval between HUD render callbacks, with the side bar drawn or skipped.
 */
public final class DevPerf {
    public static boolean hidden;
    public static long lastFrameNanos;
    public static long startedAt;

    private static long frameNanos;
    private static int frames;
    private static long hudNanos;
    private static int hudSamples;
    private static String phase = "A (side bar visible)";

    private DevPerf() {
    }

    public static void begin() {
        startedAt = System.currentTimeMillis();
        lastFrameNanos = 0;
        frames = 0;
        frameNanos = 0;
        hudNanos = 0;
        hudSamples = 0;
        phase = "A (side bar visible)";
        hidden = false;
    }

    public static long frameStart() {
        long now = System.nanoTime();
        if (lastFrameNanos != 0) {
            frameNanos += now - lastFrameNanos;
            frames++;
        }
        lastFrameNanos = now;
        return now;
    }

    public static void recordHud(long startNanos) {
        hudNanos += System.nanoTime() - startNanos;
        hudSamples++;
    }

    public static void switchPhase(String next) {
        if (frames > 0) {
            BadInventory.LOGGER.info("[devTest] perf {}: avgFrameMs={} avgHudMicros={} frames={}",
                    phase, (frameNanos / 1_000_000.0) / frames,
                    hudSamples == 0 ? 0 : (hudNanos / 1000.0) / hudSamples, frames);
        }
        phase = next;
        frames = 0;
        frameNanos = 0;
        hudNanos = 0;
        hudSamples = 0;
        lastFrameNanos = 0;
    }
}
