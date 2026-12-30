package dev.raincatcoco.badinventory.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.raincatcoco.badinventory.platform.PlatformHolder;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Client-only settings, stored as a small JSON file. */
public final class ClientConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = "badinventory-client.json";

    public static final int DEFAULT_RADIAL_SIZE_PERCENT = 100;
    private static final int[] DEFAULT_SLOT_KEYS = {
            GLFW.GLFW_KEY_F1, GLFW.GLFW_KEY_F2, GLFW.GLFW_KEY_F3, GLFW.GLFW_KEY_F4,
            GLFW.GLFW_KEY_F5, GLFW.GLFW_KEY_F6, GLFW.GLFW_KEY_F7, GLFW.GLFW_KEY_F8,
            GLFW.GLFW_KEY_F9, GLFW.GLFW_KEY_F10, GLFW.GLFW_KEY_F11, GLFW.GLFW_KEY_F12
    };
    private static final int[] DEFAULT_PICKER_KEYS = {
            GLFW.GLFW_KEY_1, GLFW.GLFW_KEY_3, GLFW.GLFW_KEY_2, GLFW.GLFW_KEY_4
    };
    private static final int[] DEFAULT_MOUSE_BUTTONS = {
            GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_MOUSE_BUTTON_RIGHT,
            GLFW.GLFW_MOUSE_BUTTON_MIDDLE, GLFW.GLFW_MOUSE_BUTTON_4, GLFW.GLFW_MOUSE_BUTTON_5
    };

    private static boolean hudVisible = true;
    private static int hudYOffset;
    private static int radialAnimationMs = 300;
    private static double radialCancelRadius = 0.15;
    private static int clearAllTimeoutMs = 3000;
    private static boolean hintEnabled = true;
    private static boolean guiPreload = true;

    // --- mod settings GUI state -------------------------------------------------------------
    private static int radialSizePercent = DEFAULT_RADIAL_SIZE_PERCENT;
    private static int wheelRgb = 0x000000;
    private static double wheelOpacity = 0.4;
    private static boolean wheelOutline;
    private static double wheelOutlineWidth = 1.0;
    private static int wheelOutlineColor = 0xFFFFFFFF;
    private static int selectionRgb = 0xFFFFFF;
    private static double selectionOpacity = 85.0 / 255.0;
    private static boolean selectionOutline;
    private static double selectionOutlineWidth = 1.0;
    private static int selectionOutlineColor = 0xFFFFFFFF;
    private static boolean applyResourcePackStyle = true;
    private static final Map<String, Boolean> PACK_FIELD_ENABLED = new HashMap<>();
    private static int[] slotKeys = DEFAULT_SLOT_KEYS.clone();
    private static int[] pickerKeys = DEFAULT_PICKER_KEYS.clone();
    private static int[] mouseButtons = DEFAULT_MOUSE_BUTTONS.clone();
    private static int toggleModifiers;

    private ClientConfig() {
    }

    public static void load() {
        Path path = PlatformHolder.get().configDir().resolve(FILE_NAME);
        if (!Files.exists(path)) {
            save();
            return;
        }
        try {
            JsonObject root = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), JsonObject.class);
            if (root == null) {
                return;
            }
            JsonObject hud = root.has("hud") ? root.getAsJsonObject("hud") : new JsonObject();
            if (hud.has("visible")) {
                hudVisible = hud.get("visible").getAsBoolean();
            }
            if (hud.has("yOffset")) {
                hudYOffset = hud.get("yOffset").getAsInt();
            }
            JsonObject radial = root.has("radial") ? root.getAsJsonObject("radial") : new JsonObject();
            if (radial.has("animationMs")) {
                int loaded = radial.get("animationMs").getAsInt();
                // Migrate the old 100ms default to the new, more readable 1s expansion.
                radialAnimationMs = (loaded == 100 || loaded == 1000) ? 300 : loaded;
            }
            if (radial.has("cancelRadius")) {
                radialCancelRadius = radial.get("cancelRadius").getAsDouble();
            }
            if (radial.has("clearAllTimeoutMs")) {
                clearAllTimeoutMs = radial.get("clearAllTimeoutMs").getAsInt();
            }
            if (root.has("hintEnabled")) {
                hintEnabled = root.get("hintEnabled").getAsBoolean();
            }
            if (root.has("guiPreload")) {
                guiPreload = root.get("guiPreload").getAsBoolean();
            }
            if (root.has("settings") && root.get("settings").isJsonObject()) {
                loadSettings(root.getAsJsonObject("settings"));
            }
        } catch (IOException | RuntimeException ignored) {
            // Keep defaults on a broken config.
        }
    }

    private static void loadSettings(JsonObject settings) {
        radialSizePercent = clamp(settings.has("radialSizePercent")
                        ? settings.get("radialSizePercent").getAsInt() : DEFAULT_RADIAL_SIZE_PERCENT,
                50, 150);
        JsonObject wheel = settings.has("wheel") && settings.get("wheel").isJsonObject()
                ? settings.getAsJsonObject("wheel") : new JsonObject();
        wheelRgb = finiteInt(wheel, "rgb", 0x000000, 0, 0xFFFFFF);
        wheelOpacity = finiteDouble(wheel, "opacity", 0.4, 0.0, 1.0);
        wheelOutline = bool(wheel, "outline", false);
        wheelOutlineWidth = finiteDouble(wheel, "outlineWidth", 1.0, 0.0, 16.0);
        wheelOutlineColor = (int) finiteLong(wheel, "outlineColor", 0xFFFFFFFFL);
        JsonObject selection = settings.has("selection") && settings.get("selection").isJsonObject()
                ? settings.getAsJsonObject("selection") : new JsonObject();
        selectionRgb = finiteInt(selection, "rgb", 0xFFFFFF, 0, 0xFFFFFF);
        selectionOpacity = finiteDouble(selection, "opacity", 85.0 / 255.0, 0.0, 1.0);
        selectionOutline = bool(selection, "outline", false);
        selectionOutlineWidth = finiteDouble(selection, "outlineWidth", 1.0, 0.0, 16.0);
        selectionOutlineColor = (int) finiteLong(selection, "outlineColor", 0xFFFFFFFFL);
        applyResourcePackStyle = bool(settings, "applyResourcePackStyle", true);
        PACK_FIELD_ENABLED.clear();
        if (settings.has("packFields") && settings.get("packFields").isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : settings.getAsJsonObject("packFields").entrySet()) {
                try {
                    PACK_FIELD_ENABLED.put(entry.getKey(), entry.getValue().getAsBoolean());
                } catch (RuntimeException ignored) {
                    // Skip malformed individual flags.
                }
            }
        }
        if (settings.has("keys") && settings.get("keys").isJsonObject()) {
            JsonObject keys = settings.getAsJsonObject("keys");
            slotKeys = readComboArray(keys, "slots", DEFAULT_SLOT_KEYS, 12);
            pickerKeys = readKeyArray(keys, "picker", DEFAULT_PICKER_KEYS, GLFW.GLFW_KEY_1, GLFW.GLFW_KEY_4, 4, true);
            mouseButtons = readKeyArray(keys, "mouse", DEFAULT_MOUSE_BUTTONS, GLFW.GLFW_MOUSE_BUTTON_LEFT,
                    GLFW.GLFW_MOUSE_BUTTON_5, 5, true);
            toggleModifiers = Math.max(0, Math.min(15,
                    finiteInt(keys, "toggleModifiers", 0, 0, 15)));
        }
    }

    public static void save() {
        JsonObject root = new JsonObject();
        JsonObject hud = new JsonObject();
        hud.addProperty("visible", hudVisible);
        hud.addProperty("yOffset", hudYOffset);
        JsonObject radial = new JsonObject();
        radial.addProperty("animationMs", radialAnimationMs);
        radial.addProperty("cancelRadius", radialCancelRadius);
        radial.addProperty("clearAllTimeoutMs", clearAllTimeoutMs);
        root.add("hud", hud);
        root.add("radial", radial);
        root.addProperty("hintEnabled", hintEnabled);
        root.addProperty("guiPreload", guiPreload);

        JsonObject settings = new JsonObject();
        settings.addProperty("radialSizePercent", radialSizePercent);
        JsonObject wheel = new JsonObject();
        wheel.addProperty("rgb", wheelRgb);
        wheel.addProperty("opacity", wheelOpacity);
        wheel.addProperty("outline", wheelOutline);
        wheel.addProperty("outlineWidth", wheelOutlineWidth);
        wheel.addProperty("outlineColor", wheelOutlineColor);
        settings.add("wheel", wheel);
        JsonObject selection = new JsonObject();
        selection.addProperty("rgb", selectionRgb);
        selection.addProperty("opacity", selectionOpacity);
        selection.addProperty("outline", selectionOutline);
        selection.addProperty("outlineWidth", selectionOutlineWidth);
        selection.addProperty("outlineColor", selectionOutlineColor);
        settings.add("selection", selection);
        settings.addProperty("applyResourcePackStyle", applyResourcePackStyle);
        JsonObject packFields = new JsonObject();
        for (Map.Entry<String, Boolean> entry : PACK_FIELD_ENABLED.entrySet()) {
            packFields.addProperty(entry.getKey(), entry.getValue());
        }
        settings.add("packFields", packFields);
        JsonObject keys = new JsonObject();
        keys.add("slots", toJsonArray(slotKeys));
        keys.add("picker", toJsonArray(pickerKeys));
        keys.add("mouse", toJsonArray(mouseButtons));
        keys.addProperty("toggleModifiers", toggleModifiers);
        settings.add("keys", keys);
        root.add("settings", settings);
        try {
            Path path = PlatformHolder.get().configDir().resolve(FILE_NAME);
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }

    public static boolean hudVisible() {
        return hudVisible;
    }

    public static int hudYOffset() {
        return hudYOffset;
    }

    public static int radialAnimationMs() {
        return radialAnimationMs;
    }

    public static double radialCancelRadius() {
        return radialCancelRadius;
    }

    public static int clearAllTimeoutMs() {
        return clearAllTimeoutMs;
    }

    public static boolean hintEnabled() {
        return hintEnabled;
    }

    public static void setHintEnabled(boolean value) {
        hintEnabled = value;
        save();
    }

    /**
     * Whether the client warms its built-in GUIs when a world is entered. Internal to the client
     * package: this is a switch, not public extension API.
     */
    static boolean guiPreloadEnabled() {
        return guiPreload;
    }

    // --- settings GUI accessors -------------------------------------------------------------

    public static int radialSizePercent() {
        return radialSizePercent;
    }

    public static void setRadialSizePercent(int value) {
        radialSizePercent = clamp(value, 50, 150);
        save();
    }

    public static int wheelRgb() {
        return wheelRgb;
    }

    public static void setWheelRgb(int value) {
        wheelRgb = value & 0xFFFFFF;
        save();
    }

    public static double wheelOpacity() {
        return wheelOpacity;
    }

    public static void setWheelOpacity(double value) {
        wheelOpacity = clamp(value, 0.0, 1.0);
        save();
    }

    public static boolean wheelOutline() {
        return wheelOutline;
    }

    public static void setWheelOutline(boolean value) {
        wheelOutline = value;
        save();
    }

    public static double wheelOutlineWidth() {
        return wheelOutlineWidth;
    }

    public static void setWheelOutlineWidth(double value) {
        wheelOutlineWidth = clamp(value, 0.0, 16.0);
        save();
    }

    public static int wheelOutlineColor() {
        return wheelOutlineColor;
    }

    public static void setWheelOutlineColor(int value) {
        wheelOutlineColor = value;
        save();
    }

    public static int selectionRgb() {
        return selectionRgb;
    }

    public static void setSelectionRgb(int value) {
        selectionRgb = value & 0xFFFFFF;
        save();
    }

    public static double selectionOpacity() {
        return selectionOpacity;
    }

    public static void setSelectionOpacity(double value) {
        selectionOpacity = clamp(value, 0.0, 1.0);
        save();
    }

    public static boolean selectionOutline() {
        return selectionOutline;
    }

    public static void setSelectionOutline(boolean value) {
        selectionOutline = value;
        save();
    }

    public static double selectionOutlineWidth() {
        return selectionOutlineWidth;
    }

    public static void setSelectionOutlineWidth(double value) {
        selectionOutlineWidth = clamp(value, 0.0, 16.0);
        save();
    }

    public static int selectionOutlineColor() {
        return selectionOutlineColor;
    }

    public static void setSelectionOutlineColor(int value) {
        selectionOutlineColor = value;
        save();
    }

    public static boolean applyResourcePackStyle() {
        return applyResourcePackStyle;
    }

    public static void setApplyResourcePackStyle(boolean value) {
        applyResourcePackStyle = value;
        save();
    }

    public static boolean packFieldEnabled(String key) {
        return PACK_FIELD_ENABLED.getOrDefault(key, Boolean.TRUE);
    }

    public static void setPackFieldEnabled(String key, boolean value) {
        PACK_FIELD_ENABLED.put(key, value);
        save();
    }

    public static int[] slotKeys() {
        return slotKeys.clone();
    }

    public static void setSlotKeys(int[] values) {
        if (!validSlotCombos(values, 12)) {
            return;
        }
        slotKeys = values.clone();
        save();
    }

    public static int toggleModifiers() {
        return toggleModifiers;
    }

    public static void setToggleModifiers(int modifiers) {
        toggleModifiers = modifiers & 0xF;
        save();
    }

    public static int[] pickerKeys() {
        return pickerKeys.clone();
    }

    public static void setPickerKeys(int[] values) {
        if (!validKeys(values, GLFW.GLFW_KEY_1, GLFW.GLFW_KEY_4, 4, true)) {
            return;
        }
        pickerKeys = values.clone();
        save();
    }

    public static int[] mouseButtons() {
        return mouseButtons.clone();
    }

    public static void setMouseButtons(int[] values) {
        if (!validKeys(values, GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_MOUSE_BUTTON_5, 5, true)) {
            return;
        }
        mouseButtons = values.clone();
        save();
    }

    /** Restores everything owned by the GUI settings group. */
    public static void resetGuiSettings() {
        radialSizePercent = DEFAULT_RADIAL_SIZE_PERCENT;
        wheelRgb = 0x000000;
        wheelOpacity = 0.4;
        wheelOutline = false;
        wheelOutlineWidth = 1.0;
        wheelOutlineColor = 0xFFFFFFFF;
        selectionRgb = 0xFFFFFF;
        selectionOpacity = 85.0 / 255.0;
        selectionOutline = false;
        selectionOutlineWidth = 1.0;
        selectionOutlineColor = 0xFFFFFFFF;
        applyResourcePackStyle = true;
        PACK_FIELD_ENABLED.clear();
        save();
    }

    /** Restores everything owned by the key settings group (the KeyMapping itself is reset separately). */
    public static void resetKeySettings() {
        slotKeys = DEFAULT_SLOT_KEYS.clone();
        pickerKeys = DEFAULT_PICKER_KEYS.clone();
        mouseButtons = DEFAULT_MOUSE_BUTTONS.clone();
        toggleModifiers = 0;
        save();
    }

    private static int[] readComboArray(JsonObject root, String name, int[] fallback, int length) {
        if (!root.has(name) || !root.get(name).isJsonArray()) {
            return fallback.clone();
        }
        JsonArray array = root.getAsJsonArray(name);
        if (array.size() != length) {
            return fallback.clone();
        }
        int[] values = new int[length];
        for (int i = 0; i < length; i++) {
            try {
                values[i] = array.get(i).getAsInt();
            } catch (RuntimeException ignored) {
                return fallback.clone();
            }
        }
        return validSlotCombos(values, length) ? values : fallback.clone();
    }

    private static boolean validSlotCombos(int[] values, int length) {
        if (values == null || values.length != length) {
            return false;
        }
        Set<Integer> seen = new HashSet<>();
        for (int value : values) {
            int key = value & 0xFFFF;
            int mods = (value >>> 16) & 0xFF;
            if (key < 1 || key > GLFW.GLFW_KEY_LAST || (mods & ~0xF) != 0) {
                return false;
            }
            if (!seen.add(value)) {
                return false;
            }
        }
        return true;
    }

    private static JsonArray toJsonArray(int[] values) {
        JsonArray array = new JsonArray();
        for (int value : values) {
            array.add(value);
        }
        return array;
    }

    private static int[] readKeyArray(JsonObject root, String name, int[] fallback,
                                      int min, int max, int length, boolean unique) {
        if (!root.has(name) || !root.get(name).isJsonArray()) {
            return fallback.clone();
        }
        JsonArray array = root.getAsJsonArray(name);
        if (array.size() != length) {
            return fallback.clone();
        }
        int[] values = new int[length];
        for (int i = 0; i < length; i++) {
            try {
                values[i] = array.get(i).getAsInt();
            } catch (RuntimeException ignored) {
                return fallback.clone();
            }
        }
        return validKeys(values, min, max, length, unique) ? values : fallback.clone();
    }

    private static boolean validKeys(int[] values, int min, int max, int length, boolean requireDenseRange) {
        if (values == null || values.length != length) {
            return false;
        }
        Set<Integer> seen = new HashSet<>();
        for (int value : values) {
            if (value < min || value > max || !seen.add(value)) {
                return false;
            }
        }
        if (requireDenseRange) {
            for (int value = min; value <= max; value++) {
                if (!seen.contains(value)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static boolean bool(JsonObject object, String key, boolean fallback) {
        if (!object.has(key)) {
            return fallback;
        }
        try {
            return object.get(key).getAsBoolean();
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static int finiteInt(JsonObject object, String key, int fallback, int min, int max) {
        if (!object.has(key)) {
            return fallback;
        }
        try {
            return clamp(object.get(key).getAsInt(), min, max);
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static long finiteLong(JsonObject object, String key, long fallback) {
        if (!object.has(key)) {
            return fallback;
        }
        try {
            return object.get(key).getAsLong();
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static double finiteDouble(JsonObject object, String key, double fallback, double min, double max) {
        if (!object.has(key)) {
            return fallback;
        }
        try {
            return clamp(object.get(key).getAsDouble(), min, max);
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }
}
