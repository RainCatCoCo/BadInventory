package dev.raincatcoco.badinventory.core;

/**
 * The 12 side-bar counts as the server last reported them.
 *
 * <p>The client cannot see inside a carried backpack (Sophisticated Backpacks only syncs its
 * contents when its own GUI is open), so the client's own scan comes up empty right after joining a
 * world. These counts are what the server says the player owns, which is what lets the borrowed
 * main hand resolve before the backpack has ever been opened.</p>
 */
public final class SyncedCounts {
    private static final int[] COUNTS = new int[PlayerBindings.SLOT_COUNT];
    private static boolean valid;

    private SyncedCounts() {
    }

    public static void apply(int[] counts) {
        for (int i = 0; i < COUNTS.length; i++) {
            COUNTS[i] = i < counts.length ? Math.max(0, counts[i]) : 0;
        }
        valid = true;
    }

    public static void reset() {
        java.util.Arrays.fill(COUNTS, 0);
        valid = false;
    }

    public static boolean valid() {
        return valid;
    }

    public static int get(int slot) {
        return slot >= 0 && slot < COUNTS.length ? COUNTS[slot] : 0;
    }

    /** The locally visible main-inventory count is a floor; server counts add unified storage. */
    public static int effectiveCount(int localCount, int syncedCount, boolean syncedValid) {
        return Math.max(0, syncedValid ? Math.max(localCount, syncedCount) : localCount);
    }
}
