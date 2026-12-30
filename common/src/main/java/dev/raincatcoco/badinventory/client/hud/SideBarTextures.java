package dev.raincatcoco.badinventory.client.hud;

import dev.raincatcoco.badinventory.BadInventory;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.function.Predicate;

/**
 * Selects the visual source for the sidebar, radial slots and their selection frame.
 *
 * <p>Files live under {@code assets/badinventory/textures/gui/} and may be supplied by any active
 * resource pack. {@code side_hotbar_x12.png} wins for the sidebar and is drawn as one column;
 * {@code side_hotbar_x1.png} is tiled for the sidebar and also used by the radial when the x12
 * file is absent or present alike; {@code side_hotbar_selection.png} replaces the selection frame
 * in both places. Missing files keep the vanilla hotbar sprites.</p>
 */
public final class SideBarTextures {
    public static final ResourceLocation SIDE_HOTBAR_X1 = ResourceLocation.fromNamespaceAndPath(
            BadInventory.MOD_ID, "textures/gui/side_hotbar_x1.png");
    public static final ResourceLocation SIDE_HOTBAR_X12 = ResourceLocation.fromNamespaceAndPath(
            BadInventory.MOD_ID, "textures/gui/side_hotbar_x12.png");
    public static final ResourceLocation SIDE_HOTBAR_SELECTION = ResourceLocation.fromNamespaceAndPath(
            BadInventory.MOD_ID, "textures/gui/side_hotbar_selection.png");

    private static final ResourceLocation VANILLA_HOTBAR =
            ResourceLocation.withDefaultNamespace("hud/hotbar");
    private static final ResourceLocation VANILLA_SELECTION =
            ResourceLocation.withDefaultNamespace("hud/hotbar_selection");

    private SideBarTextures() {
    }

    public enum SidebarStyle {
        /** No custom slot texture: keep tiled vanilla hotbar sprites. */
        VANILLA,
        /** Tile side_hotbar_x1.png once per slot. */
        TILED_X1,
        /** Draw side_hotbar_x12.png as one twelve-slot column. */
        WHOLE_X12
    }

    /**
     * One resource-pack-relative snapshot. {@code radialUsesX1} is independent of the sidebar
     * style: when both custom sidebar files exist the sidebar takes x12, while the radial still
     * uses x1. The x12 texture is never cropped into radial slots.
     */
    public record Selection(SidebarStyle sidebarStyle, boolean radialUsesX1,
                            boolean customSelection) {
        /** Draw all twelve sidebar backgrounds and the current selection frame in one pass. */
        public void drawSidebar(GuiGraphics graphics, int x, int y, int slot, int selected) {
            if (sidebarStyle == SidebarStyle.WHOLE_X12) {
                drawTexture(graphics, SIDE_HOTBAR_X12, x, y, slot, slot * 12);
            } else if (sidebarStyle == SidebarStyle.TILED_X1) {
                for (int i = 0; i < 12; i++) {
                    drawTexture(graphics, SIDE_HOTBAR_X1, x, y + i * slot, slot, slot);
                }
            } else {
                for (int i = 0; i < 12; i++) {
                    graphics.blitSprite(VANILLA_HOTBAR, 182, 22, 1, 1, x, y + i * slot, slot, slot);
                }
            }
            if (selected >= 0 && selected < 12) {
                drawSelection(graphics, x, y + selected * slot, slot);
            }
        }

        /** Draw one radial slot background; x12 is a sidebar-only texture. */
        public void drawRadialSlot(GuiGraphics graphics, int x, int y, int slot) {
            if (radialUsesX1) {
                drawTexture(graphics, SIDE_HOTBAR_X1, x, y, slot, slot);
            } else {
                graphics.blitSprite(VANILLA_HOTBAR, 182, 22, 1, 1, x, y, slot, slot);
            }
        }

        /** Draw the one-pixel-inset selection frame used by both the sidebar and the radial. */
        public void drawSelection(GuiGraphics graphics, int slotX, int slotY, int slot) {
            if (customSelection) {
                drawTexture(graphics, SIDE_HOTBAR_SELECTION,
                        slotX - 1, slotY - 1, slot + 2, slot + 2);
            } else {
                graphics.blitSprite(VANILLA_SELECTION, 24, 24, 1, 1,
                        slotX - 1, slotY - 1, slot + 2, slot + 2);
            }
        }
    }

    /** Resolve the selection against the currently loaded client resource packs. */
    public static Selection resolve(ResourceManager resources) {
        return resolve(location -> resources.getResource(location).isPresent());
    }

    /** Vanilla sprites only: the settings' resource-pack application toggle was switched off. */
    public static Selection resolveVanilla() {
        return new Selection(SidebarStyle.VANILLA, false, false);
    }

    /** Pure selection table, separated from the resource manager so every priority pair is testable. */
    static Selection resolve(Predicate<ResourceLocation> exists) {
        boolean x1 = exists.test(SIDE_HOTBAR_X1);
        boolean x12 = exists.test(SIDE_HOTBAR_X12);
        SidebarStyle sidebarStyle = x12
                ? SidebarStyle.WHOLE_X12
                : x1 ? SidebarStyle.TILED_X1 : SidebarStyle.VANILLA;
        return new Selection(sidebarStyle, x1, exists.test(SIDE_HOTBAR_SELECTION));
    }

    /**
     * Map the complete PNG onto the destination rectangle, whatever the source resolution is.
     * The eight-argument overload uses the last two values only to normalise U/V; passing the
     * destination size as that normalisation basis makes the full 0..1 texture rectangle visible.
     */
    private static void drawTexture(GuiGraphics graphics, ResourceLocation texture,
                                    int x, int y, int width, int height) {
        graphics.blit(texture, x, y, 0.0f, 0.0f, width, height, width, height);
    }
}
