package dev.raincatcoco.badinventory.integration.backpack;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.client.RadialMenu;
import dev.raincatcoco.badinventory.client.RadialScreen;
import dev.raincatcoco.badinventory.client.binding.ItemPicker;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Dev harness for the radial's item picker ({@code -Dbadinventory.devPicker=true}): opens the
 * radial, locks a slot, and reports the page model so a screenshot can be checked against it.
 */
@EventBusSubscriber(modid = BadInventory.MOD_ID, value = Dist.CLIENT)
public final class DevPickerCheck {
    private static int ticks;
    private static int phase;
    private static boolean rulesChecked;

    private DevPickerCheck() {
    }

    /** Bookmark rows per page and the inventory's top/bottom split, asserted before opening. */
    private static void checkRules() {
        int[][] rows = {{0, 1}, {1, 3}, {27, 3}, {28, 6}, {54, 6}, {55, 9}, {81, 9}, {82, 12}, {200, 12}};
        for (int[] c : rows) {
            boolean ok = ItemPicker.rowsForCount(c[0]) == c[1];
            BadInventory.LOGGER.info("[devTest] {}: picker rows for {} bookmarks = {} (want {})",
                    ok ? "PASS" : "FAIL", c[0], ItemPicker.rowsForCount(c[0]), c[1]);
        }
        // Upper half (10, 11, 12, 1, 2, 3) -> inventory at the bottom; lower half (4-9) -> top.
        int[][] split = {{0, 0}, {1, 0}, {2, 0}, {3, 1}, {5, 1}, {8, 1}, {9, 0}, {11, 0}};
        for (int[] c : split) {
            boolean top = RadialScreen.inventoryOnTop(c[0]);
            boolean want = c[1] == 1;
            BadInventory.LOGGER.info("[devTest] {}: side slot {} puts the inventory {}",
                    top == want ? "PASS" : "FAIL", c[0] + 1, want ? "at the top" : "at the bottom");
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("badinventory.devPicker")) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        ticks++;
        if (!rulesChecked && ticks > 10) {
            rulesChecked = true;
            checkRules();
        }
        if (phase == 0 && ticks > 200) {
            phase = 1;
            RadialMenu.open();
        } else if (phase == 1 && ticks > 208) {
            phase = 2;
            if (minecraft.screen instanceof RadialScreen radial) {
                radial.devStartBinding(2);
                BadInventory.LOGGER.info("[devTest] picker: bookmarks={} rows={} page={} inventory={}",
                        ItemPicker.hasBookmarks(), ItemPicker.bookmarkRows(), ItemPicker.pageLabel(),
                        ItemPicker.inventoryCells().size());
            } else {
                BadInventory.LOGGER.info("[devTest] FAIL: the radial did not open for the picker test");
            }
        } else if (phase == 2 && ticks > 700) {
            phase = 3;
            boolean patched = ItemPicker.inventoryCells().size() == ItemPicker.INVENTORY_SLOTS;
            BadInventory.LOGGER.info("[devTest] {}: the picker reserves 36 inventory cells ({} rows, page {})",
                    patched ? "PASS" : "FAIL", ItemPicker.inventoryCells().size() / ItemPicker.COLUMNS,
                    ItemPicker.pageLabel());
        }
    }
}
