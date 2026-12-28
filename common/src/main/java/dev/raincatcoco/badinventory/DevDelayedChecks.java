package dev.raincatcoco.badinventory;

import dev.raincatcoco.badinventory.core.BindingAccess;
import dev.raincatcoco.badinventory.core.BorrowService;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.UUID;

/**
 * Dev-only delayed checks that cannot run at join time (the fresh ServerPlayer is spawn-invulnerable).
 * Enabled by {@code -Dbadinventory.devTest=true}.
 */
public final class DevDelayedChecks {
    private static int ticksLeft = -1;
    private static UUID playerId;

    private DevDelayedChecks() {
    }

    public static void scheduleTotemCheck(ServerPlayer player) {
        playerId = player.getUUID();
        ticksLeft = 400;
    }

    public static void tick(MinecraftServer server) {
        if (ticksLeft < 0) {
            return;
        }
        if (--ticksLeft > 0) {
            return;
        }
        ticksLeft = -1;
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        if (player == null) {
            return;
        }
        runTotemCheck(player);
    }

    private static void runTotemCheck(ServerPlayer player) {
        PlayerBindings bindings = BindingAccess.of(player);
        var inventory = player.getInventory();
        inventory.setItem(9, new ItemStack(Items.TOTEM_OF_UNDYING));
        bindings.set(0, new ItemStack(Items.TOTEM_OF_UNDYING));
        bindings.select(0);
        ItemStack totem = player.getItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND);
        if (!totem.is(Items.TOTEM_OF_UNDYING)) {
            BadInventory.LOGGER.info("[devTest] FAIL: main hand is not the borrowed totem before the hit");
            return;
        }
        player.setHealth(1.0f);
        player.invulnerableTime = 0;
        player.hurt(player.damageSources().magic(), 10.0f);
        // Vanilla's totem path sets health back to 1.0, so "survived" means "not dying", not "health grew".
        boolean alive = !player.isDeadOrDying();
        boolean consumed = countTotems(inventory) == 0;
        BadInventory.LOGGER.info("[devTest] {}: borrowed totem saved the player (health={}, dying={})",
                alive ? "PASS" : "FAIL", player.getHealth(), player.isDeadOrDying());
        BadInventory.LOGGER.info("[devTest] {}: totem consumed from the inventory",
                consumed ? "PASS" : "FAIL");
        player.setHealth(player.getMaxHealth());
        bindings.select(-1);
    }

    private static int countTotems(net.minecraft.world.entity.player.Inventory inventory) {
        int total = 0;
        for (int i = 0; i < 36; i++) {
            if (inventory.getItem(i).is(Items.TOTEM_OF_UNDYING)) {
                total += inventory.getItem(i).getCount();
            }
        }
        return total;
    }
}
