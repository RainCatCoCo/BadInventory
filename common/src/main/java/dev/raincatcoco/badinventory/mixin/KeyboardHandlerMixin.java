package dev.raincatcoco.badinventory.mixin;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.client.ClientState;
import dev.raincatcoco.badinventory.client.ClientInputSettings;
import dev.raincatcoco.badinventory.client.HoverBinder;
import dev.raincatcoco.badinventory.client.radial.RadialLock;
import dev.raincatcoco.badinventory.client.jei.HoveredItemBridge;
import dev.raincatcoco.badinventory.net.SelectSlotPayload;
import dev.raincatcoco.badinventory.platform.PlatformHolder;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While the side bar is armed, F1-F12 belong to it: every F-key event (press, repeat and release)
 * is cancelled so F1/F2/F3/F5/F11 never reach the vanilla debug/F-key handling.
 *
 * <p>Inside a GUI the screenshot key is moved to Shift+F2. Vanilla grabs the screenshot on the F2
 * press and returns immediately, so the screen never receives the key - the hover binding for slot
 * 2 could never fire. Handling that press here does both: no screenshot, and the hovered slot is
 * bound.</p>
 */
@Mixin(KeyboardHandler.class)
public class KeyboardHandlerMixin {
    /** Pressed slot-key main codes; releases stay swallowed even if combo modifiers release first. */
    private static final java.util.Set<Integer> badinventory$activeSlotKeys = new java.util.HashSet<>();

    /**
     * Remembers when the toggle key physically went down. The tap window (and the moment the
     * radial is revealed) is timed from this press, so a late client tick cannot stretch it
     * (ADR-0029).
     */
    @Inject(method = "keyPress", at = @At("HEAD"))
    private void badinventory$noteTogglePress(long window, int key, int scancode, int action, int modifiers,
                                              CallbackInfo ci) {
        if (action != GLFW.GLFW_PRESS) {
            return;
        }
        if (dev.raincatcoco.badinventory.client.Keybinds.toggle() == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen == null && ClientInputSettings.isToggleKey(key, scancode, modifiers)) {
            dev.raincatcoco.badinventory.client.ClientLoop.onToggleKeyPress(minecraft);
        }
    }

    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void badinventory$maskFunctionKeys(long window, int key, int scancode, int action, int modifiers,
                                               CallbackInfo ci) {
        boolean tracked = badinventory$activeSlotKeys.contains(key);
        if (!ClientState.isArmed() && !tracked) {
            return;
        }
        int slot = ClientInputSettings.slotForKey(key, modifiers);
        if (slot < 0 && !tracked) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen != null) {
            return;
        }
        if (action == GLFW.GLFW_PRESS && !tracked) {
            badinventory$activeSlotKeys.add(key);
            if (!RadialLock.executeLockedSlot(slot)) {
                PlatformHolder.get().sendToServer(new SelectSlotPayload(slot));
                ClientState.selectOptimistically(slot);
                if (Boolean.getBoolean("badinventory.devTest")) {
                    dev.raincatcoco.badinventory.BadInventory.LOGGER.info(
                            "[devTest] masked F{} press (selection sent)", slot + 1);
                }
            } else if (Boolean.getBoolean("badinventory.devTest")) {
                dev.raincatcoco.badinventory.BadInventory.LOGGER.info(
                        "[devTest] masked F{} press (locked radial option executed)", slot + 1);
            }
        }
        if (action == GLFW.GLFW_RELEASE) {
            badinventory$activeSlotKeys.remove(key);
        }
        // Also swallow release/repeat: vanilla toggles the debug overlay on F3's release path.
        ci.cancel();
    }

    /** In a GUI, plain F2 binds the hovered slot; Shift+F2 still takes the screenshot. */
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void badinventory$screenshotInGui(long window, int key, int scancode, int action, int modifiers,
                                              CallbackInfo ci) {
        if (action != GLFW.GLFW_PRESS || !ClientState.isBarAvailable()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen == null) {
            return;
        }
        // Recipe viewer hover wins over the slot under the cursor: the player is pointing at the
        // JEI list, and the slot behind it is not what they mean.
        int jeiSlot = ClientInputSettings.slotForKey(key, modifiers);
        if (jeiSlot >= 0 && jeiSlot < 12) {
            ItemStack hovered = HoveredItemBridge.hovered();
            if (!hovered.isEmpty()) {
                HoverBinder.bind(jeiSlot, hovered, "JEI");
                ci.cancel();
                return;
            }
        }

        if (jeiSlot < 0 || !minecraft.options.keyScreenshot.matches(key, scancode)) {
            return;
        }
        if (minecraft.screen instanceof AbstractContainerScreen<?> container) {
            HoverBinder.tryBind(((HoveredSlotAccessor) container).badinventory$hoveredSlot(), key, modifiers);
        }
        if (Boolean.getBoolean("badinventory.devTest")) {
            BadInventory.LOGGER.info(
                    "[devTest] F2 in GUI: screenshot suppressed, hovered slot handled");
        }
        ci.cancel();
    }
}
