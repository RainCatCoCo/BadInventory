package dev.raincatcoco.badinventory.api;

/** How a merged inventory source participates in borrowing. */
public enum InventoryMergeMode {
    /**
     * Live stacks owned by the source: vanilla consumption and durability apply in place, then
     * the source is flushed / a borrowed stack can be swapped. Sophisticated Backpacks uses this.
     */
    LOCAL,
    /**
     * Read-only stock counts plus token-mediated hand supply: the actual item is extracted and
     * charged only after vanilla consumes the token. The ME network uses this.
     */
    REMOTE
}
