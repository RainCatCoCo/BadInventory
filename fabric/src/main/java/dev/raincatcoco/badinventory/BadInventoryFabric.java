package dev.raincatcoco.badinventory;

import dev.raincatcoco.badinventory.net.BarAvailablePayload;
import dev.raincatcoco.badinventory.net.BindingsSyncPayload;
import dev.raincatcoco.badinventory.net.BindItemPayload;
import dev.raincatcoco.badinventory.net.BindSlotPayload;
import dev.raincatcoco.badinventory.net.ClearAllPayload;
import dev.raincatcoco.badinventory.net.ClearSelectionPayload;
import dev.raincatcoco.badinventory.net.ClearSlotPayload;
import dev.raincatcoco.badinventory.net.HelloPayload;
import dev.raincatcoco.badinventory.net.SideBarCountsPayload;
import dev.raincatcoco.badinventory.net.SelectSlotPayload;
import dev.raincatcoco.badinventory.net.ServerHandlers;
import dev.raincatcoco.badinventory.platform.FabricServerPlatform;
import dev.raincatcoco.badinventory.platform.PlatformHolder;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/** Fabric entry point. All gameplay logic lives in the common module. */
public class BadInventoryFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        PlatformHolder.install(new FabricServerPlatform());
        dev.raincatcoco.badinventory.api.InventoryMergeApi.reloadConfig();

        PayloadTypeRegistry.playC2S().register(HelloPayload.ID, HelloPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(SelectSlotPayload.ID, SelectSlotPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(BindSlotPayload.ID, BindSlotPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(BindItemPayload.ID, BindItemPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(ClearSlotPayload.ID, ClearSlotPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(ClearAllPayload.ID, ClearAllPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(ClearSelectionPayload.ID, ClearSelectionPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(
                dev.raincatcoco.badinventory.net.PrioritySettingsPayload.ID,
                dev.raincatcoco.badinventory.net.PrioritySettingsPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(BarAvailablePayload.ID, BarAvailablePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(BindingsSyncPayload.ID, BindingsSyncPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(SideBarCountsPayload.ID, SideBarCountsPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(HelloPayload.ID, (payload, context) ->
                context.server().execute(() -> ServerHandlers.onHello(context.player())));
        ServerPlayNetworking.registerGlobalReceiver(SelectSlotPayload.ID, (payload, context) ->
                context.server().execute(() -> ServerHandlers.onSelect(context.player(), payload.index())));
        ServerPlayNetworking.registerGlobalReceiver(BindSlotPayload.ID, (payload, context) ->
                context.server().execute(() ->
                        ServerHandlers.onBind(context.player(), payload.sideIndex(), payload.inventorySlot())));
        ServerPlayNetworking.registerGlobalReceiver(ClearSlotPayload.ID, (payload, context) ->
                context.server().execute(() -> ServerHandlers.onClearSlot(context.player(), payload.sideIndex())));
        ServerPlayNetworking.registerGlobalReceiver(ClearAllPayload.ID, (payload, context) ->
                context.server().execute(() -> ServerHandlers.onClearAll(context.player())));
        ServerPlayNetworking.registerGlobalReceiver(ClearSelectionPayload.ID, (payload, context) ->
                context.server().execute(() -> ServerHandlers.onClearSelection(context.player())));
        ServerPlayNetworking.registerGlobalReceiver(BindItemPayload.ID, (payload, context) ->
                context.server().execute(() -> ServerHandlers.onBindItem(context.player(), payload.sideIndex(), payload.stack())));
        ServerPlayNetworking.registerGlobalReceiver(
                dev.raincatcoco.badinventory.net.PrioritySettingsPayload.ID, (payload, context) ->
                        context.server().execute(() ->
                                dev.raincatcoco.badinventory.client.settings.PrioritySettingsSync
                                        .applyFromClient(payload.json())));

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if (Boolean.getBoolean("badinventory.devTest")) {
                DevSelfTest.setUp(handler.getPlayer());
            }
            ServerHandlers.resetCache(handler.getPlayer());
        ServerHandlers.sanitize(handler.getPlayer(),
                dev.raincatcoco.badinventory.core.BindingAccess.of(handler.getPlayer()));
        ServerHandlers.sync(handler.getPlayer(),
                    dev.raincatcoco.badinventory.core.BindingAccess.of(handler.getPlayer()));
        });
        // DISCONNECT is fired from Netty's channelInactive thread. Inventory/ME settlement touches
        // world state, so perform it on the server main thread while keeping the player reference.
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            net.minecraft.server.level.ServerPlayer player = handler.getPlayer();
            server.execute(() -> ServerHandlers.onLogout(player));
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> ServerHandlers.sync(
                newPlayer, dev.raincatcoco.badinventory.core.BindingAccess.of(newPlayer)));

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (var player : server.getPlayerList().getPlayers()) {
                dev.raincatcoco.badinventory.core.CreativeGhosts.tick(player);
                ServerHandlers.tick(player);
                if (Boolean.getBoolean("badinventory.devTest")) {
                    DevCreativeCheck.tick(player);
                    DevSwapCheck.tick(player);
                }
            }
            if (Boolean.getBoolean("badinventory.devTest")) {
                DevDelayedChecks.tick(server);
            }
        });

        DebugCommand.register();
        BadInventory.LOGGER.info("Bad Inventory (Fabric) initialized");
    }
}
