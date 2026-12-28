package dev.raincatcoco.badinventory.integration.me;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Optional Curios query used only for finding an equipped wireless terminal. The caller guards
 * this class behind {@code ModList.isLoaded("curios")}, so Curios types are never resolved when
 * the mod is absent.
 */
final class CuriosSlotQuery {
    private CuriosSlotQuery() {
    }

    /**
     * Every occupied Curios slot, in Curios' inventory-map iteration order. The location keeps
     * the Curios slot type and index for the existing ME diagnostic line.
     */
    static List<MeTerminals.LocatedStack> stacks(Player player) {
        Optional<ICuriosItemHandler> optional = CuriosApi.getCuriosInventory(player);
        if (optional.isEmpty()) {
            return List.of();
        }
        List<MeTerminals.LocatedStack> result = new ArrayList<>();
        for (Map.Entry<String, ICurioStacksHandler> entry : optional.get().getCurios().entrySet()) {
            String type = entry.getKey();
            ICurioStacksHandler handler = entry.getValue();
            if (handler == null) {
                continue;
            }
            IDynamicStackHandler stacks = handler.getStacks();
            if (stacks == null) {
                continue;
            }
            for (int index = 0; index < stacks.getSlots(); index++) {
                ItemStack stack = stacks.getStackInSlot(index);
                if (!stack.isEmpty()) {
                    int slot = index;
                    result.add(new MeTerminals.LocatedStack(stack, "curios[" + type + "/" + index + "]",
                            charged -> stacks.setStackInSlot(slot, charged)));
                }
            }
        }
        return List.copyOf(result);
    }
}
