package dev.raincatcoco.badinventory.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import dev.raincatcoco.badinventory.platform.PlatformHolder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Client-only settings, stored as a small JSON file. */
public final class ClientConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = "badinventory-client.json";

    private static boolean hudVisible = true;
    private static int hudYOffset;
    private static int radialAnimationMs = 300;
    private static double radialCancelRadius = 0.15;
    private static int clearAllTimeoutMs = 3000;
    private static boolean hintEnabled = true;
    private static boolean guiPreload = true;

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
        } catch (IOException | RuntimeException ignored) {
            // Keep defaults on a broken config.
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
}
