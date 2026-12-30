package dev.raincatcoco.badinventory.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.raincatcoco.badinventory.mixin.KeyMappingAccessor;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/**
 * Configurable keyboard and mouse gestures owned by the mod.
 *
 * <p>Keyboard values are packed as {@code keyCode | modifiers << 16}; older unscaled integer
 * values simply mean "no modifier". {@link #comboName(int)} renders Ctrl/Alt/Shift/Super
 * combinations for the settings UI and HUD prompts. Mouse gestures are a separate bijection
 * over the five supported mouse buttons.</p>
 */
public final class ClientInputSettings {
    public static final int SLOT_COUNT = 12;
    public static final int PICKER_LEFT = 0;
    public static final int PICKER_RIGHT = 1;
    public static final int PICKER_UP = 2;
    public static final int PICKER_DOWN = 3;
    public static final int PICKER_COUNT = 4;
    public static final int MODIFIER_MASK = GLFW.GLFW_MOD_SHIFT | GLFW.GLFW_MOD_CONTROL
            | GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_SUPER;

    /** Mouse gesture actions, in the order shown by the settings screen. */
    public enum MouseAction {
        PRIMARY, SECONDARY, AUX, SCROLL_UP, SCROLL_DOWN
    }

    public static final int MOUSE_ACTION_COUNT = MouseAction.values().length;

    private ClientInputSettings() {
    }

    public static int normalizeModifiers(int modifiers) {
        return modifiers & MODIFIER_MASK;
    }

    public static int packCombo(int keyCode, int modifiers) {
        return (keyCode & 0xFFFF) | (normalizeModifiers(modifiers) << 16);
    }

    public static int comboKey(int packed) {
        return packed & 0xFFFF;
    }

    public static int comboModifiers(int packed) {
        return (packed >>> 16) & MODIFIER_MASK;
    }

    public static int slotCombo(int slot) {
        return slot >= 0 && slot < SLOT_COUNT ? ClientConfig.slotKeys()[slot]
                : packCombo(GLFW.GLFW_KEY_UNKNOWN, 0);
    }

    public static int slotKey(int slot) {
        return comboKey(slotCombo(slot));
    }

    public static int slotModifiers(int slot) {
        return comboModifiers(slotCombo(slot));
    }

    /** Exact key+modifier lookup; a plain key does not match a combo that also requires a modifier. */
    public static int slotForKey(int keyCode, int modifiers) {
        int packed = packCombo(keyCode, modifiers);
        int[] keys = ClientConfig.slotKeys();
        for (int i = 0; i < keys.length; i++) {
            if (keys[i] == packed) {
                return i;
            }
        }
        return -1;
    }

    public static int slotForKey(int keyCode) {
        return slotForKey(keyCode, 0);
    }

    public static boolean setSlotCombo(int slot, int packed) {
        int keyCode = comboKey(packed);
        int modifiers = comboModifiers(packed);
        if (slot < 0 || slot >= SLOT_COUNT || keyCode < 1 || keyCode > GLFW.GLFW_KEY_LAST
                || keyCode == GLFW.GLFW_KEY_UNKNOWN || (packed >>> 16 & ~MODIFIER_MASK) != 0) {
            return false;
        }
        packed = packCombo(keyCode, modifiers);
        int[] keys = ClientConfig.slotKeys();
        int previous = keys[slot];
        int peer = slotForKey(keyCode, modifiers);
        if (peer == slot) {
            return true;
        }
        keys[slot] = packed;
        if (peer >= 0) {
            keys[peer] = previous;
        }
        ClientConfig.setSlotKeys(keys);
        return true;
    }

    public static boolean setSlotKey(int slot, int keyCode, int modifiers) {
        return setSlotCombo(slot, packCombo(keyCode, modifiers));
    }

    /** Assigns a plain (unmodified) keyboard key to a side slot; duplicates swap. */
    public static boolean setSlotKey(int slot, int keyCode) {
        return setSlotCombo(slot, packCombo(keyCode, 0));
    }

    public static int pickerKey(int action) {
        return action >= 0 && action < PICKER_COUNT ? ClientConfig.pickerKeys()[action] : GLFW.GLFW_KEY_UNKNOWN;
    }

    /** The four picker/page keys form a permutation of 1–4; choosing a used one swaps. */
    public static boolean setPickerKey(int action, int keyCode) {
        if (action < 0 || action >= PICKER_COUNT
                || keyCode < GLFW.GLFW_KEY_1 || keyCode > GLFW.GLFW_KEY_4) {
            return false;
        }
        int[] keys = ClientConfig.pickerKeys();
        int previous = keys[action];
        if (keyCode == previous) {
            return true;
        }
        for (int i = 0; i < keys.length; i++) {
            if (keys[i] == keyCode) {
                keys[i] = previous;
                break;
            }
        }
        keys[action] = keyCode;
        ClientConfig.setPickerKeys(keys);
        return true;
    }

    public static int mouseButton(int action) {
        return action >= 0 && action < MOUSE_ACTION_COUNT
                ? ClientConfig.mouseButtons()[action] : GLFW.GLFW_MOUSE_BUTTON_LEFT;
    }

    /** The five mouse gesture actions map bijectively to left/right/middle/side1/side2. */
    public static boolean setMouseButton(int action, int button) {
        if (action < 0 || action >= MOUSE_ACTION_COUNT
                || button < GLFW.GLFW_MOUSE_BUTTON_LEFT || button > GLFW.GLFW_MOUSE_BUTTON_5) {
            return false;
        }
        int[] buttons = ClientConfig.mouseButtons();
        int previous = buttons[action];
        if (button == previous) {
            return true;
        }
        for (int i = 0; i < buttons.length; i++) {
            if (buttons[i] == button) {
                buttons[i] = previous;
                break;
            }
        }
        buttons[action] = button;
        ClientConfig.setMouseButtons(buttons);
        return true;
    }

    public static MouseAction mouseAction(int physicalButton) {
        int[] buttons = ClientConfig.mouseButtons();
        for (int i = 0; i < buttons.length; i++) {
            if (buttons[i] == physicalButton) {
                return MouseAction.values()[i];
            }
        }
        return null;
    }

    public static String keyName(int keyCode) {
        if (keyCode <= 0) {
            return "—";
        }
        return InputConstants.Type.KEYSYM.getOrCreate(keyCode).getDisplayName().getString();
    }

    /** Modifier-prefixed display name for a packed key combo. */
    public static String comboName(int packed) {
        int keyCode = comboKey(packed);
        int modifiers = comboModifiers(packed);
        String name = keyName(keyCode);
        if (modifiers == 0) {
            return name;
        }
        StringBuilder out = new StringBuilder();
        if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0) {
            out.append("Ctrl+");
        }
        if ((modifiers & GLFW.GLFW_MOD_ALT) != 0) {
            out.append("Alt+");
        }
        if ((modifiers & GLFW.GLFW_MOD_SHIFT) != 0) {
            out.append("Shift+");
        }
        if ((modifiers & GLFW.GLFW_MOD_SUPER) != 0) {
            out.append("Super+");
        }
        return out.append(name).toString();
    }

    public static String numberKeyName(int keyCode) {
        return keyCode >= GLFW.GLFW_KEY_1 && keyCode <= GLFW.GLFW_KEY_4
                ? String.valueOf(keyCode - GLFW.GLFW_KEY_0) : keyName(keyCode);
    }

    public static String mouseButtonName(int button) {
        return switch (button) {
            case GLFW.GLFW_MOUSE_BUTTON_LEFT -> "左键";
            case GLFW.GLFW_MOUSE_BUTTON_RIGHT -> "右键";
            case GLFW.GLFW_MOUSE_BUTTON_MIDDLE -> "中键";
            case GLFW.GLFW_MOUSE_BUTTON_4 -> "侧键 4";
            case GLFW.GLFW_MOUSE_BUTTON_5 -> "侧键 5";
            default -> "—";
        };
    }

    public static String mouseActionName(MouseAction action) {
        return switch (action) {
            case PRIMARY -> "主操作";
            case SECONDARY -> "取消/清空";
            case AUX -> "中键绑定/锁定";
            case SCROLL_UP -> "上滚";
            case SCROLL_DOWN -> "下滚";
        };
    }

    /** Side-slot key prompt shown at the left edge of the HUD slot while armed. */
    public static String slotPrompt(int slot) {
        return comboName(slotCombo(slot));
    }

    public static String toggleKeyName() {
        KeyMapping toggle = Keybinds.toggle();
        if (toggle == null) {
            return "—";
        }
        InputConstants.Key key = ((KeyMappingAccessor) (Object) toggle).badinventory$key();
        if (key.getType() != InputConstants.Type.KEYSYM) {
            return toggle.getTranslatedKeyMessage().getString();
        }
        return comboName(packCombo(key.getValue(), ClientConfig.toggleModifiers()));
    }

    public static int toggleKeyCode() {
        KeyMapping toggle = Keybinds.toggle();
        if (toggle == null) {
            return GLFW.GLFW_KEY_UNKNOWN;
        }
        return ((KeyMappingAccessor) (Object) toggle).badinventory$key().getValue();
    }

    public static int toggleModifiers() {
        return ClientConfig.toggleModifiers();
    }

    public static int toggleCombo() {
        return packCombo(toggleKeyCode(), toggleModifiers());
    }

    public static boolean isToggleKey(int keyCode, int scanCode, int modifiers) {
        KeyMapping toggle = Keybinds.toggle();
        if (toggle == null) {
            return false;
        }
        InputConstants.Key key = ((KeyMappingAccessor) (Object) toggle).badinventory$key();
        return key.getType() == InputConstants.Type.KEYSYM
                && key.getValue() == keyCode
                && normalizeModifiers(modifiers) == toggleModifiers();
    }

    public static boolean isToggleKey(int keyCode, int scanCode) {
        return isToggleKey(keyCode, scanCode, 0);
    }

    public static boolean isModifierKey(int keyCode) {
        return switch (keyCode) {
            case GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_RIGHT_SHIFT,
                 GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_RIGHT_CONTROL,
                 GLFW.GLFW_KEY_LEFT_ALT, GLFW.GLFW_KEY_RIGHT_ALT,
                 GLFW.GLFW_KEY_LEFT_SUPER, GLFW.GLFW_KEY_RIGHT_SUPER -> true;
            default -> false;
        };
    }

    /** Whether the toggle's exact key + modifier combination is physically held right now. */
    public static boolean toggleComboPhysicallyHeld() {
        KeyMapping toggle = Keybinds.toggle();
        if (toggle == null) {
            return false;
        }
        long window = Minecraft.getInstance().getWindow().getWindow();
        InputConstants.Key key = ((KeyMappingAccessor) (Object) toggle).badinventory$key();
        if (key.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS
                    && modifiersHeld(window, toggleModifiers());
        }
        if (key.getType() != InputConstants.Type.KEYSYM) {
            return false;
        }
        return InputConstants.isKeyDown(window, key.getValue())
                && modifiersHeld(window, toggleModifiers());
    }

    public static boolean modifiersHeld(long window, int modifiers) {
        int held = 0;
        if (isDown(window, GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_RIGHT_SHIFT)) {
            held |= GLFW.GLFW_MOD_SHIFT;
        }
        if (isDown(window, GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_RIGHT_CONTROL)) {
            held |= GLFW.GLFW_MOD_CONTROL;
        }
        if (isDown(window, GLFW.GLFW_KEY_LEFT_ALT, GLFW.GLFW_KEY_RIGHT_ALT)) {
            held |= GLFW.GLFW_MOD_ALT;
        }
        if (isDown(window, GLFW.GLFW_KEY_LEFT_SUPER, GLFW.GLFW_KEY_RIGHT_SUPER)) {
            held |= GLFW.GLFW_MOD_SUPER;
        }
        return held == normalizeModifiers(modifiers);
    }

    private static boolean isDown(long window, int left, int right) {
        return GLFW.glfwGetKey(window, left) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(window, right) == GLFW.GLFW_PRESS;
    }

    /** Assigns a plain (unmodified) keyboard key to the toggle KeyMapping. */
    public static boolean setToggleKey(int keyCode) {
        return setToggleCombo(packCombo(keyCode, 0));
    }

    /** Assigns a packed key+modifier combo to the real KeyMapping and persists options.txt. */
    public static boolean setToggleCombo(int packed) {
        int keyCode = comboKey(packed);
        int modifiers = comboModifiers(packed);
        if (keyCode < 1 || keyCode > GLFW.GLFW_KEY_LAST || keyCode == GLFW.GLFW_KEY_UNKNOWN
                || (packed >>> 16 & ~MODIFIER_MASK) != 0) {
            return false;
        }
        KeyMapping toggle = Keybinds.toggle();
        if (toggle == null) {
            return false;
        }
        ((KeyMappingAccessor) (Object) toggle).badinventory$setKey(
                InputConstants.Type.KEYSYM.getOrCreate(keyCode));
        ClientConfig.setToggleModifiers(modifiers);
        KeyMapping.resetMapping();
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options != null) {
            minecraft.options.save();
        }
        return true;
    }

    /** Restores all key settings and the vanilla-registered toggle key. */
    public static void resetDefaults() {
        ClientConfig.resetKeySettings();
        KeyMapping toggle = Keybinds.toggle();
        if (toggle != null) {
            ((KeyMappingAccessor) (Object) toggle).badinventory$setKey(
                    InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_CAPS_LOCK));
            KeyMapping.resetMapping();
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.options != null) {
                minecraft.options.save();
            }
        }
    }
}
