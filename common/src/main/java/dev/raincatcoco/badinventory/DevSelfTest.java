package dev.raincatcoco.badinventory;

import dev.raincatcoco.badinventory.core.BindingAccess;
import dev.raincatcoco.badinventory.core.BorrowService;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Dev-only fixture and assertions, enabled with {@code -Dbadinventory.devTest=true}.
 * Keeps the "borrowed stack" invariants executable so regressions show up in the log.
 */
public final class DevSelfTest {
    private DevSelfTest() {
    }

    public static void setUp(ServerPlayer player) {
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        player.setHealth(player.getMaxHealth());
        player.clearFire();
        Inventory inventory = player.getInventory();
        for (int i = 0; i < 36; i++) {
            if (inventory.getItem(i).is(Items.QUARTZ_BLOCK)) {
                inventory.setItem(i, ItemStack.EMPTY);
            }
        }
        inventory.selected = 0;
        inventory.setItem(0, new ItemStack(Items.DIAMOND_SWORD));
        inventory.setItem(9, new ItemStack(Items.QUARTZ_BLOCK, 64));
        inventory.setItem(10, new ItemStack(Items.QUARTZ_BLOCK, 64));
        inventory.setItem(11, new ItemStack(Items.QUARTZ_BLOCK, 64));
        checkRules();

        PlayerBindings bindings = BindingAccess.of(player);
        if (Boolean.getBoolean("badinventory.devFresh")) {
            bindings.clearAll();
        }
        boolean anyBound = false;
        for (int i = 0; i < PlayerBindings.SLOT_COUNT; i++) {
            anyBound |= !bindings.isEmpty(i);
        }
        if (anyBound) {
            BadInventory.LOGGER.info("[devTest] bindings restored from disk: selected={} slot0={} slot1={}",
                    bindings.selected(), bindings.get(0).getHoverName().getString(),
                    bindings.get(1).getHoverName().getString());
            armInventory(player);
            // The restored binding only *has* to resolve if its item still exists; a previous dev
            // run may have left a slot pinned to an item that is gone.
            ItemStack restored = BorrowService.resolve(player, bindings);
            if (!restored.isEmpty()) {
                check("restored selection borrows again", player.getMainHandItem() == restored);
            } else {
                BadInventory.LOGGER.info("[devTest] restored binding points at a lost item, skipping");
            }
            return;
        }
        bindings.set(0, new ItemStack(Items.QUARTZ_BLOCK));
        bindings.select(0);

        run(player, bindings, inventory);
        BadInventory.LOGGER.info("devTest fixture applied: hotbar=[sword, -, -, ...], quartz x64 at 9/10/11");
    }

    private static void run(ServerPlayer player, PlayerBindings bindings, Inventory inventory) {
        ItemStack mainHand = player.getMainHandItem();
        check("main hand is borrowed quartz", mainHand.is(Items.QUARTZ_BLOCK));
        check("borrowed stack comes from the highest equal-count slot (11)",
                BorrowService.indexOf(inventory, mainHand) == 11);
        check("vanilla selected slot still holds the sword",
                inventory.getItem(0).is(Items.DIAMOND_SWORD));
        check("owned count is 192", BorrowService.count(inventory, new ItemStack(Items.QUARTZ_BLOCK)) == 192);

        // fewest-first ordering
        inventory.setItem(10, new ItemStack(Items.QUARTZ_BLOCK, 5));
        ItemStack viaFewest = player.getMainHandItem();
        check("fewest stack wins", BorrowService.indexOf(inventory, viaFewest) == 10);

        // consumption lands on the borrowed stack only
        viaFewest.shrink(1);
        check("consumption hit the borrowed stack", inventory.getItem(10).getCount() == 4);
        check("sword untouched by consumption", inventory.getItem(0).is(Items.DIAMOND_SWORD));

        // clearing the selection restores the vanilla hand
        bindings.select(-1);
        check("clearing selection restores vanilla hand", player.getMainHandItem().is(Items.DIAMOND_SWORD));

        bindings.select(0);
        check("re-selecting borrows again", player.getMainHandItem().is(Items.QUARTZ_BLOCK));

        // NBT round-trip
        var registries = player.registryAccess();
        var copy = new PlayerBindings();
        copy.load(bindings.save(registries), registries);
        check("NBT round-trip keeps selection", copy.selected() == bindings.selected());
        check("NBT round-trip keeps binding", !copy.get(0).isEmpty() && copy.get(0).is(Items.QUARTZ_BLOCK));

        // product redirect: vanilla would write the product into the real hotbar slot
        int bottlesBefore = countItems(inventory, Items.GLASS_BOTTLE);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE));
        check("product goes to the inventory", countItems(inventory, Items.GLASS_BOTTLE) == bottlesBefore + 1);
        check("hotbar slot untouched by product", inventory.getItem(0).is(Items.DIAMOND_SWORD));
        check("hand still borrowed after product", player.getMainHandItem().is(Items.QUARTZ_BLOCK));

        // Consuming the LAST borrowed stack must also keep vanilla write-back out of the hotbar.
        ItemStack[] beforeLastStack = new ItemStack[36];
        for (int i = 0; i < beforeLastStack.length; i++) {
            beforeLastStack[i] = inventory.getItem(i).copy();
            ItemStack item = inventory.getItem(i);
            if (item.is(Items.SNOWBALL) || item.is(Items.HONEY_BOTTLE)) {
                inventory.setItem(i, ItemStack.EMPTY);
            }
        }
        inventory.setItem(9, new ItemStack(Items.SNOWBALL, 1));
        bindings.set(0, new ItemStack(Items.SNOWBALL));
        bindings.select(0);
        ItemStack snowball = player.getMainHandItem();
        check("last snowball is borrowed", snowball.is(Items.SNOWBALL));
        snowball.shrink(1);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        check("last borrowed stack EMPTY write-back leaves the hotbar untouched",
                inventory.getItem(0).is(Items.DIAMOND_SWORD));
        check("last borrowed stack consumed: vanilla hotbar item is visible again (left="
                        + player.getMainHandItem().getHoverName().getString() + ")",
                player.getMainHandItem().is(Items.DIAMOND_SWORD));

        inventory.setItem(9, new ItemStack(Items.HONEY_BOTTLE, 1));
        bindings.set(0, new ItemStack(Items.HONEY_BOTTLE));
        bindings.select(0);
        ItemStack honey = player.getMainHandItem();
        check("last honey bottle is borrowed", honey.is(Items.HONEY_BOTTLE));
        honey.shrink(1);
        int bottlesBeforeLast = countItems(inventory, Items.GLASS_BOTTLE);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE));
        check("last-bottle product goes to the inventory",
                countItems(inventory, Items.GLASS_BOTTLE) == bottlesBeforeLast + 1);
        check("last-bottle product leaves the hotbar untouched",
                inventory.getItem(0).is(Items.DIAMOND_SWORD));
        check("last honey bottle consumed: vanilla hotbar item is visible again (left="
                        + player.getMainHandItem().getHoverName().getString() + ")",
                player.getMainHandItem().is(Items.DIAMOND_SWORD));

        for (int i = 0; i < beforeLastStack.length; i++) {
            inventory.setItem(i, beforeLastStack[i]);
        }
        bindings.set(0, new ItemStack(Items.QUARTZ_BLOCK));
        bindings.select(0);
        check("fixture restored before later checks", player.getMainHandItem().is(Items.QUARTZ_BLOCK));

        // Q drops the borrowed stack
        int quartzBefore = BorrowService.count(inventory, new ItemStack(Items.QUARTZ_BLOCK));
        boolean dropped = player.drop(false);
        check("drop returns true", dropped);
        check("drop took one from the borrowed stack",
                BorrowService.count(inventory, new ItemStack(Items.QUARTZ_BLOCK)) == quartzBefore - 1);
        check("sword survived the drop", inventory.getItem(0).is(Items.DIAMOND_SWORD));

        // dig speed follows the borrowed tool
        inventory.setItem(10, new ItemStack(Items.DIAMOND_PICKAXE));
        inventory.setItem(11, ItemStack.EMPTY);
        bindings.set(0, new ItemStack(Items.DIAMOND_PICKAXE));
        check("dig speed follows the borrowed pickaxe",
                player.getDestroySpeed(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()) > 1.0f);
        check("hotbar still holds the sword while digging",
                inventory.getItem(0).is(Items.DIAMOND_SWORD));

        // stacking: the borrowed slot moves on when a stack runs out
        inventory.setItem(9, new ItemStack(Items.QUARTZ_BLOCK, 5));
        inventory.setItem(10, new ItemStack(Items.QUARTZ_BLOCK, 2));
        inventory.setItem(11, ItemStack.EMPTY);
        bindings.set(0, new ItemStack(Items.QUARTZ_BLOCK));
        ItemStack first = player.getMainHandItem();
        check("continues with the smallest stack first", BorrowService.indexOf(inventory, first) == 10);
        first.shrink(2);
        ItemStack second = player.getMainHandItem();
        check("after a stack runs out the next one is borrowed",
                BorrowService.indexOf(inventory, second) == 9);

        // real placement through the vanilla game mode path
        var level = player.level();
        net.minecraft.core.BlockPos base = player.blockPosition().offset(3, 0, 0);
        level.setBlockAndUpdate(base, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        net.minecraft.core.BlockPos target = base.above();
        level.removeBlock(target, false);
        int beforePlace = BorrowService.count(inventory, new ItemStack(Items.QUARTZ_BLOCK));
        var hit = new net.minecraft.world.phys.BlockHitResult(
                net.minecraft.world.phys.Vec3.atCenterOf(base.above()),
                net.minecraft.core.Direction.UP, base, false);
        player.gameMode.useItemOn(player, level, player.getMainHandItem(),
                net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        check("placed quartz block in the world",
                level.getBlockState(target).is(net.minecraft.world.level.block.Blocks.QUARTZ_BLOCK));
        check("placement consumed one borrowed block",
                BorrowService.count(inventory, new ItemStack(Items.QUARTZ_BLOCK)) == beforePlace - 1);
        check("hotbar untouched after placement", inventory.getItem(0).is(Items.DIAMOND_SWORD));

        // A borrowed totem is what the vanilla death-protection loop sees. The actual save cannot be
        // asserted here: a freshly joined ServerPlayer has spawn invulnerability, which swallows the
        // damage before the totem check runs.
        inventory.setItem(9, ItemStack.EMPTY);
        inventory.setItem(10, new ItemStack(Items.TOTEM_OF_UNDYING));
        bindings.set(0, new ItemStack(Items.TOTEM_OF_UNDYING));
        ItemStack totemHand = BorrowService.resolve(player, bindings);
        check("main hand resolves to the borrowed totem", totemHand.is(Items.TOTEM_OF_UNDYING));
        check("the vanilla totem loop reads the borrowed stack",
                player.getItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND).is(Items.TOTEM_OF_UNDYING));
        bindings.select(-1);
        check("clearing selection hides the totem again",
                !player.getItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND).is(Items.TOTEM_OF_UNDYING));

        // leave a stable state for the persistence test: every slot bound to the same item
        for (int i = 0; i < PlayerBindings.SLOT_COUNT; i++) {
            bindings.set(i, new ItemStack(Items.QUARTZ_BLOCK));
        }
        bindings.select(0);
        armInventory(player);
        check("all twelve slots bound for the persistence test",
                bindings.get(11).is(Items.QUARTZ_BLOCK) && bindings.selected() == 0);

        long startedAt = System.nanoTime();
        for (int i = 0; i < 10_000; i++) {
            BorrowService.resolve(player, bindings);
        }
        long perCallNanos = (System.nanoTime() - startedAt) / 10_000;
        BadInventory.LOGGER.info("[devTest] borrow resolve cost: {} ns/call ({} us for 10000 calls)",
                perCallNanos, perCallNanos * 10_000 / 1000);

        DevDelayedChecks.scheduleTotemCheck(player);
    }

    /** Keeps known items in the inventory so later GUI/HUD checks have something to hover. */
    private static void armInventory(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        inventory.selected = 0;
        inventory.setItem(0, new ItemStack(Items.DIAMOND_SWORD));
        inventory.setItem(9, new ItemStack(Items.QUARTZ_BLOCK, 64));
        inventory.setItem(10, new ItemStack(Items.QUARTZ_BLOCK, 64));
        inventory.setItem(11, new ItemStack(Items.QUARTZ_BLOCK, 64));
    }

    private static int countItems(Inventory inventory, net.minecraft.world.item.Item item) {
        int total = 0;
        for (int i = 0; i < 36; i++) {
            if (inventory.getItem(i).is(item)) {
                total += inventory.getItem(i).getCount();
            }
        }
        return total;
    }

    /** Pure rules that need no world state: count formatting and the new binding exclusion. */
    private static void checkRules() {
        check("count 192 stays plain", dev.raincatcoco.badinventory.core.CountFormat.compact(192).equals("192"));
        check("count 1000 becomes 1.0k",
                dev.raincatcoco.badinventory.core.CountFormat.compact(1000).equals("1.0k"));
        check("count 1500 becomes 1.5k",
                dev.raincatcoco.badinventory.core.CountFormat.compact(1500).equals("1.5k"));
        check("count 1000000 becomes 1.0m",
                dev.raincatcoco.badinventory.core.CountFormat.compact(1_000_000).equals("1.0m"));
        check("count 999950 is promoted to 1.0m",
                dev.raincatcoco.badinventory.core.CountFormat.compact(999_950).equals("1.0m"));
        check("count 2000000000 becomes 2.0g",
                dev.raincatcoco.badinventory.core.CountFormat.compact(2_000_000_000).equals("2.0g"));
        check("three-digit count shrinks in an 18px slot",
                dev.raincatcoco.badinventory.core.CountFormat.countScale(18, 18) < 1.0f);
        check("three-digit count also shrinks slightly in a 20px slot",
                Math.abs(dev.raincatcoco.badinventory.core.CountFormat.countScale(20, 18) - 16.0f / 18.0f) < 0.001f);
        check("long compact label shrinks exactly enough to fit a 20px slot",
                Math.abs(dev.raincatcoco.badinventory.core.CountFormat.countScale(20, 24) - 16.0f / 24.0f) < 0.001f);
        check("two-digit count keeps full size in a 20px slot",
                dev.raincatcoco.badinventory.core.CountFormat.countScale(20, 12) == 1.0f);
        check("zero owned count still formats as 0",
                dev.raincatcoco.badinventory.core.CountFormat.compact(0).equals("0"));
        check("local inventory count is a floor over a zero server snapshot",
                dev.raincatcoco.badinventory.core.SyncedCounts.effectiveCount(12, 0, true) == 12);
        check("server unified count wins when larger than the local count",
                dev.raincatcoco.badinventory.core.SyncedCounts.effectiveCount(2, 31, true) == 31);
        check("a non-stackable item may not be bound",
                !dev.raincatcoco.badinventory.core.Bindable.canBind(new ItemStack(Items.TOTEM_OF_UNDYING)));
        check("a stackable item may still be bound",
                dev.raincatcoco.badinventory.core.Bindable.canBind(new ItemStack(Items.DIAMOND)));
        check("a tool is still refused",
                !dev.raincatcoco.badinventory.core.Bindable.canBind(new ItemStack(Items.DIAMOND_SWORD)));

        // Rules behind the chooser's continuous mode (middle-click) and kept selection.
        PlayerBindings next = new PlayerBindings();
        check("next empty clockwise skips the locked slot", next.nextEmptyClockwise(0) == 1);
        next.set(1, new ItemStack(Items.STONE));
        check("next empty clockwise skips a filled slot", next.nextEmptyClockwise(0) == 2);
        PlayerBindings wrap = new PlayerBindings();
        for (int i = 1; i < PlayerBindings.SLOT_COUNT; i++) {
            wrap.set(i, new ItemStack(Items.DIRT));
        }
        check("next empty clockwise wraps from slot 12 to slot 1", wrap.nextEmptyClockwise(11) == 0);
        PlayerBindings full = new PlayerBindings();
        for (int i = 0; i < PlayerBindings.SLOT_COUNT; i++) {
            full.set(i, new ItemStack(Items.DIRT));
        }
        check("next empty clockwise is -1 when nothing is empty", full.nextEmptyClockwise(0) == -1);
        PlayerBindings only = new PlayerBindings();
        for (int i = 1; i < PlayerBindings.SLOT_COUNT; i++) {
            only.set(i, new ItemStack(Items.DIRT));
        }
        check("an empty locked slot is not its own next empty", only.nextEmptyClockwise(0) == -1);

        PlayerBindings swap = new PlayerBindings();
        swap.set(0, new ItemStack(Items.DIAMOND));
        swap.set(2, new ItemStack(Items.EMERALD));
        swap.bindWithSwap(2, new ItemStack(Items.DIAMOND));
        check("re-binding moves the item and puts the displaced one in the old slot",
                swap.get(2).is(Items.DIAMOND) && swap.get(0).is(Items.EMERALD));
        swap.bindWithSwap(4, new ItemStack(Items.DIAMOND));
        check("re-binding to an empty slot clears the old slot",
                swap.get(4).is(Items.DIAMOND) && swap.get(2).isEmpty());
    }

    private static void check(String label, boolean condition) {
        BadInventory.LOGGER.info("[devTest] {}: {}", condition ? "PASS" : "FAIL", label);
    }
}
