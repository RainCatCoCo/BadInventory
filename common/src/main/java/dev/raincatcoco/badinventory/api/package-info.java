/**
 * Public extension API for merging extra inventories into Bad Inventory's stock view.
 *
 * <p>The API has two deliberately different modes. A {@link
 * dev.raincatcoco.badinventory.api.LocalInventorySource} contributes live stacks that may become
 * the borrowed main hand directly (the Sophisticated Backpacks model). A {@link
 * dev.raincatcoco.badinventory.api.RemoteInventorySource} contributes stock counts and supplies a
 * separate hand token that is settled after use (the ME network model). Register either kind
 * through {@link dev.raincatcoco.badinventory.api.InventoryMergeApi}.</p>
 */
package dev.raincatcoco.badinventory.api;
