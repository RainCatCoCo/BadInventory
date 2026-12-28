package dev.raincatcoco.badinventory.client.binding;

import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Reads the recipe viewer's bookmark (favourites) list.
 *
 * <p>JEI has no public API to enumerate bookmarks - {@code IBookmarkManager} only answers
 * contains/add/remove - so this walks its internals by name: runtime → bookmark overlay → bookmark
 * list → elements → typed ingredient → item stack. Everything is looked up once and every failure
 * degrades to "no bookmarks" instead of breaking the picker.</p>
 */
public final class BookmarkBridge {
    @FunctionalInterface
    private interface BookmarkListSource {
        Object get(Object overlay) throws ReflectiveOperationException;
    }

    private static boolean installed;
    private static String lastError = "";
    private static int lastCount;

    private BookmarkBridge() {
    }

    /** Installs the supplier for a live JEI runtime object (called from the loader plugin). */
    public static void install(Object runtime) {
        if (runtime == null) {
            return;
        }
        try {
            Method getOverlay = runtime.getClass().getMethod("getBookmarkOverlay");
            Object overlay = getOverlay.invoke(runtime);
            if (overlay == null) {
                throw new IllegalStateException("JEI bookmark overlay is not available");
            }
            BookmarkListSource listSource;
            try {
                Method getList = overlay.getClass().getMethod("getBookmarkList");
                Object probe = getList.invoke(overlay);
                if (probe == null) {
                    throw new IllegalStateException("JEI bookmark list is null");
                }
                listSource = getList::invoke;
            } catch (NoSuchMethodException olderJei) {
                // JEI 19.9.x (the Fabric dev/runtime version) has only a private field here.
                Field field = overlay.getClass().getDeclaredField("bookmarkList");
                field.setAccessible(true);
                if (field.get(overlay) == null) {
                    throw new IllegalStateException("JEI bookmark list is null");
                }
                listSource = field::get;
            }
            final BookmarkListSource listReader = listSource;
            Bookmarks.install(() -> read(getOverlay, runtime, listReader));
            installed = true;
            lastError = "";
        } catch (Throwable failure) {
            Bookmarks.install(List::of);
            installed = false;
            lastError = failure.toString();
        }
    }

    public static boolean installed() {
        return installed;
    }

    /** One line for the dev log: whether the bridge is in place, how many entries it saw, and why. */
    public static String debug() {
        return "installed=" + installed + " count=" + lastCount
                + (lastError.isEmpty() ? "" : " error=" + lastError);
    }

    private static List<ItemStack> read(Method getOverlay, Object runtime, BookmarkListSource listSource) {
        try {
            Object overlay = getOverlay.invoke(runtime);
            if (overlay == null) {
                return List.of();
            }
            Object list = listSource.get(overlay);
            if (list == null) {
                return List.of();
            }
            Method getElements = list.getClass().getMethod("getElements");
            Object raw = getElements.invoke(list);
            if (!(raw instanceof List<?> elements)) {
                return List.of();
            }
            List<ItemStack> out = new ArrayList<>();
            for (Object element : elements) {
                ItemStack stack = stackOf(element);
                if (!stack.isEmpty()) {
                    out.add(stack);
                }
            }
            lastCount = out.size();
            lastError = "";
            return out;
        } catch (Throwable failure) {
            lastError = failure.toString();
            return List.of();
        }
    }

    private static ItemStack stackOf(Object element) {
        try {
            Method getTyped = element.getClass().getMethod("getTypedIngredient");
            Object typed = getTyped.invoke(element);
            if (typed == null) {
                return ItemStack.EMPTY;
            }
            Method getStack = typed.getClass().getMethod("getItemStack");
            Object value = getStack.invoke(typed);
            if (value instanceof Optional<?> optional && optional.orElse(null) instanceof ItemStack stack) {
                return stack;
            }
        } catch (Throwable ignored) {
            // Not an item bookmark (fluids, recipes, ...): skip it.
        }
        return ItemStack.EMPTY;
    }
}
