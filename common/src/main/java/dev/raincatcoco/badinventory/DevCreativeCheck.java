package dev.raincatcoco.badinventory;

import dev.raincatcoco.badinventory.core.BorrowService;
import dev.raincatcoco.badinventory.core.BindingAccess;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import dev.raincatcoco.badinventory.net.ServerHandlers;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/**
 * Dev harness for the creative features: bind an item the inventory does not hold, use it, then
 * verify the ghost stack and the surplus cleanup.
 */
public final class DevCreativeCheck {
    private static int step;
    private static boolean finished;

    private DevCreativeCheck() {
    }

    public static void tick(ServerPlayer player) {
        if (finished || !Boolean.getBoolean("badinventory.devCreative")) {
            return;
        }
        PlayerBindings bindings = BindingAccess.of(player);
        if (bindings == null) {
            return;
        }
        switch (step) {
            case 0 -> {
                // Game mode changes need a tick before isCreative()/abilities settle.
                player.setGameMode(GameType.CREATIVE);
                player.getInventory().clearContent();
                player.getInventory().add(new ItemStack(Items.DIRT, 3));
                step = 1;
            }
            case 1 -> {
                if (!player.isCreative()) {
                    return;
                }
                ServerHandlers.onBindItem(player, 0, new ItemStack(Items.NETHER_STAR));
                ServerHandlers.onSelect(player, 0);
                step = 2;
            }
            case 2 -> {
                ItemStack hand = BorrowService.resolve(player, bindings);
                check(hand.is(Items.NETHER_STAR),
                        "creative ghost gives a nether star with an empty inventory");
                // Surplus that appears while the ghost slot is selected must be cleaned on switch.
                player.getInventory().add(new ItemStack(Items.DIAMOND, 5));
                ServerHandlers.onSelect(player, 1);
                step = 3;
            }
            case 3 -> {
                int diamonds = BorrowService.count(player.getInventory(), new ItemStack(Items.DIAMOND));
                check(diamonds == 0, "switching away removes the ghost surplus (left=" + diamonds + ")");
                int dirt = BorrowService.count(player.getInventory(), new ItemStack(Items.DIRT));
                check(dirt == 3, "unrelated inventory stacks survive the cleanup (dirt=" + dirt + ")");
                player.setGameMode(GameType.SURVIVAL);
                finished = true;
            }
            default -> {
            }
        }
    }

    private static void check(boolean condition, String message) {
        BadInventory.LOGGER.info("[devTest] {}: {}", condition ? "PASS" : "FAIL", message);
    }
}
