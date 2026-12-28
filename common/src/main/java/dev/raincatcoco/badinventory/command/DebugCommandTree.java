package dev.raincatcoco.badinventory.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.raincatcoco.badinventory.core.BindingAccess;
import dev.raincatcoco.badinventory.core.BorrowService;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** The {@code /badinv} command tree, shared by both loaders. */
public final class DebugCommandTree {
    private DebugCommandTree() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("badinv")
                .then(Commands.literal("debug").requires(source -> source.hasPermission(2))
                        .executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            PlayerBindings bindings = BindingAccess.of(player);
                            if (bindings == null) {
                                return 0;
                            }
                            int bound = 0;
                            for (int i = 0; i < PlayerBindings.SLOT_COUNT; i++) {
                                if (!bindings.isEmpty(i)) {
                                    bound++;
                                }
                            }
                            final int boundCount = bound;
                            final int selected = bindings.selected();
                            final int revision = bindings.revision();
                            ItemStack borrowedStack = BorrowService.resolve(player, bindings);
                            final int borrowedSlot = BorrowService.indexOf(player.getInventory(), borrowedStack);
                            final String borrowedName = borrowedStack.getHoverName().getString();
                            final int borrowedCount = borrowedStack.getCount();
                            context.getSource().sendSuccess(() -> Component.literal(
                                            "selected=" + selected
                                                    + " bound=" + boundCount
                                                    + " revision=" + revision
                                                    + " borrowedSlot=" + borrowedSlot
                                                    + " borrowed=" + borrowedName
                                                    + " x" + borrowedCount)
                                    .withStyle(ChatFormatting.GRAY), false);
                            return 1;
                        }))
                .then(Commands.literal("save").executes(context -> {
                    if (!Boolean.getBoolean("badinventory.devTest")) {
                        return 0;
                    }
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    player.server.getPlayerList().saveAll();
                    context.getSource().sendSuccess(
                            () -> Component.literal("badinventory: saved").withStyle(ChatFormatting.GRAY), false);
                    return 1;
                }));
    }
}
