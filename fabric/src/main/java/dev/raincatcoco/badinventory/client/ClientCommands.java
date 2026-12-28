package dev.raincatcoco.badinventory.client;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.minecraft.network.chat.Component;

/** Client-side commands: the availability hint can be silenced without disabling the check. */
public final class ClientCommands {
    private ClientCommands() {
    }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("badinv")
                        .then(ClientCommandManager.literal("hint")
                                .then(ClientCommandManager.literal("on").executes(context -> {
                                    ClientConfig.setHintEnabled(true);
                                    context.getSource().sendFeedback(
                                            Component.translatable("message.badinventory.hint_on"));
                                    return 1;
                                }))
                                .then(ClientCommandManager.literal("off").executes(context -> {
                                    ClientConfig.setHintEnabled(false);
                                    context.getSource().sendFeedback(
                                            Component.translatable("message.badinventory.hint_off"));
                                    return 1;
                                })))));
    }
}
