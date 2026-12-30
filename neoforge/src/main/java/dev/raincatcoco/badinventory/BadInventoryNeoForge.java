package dev.raincatcoco.badinventory;

import dev.raincatcoco.badinventory.command.DebugCommandTree;
import dev.raincatcoco.badinventory.core.BindingAccess;
import dev.raincatcoco.badinventory.net.BarAvailablePayload;
import dev.raincatcoco.badinventory.net.BindingsSyncPayload;
import dev.raincatcoco.badinventory.net.BindItemPayload;
import dev.raincatcoco.badinventory.net.BindSlotPayload;
import dev.raincatcoco.badinventory.net.ClearAllPayload;
import dev.raincatcoco.badinventory.net.ClearSelectionPayload;
import dev.raincatcoco.badinventory.net.ClearSlotPayload;
import dev.raincatcoco.badinventory.net.ClientHandlers;
import dev.raincatcoco.badinventory.net.HelloPayload;
import dev.raincatcoco.badinventory.net.PrioritySettingsPayload;
import dev.raincatcoco.badinventory.net.SideBarCountsPayload;
import dev.raincatcoco.badinventory.net.SelectSlotPayload;
import dev.raincatcoco.badinventory.net.ServerHandlers;
import dev.raincatcoco.badinventory.platform.NeoForgePlatform;
import dev.raincatcoco.badinventory.platform.PlatformHolder;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** NeoForge entry point. All gameplay logic lives in the common module. */
@Mod(BadInventory.MOD_ID)
public class BadInventoryNeoForge {
    public BadInventoryNeoForge(IEventBus modBus) {
        PlatformHolder.install(new NeoForgePlatform());
        dev.raincatcoco.badinventory.api.InventoryMergeApi.reloadConfig();
        dev.raincatcoco.badinventory.integration.backpack.BackpackIntegration.init();
        dev.raincatcoco.badinventory.integration.me.MeIntegration.init();
        modBus.addListener(this::registerPayloads);

        NeoForge.EVENT_BUS.addListener(this::onLogin);
        NeoForge.EVENT_BUS.addListener(this::onLogout);
        NeoForge.EVENT_BUS.addListener(this::onClone);
        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(this::onServerTick);
        BadInventory.LOGGER.info("Bad Inventory (NeoForge) initialized");
    }

    private void registerPayloads(RegisterPayloadHandlersEvent event) {
        // Optional: a client with this mod must still be able to join a vanilla server (or a
        // NeoForge server without the mod) and show the normal degraded state. Mandatory payloads
        // make NeoForge reject that connection during channel negotiation.
        PayloadRegistrar registrar = event.registrar("1").optional();
        registrar.playToServer(HelloPayload.ID, HelloPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> ServerHandlers.onHello((ServerPlayer) context.player())));
        registrar.playToServer(SelectSlotPayload.ID, SelectSlotPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> ServerHandlers.onSelect((ServerPlayer) context.player(), payload.index())));
        registrar.playToServer(BindItemPayload.ID, BindItemPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> ServerHandlers.onBindItem((ServerPlayer) context.player(),
                        payload.sideIndex(), payload.stack())));
        registrar.playToServer(BindSlotPayload.ID, BindSlotPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> ServerHandlers.onBind((ServerPlayer) context.player(),
                        payload.sideIndex(), payload.inventorySlot())));
        registrar.playToServer(ClearSlotPayload.ID, ClearSlotPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> ServerHandlers.onClearSlot((ServerPlayer) context.player(), payload.sideIndex())));
        registrar.playToServer(ClearAllPayload.ID, ClearAllPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> ServerHandlers.onClearAll((ServerPlayer) context.player())));
        registrar.playToServer(ClearSelectionPayload.ID, ClearSelectionPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> ServerHandlers.onClearSelection((ServerPlayer) context.player())));
        registrar.playToServer(PrioritySettingsPayload.ID, PrioritySettingsPayload.CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        dev.raincatcoco.badinventory.client.settings.PrioritySettingsSync
                                .applyFromClient(payload.json())));
        registrar.playToClient(SideBarCountsPayload.ID, SideBarCountsPayload.CODEC,
                (payload, context) -> ClientHandlers.onSideBarCounts(payload.counts()));
        registrar.playToClient(BarAvailablePayload.ID, BarAvailablePayload.CODEC,
                (payload, context) -> ClientHandlers.onBarAvailable(payload.available()));
        registrar.playToClient(BindingsSyncPayload.ID, BindingsSyncPayload.CODEC,
                (payload, context) -> ClientHandlers.onBindingsSync(payload.revision(), payload.selected(),
                        payload.bindings(), context.player().registryAccess()));
    }

    private void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (Boolean.getBoolean("badinventory.devTest")) {
            DevSelfTest.setUp(player);
        }
        ServerHandlers.resetCache(player);
        ServerHandlers.sanitize(player, BindingAccess.of(player));
        ServerHandlers.sync(player, BindingAccess.of(player));
    }

    private void onClone(PlayerEvent.Clone event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ServerHandlers.resetCache(player);
        ServerHandlers.sanitize(player, BindingAccess.of(player));
        ServerHandlers.sync(player, BindingAccess.of(player));
        }
    }

    private void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ServerHandlers.onLogout(player);
        }
    }

    private void onServerTick(ServerTickEvent.Post event) {
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            dev.raincatcoco.badinventory.core.CreativeGhosts.tick(player);
            dev.raincatcoco.badinventory.integration.backpack.BackpackIntegration.tick(player);
            DevInventoryMergeApiCheck.tick(player);
            ServerHandlers.tick(player);
            if (Boolean.getBoolean("badinventory.devTest")) {
                DevCreativeCheck.tick(player);
                DevSwapCheck.tick(player);
            }
        }
        if (Boolean.getBoolean("badinventory.devTest")) {
            DevDelayedChecks.tick(event.getServer());
            for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
                try {
                    dev.raincatcoco.badinventory.integration.backpack.DevBackpackCheck.tick(player);
                } catch (RuntimeException e) {
                    dev.raincatcoco.badinventory.BadInventory.LOGGER.warn(
                            "[devTest] backpack check threw: {}", e.toString());
                }
                try {
                    dev.raincatcoco.badinventory.integration.me.DevMeCheck.tick(player);
                } catch (RuntimeException e) {
                    dev.raincatcoco.badinventory.BadInventory.LOGGER.warn(
                            "[devTest] me check threw: {}", e.toString());
                }
            }
        }
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(DebugCommandTree.build());
    }
}
