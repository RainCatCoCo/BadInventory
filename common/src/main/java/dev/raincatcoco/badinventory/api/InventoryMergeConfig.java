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
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Player-facing priority overrides for inventory-merge sources ({@code badinventory-merge.json}).
 *
 * <p>The priority passed to the Java API remains the immutable <em>default</em> for a source.
 * This file stores only player overrides; a missing entry falls back to the API default. The
 * three tier priorities ({@code vanilla}, {@code local}, {@code remote}) default to 0, 1, 2 and
 * smaller numbers win; equal tier priorities keep that same vanilla &gt; local &gt; remote order.
 * Inside one tier, sources are ordered by the same player override/default rule and then
 * registration order.</p>
 */
public final class InventoryMergeConfig {
    public static final String FILE_NAME = "badinventory-merge.json";
    public static final String TIER_VANILLA = "vanilla";
    public static final String TIER_LOCAL = "local";
    public static final String TIER_REMOTE = "remote";
    public static final List<String> TIERS = List.of(TIER_VANILLA, TIER_LOCAL, TIER_REMOTE);
    public static final int DEFAULT_VANILLA_TIER = 0;
    public static final int DEFAULT_LOCAL_TIER = 1;
    public static final int DEFAULT_REMOTE_TIER = 2;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<String, Integer> LOCAL = new LinkedHashMap<>();
    private static final Map<String, Integer> REMOTE = new LinkedHashMap<>();
    private static final Map<String, Integer> TIER = new LinkedHashMap<>();
    private static boolean loaded;

    private InventoryMergeConfig() {
    }

    /** Absolute location of the priority configuration file. */
    public static Path path() {
        return PlatformHolder.get().configDir().resolve(FILE_NAME);
    }

    /** Reads (or re-reads) player overrides. Missing files are created with empty sections. */
    public static synchronized void load() {
        LOCAL.clear();
        REMOTE.clear();
        resetTiers();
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
            readSection(root, TIER_LOCAL, LOCAL);
            readSection(root, TIER_REMOTE, REMOTE);
            if (root.has("tiers") && root.get("tiers").isJsonObject()) {
                JsonObject tiers = root.getAsJsonObject("tiers");
                for (String name : TIERS) {
                    if (tiers.has(name)) {
                        try {
                            TIER.put(name, tiers.get(name).getAsInt());
                        } catch (RuntimeException ignored) {
                            // Keep the tier default for a malformed value.
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException failure) {
            BadInventory.LOGGER.warn("Failed to read inventory merge priority config {}: {}",
                    path, failure.toString());
        }
    }

    private static void resetTiers() {
        TIER.clear();
        TIER.put(TIER_VANILLA, DEFAULT_VANILLA_TIER);
        TIER.put(TIER_LOCAL, DEFAULT_LOCAL_TIER);
        TIER.put(TIER_REMOTE, DEFAULT_REMOTE_TIER);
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

    /** Writes the player overrides and tier priorities back to disk. */
    public static synchronized void save() {
        JsonObject root = new JsonObject();
        root.add("local", toJson(LOCAL));
        root.add("remote", toJson(REMOTE));
        root.add("tiers", toJson(TIER));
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

    /** Player override for one source, or null when the API default is in effect. */
    public static synchronized Integer configured(InventoryMergeMode mode, String id) {
        ensureLoaded();
        return (mode == InventoryMergeMode.LOCAL ? LOCAL : REMOTE).get(id);
    }

    /** Compatibility writer used by diagnostics/tests; it writes a player override, not a default. */
    static synchronized void remember(InventoryMergeMode mode, String id, int priority) {
        ensureLoaded();
        Map<String, Integer> target = mode == InventoryMergeMode.LOCAL ? LOCAL : REMOTE;
        Integer previous = target.put(id, priority);
        if (previous == null || previous != priority) {
            save();
        }
    }

    /** Player-set priority for a source. The API default stored at registration is untouched. */
    public static synchronized void setSourcePriority(InventoryMergeMode mode, String id, int priority) {
        ensureLoaded();
        (mode == InventoryMergeMode.LOCAL ? LOCAL : REMOTE).put(id, priority);
        save();
    }

    public static synchronized void clearSourcePriority(InventoryMergeMode mode, String id) {
        ensureLoaded();
        if ((mode == InventoryMergeMode.LOCAL ? LOCAL : REMOTE).remove(id) != null) {
            save();
        }
    }

    /** Player-set tier priority; smaller numbers win. */
    public static synchronized int tierPriority(String tier) {
        ensureLoaded();
        return TIER.getOrDefault(tier, defaultTier(tier));
    }

    public static synchronized void setTierPriority(String tier, int priority) {
        ensureLoaded();
        if (!TIERS.contains(tier)) {
            return;
        }
        TIER.put(tier, priority);
        save();
    }

    private static int defaultTier(String tier) {
        return switch (tier) {
            case TIER_VANILLA -> DEFAULT_VANILLA_TIER;
            case TIER_LOCAL -> DEFAULT_LOCAL_TIER;
            case TIER_REMOTE -> DEFAULT_REMOTE_TIER;
            default -> Integer.MAX_VALUE;
        };
    }

    /** True when tier {@code first} should be consulted before tier {@code second}. */
    public static boolean tierBefore(String first, String second) {
        int a = tierPriority(first);
        int b = tierPriority(second);
        return a < b || (a == b && defaultTier(first) < defaultTier(second));
    }

    public static synchronized Map<String, Integer> tierPriorities() {
        ensureLoaded();
        return Map.copyOf(TIER);
    }

    /** Drops every player override and restores the three tier defaults. */
    public static synchronized void resetPlayerPriorities() {
        ensureLoaded();
        LOCAL.clear();
        REMOTE.clear();
        resetTiers();
        save();
    }

    public static synchronized Map<String, Integer> sourceOverrides() {
        ensureLoaded();
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : LOCAL.entrySet()) {
            out.put("local:" + entry.getKey(), entry.getValue());
        }
        for (Map.Entry<String, Integer> entry : REMOTE.entrySet()) {
            out.put("remote:" + entry.getKey(), entry.getValue());
        }
        return Map.copyOf(out);
    }

    /** Serializes only player overrides and tiers, for the settings-screen client→server sync. */
    public static synchronized String overridesJson() {
        ensureLoaded();
        JsonObject root = new JsonObject();
        root.add("local", toJson(LOCAL));
        root.add("remote", toJson(REMOTE));
        root.add("tiers", toJson(TIER));
        return GSON.toJson(root);
    }

    /**
     * Replaces player overrides from a settings-screen payload. Rejects malformed JSON and
     * non-integer values; valid input is saved and becomes the source of truth after reload.
     */
    public static synchronized boolean applyOverridesJson(String json) {
        try {
            JsonElement parsed = GSON.fromJson(json, JsonElement.class);
            if (parsed == null || !parsed.isJsonObject()) {
                return false;
            }
            JsonObject root = parsed.getAsJsonObject();
            Map<String, Integer> local = new LinkedHashMap<>();
            Map<String, Integer> remote = new LinkedHashMap<>();
            readSectionStrict(root, TIER_LOCAL, local);
            readSectionStrict(root, TIER_REMOTE, remote);
            Map<String, Integer> tiers = new LinkedHashMap<>();
            tiers.put(TIER_VANILLA, DEFAULT_VANILLA_TIER);
            tiers.put(TIER_LOCAL, DEFAULT_LOCAL_TIER);
            tiers.put(TIER_REMOTE, DEFAULT_REMOTE_TIER);
            if (root.has("tiers") && root.get("tiers").isJsonObject()) {
                JsonObject source = root.getAsJsonObject("tiers");
                for (String name : TIERS) {
                    if (source.has(name)) {
                        tiers.put(name, source.get(name).getAsInt());
                    }
                }
            }
            LOCAL.clear();
            LOCAL.putAll(local);
            REMOTE.clear();
            REMOTE.putAll(remote);
            TIER.clear();
            TIER.putAll(tiers);
            loaded = true;
            save();
            return true;
        } catch (RuntimeException malformed) {
            return false;
        }
    }

    private static void readSectionStrict(JsonObject root, String name, Map<String, Integer> target) {
        if (!root.has(name) || !root.get(name).isJsonObject()) {
            return;
        }
        JsonObject section = root.getAsJsonObject(name);
        for (Map.Entry<String, JsonElement> item : section.entrySet()) {
            JsonElement value = item.getValue();
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
                throw new IllegalArgumentException("non-numeric priority");
            }
            target.put(item.getKey(), value.getAsInt());
        }
    }

    /** Number of configured player source overrides. */
    public static synchronized int configuredCount(InventoryMergeMode mode) {
        ensureLoaded();
        return (mode == InventoryMergeMode.LOCAL ? LOCAL : REMOTE).size();
    }
}
