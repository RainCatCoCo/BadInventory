package dev.raincatcoco.badinventory.client.jei;

import net.minecraft.world.item.ItemStack;

import java.util.function.Supplier;

/**
 * The item the cursor is hovering in the recipe viewer, if any.
 *
 * <p>The common module cannot reference JEI classes (the mod stays optional and the Fabric and
 * NeoForge builds load it differently), so the loader-side plugin installs a supplier here once
 * JEI hands over its runtime.</p>
 */
public final class HoveredItemBridge {
    private static volatile Supplier<ItemStack> source = () -> ItemStack.EMPTY;
    /** Dev harness hook: stands in for a real JEI hover (the runtime cannot be pointed at by code). */
    private static volatile ItemStack devOverride = ItemStack.EMPTY;

    private HoveredItemBridge() {
    }

    public static void devOverride(ItemStack stack) {
        devOverride = stack == null ? ItemStack.EMPTY : stack;
    }

    public static void install(Supplier<ItemStack> hovered) {
        source = hovered == null ? () -> ItemStack.EMPTY : hovered;
    }

    public static void uninstall() {
        source = () -> ItemStack.EMPTY;
    }

    /** Never throws: a half-initialised or reloading JEI must not break key handling. */
    public static ItemStack hovered() {
        ItemStack stub = devOverride;
        if (!stub.isEmpty()) {
            return stub;
        }
        try {
            ItemStack stack = source.get();
            return stack == null ? ItemStack.EMPTY : stack;
        } catch (RuntimeException | LinkageError ignored) {
            return ItemStack.EMPTY;
        }
    }
}
