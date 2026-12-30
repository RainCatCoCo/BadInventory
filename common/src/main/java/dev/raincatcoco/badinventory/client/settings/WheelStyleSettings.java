package dev.raincatcoco.badinventory.client.settings;

import dev.raincatcoco.badinventory.client.ClientConfig;
import dev.raincatcoco.badinventory.client.hud.SideBarTextures;
import dev.raincatcoco.badinventory.client.radial.RadialStyle;
import dev.raincatcoco.badinventory.client.radial.RadialStyleLoader;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Resolves the effective wheel style and sidebar textures from the player's manual settings and
 * the active resource-pack values. A pack value only wins for a field the pack explicitly
 * supplies, the global "apply resource pack" switch is on, and the per-field switch is on.
 */
public final class WheelStyleSettings {
    public static final String WHEEL_BACKGROUND = "wheel.background";
    public static final String WHEEL_OPACITY = "wheel.opacity";
    public static final String WHEEL_OUTLINE = "wheel.outline";
    public static final String WHEEL_OUTLINE_WIDTH = "wheel.outlineWidth";
    public static final String WHEEL_OUTLINE_COLOR = "wheel.outlineColor";
    public static final String SELECTION_BACKGROUND = "selection.background";
    public static final String SELECTION_OPACITY = "selection.opacity";
    public static final String SELECTION_OUTLINE = "selection.outline";
    public static final String SELECTION_OUTLINE_WIDTH = "selection.outlineWidth";
    public static final String SELECTION_OUTLINE_COLOR = "selection.outlineColor";
    public static final String PATTERN = "pattern";
    public static final String SLOT_TEXTURES = "slot_textures";

    /** Every resource-pack-adjustable item, in the order shown in the material-pack item. */
    public static final List<String> PACK_FIELDS = List.of(
            WHEEL_BACKGROUND, WHEEL_OPACITY, WHEEL_OUTLINE, WHEEL_OUTLINE_WIDTH, WHEEL_OUTLINE_COLOR,
            SELECTION_BACKGROUND, SELECTION_OPACITY, SELECTION_OUTLINE, SELECTION_OUTLINE_WIDTH,
            SELECTION_OUTLINE_COLOR, PATTERN, SLOT_TEXTURES);

    private static final long CACHE_MS = 250L;
    private static ResourceManager cachedManager;
    private static long cachedAt;
    private static Set<String> cachedProvided = Set.of();

    private WheelStyleSettings() {
    }

    /** Field names explicitly supplied by the pack, plus {@code slot_textures} when any custom texture exists. */
    public static synchronized Set<String> providedFields(ResourceManager resources) {
        long now = System.currentTimeMillis();
        if (cachedManager != resources || now - cachedAt >= CACHE_MS) {
            HashSet<String> fields = new HashSet<>(RadialStyleLoader.providedFields(resources));
            if (resources.getResource(SideBarTextures.SIDE_HOTBAR_X1).isPresent()
                    || resources.getResource(SideBarTextures.SIDE_HOTBAR_X12).isPresent()
                    || resources.getResource(SideBarTextures.SIDE_HOTBAR_SELECTION).isPresent()) {
                fields.add(SLOT_TEXTURES);
            }
            cachedProvided = Set.copyOf(fields);
            cachedManager = resources;
            cachedAt = now;
        }
        return cachedProvided;
    }

    public static boolean packProvided(ResourceManager resources, String field) {
        return providedFields(resources).contains(field);
    }

    /** True when the pack currently determines this field and the player is applying the pack for it. */
    public static boolean lockedByPack(ResourceManager resources, String field) {
        return packValueAllowed(ClientConfig.applyResourcePackStyle(), ClientConfig.packFieldEnabled(field),
                packProvided(resources, field));
    }

    /** Pure application rule: global switch AND per-field switch AND the pack supplies the field. */
    public static boolean packValueAllowed(boolean applyGlobally, boolean applyField, boolean provided) {
        return applyGlobally && applyField && provided;
    }

    public static RadialStyle effective(ResourceManager resources) {
        RadialStyle pack = RadialStyleLoader.current(resources);
        if (!ClientConfig.applyResourcePackStyle()) {
            return new RadialStyle(manualWheel(), manualSelection(), RadialStyle.DEFAULT.pattern());
        }
        RadialStyle.Layer wheel = new RadialStyle.Layer(
                use(resources, WHEEL_BACKGROUND) ? pack.wheel().rgb() : ClientConfig.wheelRgb(),
                (float) (use(resources, WHEEL_OPACITY) ? pack.wheel().opacity() : ClientConfig.wheelOpacity()),
                use(resources, WHEEL_OUTLINE) ? pack.wheel().outline() : ClientConfig.wheelOutline(),
                (float) (use(resources, WHEEL_OUTLINE_WIDTH) ? pack.wheel().outlineWidth() : ClientConfig.wheelOutlineWidth()),
                use(resources, WHEEL_OUTLINE_COLOR) ? pack.wheel().outlineColor() : ClientConfig.wheelOutlineColor());
        RadialStyle.Layer selection = new RadialStyle.Layer(
                use(resources, SELECTION_BACKGROUND) ? pack.selection().rgb() : ClientConfig.selectionRgb(),
                (float) (use(resources, SELECTION_OPACITY) ? pack.selection().opacity() : ClientConfig.selectionOpacity()),
                use(resources, SELECTION_OUTLINE) ? pack.selection().outline() : ClientConfig.selectionOutline(),
                (float) (use(resources, SELECTION_OUTLINE_WIDTH) ? pack.selection().outlineWidth() : ClientConfig.selectionOutlineWidth()),
                use(resources, SELECTION_OUTLINE_COLOR) ? pack.selection().outlineColor() : ClientConfig.selectionOutlineColor());
        RadialStyle.Pattern pattern = use(resources, PATTERN) ? pack.pattern() : RadialStyle.DEFAULT.pattern();
        return new RadialStyle(wheel, selection, pattern);
    }

    private static boolean use(ResourceManager resources, String field) {
        return packValueAllowed(ClientConfig.applyResourcePackStyle(), ClientConfig.packFieldEnabled(field),
                packProvided(resources, field));
    }

    public static RadialStyle.Layer manualWheel() {
        return new RadialStyle.Layer(ClientConfig.wheelRgb(), (float) ClientConfig.wheelOpacity(),
                ClientConfig.wheelOutline(), (float) ClientConfig.wheelOutlineWidth(),
                ClientConfig.wheelOutlineColor());
    }

    public static RadialStyle.Layer manualSelection() {
        return new RadialStyle.Layer(ClientConfig.selectionRgb(), (float) ClientConfig.selectionOpacity(),
                ClientConfig.selectionOutline(), (float) ClientConfig.selectionOutlineWidth(),
                ClientConfig.selectionOutlineColor());
    }

    public static SideBarTextures.Selection sidebarTextures(ResourceManager resources) {
        return use(resources, SLOT_TEXTURES)
                ? SideBarTextures.resolve(resources) : SideBarTextures.resolveVanilla();
    }

    public static String formatRgb(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
    }

    public static String formatArgb(int argb) {
        return String.format(Locale.ROOT, "#%08X", argb);
    }

    /** Parses RRGGBB / RRGGBBAA-style nullable input as an RGB value, or null when invalid. */
    public static Integer parseRgbText(String raw) {
        Long parsed = parseHex(raw, 6, 8);
        return parsed == null ? null : (int) (parsed & 0xFFFFFFL);
    }

    /** Parses #RRGGBB (opaque) or #AARRGGBB (alpha kept), or null when invalid. */
    public static Integer parseArgbText(String raw) {
        Long parsed = parseHex(raw, 6, 8);
        if (parsed == null) {
            return null;
        }
        String text = raw.trim();
        if (text.startsWith("#")) {
            text = text.substring(1);
        }
        int value = (int) (long) parsed;
        return text.length() == 6 ? (0xFF000000 | value) : value;
    }

    private static Long parseHex(String raw, int... lengths) {
        if (raw == null) {
            return null;
        }
        String text = raw.trim();
        if (text.startsWith("#")) {
            text = text.substring(1);
        }
        boolean lengthOk = false;
        for (int length : lengths) {
            lengthOk |= text.length() == length;
        }
        if (!lengthOk) {
            return null;
        }
        try {
            return Long.parseUnsignedLong(text, 16);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
