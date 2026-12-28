package dev.raincatcoco.badinventory.core;

import dev.raincatcoco.badinventory.BadInventory;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Creative-mode "ghost" borrowing.
 *
 * <p>In creative the side bar may be bound to items that do not exist in the inventory (bound
 * straight from the creative item list). While such a slot is selected the main hand is a synthetic
 * copy, so the player gets infinite use without the inventory ever holding the item, and the side
 * bar count stays at zero. Anything that ends up in the inventory while the ghost is active (bucket
 * products, picked up drops) is treated as surplus and removed when the player switches slot or
 * leaves creative.</p>
 *
 * <p>Item stacks are compared with {@link ItemStack#isSameItemSameComponents}, never by object
 * identity: an earlier version keyed a {@code HashMap} by {@link ItemStack} (which does not override
 * {@code equals}), so every stack looked like surplus and the whole inventory was wiped.</p>
 */
public final class CreativeGhosts {
    private record Ghost(int slot, List<ItemStack> baseline) {
    }

    private static final Map<UUID, Ghost> ACTIVE = new HashMap<>();

    private CreativeGhosts() {
    }

    /** True when the slot is bound, the player is creative, and the inventory has none of it. */
    public static boolean isGhost(ServerPlayer player, PlayerBindings bindings, int slot) {
        if (player == null || bindings == null || !player.isCreative()) {
            return false;
        }
        if (slot < 0 || slot >= PlayerBindings.SLOT_COUNT) {
            return false;
        }
        ItemStack reference = bindings.get(slot);
        if (reference.isEmpty()) {
            return false;
        }
        return BorrowService.findBest(player.getInventory(), reference).isEmpty();
    }

    public static void enter(ServerPlayer player, PlayerBindings bindings) {
        int selected = bindings.selected();
        if (!isGhost(player, bindings, selected)) {
            return;
        }
        ACTIVE.put(player.getUUID(), new Ghost(selected, snapshot(player.getInventory())));
    }

    /** Called when the selection changes away, is cleared, or the player stops being creative. */
    public static void leave(ServerPlayer player) {
        Ghost ghost = ACTIVE.remove(player.getUUID());
        if (ghost == null) {
            return;
        }
        Inventory inventory = player.getInventory();
        List<ItemStack> current = snapshot(inventory);
        for (ItemStack identity : identities(current)) {
            int baselineCount = totalOf(ghost.baseline(), identity);
            int surplus = totalOf(current, identity) - baselineCount;
            if (surplus > 0) {
                removeItems(inventory, identity, surplus);
                if (Boolean.getBoolean("badinventory.devTest")) {
                    BadInventory.LOGGER.info("[devTest] ghost cleanup: removed {} extra {}",
                            surplus, identity.getHoverName().getString());
                }
            }
        }
    }

    /** Server tick: drops ghost tracking as soon as the player leaves creative mode. */
    public static void tick(ServerPlayer player) {
        if (!ACTIVE.containsKey(player.getUUID())) {
            return;
        }
        if (!player.isCreative()) {
            leave(player);
        }
    }

    private static List<ItemStack> snapshot(Inventory inventory) {
        List<ItemStack> stacks = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty()) {
                stacks.add(stack.copy());
            }
        }
        return stacks;
    }

    private static List<ItemStack> identities(List<ItemStack> stacks) {
        List<ItemStack> identities = new ArrayList<>();
        for (ItemStack stack : stacks) {
            ItemStack identity = stack.copyWithCount(1);
            boolean known = false;
            for (ItemStack existing : identities) {
                if (ItemStack.isSameItemSameComponents(existing, identity)) {
                    known = true;
                    break;
                }
            }
            if (!known) {
                identities.add(identity);
            }
        }
        return identities;
    }

    private static int totalOf(List<ItemStack> stacks, ItemStack identity) {
        int total = 0;
        for (ItemStack stack : stacks) {
            if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, identity)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static void removeItems(Inventory inventory, ItemStack identity, int amount) {
        int remaining = amount;
        for (int i = 0; i < 36 && remaining > 0; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty() || !ItemStack.isSameItemSameComponents(stack, identity)) {
                continue;
            }
            int taken = Math.min(remaining, stack.getCount());
            stack.shrink(taken);
            remaining -= taken;
        }
    }
}
