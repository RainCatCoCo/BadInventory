package dev.raincatcoco.badinventory.client.binding;

import dev.raincatcoco.badinventory.core.Bindable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The item chooser shown while binding a side slot.
 *
 * <p>Two sections in one column: recipe-viewer bookmarks and the player's inventory, separated by
 * a dashed rule. The inventory always reserves {@link #INVENTORY_SLOTS} cells (four rows) so the
 * section never jumps around. The bookmark section shows 3, 6, 9 or 12 rows per page depending on
 * how many rows of bookmarks there are in total (capped at 12) and shrinks further when the screen
 * cannot hold that many; without a recipe viewer the inventory is the only section and is centred
 * vertically. Both grids have their own caption and translucent black backdrop; JEI is additionally
 * isolated by a dashed rule on both its upper and lower edges. Only items the side bar accepts are
 * listed - one entry per item identity, in slot order, without counts.</p>
 */
public final class ItemPicker {
    public static final int COLUMNS = 9;
    public static final int CELL = 18;
    public static final int INVENTORY_SLOTS = 36;
    public static final int TITLE_HEIGHT = 12;
    /**
     * Vertical space the screen spends on everything except the bookmark grid: margins, the title,
     * the four inventory rows, the inventory caption, the dashed rules and the "JEI 收藏" label.
     * The radial layout uses the same budget to place its sections.
     */
    public static final int CHROME_HEIGHT = 132;

    private static List<ItemStack> bookmarks = List.of();
    private static List<ItemStack> inventory = List.of();
    private static int bookmarkRows = 3;
    private static int bookmarkRowCap = 12;
    private static int page;
    private static long lastRefreshMs;

    private ItemPicker() {
    }

    public static int width() {
        return COLUMNS * CELL;
    }

    private static int inventoryRows() {
        return INVENTORY_SLOTS / COLUMNS;
    }

    /** The bookmark section exists whenever a recipe viewer is there, even with nothing in it. */
    public static boolean hasBookmarks() {
        return BookmarkBridge.installed();
    }

    public static void refresh(Minecraft minecraft, int screenHeight) {
        refresh(minecraft, screenHeight, 12);
    }

    /**
     * Rescans the sources and recomputes the bookmark rows using at most {@code rowCap} rows on
     * one page. The normal picker uses 12; its swapped layout uses 4.
     */
    public static void refresh(Minecraft minecraft, int screenHeight, int rowCap) {
        lastRefreshMs = System.currentTimeMillis();
        bookmarkRowCap = Math.max(1, Math.min(12, rowCap));
        List<ItemStack> own = new ArrayList<>();
        Map<Identity, Boolean> ownSeen = new HashMap<>();
        if (minecraft.player != null) {
            var inv = minecraft.player.getInventory();
            for (int i = 0; i < 36; i++) {
                addBindable(own, ownSeen, inv.getItem(i));
            }
        }
        inventory = own;

        List<ItemStack> favourites = new ArrayList<>();
        Map<Identity, Boolean> bookmarkSeen = new HashMap<>();
        if (hasBookmarks()) {
            if (Boolean.getBoolean("badinventory.devFakeBookmarks")) {
                // Dev-only deterministic rows fixture: enough bindable identities to exercise
                // multi-page layouts without depending on the player's saved JEI favourites.
                int added = 0;
                for (Item item : BuiltInRegistries.ITEM) {
                    if (added >= 90) {
                        break;
                    }
                    int before = favourites.size();
                    addBindable(favourites, bookmarkSeen, new ItemStack(item));
                    if (favourites.size() > before) {
                        added++;
                    }
                }
            } else {
                for (ItemStack bookmark : Bookmarks.items()) {
                    addBindable(favourites, bookmarkSeen, bookmark);
                }
            }
        }
        bookmarks = favourites;
        if (bookmarks.isEmpty()) {
            // Keep the section and its dashed rule visible, but do not reserve empty rows.
            bookmarkRows = 1;
        } else {
            int wanted = rowsForCount(bookmarks.size());
            int fit = Math.max(1, (screenHeight - CHROME_HEIGHT) / CELL);
            bookmarkRows = Math.min(Math.min(wanted, fit), bookmarkRowCap);
        }
        clampPage();
    }

    /** Called from layout/render many times per second; keep the expensive scan throttled. */
    public static void refreshIfStale(Minecraft minecraft, int screenHeight, int rowCap) {
        int cap = Math.max(1, Math.min(12, rowCap));
        if (cap != bookmarkRowCap || System.currentTimeMillis() - lastRefreshMs >= 250L) {
            refresh(minecraft, screenHeight, cap);
        }
    }

    /**
     * Rows per page wanted for a number of bookmarks, before the screen-height clamp: 3 rows for
     * up to 3 rows of bookmarks, 6 for up to 6, 9 for up to 9, otherwise 12; an empty list keeps
     * the historical single reserved row.
     */
    public static int rowsForCount(int count) {
        if (count <= 0) {
            return 1;
        }
        int totalRows = (count + COLUMNS - 1) / COLUMNS;
        return Math.min(12, Math.max(3, (totalRows + 2) / 3 * 3));
    }

    /** Only what may be bound is listed at all; no greyed-out entries. */
    private record Identity(Item item, DataComponentPatch patch) {
    }

    private static void addBindable(List<ItemStack> out, Map<Identity, Boolean> seen, ItemStack stack) {
        if (stack.isEmpty() || !Bindable.canBind(stack)) {
            return;
        }
        Identity identity = new Identity(stack.getItem(), stack.getComponentsPatch());
        if (seen.putIfAbsent(identity, Boolean.TRUE) == null) {
            out.add(stack.copyWithCount(1));
        }
    }

    private static void clampPage() {
        int pages = pageCount();
        if (page >= pages) {
            page = pages - 1;
        }
        if (page < 0) {
            page = 0;
        }
    }

    public static int bookmarkRows() {
        return hasBookmarks() ? bookmarkRows : 0;
    }

    public static int bookmarkRowCap() {
        return bookmarkRowCap;
    }

    public static int pageCount() {
        if (!hasBookmarks() || bookmarks.isEmpty()) {
            return 1;
        }
        return (bookmarks.size() + bookmarkRows * COLUMNS - 1) / (bookmarkRows * COLUMNS);
    }

    public static int page() {
        return page;
    }

    public static void nextPage() {
        page = Math.min(pageCount() - 1, page + 1);
    }

    public static void previousPage() {
        page = Math.max(0, page - 1);
    }

    public static String pageLabel() {
        return (page + 1) + "/" + pageCount();
    }

    public static List<ItemStack> bookmarkCells() {
        if (!hasBookmarks()) {
            return List.of();
        }
        int perPage = bookmarkRows * COLUMNS;
        int from = page * perPage;
        int to = Math.min(bookmarks.size(), from + perPage);
        return from >= to ? List.of() : bookmarks.subList(from, to);
    }

    public static List<ItemStack> inventoryCells() {
        List<ItemStack> cells = new ArrayList<>(INVENTORY_SLOTS);
        cells.addAll(inventory);
        while (cells.size() < INVENTORY_SLOTS) {
            cells.add(ItemStack.EMPTY);
        }
        return cells;
    }
}
