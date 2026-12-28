package dev.raincatcoco.badinventory.api;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.platform.PlatformHolder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Priority configuration for registered inventory-merge sources ({@code badinventory-merge.json}).
 *
 * <p>The file has two maps, {@code local} and {@code remote}, keyed by {@link
 * InventoryMergeSource#id()}. Smaller numbers win within the same mode. The built-in sources use
 * the reserved ids {@code sophisticatedbackpacks} and {@code me} at fixed priority 0; every other
 * source may only use priority 1 or higher. Priorities never cross the fixed tier order
 * inventory &gt; local &gt; remote.</p>
 *
 * <p>The file is loaded lazily on the first registration. Call {@link InventoryMergeApi#reloadConfig()}
 * (or restart) after editing it by hand to apply changed values to already-registered sources.</p>
 */
public final class InventoryMergeConfig {
    public static final String FILE_NAME = "badinventory-merge.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<String, Integer> LOCAL = new LinkedHashMap<>();
    private static final Map<String, Integer> REMOTE = new LinkedHashMap<>();
    private static boolean loaded;

    private InventoryMergeConfig() {
    }

    /** Absolute location of the priority configuration file. */
    public static Path path() {
        return PlatformHolder.get().configDir().resolve(FILE_NAME);
    }

    /** Reads (or re-reads) the file. Missing files are created with empty sections. */
    public static synchronized void load() {
        LOCAL.clear();
        REMOTE.clear();
        loaded = true;
        Path path;
        try {
            path = path();
        } catch (RuntimeException unavailable) {
            BadInventory.LOGGER.warn("Inventory merge priority config unavailable: {}", unavailable.toString());
            return;
        }
        if (!Files.exists(path)) {
            save();
            return;
        }
        try {
            JsonElement parsed = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), JsonElement.class);
            if (parsed == null || !parsed.isJsonObject()) {
                return;
            }
            JsonObject root = parsed.getAsJsonObject();
            readSection(root, "local", LOCAL);
            readSection(root, "remote", REMOTE);
        } catch (IOException | RuntimeException failure) {
            BadInventory.LOGGER.warn("Failed to read inventory merge priority config {}: {}",
                    path, failure.toString());
        }
    }

    private static void readSection(JsonObject root, String name, Map<String, Integer> target) {
        if (!root.has(name) || !root.get(name).isJsonObject()) {
            return;
        }
        JsonObject section = root.getAsJsonObject(name);
        for (Map.Entry<String, JsonElement> item : section.entrySet()) {
            try {
                JsonElement value = item.getValue();
                if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
                    target.put(item.getKey(), value.getAsInt());
                }
            } catch (RuntimeException ignored) {
                // Skip malformed individual entries; valid neighbours still load.
            }
        }
    }

    /** Writes the current priority maps back to disk. */
    public static synchronized void save() {
        JsonObject root = new JsonObject();
        root.add("local", toJson(LOCAL));
        root.add("remote", toJson(REMOTE));
        try {
            Path path = path();
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            Files.writeString(path, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException failure) {
            BadInventory.LOGGER.warn("Failed to save inventory merge priority config: {}", failure.toString());
        }
    }

    private static JsonObject toJson(Map<String, Integer> values) {
        JsonObject out = new JsonObject();
        for (Map.Entry<String, Integer> entry : new TreeMap<>(values).entrySet()) {
            out.addProperty(entry.getKey(), entry.getValue());
        }
        return out;
    }

    static synchronized void ensureLoaded() {
        if (!loaded) {
            load();
        }
    }

    /** The configured value for a source, or {@code null} when the file has no entry for it. */
    static synchronized Integer configured(InventoryMergeMode mode, String id) {
        ensureLoaded();
        return (mode == InventoryMergeMode.LOCAL ? LOCAL : REMOTE).get(id);
    }

    /** Records a default or normalized value, saving only when the map actually changed. */
    static synchronized void remember(InventoryMergeMode mode, String id, int priority) {
        ensureLoaded();
        Map<String, Integer> target = mode == InventoryMergeMode.LOCAL ? LOCAL : REMOTE;
        Integer previous = target.put(id, priority);
        if (previous == null || previous != priority) {
            save();
        }
    }

    /** Number of configured entries in a mode (diagnostics/tests). */
    public static synchronized int configuredCount(InventoryMergeMode mode) {
        ensureLoaded();
        return (mode == InventoryMergeMode.LOCAL ? LOCAL : REMOTE).size();
    }
}
