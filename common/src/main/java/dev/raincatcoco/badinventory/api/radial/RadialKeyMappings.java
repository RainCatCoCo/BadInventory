package dev.raincatcoco.badinventory.api.radial;

import dev.raincatcoco.badinventory.client.ClientLoop;
import dev.raincatcoco.badinventory.mixin.KeyMappingAccessor;
import net.minecraft.client.KeyMapping;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Helpers for radial options that represent client key mappings. */
public final class RadialKeyMappings {
    /** Mappings we raised from up to down for exactly one client tick. */
    private static final Set<KeyMapping> PULSED_DOWN = new LinkedHashSet<>();

    private RadialKeyMappings() {
    }

    /**
     * Activate one specific mapping without pressing or looking up the physical key bound to it.
     * Its own consume-click counter is raised (so {@code consumeClick()}-driven actions fire), and
     * if it was up it is held down for the next client tick so {@code isDown()}-polled actions also
     * run. {@link #endClientTick()} releases the synthetic hold again. Other mappings that share
     * the same physical key are never touched.
     */
    public static void activate(KeyMapping mapping) {
        if (mapping == null) {
            return;
        }
        KeyMappingAccessor accessor = (KeyMappingAccessor) (Object) mapping;
        accessor.badinventory$setClickCount(accessor.badinventory$clickCount() + 1);
        if (!mapping.isDown()) {
            mapping.setDown(true);
            PULSED_DOWN.add(mapping);
        }
    }

    /**
     * Called at the end of every client tick. Synthetic downs last one tick; a key the player is
     * still physically holding is left alone.
     */
    public static void endClientTick() {
        if (PULSED_DOWN.isEmpty()) {
            return;
        }
        List<KeyMapping> pulsed = new ArrayList<>(PULSED_DOWN);
        PULSED_DOWN.clear();
        for (KeyMapping mapping : pulsed) {
            if (mapping.isDown() && !ClientLoop.physicallyHeld(mapping)) {
                mapping.setDown(false);
            }
        }
    }

    /** Drop synthetic holds immediately (used on client teardown). */
    public static void releaseSyntheticHolds() {
        for (KeyMapping mapping : PULSED_DOWN) {
            if (mapping.isDown() && !ClientLoop.physicallyHeld(mapping)) {
                mapping.setDown(false);
            }
        }
        PULSED_DOWN.clear();
    }
}
