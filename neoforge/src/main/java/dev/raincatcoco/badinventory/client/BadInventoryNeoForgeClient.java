package dev.raincatcoco.badinventory.client;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.client.hud.SideBarHud;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

/** NeoForge client glue: registrations only, all behaviour lives in the common module. */
@EventBusSubscriber(modid = BadInventory.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BadInventoryNeoForgeClient {
    private BadInventoryNeoForgeClient() {
    }

    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        ClientConfig.load();
        dev.raincatcoco.badinventory.client.radial.BuiltInRadials.register();
        ClientCommandsNeoForge.register();
    }

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        Keybinds.toggle = new KeyMapping(
                "key.badinventory.toggle",
                GLFW.GLFW_KEY_CAPS_LOCK,
                "key.categories.badinventory");
        event.register(Keybinds.toggle);
    }

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        // The vanilla hotbar lives in NeoForge's layered GUI; registering above it keeps the side
        // bar in the HUD pass, and SideBarHud itself raises the count text's z so it stays on top.
        event.registerAboveAll(
                ResourceLocation.fromNamespaceAndPath(BadInventory.MOD_ID, "sidebar"),
                (guiGraphics, deltaTracker) -> SideBarHud.render(guiGraphics, deltaTracker));
    }
}
