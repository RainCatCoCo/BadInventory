package dev.raincatcoco.badinventory.client.hud;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.client.ClientConfig;
import dev.raincatcoco.badinventory.client.ClientState;
import dev.raincatcoco.badinventory.net.BindItemPayload;
import dev.raincatcoco.badinventory.platform.PlatformHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Dev harness / screenshot fixture ({@code -Phudshot}, {@code -Phudidle}) for the sidebar chrome:
 * F-prefixed gray slot labels while armed, plain gray numbers while disarmed, no lock badge and no
 * reserved lock strip. The logic checks run once in the same client session as the screenshot.
 */
@EventBusSubscriber(modid = BadInventory.MOD_ID, value = Dist.CLIENT)
public final class DevSidebarChromeCheck {
    private static int ticks;
    private static int wait;
    private static int phase;
    private static boolean checked;

    private DevSidebarChromeCheck() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("badinventory.devHudShot")) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        if (!checked) {
            checked = true;
            checkRules(minecraft);
        }
        ticks++;
        if (wait > 0) {
            wait--;
            return;
        }
        if (phase == 0) {
            if (ticks < 250 || minecraft.screen != null || !ClientState.isBarAvailable()) {
                return;
            }
            phase = 1;
            wait = 10;
        } else if (phase == 1) {
            Item[] items = {
                    Items.DIAMOND, Items.EMERALD, Items.QUARTZ_BLOCK, Items.GOLD_INGOT, Items.IRON_INGOT,
                    Items.OAK_PLANKS, Items.GLASS, Items.DIRT, Items.COBBLESTONE, Items.REDSTONE,
                    Items.COAL, Items.APPLE};
            for (int i = 0; i < items.length; i++) {
                PlatformHolder.get().sendToServer(new BindItemPayload(i, new ItemStack(items[i])));
            }
            phase = 2;
            wait = 25;
        } else if (phase == 2) {
            boolean armed = Boolean.parseBoolean(System.getProperty("badinventory.devHudArmed", "true"));
            ClientState.setArmed(armed);
            log("sidebar chrome: {} (labels {}), slotSize={} columnTop={}",
                    armed ? "armed" : "disarmed", armed ? "F1..F12" : "1..12",
                    SideBarHud.slotSize(minecraft.getWindow().getGuiScaledHeight()),
                    SideBarHud.columnTop(minecraft.getWindow().getGuiScaledHeight(),
                            SideBarHud.slotSize(minecraft.getWindow().getGuiScaledHeight())));
            log(armed ? "HUD_ARMED_READY" : "HUD_DISARMED_READY");
            phase = 99;
        }
    }

    private static void checkRules(Minecraft minecraft) {
        boolean labels = true;
        for (int i = 0; i < 12; i++) {
            labels &= SideBarHud.slotLabel(i, false).equals(String.valueOf(i + 1));
            labels &= SideBarHud.slotLabel(i, true).equals("F" + (i + 1));
        }
        check(labels, "slot labels are 1..12 when disarmed and F1..F12 when armed");

        int f12Width = minecraft.font.width("F12");
        float f12Scale = SideBarHud.slotLabelScale(20, f12Width);
        check(f12Scale <= 0.75f && f12Scale > 0.5f,
                "the sidebar label uses a slightly smaller font than the radial's 1.0 (F12 scale "
                        + f12Scale + ")");
        check(minecraft.font.width("F12") * f12Scale <= 17.0f
                        && SideBarHud.slotLabelScale(8, f12Width) * f12Width <= 5.001f,
                "even F12 stays inside the top-right corner at normal and minimum slot sizes");
        check(SideBarHud.slotLabelColor() == 0xFFAAAAAA,
                "sidebar slot labels use the gray text colour (0xFFAAAAAA)");

        int h = 250;
        int slot = SideBarHud.slotSize(h);
        int top = SideBarHud.columnTop(h, slot);
        check(slot == 20 && top == (h - slot * 12) / 2 + ClientConfig.hudYOffset(),
                "the column is centered without the removed 12px lock-badge strip");
    }

    private static void check(boolean condition, String message) {
        log("{}: {}", condition ? "PASS" : "FAIL", message);
    }

    private static void log(String format, Object... args) {
        BadInventory.LOGGER.info("[devTest] " + format, args);
    }
}
