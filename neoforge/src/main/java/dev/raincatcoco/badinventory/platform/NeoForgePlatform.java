package dev.raincatcoco.badinventory.platform;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.network.PacketDistributor;

import java.nio.file.Path;

/** NeoForge platform implementation. */
public class NeoForgePlatform implements Platform {
    @Override
    public Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        try {
            PacketDistributor.sendToServer(payload);
        } catch (UnsupportedOperationException ignored) {
            // NeoForge throws when an optional payload channel was not negotiated. That is the
            // expected degraded connection to a server without this mod; no hello/selection may be
            // sent there, and the client will simply keep the side bar hidden.
        }
    }

    @Override
    public void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        PacketDistributor.sendToPlayer(player, payload);
    }
}
