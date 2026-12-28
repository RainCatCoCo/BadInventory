package dev.raincatcoco.badinventory.client.binding;

import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.function.Supplier;

/**
 * Recipe-viewer bookmarks as a bind source.
 *
 * <p>JEI exposes no public API to enumerate bookmarks (only contains/add/remove), so the loader
 * plugin fills this in by reflection and degrades to an empty list when the internals move. The
 * picker then simply shows fewer items.</p>
 */
public final class Bookmarks {
    private static Supplier<List<ItemStack>> source = List::of;

    private Bookmarks() {
    }

    public static void install(Supplier<List<ItemStack>> supplier) {
        source = supplier == null ? List::of : supplier;
    }

    public static List<ItemStack> items() {
        try {
            return source.get();
        } catch (Throwable failure) {
            return List.of();
        }
    }
}
