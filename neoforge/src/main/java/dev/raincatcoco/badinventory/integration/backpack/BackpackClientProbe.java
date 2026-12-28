package dev.raincatcoco.badinventory.integration.backpack;

import dev.raincatcoco.badinventory.BadInventory;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackItem;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper;

/**
 * Dev-only probe: what does the <b>client</b> know about a carried backpack? The inventory pages
 * will be built client-side, so their contents have to be readable here.
 */
@EventBusSubscriber(modid = BadInventory.MOD_ID, value = Dist.CLIENT)
public final class BackpackClientProbe {
    private static int ticks;
    private static String last = "";

    private BackpackClientProbe() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("badinventory.devTest") || !Boolean.getBoolean("badinventory.devBackpack")) {
            return;
        }
        if (++ticks % 40 != 0) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        for (int i = 0; i < 36; i++) {
            ItemStack stack = minecraft.player.getInventory().getItem(i);
            if (stack.isEmpty() || !(stack.getItem() instanceof BackpackItem)) {
                continue;
            }
            String report;
            try {
                var wrapper = BackpackWrapper.fromStack(stack);
                report = "slot=" + i + " items=" + wrapper.getInventoryHandler().getSlots()
                        + " upgrades=" + wrapper.getUpgradeHandler().getSlots()
                        + " firstStack=" + wrapper.getInventoryHandler().getStackInSlot(0);
            } catch (RuntimeException e) {
                report = "slot=" + i + " threw " + e;
            }
            if (!report.equals(last)) {
                last = report;
                BadInventory.LOGGER.info("[devTest] client backpack: {}", report);
            }
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        last = "";
    }
}
