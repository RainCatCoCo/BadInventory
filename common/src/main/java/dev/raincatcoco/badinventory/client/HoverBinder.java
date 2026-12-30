package dev.raincatcoco.badinventory.client;

import dev.raincatcoco.badinventory.core.Bindable;
import dev.raincatcoco.badinventory.net.BindItemPayload;
import dev.raincatcoco.badinventory.platform.PlatformHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * F1-F12 in a container screen binds the hovered <em>item</em> - never a slot, never a GUI position.
 *
 * <p>The binding is an item identity, so what the player binds is the thing they are pointing at,
 * wherever it ends up later.</p>
 */
public final class HoverBinder {
    private HoverBinder() {
    }

    public static boolean tryBind(Slot hoveredSlot, int keyCode) {
        return tryBind(hoveredSlot, keyCode, 0);
    }

    public static boolean tryBind(Slot hoveredSlot, int keyCode, int modifiers) {
        int sideSlot = ClientInputSettings.slotForKey(keyCode, modifiers);
        if (sideSlot < 0) {
            return false;
        }
        Slot slot = DevHover.override != null ? DevHover.override : hoveredSlot;
        if (slot == null || !slot.hasItem()) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return false;
        }
        ItemStack stack = slot.getItem();
        return bind(sideSlot, stack, "GUI");
    }

    /**
     * Z: bind the hovered item to whichever side slot is selected. F keys stay the precise path
     * (they name the slot), this is the "just put this here" path.
     */
    public static boolean quickBind(Slot hovered, int keyCode) {
        if (keyCode != GLFW.GLFW_KEY_Z) {
            return false;
        }
        int selected = ClientState.bindings().selected();
        if (selected < 0 || hovered == null || !hovered.hasItem()) {
            return false;
        }
        return bind(selected, hovered.getItem(), "Z");
    }

    /** Sends an identity binding for {@code stack}, refusing what the side bar does not accept. */
    public static boolean bind(int sideSlot, ItemStack stack, String source) {
        String refusal = Bindable.refusal(stack);
        if (!refusal.isEmpty()) {
            if (Boolean.getBoolean("badinventory.devTest")) {
                dev.raincatcoco.badinventory.BadInventory.LOGGER.info(
                        "[devTest] {} bind refused: side={} item={} reason={}", source, sideSlot,
                        stack.getHoverName().getString(), refusal);
            }
            return false;
        }
        PlatformHolder.get().sendToServer(new BindItemPayload(sideSlot, stack.copyWithCount(1)));
        if (Boolean.getBoolean("badinventory.devTest")) {
            dev.raincatcoco.badinventory.BadInventory.LOGGER.info("[devTest] {} bind: side={} item={}",
                    source, sideSlot, stack.getHoverName().getString());
        }
        return true;
    }
}
