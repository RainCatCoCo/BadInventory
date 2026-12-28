package dev.raincatcoco.badinventory.integration.backpack;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.api.InventoryMergeApi;
import dev.raincatcoco.badinventory.api.InventoryMergeItemData;
import dev.raincatcoco.badinventory.api.InventoryMergeMode;
import dev.raincatcoco.badinventory.api.InventoryMergeTarget;
import dev.raincatcoco.badinventory.core.BindingAccess;
import dev.raincatcoco.badinventory.core.BorrowService;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackItem;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.IBackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.init.ModItems;

import java.util.List;

/**
 * Dev harness for the backpack inventory source ({@code -Dbadinventory.devBackpack=true}).
 *
 * <p>The worn backpack (chest armour slot / curios / accessories) with 取货 restock + 卸货 deposit
 * upgrades is the side bar's inventory source; backpacks merely carried in the main inventory are
 * ignored, even when they carry both upgrades.</p>
 */
public final class DevBackpackCheck {
    private static final int CARRIED_SLOT = 30;
    private static final int PLAIN_SLOT = 31;
    private static final int WRONG_PAIR_SLOT = 32;
    /** Chest armour slot: this is where SB can wear a backpack, i.e. the "equipped" one. */
    private static final int EQUIPPED_SLOT = 38;
    private static final int SIDE_SLOT = 7;
    private static long start = -1;
    private static int step;
    private static InventoryMergeTarget wornTarget;

    private DevBackpackCheck() {
    }

    public static void tick(ServerPlayer player) {
        if (!Boolean.getBoolean("badinventory.devTest") || !Boolean.getBoolean("badinventory.devBackpack")) {
            return;
        }
        PlayerBindings bindings = BindingAccess.of(player);
        if (bindings == null) {
            return;
        }
        if (start < 0) {
            start = System.currentTimeMillis();
        }
        long elapsed = System.currentTimeMillis() - start;
        if (step == 0 && elapsed > 30000) {
            step = 1;
            ItemStack backpack = readyBackpack(player, true);
            if (backpack.isEmpty()) {
                BadInventory.LOGGER.warn("[devTest] cannot build an initialised backpack, skipping");
                step = 9;
                return;
            }
            IBackpackWrapper wrapper = BackpackWrapper.fromStack(backpack);
            var readyData = InventoryMergeApi.queryItem(backpack);
            check(readyData.size() == 1
                            && readyData.get(0).sourceId().equals(
                            InventoryMergeApi.BUILTIN_SOPHISTICATED_BACKPACKS_ID)
                            && readyData.get(0).mode() == InventoryMergeMode.LOCAL
                            && readyData.get(0).qualified()
                            && readyData.get(0).requirement(InventoryMergeItemData.RESTOCK_UPGRADE)
                            && readyData.get(0).requirement(InventoryMergeItemData.DEPOSIT_UPGRADE),
                    "item data API: restock + deposit reports a qualified local backpack");
            wornTarget = readyData.get(0).target().orElse(null);
            check(wornTarget != null && wornTarget.sourceId().equals(
                            InventoryMergeApi.BUILTIN_SOPHISTICATED_BACKPACKS_ID)
                            && wornTarget.mode() == InventoryMergeMode.LOCAL
                            && wrapper.getContentsUuid().isPresent()
                            && wrapper.getContentsUuid().get().equals(wornTarget.parameter()),
                    "target API: a backpack item data carries its contents UUID as the concrete local target");
            wrapper.getInventoryHandler().setStackInSlot(0, new ItemStack(Items.DIAMOND, 32));
            player.getInventory().setItem(EQUIPPED_SLOT, backpack);
            bindings.set(SIDE_SLOT, new ItemStack(Items.DIAMOND));
            bindings.select(SIDE_SLOT);
        }
        if (step == 1 && elapsed > 31500) {
            step = 2;
            check(InventoryMergeApi.applies(player.getInventory()),
                    "the worn backpack joins the inventory view");
            // Carried backpacks are not the source, even with the right upgrades.
            ItemStack carried = readyBackpack(player, true);
            if (!carried.isEmpty()) {
                BackpackWrapper.fromStack(carried).getInventoryHandler()
                        .setStackInSlot(0, new ItemStack(Items.GOLD_INGOT, 7));
                player.getInventory().setItem(CARRIED_SLOT, carried);
            }
            // 拾取 (pickup) is not 取货 (restock): the wrong pair must stay out of the view.
            ItemStack wrongPair = readyBackpack(player, false);
            if (!wrongPair.isEmpty()) {
                var wrongData = InventoryMergeApi.queryItem(wrongPair);
                check(wrongData.size() == 1
                                && wrongData.get(0).sourceId().equals(
                                InventoryMergeApi.BUILTIN_SOPHISTICATED_BACKPACKS_ID)
                                && !wrongData.get(0).qualified()
                                && !wrongData.get(0).requirement(InventoryMergeItemData.RESTOCK_UPGRADE)
                                && wrongData.get(0).requirement(InventoryMergeItemData.DEPOSIT_UPGRADE),
                        "item data API: pickup + deposit is a backpack but not a qualified source item");
                BackpackWrapper.fromStack(wrongPair).getInventoryHandler()
                        .setStackInSlot(0, new ItemStack(Items.REDSTONE, 3));
                player.getInventory().setItem(WRONG_PAIR_SLOT, wrongPair);
            }
            BackpackIntegration.invalidate();
            List<ItemStack> wornOnly = wornTarget == null ? List.of()
                    : InventoryMergeApi.borrowable(player.getInventory(), wornTarget);
            check(wornOnly.size() == 1 && wornOnly.get(0).is(Items.DIAMOND)
                            && wornOnly.get(0).getCount() == 32,
                    "target API: the worn backpack target borrows its own diamonds and no other backpack's stock");
            InventoryMergeTarget carriedTarget = carried.isEmpty() ? null
                    : InventoryMergeApi.queryItem(carried).get(0).target().orElse(null);
            List<ItemStack> carriedOnly = carriedTarget == null ? List.of()
                    : InventoryMergeApi.stacks(player.getInventory(), carriedTarget);
            check(carriedOnly.size() == 1 && carriedOnly.get(0).is(Items.GOLD_INGOT)
                            && carriedOnly.get(0).getCount() == 7
                            && InventoryMergeApi.applies(player.getInventory(), carriedTarget),
                    "target API: the carried backpack target sees only its own gold, separate from the worn target");
            List<ItemStack> localAggregate = InventoryMergeApi.localStacks(player.getInventory());
            check(localAggregate.size() == 2 && localAggregate.get(0) == wornOnly.get(0)
                            && localAggregate.get(1) == carriedOnly.get(0),
                    "target API: the untargeted local view is exactly the ordered union of the two backpack targets");
            check(BorrowService.count(player.getInventory(), new ItemStack(Items.REDSTONE)) == 0,
                    "pickup+deposit (拾取+卸货) is NOT a source - 取货 is restock");
            check(BorrowService.count(player.getInventory(), new ItemStack(Items.GOLD_INGOT)) == 7,
                    "a carried backpack is a source too");
            // The input script is driving the same player; pin the selection right before resolving.
            bindings.select(SIDE_SLOT);
            ItemStack borrowed = BorrowService.resolve(player, bindings);
            check(borrowed.is(Items.DIAMOND) && borrowed.getCount() == 32,
                    "the side bar borrows from inside the worn backpack");
            borrowed.shrink(1);
            InventoryMergeApi.flushLocal(player.getInventory());
            // Nest a second backpack inside the first one: its contents must be flattened in.
            IBackpackWrapper outer = BackpackWrapper.fromStack(BackpackIntegration.equipped(player));
            ItemStack inner = readyBackpack(player, true);
            if (!inner.isEmpty()) {
                BackpackWrapper.fromStack(inner).getInventoryHandler()
                        .setStackInSlot(0, new ItemStack(Items.EMERALD, 16));
                outer.getInventoryHandler().setStackInSlot(1, inner);
                bindings.set(8, new ItemStack(Items.EMERALD));
            }
            BackpackIntegration.invalidate();
        }
        if (step == 2 && elapsed > 33000) {
            step = 3;
            check(handlerCount(player) == 31, "consumption is written back into the backpack");
            check(BorrowService.count(player.getInventory(), new ItemStack(Items.DIAMOND)) == 31,
                    "HUD count follows the backpack contents");
            check(BorrowService.count(player.getInventory(), new ItemStack(Items.EMERALD)) == 16,
                    "a nested backpack is flattened into the same view");
            List<ItemStack> nestedTargetView = wornTarget == null ? List.of()
                    : InventoryMergeApi.stacks(player.getInventory(), wornTarget);
            check(nestedTargetView.size() == 2
                            && nestedTargetView.stream().anyMatch(stack -> stack.is(Items.DIAMOND))
                            && nestedTargetView.stream().anyMatch(stack -> stack.is(Items.EMERALD)
                            && stack.getCount() == 16),
                    "target API: the worn backpack target includes its nested backpack contents");
            bindings.select(8);
            ItemStack nested = BorrowService.resolve(player, bindings);
            check(nested.is(Items.EMERALD) && nested.getCount() == 16,
                    "the side bar borrows from inside a nested backpack");
            bindings.select(SIDE_SLOT);
            ItemStack plain = creativeBackpack(ModItems.DIAMOND_BACKPACK.get());
            if (!plain.isEmpty()) {
                var plainData = InventoryMergeApi.queryItem(plain);
                check(plainData.size() == 1 && !plainData.get(0).qualified()
                                && !plainData.get(0).requirement(InventoryMergeItemData.RESTOCK_UPGRADE)
                                && !plainData.get(0).requirement(InventoryMergeItemData.DEPOSIT_UPGRADE),
                        "item data API: a plain backpack reports both upgrade requirements missing");
                BackpackWrapper.fromStack(plain).getInventoryHandler()
                        .setStackInSlot(0, new ItemStack(Items.COBBLESTONE, 5));
                player.getInventory().setItem(PLAIN_SLOT, plain);
            }
            BackpackIntegration.invalidate();
        }
        if (step == 3 && elapsed > 34500) {
            step = 4;
            check(InventoryMergeApi.queryItem(new ItemStack(Items.DIAMOND)).isEmpty()
                            && !InventoryMergeApi.isQualifyingItem(new ItemStack(Items.DIAMOND)),
                    "item data API: a non-source item has no medium data and is not qualifying");
            check(BorrowService.count(player.getInventory(), new ItemStack(Items.COBBLESTONE)) == 0,
                    "a backpack without both upgrades is ignored");
            check(InventoryMergeApi.applies(player.getInventory()),
                    "both the worn and the carried backpack stay in the view");
            // Binding rules: item identity only, and nothing with durability, tools or equipment.
            bindings.clearAll();
            dev.raincatcoco.badinventory.net.ServerHandlers.onBindItem(player, 0,
                    new ItemStack(Items.DIAMOND_SWORD));
            check(bindings.get(0).isEmpty(), "a sword (durability + c:tools) is refused");
            dev.raincatcoco.badinventory.net.ServerHandlers.onBindItem(player, 0,
                    new ItemStack(Items.DIAMOND_CHESTPLATE));
            check(bindings.get(0).isEmpty(), "armour is refused");
            dev.raincatcoco.badinventory.net.ServerHandlers.onBindItem(player, 0,
                    new ItemStack(Items.DIAMOND, 5));
            check(bindings.get(0).is(Items.DIAMOND) && bindings.get(0).getCount() == 1,
                    "a plain item binds by identity (count 1)");
            // Re-binding an item that already sits in another slot swaps the two slots.
            bindings.clearAll();
            dev.raincatcoco.badinventory.net.ServerHandlers.onBindItem(player, 0, new ItemStack(Items.DIAMOND));
            dev.raincatcoco.badinventory.net.ServerHandlers.onBindItem(player, 1, new ItemStack(Items.EMERALD));
            dev.raincatcoco.badinventory.net.ServerHandlers.onBindItem(player, 1, new ItemStack(Items.DIAMOND, 9));
            check(bindings.get(1).is(Items.DIAMOND) && bindings.get(0).is(Items.EMERALD),
                    "re-binding an item swaps the two side slots (1=" + bindings.get(1).getHoverName().getString()
                            + ", 0=" + bindings.get(0).getHoverName().getString() + ")");
            dev.raincatcoco.badinventory.net.ServerHandlers.onBindItem(player, 2, new ItemStack(Items.DIAMOND));
            check(bindings.get(2).is(Items.DIAMOND) && bindings.get(1).isEmpty(),
                    "re-binding into an empty slot moves the entry (old slot emptied)");
            bindings.clearAll();
        }
        if (step == 4 && elapsed > 45000) {
            step = 8;
            // The carried backpack and the nested one both qualify on their own; drop them first.
            player.getInventory().setItem(CARRIED_SLOT, ItemStack.EMPTY);
            IBackpackWrapper wrapper = BackpackWrapper.fromStack(BackpackIntegration.equipped(player));
            // The nested backpack from step 1 qualifies on its own, so take it out first.
            wrapper.getInventoryHandler().setStackInSlot(1, ItemStack.EMPTY);
            wrapper.getUpgradeHandler().setStackInSlot(1, ItemStack.EMPTY);
            BackpackIntegration.invalidate();
            check(!InventoryMergeApi.applies(player.getInventory()),
                    "removing the deposit upgrade takes the backpack back out");
            bindings.select(SIDE_SLOT);
            check(BorrowService.resolve(player, bindings).isEmpty(),
                    "the side bar stops borrowing once the backpack no longer qualifies");
            bindings.clear(SIDE_SLOT);
            bindings.select(-1);
            BadInventory.LOGGER.info("[devTest] backpack checks finished");
        }
    }

    /**
     * A backpack with the two upgrades that make it a source: 取货 (restock) + 卸货 (deposit), or the
     * wrong pair (拾取 + 卸货) when {@code restock} is false.
     */
    private static ItemStack readyBackpack(ServerPlayer player, boolean restock) {
        for (var holder : java.util.List.of(ModItems.DIAMOND_BACKPACK, ModItems.NETHERITE_BACKPACK,
                ModItems.BACKPACK)) {
            ItemStack candidate = creativeBackpack(holder.get());
            if (candidate.isEmpty()) {
                continue;
            }
            IBackpackWrapper wrapper = wrapperFor(candidate, player, candidate.getItem().toString());
            if (wrapper == null) {
                continue;
            }
            BackpackItem item = (BackpackItem) candidate.getItem();
            wrapper.setSlotNumbers(item.getNumberOfSlots(), item.getNumberOfUpgradeSlots());
            if (wrapper.getUpgradeHandler().getSlots() < 2 || wrapper.getInventoryHandler().getSlots() < 1) {
                continue;
            }
            wrapper.getUpgradeHandler().setStackInSlot(0, new ItemStack(
                    restock ? ModItems.RESTOCK_UPGRADE.get() : ModItems.PICKUP_UPGRADE.get()));
            wrapper.getUpgradeHandler().setStackInSlot(1, new ItemStack(ModItems.DEPOSIT_UPGRADE.get()));
            return candidate;
        }
        return ItemStack.EMPTY;
    }

    /** Finds a wrapper whose handlers are actually sized: fromStack alone can give 0 upgrade slots. */
    private static IBackpackWrapper wrapperFor(ItemStack stack, ServerPlayer player, String label) {
        IBackpackWrapper wrapper = BackpackWrapper.fromStack(stack);
        BadInventory.LOGGER.info("[devTest] {} fromStack: items={} upgrades={}", label,
                wrapper.getInventoryHandler().getSlots(), wrapper.getUpgradeHandler().getSlots());
        if (wrapper.getUpgradeHandler().getSlots() > 0) {
            return wrapper;
        }
        wrapper.onInit(player.level());
        if (wrapper.getUpgradeHandler().getSlots() > 0) {
            return wrapper;
        }
        var existing = BackpackWrapper.fromExistingData(stack);
        if (existing.isPresent() && existing.get().getUpgradeHandler().getSlots() > 0) {
            return existing.get();
        }
        ((BackpackItem) stack.getItem()).onCraftedBy(stack, player.level(), player);
        wrapper = BackpackWrapper.fromStack(stack);
        BadInventory.LOGGER.info("[devTest] {} onCraftedBy: items={} upgrades={}", label,
                wrapper.getInventoryHandler().getSlots(), wrapper.getUpgradeHandler().getSlots());
        return wrapper.getUpgradeHandler().getSlots() > 0 ? wrapper : null;
    }

    private static ItemStack creativeBackpack(net.minecraft.world.item.Item item) {
        java.util.concurrent.atomic.AtomicReference<ItemStack> template =
                new java.util.concurrent.atomic.AtomicReference<>(ItemStack.EMPTY);
        ((BackpackItem) item).addCreativeTabItems(stack -> {
            if (template.get().isEmpty()) {
                template.set(stack.copy());
            }
        });
        return template.get();
    }

    private static int handlerCount(ServerPlayer player) {
        IBackpackWrapper wrapper = BackpackWrapper.fromStack(BackpackIntegration.equipped(player));
        return wrapper.getInventoryHandler().getStackInSlot(0).getCount();
    }

    private static void check(boolean condition, String message) {
        BadInventory.LOGGER.info("[devTest] {}: {}", condition ? "PASS" : "FAIL", message);
    }
}
