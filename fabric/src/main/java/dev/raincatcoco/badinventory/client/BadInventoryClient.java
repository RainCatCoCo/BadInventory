package dev.raincatcoco.badinventory.client;

import dev.raincatcoco.badinventory.client.hud.SideBarHud;
import dev.raincatcoco.badinventory.net.BarAvailablePayload;
import dev.raincatcoco.badinventory.net.BindingsSyncPayload;
import dev.raincatcoco.badinventory.net.ClientHandlers;
import dev.raincatcoco.badinventory.net.SideBarCountsPayload;
import dev.raincatcoco.badinventory.platform.FabricClientPlatform;
import dev.raincatcoco.badinventory.platform.PlatformHolder;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;

/** Fabric client glue: registrations only, all behaviour lives in the common module. */
public class BadInventoryClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        PlatformHolder.install(new FabricClientPlatform());
        dev.raincatcoco.badinventory.api.InventoryMergeApi.reloadConfig();
        ClientConfig.load();
        dev.raincatcoco.badinventory.client.radial.BuiltInRadials.register();
        ClientCommands.register();
        Keybinds.toggle = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.badinventory.toggle",
                GLFW.GLFW_KEY_CAPS_LOCK,
                "key.categories.badinventory"));

        ClientPlayNetworking.registerGlobalReceiver(BarAvailablePayload.ID, (payload, context) ->
                ClientHandlers.onBarAvailable(payload.available()));
        ClientPlayNetworking.registerGlobalReceiver(SideBarCountsPayload.ID, (payload, context) ->
                ClientHandlers.onSideBarCounts(payload.counts()));
        ClientPlayNetworking.registerGlobalReceiver(BindingsSyncPayload.ID, (payload, context) ->
                ClientHandlers.onBindingsSync(payload.revision(), payload.selected(), payload.bindings(),
                        context.client().level.registryAccess()));

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> ClientLoop.onJoin(client));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientLoop.onDisconnect());
        ClientTickEvents.END_CLIENT_TICK.register(ClientLoop::tick);
        HudRenderCallback.EVENT.register(SideBarHud::render);
    }
}
