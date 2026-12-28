package dev.raincatcoco.badinventory.client;

import dev.raincatcoco.badinventory.client.binding.ItemPicker;
import dev.raincatcoco.badinventory.client.hud.SideBarTextures;
import dev.raincatcoco.badinventory.client.radial.BuiltInRadials;
import dev.raincatcoco.badinventory.client.radial.RadialStyle;
import dev.raincatcoco.badinventory.client.radial.RadialStyleLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/**
 * Warms the resources and item data read on the first open of the radial/bind chooser:
 * built-in registrations, the resource-pack style JSON, custom GUI textures and the picker lists.
 * It does not render or open anything.
 */
final class GuiAssetPreloadStep implements GuiPreloadStep {
    @Override
    public String id() {
        return "gui-assets-and-picker-data";
    }

    @Override
    public void preload(Minecraft client) {
        BuiltInRadials.register();
        RadialStyle style = RadialStyleLoader.current(client.getResourceManager());
        if (style.pattern().enabled()) {
            loadIfPresent(client, style.pattern().texture());
        }
        loadIfPresent(client, SideBarTextures.SIDE_HOTBAR_X1);
        loadIfPresent(client, SideBarTextures.SIDE_HOTBAR_X12);
        loadIfPresent(client, SideBarTextures.SIDE_HOTBAR_SELECTION);
        ItemPicker.refresh(client, client.getWindow().getGuiScaledHeight(), 12);
    }

    private static void loadIfPresent(Minecraft client, ResourceLocation texture) {
        if (client.getResourceManager().getResource(texture).isPresent()) {
            client.getTextureManager().getTexture(texture);
        }
    }
}
