package dev.raincatcoco.badinventory.client.radial;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import dev.raincatcoco.badinventory.platform.PlatformHolder;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Client-local bindings for the built-in key-mapping radial. Bindings store the mapping's stable
 * translation-key name (not the user's key code), so changing a key in Controls keeps working.
 */
public final class KeyMappingBindings {
    public static final int SLOT_COUNT = PlayerBindings.SLOT_COUNT;
    private static final String FILE_NAME = "badinventory-key-bindings.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String[] BOUND = new String[SLOT_COUNT];
    private static boolean loaded;

    private KeyMappingBindings() {
    }

    public static synchronized void load() {
        loaded = true;
        for (int i = 0; i < BOUND.length; i++) {
            BOUND[i] = null;
        }
        Path path = path();
        if (!Files.exists(path)) {
            return;
        }
        try {
            JsonElement root = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), JsonElement.class);
            if (root == null || !root.isJsonObject()) {
                return;
            }
            JsonObject object = root.getAsJsonObject();
            JsonArray array = object.has("bindings") ? object.getAsJsonArray("bindings") : null;
            if (array == null) {
                return;
            }
            for (int i = 0; i < BOUND.length && i < array.size(); i++) {
                JsonElement element = array.get(i);
                if (element != null && element.isJsonPrimitive()) {
                    String name = element.getAsString();
                    BOUND[i] = name.isEmpty() ? null : name;
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // Keep the last in-memory/default values on a broken file.
        }
    }

    private static Path path() {
        return PlatformHolder.get().configDir().resolve(FILE_NAME);
    }

    public static synchronized void save() {
        JsonObject root = new JsonObject();
        JsonArray array = new JsonArray();
        for (String name : BOUND) {
            array.add(name == null ? "" : name);
        }
        root.add("bindings", array);
        try {
            Path path = path();
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }

    private static void ensureLoaded() {
        if (!loaded) {
            load();
        }
    }

    /** All current mappings deduplicated by their stable name, in the game's registration order. */
    public static List<KeyMapping> allMappings() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.options == null) {
            return List.of();
        }
        Map<String, KeyMapping> unique = new LinkedHashMap<>();
        for (KeyMapping mapping : minecraft.options.keyMappings) {
            if (mapping != null) {
                unique.putIfAbsent(mapping.getName(), mapping);
            }
        }
        return List.copyOf(unique.values());
    }

    /** Current mappings grouped by their translated Controls category, in first-seen order. */
    public static List<KeyGroup> groups() {
        Map<String, List<KeyMapping>> byCategory = new LinkedHashMap<>();
        for (KeyMapping mapping : allMappings()) {
            byCategory.computeIfAbsent(mapping.getCategory(), ignored -> new ArrayList<>()).add(mapping);
        }
        List<KeyGroup> result = new ArrayList<>(byCategory.size());
        for (Map.Entry<String, List<KeyMapping>> entry : byCategory.entrySet()) {
            result.add(new KeyGroup(Component.translatable(entry.getKey()), List.copyOf(entry.getValue())));
        }
        return List.copyOf(result);
    }

    public record KeyGroup(Component title, List<KeyMapping> mappings) {
    }

    public static synchronized KeyMapping mappingAt(int slot) {
        ensureLoaded();
        if (slot < 0 || slot >= BOUND.length || BOUND[slot] == null) {
            return null;
        }
        for (KeyMapping mapping : allMappings()) {
            if (mapping.getName().equals(BOUND[slot])) {
                return mapping;
            }
        }
        return null;
    }

    public static synchronized Component labelAt(int slot) {
        ensureLoaded();
        KeyMapping mapping = mappingAt(slot);
        return mapping == null ? Component.literal("[未绑定]") : Component.translatable(mapping.getName());
    }

    public static synchronized String storedName(int slot) {
        ensureLoaded();
        return slot >= 0 && slot < BOUND.length ? BOUND[slot] : null;
    }

    /** Bind a mapping and swap with another slot holding the same mapping identity. */
    public static synchronized void bindWithSwap(int slot, KeyMapping mapping) {
        ensureLoaded();
        if (slot < 0 || slot >= BOUND.length || mapping == null) {
            return;
        }
        String incoming = mapping.getName();
        int existing = -1;
        for (int i = 0; i < BOUND.length; i++) {
            if (i != slot && incoming.equals(BOUND[i])) {
                existing = i;
                break;
            }
        }
        String displaced = BOUND[slot];
        BOUND[slot] = incoming;
        if (existing >= 0) {
            BOUND[existing] = displaced;
        }
        save();
    }

    public static synchronized void clear(int slot) {
        ensureLoaded();
        if (slot < 0 || slot >= BOUND.length) {
            return;
        }
        if (BOUND[slot] != null) {
            BOUND[slot] = null;
            save();
        }
    }

    public static synchronized void clearAll() {
        for (int i = 0; i < BOUND.length; i++) {
            BOUND[i] = null;
        }
        loaded = true;
        save();
    }

    /** Dev/test snapshot and restore without changing the public runtime contract. */
    public static synchronized List<String> snapshot() {
        ensureLoaded();
        List<String> copy = new ArrayList<>(BOUND.length);
        for (String value : BOUND) {
            copy.add(value == null ? "" : value);
        }
        return copy;
    }

    public static synchronized void restore(List<String> snapshot) {
        loaded = true;
        for (int i = 0; i < BOUND.length; i++) {
            BOUND[i] = snapshot != null && i < snapshot.size() && snapshot.get(i) != null
                    && !snapshot.get(i).isEmpty() ? snapshot.get(i) : null;
        }
        save();
    }
}
