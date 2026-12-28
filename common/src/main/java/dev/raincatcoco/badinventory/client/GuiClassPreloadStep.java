package dev.raincatcoco.badinventory.client;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;

import java.util.List;

/**
 * Preloads only the class definitions of GUI types, never instances or menus. Starts with this
 * mod's screen and Minecraft's shared screen/container-screen/widget bases. A new GUI type can be
 * appended to this list without any loading side effects.
 */
final class GuiClassPreloadStep implements GuiPreloadStep {
    private static final List<Class<?>> BUILT_IN_SCREEN_TYPES = List.of(
            RadialScreen.class,
            InventoryScreen.class,
            AbstractContainerScreen.class,
            AbstractWidget.class,
            Screen.class);

    @Override
    public String id() {
        return "gui-class-definitions";
    }

    @Override
    public void preload(net.minecraft.client.Minecraft client) {
        for (Class<?> screenType : BUILT_IN_SCREEN_TYPES) {
            ScreenClassPreload.load(screenType);
        }
    }
}
