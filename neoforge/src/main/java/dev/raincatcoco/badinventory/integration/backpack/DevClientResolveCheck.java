package dev.raincatcoco.badinventory.integration.backpack;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.core.BindingAccess;
import dev.raincatcoco.badinventory.core.BorrowService;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import dev.raincatcoco.badinventory.core.SyncedCounts;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Dev harness for the borrowed main hand right after joining a world
 * ({@code -Dbadinventory.devClientResolve=true}).
 *
 * <p>The client cannot see inside a backpack, so its own scan finds nothing. The borrowed main hand
 * must still resolve from the counts the server pushed, otherwise a rejoin leaves the side bar dead
 * until the backpack is opened once.</p>
 */
@EventBusSubscriber(modid = BadInventory.MOD_ID, value = Dist.CLIENT)
public final class DevClientResolveCheck {
    private static int ticks;
    private static boolean done;

    private DevClientResolveCheck() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (done || !Boolean.getBoolean("badinventory.devClientResolve")) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || ++ticks < 200) {
            return;
        }
        done = true;
        PlayerBindings bindings = BindingAccess.of(minecraft.player);
        ItemStack reference = new ItemStack(Items.DIAMOND);
        if (BorrowService.count(minecraft.player.getInventory(), reference) != 0) {
            BadInventory.LOGGER.info("[devTest] SKIP: the dev inventory already holds diamonds");
            return;
        }
        int[] counts = new int[PlayerBindings.SLOT_COUNT];
        counts[7] = 5;
        SyncedCounts.apply(counts);
        bindings.set(7, reference);
        bindings.select(7);
        ItemStack resolved = BorrowService.resolve(minecraft.player, bindings);
        BadInventory.LOGGER.info("[devTest] {}: the borrowed main hand resolves from synced counts"
                        + " (resolved={} count={})",
                resolved.is(Items.DIAMOND) ? "PASS" : "FAIL", resolved, SyncedCounts.get(7));
        SyncedCounts.reset();
        bindings.clearAll();
    }
}
