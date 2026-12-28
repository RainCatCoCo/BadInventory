package dev.raincatcoco.badinventory.client.hud;

import dev.raincatcoco.badinventory.BadInventory;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.HashSet;
import java.util.Set;

/**
 * Dev check ({@code -Pguitextures}) for the resource-pack texture selection table. The pure table
 * covers all eight x1/x12/selection combinations; the active resource manager is logged once so
 * a dev resource pack can be checked against the same resolver.
 */
@EventBusSubscriber(modid = BadInventory.MOD_ID, value = Dist.CLIENT)
public final class DevGuiTextureCheck {
    private DevGuiTextureCheck() {
    }

    private static boolean checked;

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("badinventory.devGuiTextures") || checked) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        checked = true;
        checkSelectionTable();
        SideBarTextures.Selection actual = SideBarTextures.resolve(minecraft.getResourceManager());
        log("ACTIVE_GUI_TEXTURES: sidebar={} radialX1={} selection={}",
                actual.sidebarStyle(), actual.radialUsesX1(), actual.customSelection());
    }

    private static void checkSelectionTable() {
        check(SideBarTextures.SIDE_HOTBAR_X1.toString()
                        .equals("badinventory:textures/gui/side_hotbar_x1.png"),
                "x1 file location is badinventory:textures/gui/side_hotbar_x1.png");
        check(SideBarTextures.SIDE_HOTBAR_X12.toString()
                        .equals("badinventory:textures/gui/side_hotbar_x12.png"),
                "x12 file location is badinventory:textures/gui/side_hotbar_x12.png");
        check(SideBarTextures.SIDE_HOTBAR_SELECTION.toString()
                        .equals("badinventory:textures/gui/side_hotbar_selection.png"),
                "selection file location is badinventory:textures/gui/side_hotbar_selection.png");

        for (int mask = 0; mask < 8; mask++) {
            boolean hasX1 = (mask & 1) != 0;
            boolean hasX12 = (mask & 2) != 0;
            boolean hasSelection = (mask & 4) != 0;
            Set<ResourceLocation> present = new HashSet<>();
            if (hasX1) {
                present.add(SideBarTextures.SIDE_HOTBAR_X1);
            }
            if (hasX12) {
                present.add(SideBarTextures.SIDE_HOTBAR_X12);
            }
            if (hasSelection) {
                present.add(SideBarTextures.SIDE_HOTBAR_SELECTION);
            }
            SideBarTextures.Selection selection = SideBarTextures.resolve(present::contains);
            SideBarTextures.SidebarStyle sidebar = hasX12
                    ? SideBarTextures.SidebarStyle.WHOLE_X12
                    : hasX1 ? SideBarTextures.SidebarStyle.TILED_X1
                    : SideBarTextures.SidebarStyle.VANILLA;
            check(selection.sidebarStyle() == sidebar
                            && selection.radialUsesX1() == hasX1
                            && selection.customSelection() == hasSelection,
                    "texture selection x1=" + hasX1 + " x12=" + hasX12
                            + " selection=" + hasSelection + " -> sidebar=" + sidebar
                            + ", radialX1=" + hasX1 + ", customSelection=" + hasSelection);
        }
    }

    private static void check(boolean condition, String message) {
        log("{}: {}", condition ? "PASS" : "FAIL", message);
    }

    private static void log(String format, Object... args) {
        BadInventory.LOGGER.info("[devTest] " + format, args);
    }
}
