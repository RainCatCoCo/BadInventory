package dev.raincatcoco.badinventory.client;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

/** Client-side {@code /badinv hint on|off}. */
public final class ClientCommandsNeoForge {
    private ClientCommandsNeoForge() {
    }

    public static void register() {
        // Commands are attached when the dispatcher is available; see attach().
    }

    public static void attach(CommandDispatcher<net.minecraft.commands.CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("badinv")
                .then(Commands.literal("hint")
                        .then(Commands.literal("on").executes(context -> {
                            ClientConfig.setHintEnabled(true);
                            context.getSource().sendSuccess(
                                    () -> Component.translatable("message.badinventory.hint_on"), false);
                            return 1;
                        }))
                        .then(Commands.literal("off").executes(context -> {
                            ClientConfig.setHintEnabled(false);
                            context.getSource().sendSuccess(
                                    () -> Component.translatable("message.badinventory.hint_off"), false);
                            return 1;
                        }))));
    }
}
