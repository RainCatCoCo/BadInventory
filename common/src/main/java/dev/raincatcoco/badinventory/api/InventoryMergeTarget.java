package dev.raincatcoco.badinventory.api;

import java.util.Objects;

/**
 * A concrete target offered by one source medium, for example the network a wireless terminal is
 * linked to or the contents of one backpack.
 *
 * <p>Targets are obtained from {@link InventoryMergeItemData#target()} after calling
 * {@link InventoryMergeApi#queryItem(net.minecraft.world.item.ItemStack)}. The target keeps the
 * source instance that issued it and an opaque, source-defined {@link #parameter()}; callers pass
 * the target to the target-aware methods on {@link InventoryMergeApi} to select that one source
 * target instead of the default aggregate of every applicable source.</p>
 *
 * <p>A target describes an address, not a promise that the address is usable right now. Runtime
 * checks (installed cards/upgrades, reachability, power, a loaded grid, whether the backpack is
 * actually carried) still happen on every targeted operation. A target is a live in-memory handle:
 * it belongs to the exact source instance that issued it and is not a persistent/serialized network
 * identifier. Re-registering a source creates a new instance, so targets issued by the old one no
 * longer match.</p>
 *
 * <p>The built-in sources use a {@code GlobalPos} parameter for ME terminals (the terminal's linked
 * access point) and a {@code UUID} for backpacks (the backpack contents UUID). Third-party sources
 * may use any non-null, immutable value with stable {@code equals}/{@code hashCode} semantics;
 * only that source interprets it.</p>
 */
public final class InventoryMergeTarget {
    private final InventoryMergeSource source;
    private final String sourceId;
    private final InventoryMergeMode mode;
    private final Object parameter;

    /**
     * Creates a target owned by {@code source}.
     *
     * @param source the exact source instance that understands {@code parameter}
     * @param parameter a non-null, immutable source-defined address value
     */
    public InventoryMergeTarget(InventoryMergeSource source, Object parameter) {
        this.source = Objects.requireNonNull(source, "source");
        this.parameter = Objects.requireNonNull(parameter, "parameter");
        String id = source.id();
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("source id must not be blank");
        }
        this.sourceId = id;
        this.mode = Objects.requireNonNull(source.mode(), "source.mode");
    }

    /** The exact registered source instance that issued and interprets this target. */
    public InventoryMergeSource source() {
        return source;
    }

    /** Stable id of the issuing source; the same id an untargeted query returns. */
    public String sourceId() {
        return sourceId;
    }

    /** Mode of the issuing source. */
    public InventoryMergeMode mode() {
        return mode;
    }

    /**
     * The opaque, source-defined address parameter. Only the {@link #source()} that issued this
     * target should interpret it.
     */
    public Object parameter() {
        return parameter;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof InventoryMergeTarget target
                && source == target.source && parameter.equals(target.parameter);
    }

    @Override
    public int hashCode() {
        return 31 * System.identityHashCode(source) + parameter.hashCode();
    }

    @Override
    public String toString() {
        return "InventoryMergeTarget[" + mode + " " + sourceId + " -> " + parameter + "]";
    }
}
