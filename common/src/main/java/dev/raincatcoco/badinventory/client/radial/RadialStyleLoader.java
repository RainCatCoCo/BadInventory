package dev.raincatcoco.badinventory.client.radial;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raincatcoco.badinventory.BadInventory;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * Loads {@code assets/badinventory/gui/radial.json} from the active resource-pack stack.
 * Missing or malformed values fall back to {@link RadialStyle#DEFAULT}.
 */
public final class RadialStyleLoader {
    public static final ResourceLocation STYLE = ResourceLocation.fromNamespaceAndPath(
            BadInventory.MOD_ID, "gui/radial.json");
    /** Compatibility path for packs that keep every GUI file under textures/gui. */
    public static final ResourceLocation STYLE_TEXTURE_PATH = ResourceLocation.fromNamespaceAndPath(
            BadInventory.MOD_ID, "textures/gui/radial.json");
    public static final ResourceLocation DEFAULT_PATTERN = ResourceLocation.fromNamespaceAndPath(
            BadInventory.MOD_ID, "textures/gui/radial_pattern.png");

    private static final long CACHE_MS = 250L;

    private static RadialStyle cached;
    private static ResourceManager cachedManager;
    private static long cachedAtMs;

    private RadialStyleLoader() {
    }

    /** Throttled live style used by the screen; picks up a resource-pack reload within 250 ms. */
    public static synchronized RadialStyle current(ResourceManager resources) {
        long now = System.currentTimeMillis();
        if (cached == null || cachedManager != resources || now - cachedAtMs >= CACHE_MS) {
            cached = load(resources);
            cachedManager = resources;
            cachedAtMs = now;
        }
        return cached;
    }

    public static synchronized void invalidateCache() {
        cached = null;
        cachedManager = null;
    }

    /** Uncached load, also used by dev checks and by {@link #current}. */
    public static RadialStyle load(ResourceManager resources) {
        Optional<Resource> resource = resources.getResource(STYLE);
        if (resource.isEmpty()) {
            resource = resources.getResource(STYLE_TEXTURE_PATH);
        }
        if (resource.isEmpty()) {
            return RadialStyle.DEFAULT;
        }
        try (InputStreamReader reader = new InputStreamReader(resource.get().open(), StandardCharsets.UTF_8)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (!root.isJsonObject()) {
                return RadialStyle.DEFAULT;
            }
            RadialStyle style = parse(root.getAsJsonObject());
            RadialStyle.Pattern pattern = style.pattern();
            if (pattern.enabled() && resources.getResource(pattern.texture()).isEmpty()) {
                ResourceLocation alternate = guiPatternFallback(pattern.texture());
                if (alternate != null && resources.getResource(alternate).isPresent()) {
                    pattern = new RadialStyle.Pattern(true, alternate, pattern.opacity());
                } else {
                    // Enabling a pattern without its PNG is not fatal: keep the base style.
                    pattern = new RadialStyle.Pattern(false, pattern.texture(), pattern.opacity());
                }
            }
            return new RadialStyle(style.wheel(), style.selection(), pattern);
        } catch (Exception failure) {
            BadInventory.LOGGER.warn("Could not read radial style {}; using defaults",
                    resource.get().sourcePackId(), failure);
            return RadialStyle.DEFAULT;
        }
    }

    /**
     * Names of the style fields explicitly supplied by the active resource-pack JSON. Used by the
     * settings screen to lock exactly the values a pack really determines; fields the pack omits
     * stay user-editable. Values are {@code wheel.background}, {@code wheel.opacity},
     * {@code wheel.outline}, {@code wheel.outlineWidth}, {@code wheel.outlineColor}, the matching
     * {@code selection.*} names, and {@code pattern}.
     */
    public static Set<String> providedFields(ResourceManager resources) {
        Optional<Resource> resource = resources.getResource(STYLE);
        if (resource.isEmpty()) {
            resource = resources.getResource(STYLE_TEXTURE_PATH);
        }
        if (resource.isEmpty()) {
            return Set.of();
        }
        try (InputStreamReader reader = new InputStreamReader(resource.get().open(), StandardCharsets.UTF_8)) {
            JsonElement parsed = JsonParser.parseReader(reader);
            if (!parsed.isJsonObject()) {
                return Set.of();
            }
            JsonObject root = parsed.getAsJsonObject();
            Set<String> fields = new HashSet<>();
            collectLayerFields(root, "wheel", fields);
            collectLayerFields(root, "selection", fields);
            if (root.has("pattern") || root.has("usePattern") || root.has("patternTexture")
                    || root.has("patternOpacity")) {
                fields.add("pattern");
            }
            return Set.copyOf(fields);
        } catch (Exception ignored) {
            return Set.of();
        }
    }

    private static void collectLayerFields(JsonObject root, String name, Set<String> fields) {
        if (!root.has(name) || !root.get(name).isJsonObject()) {
            return;
        }
        JsonObject layer = root.getAsJsonObject(name);
        if (firstString(layer, "background", "backgroundColor", "color") != null) {
            fields.add(name + ".background");
        }
        if (layer.has("opacity")) {
            fields.add(name + ".opacity");
        }
        if (layer.has("outline")) {
            fields.add(name + ".outline");
            if (layer.get("outline").isJsonObject()) {
                JsonObject outline = layer.getAsJsonObject("outline");
                if (outline.has("width")) {
                    fields.add(name + ".outlineWidth");
                }
                if (outline.has("color")) {
                    fields.add(name + ".outlineColor");
                }
            }
        }
        if (layer.has("outlineWidth")) {
            fields.add(name + ".outlineWidth");
        }
        if (layer.has("outlineColor")) {
            fields.add(name + ".outlineColor");
        }
    }

    /** Parses one JSON object without touching resources; useful for deterministic validation. */
    public static RadialStyle parse(JsonObject root) {
        if (root == null) {
            return RadialStyle.DEFAULT;
        }
        RadialStyle.Layer wheel = parseLayer(root, "wheel", RadialStyle.DEFAULT.wheel());
        RadialStyle.Layer selection = parseLayer(root, "selection", RadialStyle.DEFAULT.selection());

        boolean enabled = RadialStyle.DEFAULT.pattern().enabled();
        String texture = "radial_pattern.png";
        float opacity = RadialStyle.DEFAULT.pattern().opacity();
        JsonElement patternElement = root.get("pattern");
        if (patternElement != null) {
            if (patternElement.isJsonPrimitive() && patternElement.getAsJsonPrimitive().isBoolean()) {
                enabled = patternElement.getAsBoolean();
            } else if (patternElement.isJsonPrimitive() && patternElement.getAsJsonPrimitive().isString()) {
                enabled = true;
                texture = patternElement.getAsString();
            } else if (patternElement.isJsonObject()) {
                JsonObject pattern = patternElement.getAsJsonObject();
                enabled = bool(pattern, "enabled", enabled);
                texture = string(pattern, "texture", texture);
                opacity = number(pattern, "opacity", opacity);
            }
        }
        if (root.has("usePattern")) {
            enabled = bool(root, "usePattern", enabled);
        }
        if (root.has("patternTexture")) {
            texture = string(root, "patternTexture", texture);
        }
        if (root.has("patternOpacity")) {
            opacity = number(root, "patternOpacity", opacity);
        }
        return new RadialStyle(wheel, selection,
                new RadialStyle.Pattern(enabled, resolvePattern(texture), opacity));
    }

    private static RadialStyle.Layer parseLayer(JsonObject root, String name,
                                                RadialStyle.Layer fallback) {
        JsonObject layer = root.has(name) && root.get(name).isJsonObject()
                ? root.getAsJsonObject(name) : new JsonObject();
        String background = firstString(layer, "background", "backgroundColor", "color");
        int rgba = parseColor(background, (0xFF << 24) | fallback.rgb());
        float opacity = number(layer, "opacity", fallback.opacity());
        boolean outline = bool(layer, "outline", fallback.outline());
        float outlineWidth = number(layer, "outlineWidth", fallback.outlineWidth());
        int outlineColor = parseColor(firstString(layer, "outlineColor"),
                fallback.outlineColor());

        if (layer.has("outline") && layer.get("outline").isJsonObject()) {
            JsonObject outlineObject = layer.getAsJsonObject("outline");
            outline = bool(outlineObject, "enabled", true);
            outlineWidth = number(outlineObject, "width", outlineWidth);
            outlineColor = parseColor(firstString(outlineObject, "color"), outlineColor);
        }
        return new RadialStyle.Layer(rgba & 0xFFFFFF, opacity, outline, outlineWidth, outlineColor);
    }

    /**
     * Resolve a configured pattern name. Bare names are relative to
     * {@code assets/badinventory/textures/gui/}; a namespaced value may give the full PNG path or
     * just its path beneath {@code textures/gui/}.
     */
    static ResourceLocation resolvePattern(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            return DEFAULT_PATTERN;
        }
        String namespace = BadInventory.MOD_ID;
        String path = value;
        int colon = value.indexOf(':');
        if (colon >= 0) {
            namespace = value.substring(0, colon);
            path = value.substring(colon + 1);
        }
        if (!path.startsWith("textures/")) {
            path = path.startsWith("gui/") ? "textures/" + path : "textures/gui/" + path;
        }
        if (!path.endsWith(".png")) {
            path += ".png";
        }
        return ResourceLocation.fromNamespaceAndPath(namespace, path);
    }

    /**
     * Bare names resolve to the texture folder first, but the same {@code gui/<name>.png} layout
     * beside radial.json is also accepted; return that alternative when it differs.
     */
    private static ResourceLocation guiPatternFallback(ResourceLocation texture) {
        String path = texture.getPath();
        if (!path.startsWith("textures/gui/")) {
            return null;
        }
        return ResourceLocation.fromNamespaceAndPath(texture.getNamespace(),
                path.substring("textures/".length()));
    }

    /** Parse RGB/RRGGBB/AARRGGBB (leading # optional) or a numeric ARGB value. */
    public static int parseColor(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        String text = value.trim();
        if (text.isEmpty()) {
            return fallback;
        }
        if (text.startsWith("#")) {
            text = text.substring(1);
        }
        if (text.length() != 6 && text.length() != 8) {
            return fallback;
        }
        try {
            int parsed = Integer.parseUnsignedInt(text, 16);
            return text.length() == 6 ? (0xFF000000 | parsed) : parsed;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static String firstString(JsonObject object, String... keys) {
        for (String key : keys) {
            if (object.has(key)) {
                try {
                    return object.get(key).getAsString();
                } catch (RuntimeException ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    private static String string(JsonObject object, String key, String fallback) {
        if (!object.has(key)) {
            return fallback;
        }
        try {
            return object.get(key).getAsString();
        } catch (RuntimeException ignored) {
            return fallback;
        }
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

    private static float number(JsonObject object, String key, float fallback) {
        if (!object.has(key)) {
            return fallback;
        }
        try {
            return object.get(key).getAsFloat();
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }
}
