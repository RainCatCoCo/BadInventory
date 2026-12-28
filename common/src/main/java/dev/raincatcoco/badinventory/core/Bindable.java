package dev.raincatcoco.badinventory.core;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * What the side bar refuses to bind.
 *
 * <p>Tools ({@code c:tools}), armour/equipment and anything with durability are excluded: the side
 * bar borrows an item to consume or place it, and borrowing a tool only ever produced confusion
 * about durability. Bindings are item identities, so there is no slot to fall back on either.</p>
 */
public final class Bindable {
    private static final List<TagKey<Item>> TOOL_TAGS = List.of(
            tag("tools"),
            tag("tools/swords"),
            tag("tools/pickaxes"),
            tag("tools/axes"),
            tag("tools/shovels"),
            tag("tools/hoes"),
            tag("tools/shears"),
            tag("tools/wrenches"),
            tag("tools/mining_tool"));

    private Bindable() {
    }

    private static TagKey<Item> tag(String path) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", path));
    }

    public static boolean canBind(ItemStack stack) {
        return refusal(stack).isEmpty();
    }

    /** Empty when the stack may be bound, otherwise why it may not (for logs and UI). */
    public static String refusal(ItemStack stack) {
        if (stack.isEmpty()) {
            return "empty";
        }
        if (stack.has(DataComponents.MAX_DAMAGE)) {
            return "has durability";
        }
        if (stack.getMaxStackSize() <= 1) {
            return "cannot stack";
        }
        if (stack.getItem() instanceof ArmorItem || stack.getItem() instanceof Equipable) {
            return "equipment";
        }
        if (stack.has(DataComponents.TOOL)) {
            return "tool";
        }
        for (TagKey<Item> toolTag : TOOL_TAGS) {
            if (stack.is(toolTag)) {
                return "tool";
            }
        }
        return "";
    }
}
