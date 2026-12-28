package dev.raincatcoco.badinventory;

import dev.raincatcoco.badinventory.core.BindingAccess;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import dev.raincatcoco.badinventory.net.ServerHandlers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/**
 * Dev harness for the hand-swap adaptation ({@code -Pswap}).
 *
 * <p>Swapping hands with a side slot selected moves the borrowed stack to the offhand and binds what
 * was in the offhand. Since 0.0.10 the offhand item must pass {@code Bindable}, so a tool in the
 * offhand makes the swap fall through to vanilla instead of smuggling a tool into a binding.</p>
 */
public final class DevSwapCheck {
    private static int step;
    private static boolean finished;

    private DevSwapCheck() {
    }

    public static void tick(ServerPlayer player) {
        if (finished || !Boolean.getBoolean("badinventory.devSwap")) {
            return;
        }
        PlayerBindings bindings = BindingAccess.of(player);
        if (bindings == null) {
            return;
        }
        switch (step) {
            case 0 -> {
                player.setGameMode(GameType.SURVIVAL);
                player.getInventory().clearContent();
                bindings.clearAll();
                player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 32));
                ServerHandlers.onBindItem(player, 0, new ItemStack(Items.DIAMOND));
                ServerHandlers.onSelect(player, 0);
                player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.EMERALD));
                step = 1;
            }
            case 1 -> {
                swapHands(player);
                ItemStack offhand = player.getOffhandItem();
                check(offhand.is(Items.DIAMOND), "swap moves the borrowed diamonds to the offhand");
                check(bindings.get(0).is(Items.EMERALD), "swap turns the old offhand into the binding");
                check(player.getInventory().getItem(0).is(Items.EMERALD),
                        "old offhand lands in the inventory slot the borrowed stack came from");
                // A tool must not be able to enter a binding through this door.
                player.getInventory().selected = 1;
                player.getInventory().setItem(1, new ItemStack(Items.IRON_INGOT, 3));
                player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
                step = 2;
            }
            case 2 -> {
                swapHands(player);
                check(bindings.get(0).is(Items.EMERALD),
                        "a pickaxe in the offhand is refused (binding unchanged)");
                check(player.getOffhandItem().is(Items.IRON_INGOT),
                        "the refused swap exchanges the selected hotbar slot with the offhand");
                check(player.getInventory().getItem(1).is(Items.DIAMOND_PICKAXE),
                        "the pickaxe lands in the selected vanilla hotbar slot");
                player.setGameMode(GameType.CREATIVE);
                step = 3;
            }
            case 3 -> {
                if (!player.isCreative()) {
                    return;
                }
                player.getInventory().clearContent();
                bindings.clearAll();
                ServerHandlers.onBindItem(player, 0, new ItemStack(Items.NETHER_STAR));
                ServerHandlers.onSelect(player, 0);
                player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.STICK));
                step = 4;
            }
            case 4 -> {
                swapHands(player);
                check(player.getOffhandItem().isEmpty(), "ghost swap leaves the offhand empty");
                check(bindings.get(0).is(Items.STICK), "ghost swap still moves the binding to the stick");
                player.setGameMode(GameType.SURVIVAL);
                bindings.clearAll();
                finished = true;
                BadInventory.LOGGER.info("[devTest] swap checks finished");
            }
            default -> {
            }
        }
    }

    /** Sends the same packet the F key sends, so the real server path is exercised. */
    private static void swapHands(ServerPlayer player) {
        player.connection.handlePlayerAction(new ServerboundPlayerActionPacket(
                ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND,
                BlockPos.ZERO, Direction.DOWN, 0));
    }

    private static void check(boolean condition, String message) {
        BadInventory.LOGGER.info("[devTest] {}: {}", condition ? "PASS" : "FAIL", message);
    }
}
