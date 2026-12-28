package dev.raincatcoco.badinventory.client.jei;

import dev.raincatcoco.badinventory.BadInventory;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Publishes "the item under the cursor in JEI" to the common module, so F1-F12 can bind side slots
 * straight from the recipe list. Discovered by JEI through the {@link JeiPlugin} annotation.
 */
@JeiPlugin
public class JeiNeoForgePlugin implements IModPlugin {
    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath(BadInventory.MOD_ID, "jei_bridge");
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        dev.raincatcoco.badinventory.client.binding.BookmarkBridge.install(runtime);
        HoveredItemBridge.install(() -> {
            ItemStack hovered = runtime.getIngredientListOverlay().getIngredientUnderMouse(VanillaTypes.ITEM_STACK);
            return hovered == null ? ItemStack.EMPTY : hovered;
        });
        if (Boolean.getBoolean("badinventory.devTest")) {
            try {
                BadInventory.LOGGER.info("[devTest] JEI overlay: displayed={} bookmarks={}",
                        runtime.getIngredientListOverlay().isListDisplayed(),
                        dev.raincatcoco.badinventory.client.binding.Bookmarks.items().size());
            } catch (RuntimeException e) {
                BadInventory.LOGGER.warn("[devTest] JEI overlay not queryable yet: {}", e.toString());
            }
        }
        BadInventory.LOGGER.info("JEI bridge ready: F1-F12 bind from the recipe list");
    }

    @Override
    public void onRuntimeUnavailable() {
        HoveredItemBridge.uninstall();
    }
}
