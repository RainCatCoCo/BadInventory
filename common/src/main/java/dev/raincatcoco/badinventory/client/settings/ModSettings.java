package dev.raincatcoco.badinventory.client.settings;

import dev.raincatcoco.badinventory.api.InventoryMergeApi;
import dev.raincatcoco.badinventory.api.InventoryMergeConfig;
import dev.raincatcoco.badinventory.api.InventoryMergeMode;
import dev.raincatcoco.badinventory.client.ClientConfig;
import dev.raincatcoco.badinventory.client.ClientInputSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Internal, generic settings registry backing {@link SettingsScreen}. Groups/items/options are
 * plain data with suppliers, so adding another internal screen is a matter of registering a
 * {@link SettingGroup}; no public API is exposed in this version.
 */
public final class ModSettings {
    public static final String GUI_GROUP = "gui";
    public static final String KEY_GROUP = "keys";
    public static final String FUNCTION_GROUP = "function";

    private static final List<SettingGroup> EXTRA_GROUPS = new ArrayList<>();
    private static List<SettingGroup> defaultGroups = List.of();
    private static boolean defaultsRegistered;

    private ModSettings() {
    }

    public static synchronized void registerDefaults() {
        if (defaultsRegistered) {
            return;
        }
        defaultsRegistered = true;
        // SettingsScreen keeps edit/capture state by option identity across frames. Keep one
        // stable instance for each built-in group/option instead of rebuilding them on every
        // groups() call (or every mouse move that triggers buildLayout).
        defaultGroups = List.copyOf(List.of(guiGroup(), keyGroup(), functionGroup()));
    }

    /** Internal extension point for adding more settings groups later. */
    public static synchronized void registerGroup(SettingGroup group) {
        ensureDefaults();
        EXTRA_GROUPS.add(group);
    }

    /** Removes an internally registered extra group (used by dev checks and future screens). */
    public static synchronized boolean unregisterGroup(String id) {
        ensureDefaults();
        return EXTRA_GROUPS.removeIf(group -> group.id.equals(id));
    }

    public static synchronized List<SettingGroup> groups() {
        ensureDefaults();
        List<SettingGroup> out = new ArrayList<>(defaultGroups.size() + EXTRA_GROUPS.size());
        out.addAll(defaultGroups);
        out.addAll(EXTRA_GROUPS);
        return List.copyOf(out);
    }

    public static SettingGroup group(String id) {
        for (SettingGroup group : groups()) {
            if (group.id.equals(id)) {
                return group;
            }
        }
        return null;
    }

    private static void ensureDefaults() {
        registerDefaults();
    }

    private static ResourceManager resources() {
        return Minecraft.getInstance().getResourceManager();
    }

    // --- GUI group --------------------------------------------------------------------------

    private static SettingGroup guiGroup() {
        List<SettingItem> items = new ArrayList<>();
        items.add(item("radial_size", "轮盘大小", List.of(
                SettingOption.slider("radial.size",
                        () -> Component.literal("轮盘大小"),
                        ClientConfig::radialSizePercent,
                        value -> ClientConfig.setRadialSizePercent((int) Math.round(value)),
                        50, 150, 5,
                        value -> String.format(java.util.Locale.ROOT, "%.0f%%", value)))));

        items.add(item("radial_style", "轮盘显示形式", displayOptions()));
        items.add(item("resource_pack", "材质包调整", packOptions()));
        items.add(resetItem("gui", "恢复默认（GUI）", ClientConfig::resetGuiSettings));
        return new SettingGroup(GUI_GROUP, Component.literal("GUI"), items);
    }

    private static List<SettingOption> displayOptions() {
        List<SettingOption> out = new ArrayList<>();
        out.add(rgbText("wheel.background", "轮盘底色",
                () -> WheelStyleSettings.effective(resources()).wheel().rgb(),
                ClientConfig::setWheelRgb, WheelStyleSettings.WHEEL_BACKGROUND));
        out.add(opacitySlider("wheel.opacity", "轮盘不透明度",
                () -> WheelStyleSettings.effective(resources()).wheel().opacity(),
                ClientConfig::setWheelOpacity, WheelStyleSettings.WHEEL_OPACITY));
        out.add(styleToggle("wheel.outline", "轮盘描边",
                () -> WheelStyleSettings.effective(resources()).wheel().outline(),
                ClientConfig::setWheelOutline, WheelStyleSettings.WHEEL_OUTLINE));
        out.add(widthSlider("wheel.outlineWidth", "轮盘描边宽度",
                () -> WheelStyleSettings.effective(resources()).wheel().outlineWidth(),
                ClientConfig::setWheelOutlineWidth, WheelStyleSettings.WHEEL_OUTLINE_WIDTH));
        out.add(argbText("wheel.outlineColor", "轮盘描边颜色",
                () -> WheelStyleSettings.effective(resources()).wheel().outlineColor(),
                ClientConfig::setWheelOutlineColor, WheelStyleSettings.WHEEL_OUTLINE_COLOR));

        out.add(rgbText("selection.background", "选中环底色",
                () -> WheelStyleSettings.effective(resources()).selection().rgb(),
                ClientConfig::setSelectionRgb, WheelStyleSettings.SELECTION_BACKGROUND));
        out.add(opacitySlider("selection.opacity", "选中环不透明度",
                () -> WheelStyleSettings.effective(resources()).selection().opacity(),
                ClientConfig::setSelectionOpacity, WheelStyleSettings.SELECTION_OPACITY));
        out.add(styleToggle("selection.outline", "选中环描边",
                () -> WheelStyleSettings.effective(resources()).selection().outline(),
                ClientConfig::setSelectionOutline, WheelStyleSettings.SELECTION_OUTLINE));
        out.add(widthSlider("selection.outlineWidth", "选中环描边宽度",
                () -> WheelStyleSettings.effective(resources()).selection().outlineWidth(),
                ClientConfig::setSelectionOutlineWidth, WheelStyleSettings.SELECTION_OUTLINE_WIDTH));
        out.add(argbText("selection.outlineColor", "选中环描边颜色",
                () -> WheelStyleSettings.effective(resources()).selection().outlineColor(),
                ClientConfig::setSelectionOutlineColor, WheelStyleSettings.SELECTION_OUTLINE_COLOR));
        return List.copyOf(out);
    }

    private static SettingOption rgbText(String id, String labelText,
                                         java.util.function.IntSupplier getter,
                                         java.util.function.IntConsumer setter, String packField) {
        return SettingOption.overlay(id, () -> Component.literal(labelText),
                () -> WheelStyleSettings.formatRgb(getter.getAsInt()),
                raw -> {
                    Integer parsed = WheelStyleSettings.parseRgbText(raw);
                    if (parsed != null) {
                        setter.accept(parsed);
                    }
                }).enabled(() -> !WheelStyleSettings.lockedByPack(resources(), packField));
    }

    private static SettingOption argbText(String id, String labelText,
                                          java.util.function.IntSupplier getter,
                                          java.util.function.IntConsumer setter, String packField) {
        return SettingOption.overlay(id, () -> Component.literal(labelText),
                () -> WheelStyleSettings.formatArgb(getter.getAsInt()),
                raw -> {
                    Integer parsed = WheelStyleSettings.parseArgbText(raw);
                    if (parsed != null) {
                        setter.accept(parsed);
                    }
                }).enabled(() -> !WheelStyleSettings.lockedByPack(resources(), packField));
    }

    private static SettingOption opacitySlider(String id, String labelText,
                                                java.util.function.DoubleSupplier getter,
                                                java.util.function.DoubleConsumer setter, String packField) {
        return SettingOption.slider(id, () -> Component.literal(labelText), getter, setter,
                0.0, 1.0, 0.01,
                value -> String.format(java.util.Locale.ROOT, "%.0f%%", value * 100.0))
                .enabled(() -> !WheelStyleSettings.lockedByPack(resources(), packField));
    }

    private static SettingOption widthSlider(String id, String labelText,
                                              java.util.function.DoubleSupplier getter,
                                              java.util.function.DoubleConsumer setter, String packField) {
        return SettingOption.slider(id, () -> Component.literal(labelText), getter, setter,
                0.0, 16.0, 0.5,
                value -> String.format(java.util.Locale.ROOT, "%.1f", value))
                .enabled(() -> !WheelStyleSettings.lockedByPack(resources(), packField));
    }

    private static SettingOption styleToggle(String id, String labelText,
                                             java.util.function.BooleanSupplier getter,
                                             java.util.function.Consumer<Boolean> setter, String packField) {
        return SettingOption.toggle(id, () -> Component.literal(labelText), getter, setter)
                .enabled(() -> !WheelStyleSettings.lockedByPack(resources(), packField));
    }

    private static List<SettingOption> packOptions() {
        List<SettingOption> out = new ArrayList<>();
        out.add(SettingOption.toggle("resource_pack.global",
                () -> Component.literal("应用材质包样式（总开关）"),
                ClientConfig::applyResourcePackStyle, ClientConfig::setApplyResourcePackStyle));
        for (String field : WheelStyleSettings.PACK_FIELDS) {
            out.add(SettingOption.toggle("resource_pack." + field,
                    () -> Component.literal("应用材质包：" + packFieldLabel(field)),
                    () -> ClientConfig.packFieldEnabled(field),
                    value -> ClientConfig.setPackFieldEnabled(field, value))
                    .enabled(() -> ClientConfig.applyResourcePackStyle()
                            && WheelStyleSettings.packProvided(resources(), field)));
        }
        return List.copyOf(out);
    }

    private static String packFieldLabel(String field) {
        return switch (field) {
            case WheelStyleSettings.WHEEL_BACKGROUND -> "轮盘底色";
            case WheelStyleSettings.WHEEL_OPACITY -> "轮盘不透明度";
            case WheelStyleSettings.WHEEL_OUTLINE -> "轮盘描边";
            case WheelStyleSettings.WHEEL_OUTLINE_WIDTH -> "轮盘描边宽度";
            case WheelStyleSettings.WHEEL_OUTLINE_COLOR -> "轮盘描边颜色";
            case WheelStyleSettings.SELECTION_BACKGROUND -> "选中环底色";
            case WheelStyleSettings.SELECTION_OPACITY -> "选中环不透明度";
            case WheelStyleSettings.SELECTION_OUTLINE -> "选中环描边";
            case WheelStyleSettings.SELECTION_OUTLINE_WIDTH -> "选中环描边宽度";
            case WheelStyleSettings.SELECTION_OUTLINE_COLOR -> "选中环描边颜色";
            case WheelStyleSettings.PATTERN -> "装饰纹样";
            case WheelStyleSettings.SLOT_TEXTURES -> "槽位贴图（图标/选中框）";
            default -> field;
        };
    }

    // --- keys group -------------------------------------------------------------------------

    private static SettingGroup keyGroup() {
        List<SettingItem> items = new ArrayList<>();
        items.add(item("toggle_key", "轮盘打开快捷键", List.of(
                SettingOption.key("key.toggle", () -> Component.literal("打开/关闭轮盘"),
                        ClientInputSettings::toggleCombo, ClientInputSettings::setToggleCombo,
                        key -> ClientInputSettings.toggleKeyName()))));

        List<SettingOption> slots = new ArrayList<>();
        for (int i = 0; i < ClientInputSettings.SLOT_COUNT; i++) {
            final int slot = i;
            slots.add(SettingOption.key("key.slot." + i, () -> Component.literal("槽位 " + (slot + 1)),
                    () -> ClientInputSettings.slotCombo(slot),
                    combo -> ClientInputSettings.setSlotCombo(slot, combo),
                    ClientInputSettings::comboName));
        }
        items.add(item("slot_keys", "侧边栏槽位快捷键", slots));

        List<SettingOption> picker = List.of(
                numberChoice("key.picker.left", "上一页（左）",
                        ClientInputSettings.PICKER_LEFT),
                numberChoice("key.picker.right", "下一页（右）",
                        ClientInputSettings.PICKER_RIGHT),
                numberChoice("key.picker.up", "交换布局（上）",
                        ClientInputSettings.PICKER_UP),
                numberChoice("key.picker.down", "交换布局（下）",
                        ClientInputSettings.PICKER_DOWN));
        items.add(item("picker_keys", "选择界面翻页/布局键", picker));

        List<SettingOption> mouse = new ArrayList<>();
        for (ClientInputSettings.MouseAction action : ClientInputSettings.MouseAction.values()) {
            int index = action.ordinal();
            List<SettingOption.Preset> presets = new ArrayList<>();
            for (int button = org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
                 button <= org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_5; button++) {
                final int b = button;
                presets.add(new SettingOption.Preset(String.valueOf(b),
                        ClientInputSettings.mouseButtonName(b)));
            }
            mouse.add(SettingOption.choice("mouse." + action.name().toLowerCase(),
                    () -> Component.literal(ClientInputSettings.mouseActionName(action)),
                    () -> String.valueOf(ClientInputSettings.mouseButton(index)),
                    value -> ClientInputSettings.setMouseButton(index, Integer.parseInt(value)),
                    () -> presets));
        }
        items.add(item("mouse_gestures", "鼠标手势键", mouse));
        items.add(resetItem("keys", "恢复默认（按键）", ClientInputSettings::resetDefaults));
        return new SettingGroup(KEY_GROUP, Component.literal("按键"), items);
    }

    private static SettingOption numberChoice(String id, String labelText, int action) {
        List<SettingOption.Preset> presets = new ArrayList<>();
        for (int key = org.lwjgl.glfw.GLFW.GLFW_KEY_1;
             key <= org.lwjgl.glfw.GLFW.GLFW_KEY_4; key++) {
            final int k = key;
            presets.add(new SettingOption.Preset(String.valueOf(k),
                    ClientInputSettings.numberKeyName(k)));
        }
        return SettingOption.choice(id, () -> Component.literal(labelText),
                () -> String.valueOf(ClientInputSettings.pickerKey(action)),
                value -> ClientInputSettings.setPickerKey(action, Integer.parseInt(value)),
                () -> presets);
    }

    // --- function group ---------------------------------------------------------------------

    private static SettingGroup functionGroup() {
        List<SettingItem> items = new ArrayList<>();
        items.add(item("tier_priority", "库存层级优先级", List.of(
                tierSlider(InventoryMergeConfig.TIER_VANILLA, "基础物品栏（原版主库存）"),
                tierSlider(InventoryMergeConfig.TIER_LOCAL, "本地库存来源（如精妙背包）"),
                tierSlider(InventoryMergeConfig.TIER_REMOTE, "远程库存来源（如 ME 网络）"))));
        items.add(new SettingItem("source_priority", () -> Component.literal("已注册库存来源优先级"),
                ModSettings::sourcePriorityOptions));
        items.add(resetItem("function", "恢复默认（功能）", () -> {
            InventoryMergeConfig.resetPlayerPriorities();
            PrioritySettingsSync.localChanged();
        }));
        return new SettingGroup(FUNCTION_GROUP, Component.literal("功能"), items);
    }

    private static SettingOption tierSlider(String tier, String labelText) {
        return SettingOption.slider("tier." + tier, () -> Component.literal(labelText),
                () -> InventoryMergeConfig.tierPriority(tier),
                value -> {
                    InventoryMergeConfig.setTierPriority(tier, (int) Math.round(value));
                    PrioritySettingsSync.localChanged();
                },
                0.0, 99.0, 1.0,
                value -> String.format(java.util.Locale.ROOT, "%.0f", value));
    }

    private static List<SettingOption> sourcePriorityOptions() {
        List<SettingOption> out = new ArrayList<>();
        for (InventoryMergeApi.SourcePriorityInfo info : InventoryMergeApi.sourcePriorities()) {
            String label = (info.mode() == InventoryMergeMode.LOCAL ? "[本地] " : "[远程] ")
                    + info.id() + "（API 默认 " + info.defaultPriority() + "）";
            out.add(SettingOption.slider("source." + info.mode().name().toLowerCase() + "." + info.id(),
                    () -> Component.literal(label),
                    () -> currentSourcePriority(info.mode(), info.id(), info.defaultPriority()),
                    value -> {
                        InventoryMergeConfig.setSourcePriority(info.mode(), info.id(),
                                (int) Math.round(value));
                        PrioritySettingsSync.localChanged();
                    },
                    0.0, 99.0, 1.0,
                    value -> String.format(java.util.Locale.ROOT, "%.0f", value)));
        }
        return List.copyOf(out);
    }

    private static int currentSourcePriority(InventoryMergeMode mode, String id, int fallback) {
        for (InventoryMergeApi.SourcePriorityInfo info : InventoryMergeApi.sourcePriorities()) {
            if (info.mode() == mode && info.id().equals(id)) {
                return info.priority();
            }
        }
        return fallback;
    }

    // --- helpers ----------------------------------------------------------------------------

    private static SettingItem item(String id, String title, List<SettingOption> options) {
        return new SettingItem(id, () -> Component.literal(title), () -> options);
    }

    private static SettingItem resetItem(String groupId, String title, Runnable action) {
        return new SettingItem(groupId + ".reset", () -> Component.literal(title),
                () -> List.of(SettingOption.action(groupId + ".reset.action",
                        () -> Component.literal("恢复本组默认设置"), action)));
    }
}
