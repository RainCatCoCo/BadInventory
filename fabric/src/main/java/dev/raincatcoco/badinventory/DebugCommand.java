package dev.raincatcoco.badinventory;

import dev.raincatcoco.badinventory.command.DebugCommandTree;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;

/** Fabric registration of the shared /badinv tree. */
public final class DebugCommand {
    private DebugCommand() {
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(DebugCommandTree.build()));
    }
}
