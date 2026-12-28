package dev.raincatcoco.badinventory.core;

import java.util.Locale;

/**
 * Compact inventory counts: 1000 becomes {@code 1.0k}, 1,000,000 {@code 1.0m}, then g, t, p, e.
 * One decimal digit, and a value that would round up to {@code 1000.0} is promoted to the next
 * unit instead of printing four digits.
 */
public final class CountFormat {
    private static final String[] SUFFIX = {"", "k", "m", "g", "t", "p", "e"};

    private CountFormat() {
    }

    public static String compact(int count) {
        if (count < 1000) {
            return String.valueOf(count);
        }
        double scaled = count;
        int unit = 0;
        while (scaled >= 1000.0 && unit < SUFFIX.length - 1) {
            scaled /= 1000.0;
            unit++;
        }
        double rounded = Math.round(scaled * 10.0) / 10.0;
        if (rounded >= 1000.0 && unit < SUFFIX.length - 1) {
            scaled /= 1000.0;
            unit++;
            rounded = Math.round(scaled * 10.0) / 10.0;
        }
        return String.format(Locale.ROOT, "%.1f%s", rounded, SUFFIX[unit]);
    }

    /**
     * Font scale for a count label in a side slot: full size when the text fits with two pixels
     * of padding on each side, otherwise shrink by the exact amount needed to fit. There is no
     * arbitrary minimum scale, so a long label is never allowed to overflow a small slot.
     */
    public static float countScale(int slot, int textWidth) {
        int available = Math.max(1, slot - 4);
        if (textWidth <= available) {
            return 1.0f;
        }
        return available / (float) Math.max(1, textWidth);
    }
}
