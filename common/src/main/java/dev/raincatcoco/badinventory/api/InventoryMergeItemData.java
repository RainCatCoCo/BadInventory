package dev.raincatcoco.badinventory.api;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Item-side data reported by an inventory source for one of its medium/trigger items.
 *
 * <p>This answers only what can be read from the stack itself (for example a backpack's installed
 * upgrades or a terminal's upgrade cards). Runtime conditions such as wireless range, power or a
 * live grid are still checked by {@link InventoryMergeSource#applies}.</p>
 *
 * @param sourceId the reporting source's {@link InventoryMergeSource#id()}
 * @param mode the reporting source's mode
 * @param qualified whether every item-side requirement is present
 * @param requirements named requirement checks, in a stable order; never null, values are booleans
 * @param target the concrete source target this medium addresses, when the source can read one from
 *               the stack; empty for old/custom sources or a medium without a stored address
 */
public record InventoryMergeItemData(String sourceId, InventoryMergeMode mode, boolean qualified,
                                     Map<String, Boolean> requirements,
                                     Optional<InventoryMergeTarget> target) {
    /** Item-side requirement of the built-in Sophisticated Backpacks source. */
    public static final String RESTOCK_UPGRADE = "restock_upgrade";
    /** Item-side requirement of the built-in Sophisticated Backpacks source. */
    public static final String DEPOSIT_UPGRADE = "deposit_upgrade";
    /** Item-side requirement of the built-in ME terminal source. */
    public static final String IMPORT_CARD = "import_card";
    /** Item-side requirement of the built-in ME terminal source. */
    public static final String EXPORT_CARD = "export_card";

    public InventoryMergeItemData {
        Objects.requireNonNull(sourceId, "sourceId");
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(requirements, "requirements");
        Objects.requireNonNull(target, "target");
        requirements = Collections.unmodifiableMap(new LinkedHashMap<>(requirements));
        if (target.isPresent()) {
            InventoryMergeTarget value = target.get();
            if (!sourceId.equals(value.sourceId()) || mode != value.mode()) {
                throw new IllegalArgumentException(
                        "target " + value + " does not belong to data source " + mode + " " + sourceId);
            }
        }
    }

    /**
     * Backwards-compatible constructor for item data without a concrete target. Sources that can
     * address one of their targets should use the canonical constructor with
     * {@code Optional.of(target)}.
     */
    public InventoryMergeItemData(String sourceId, InventoryMergeMode mode, boolean qualified,
                                  Map<String, Boolean> requirements) {
        this(sourceId, mode, qualified, requirements, Optional.empty());
    }

    /** Whether a named requirement is true; missing/false requirements return false. */
    public boolean requirement(String name) {
        return Boolean.TRUE.equals(this.requirements.get(name));
    }
}
