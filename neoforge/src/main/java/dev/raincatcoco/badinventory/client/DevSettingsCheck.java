package dev.raincatcoco.badinventory.client;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.api.InventoryMergeApi;
import dev.raincatcoco.badinventory.api.InventoryMergeConfig;
import dev.raincatcoco.badinventory.api.InventoryMergeMode;
import dev.raincatcoco.badinventory.client.hud.SideBarHud;
import dev.raincatcoco.badinventory.client.radial.BuiltInRadials;
import dev.raincatcoco.badinventory.client.radial.RadialStyle;
import dev.raincatcoco.badinventory.client.settings.ModSettings;
import dev.raincatcoco.badinventory.client.settings.ColorPaletteOverlay;
import dev.raincatcoco.badinventory.client.settings.PrioritySettingsSync;
import dev.raincatcoco.badinventory.client.settings.SettingGroup;
import dev.raincatcoco.badinventory.client.settings.SettingItem;
import dev.raincatcoco.badinventory.client.settings.SettingOption;
import dev.raincatcoco.badinventory.client.settings.SettingsScreen;
import dev.raincatcoco.badinventory.client.settings.WheelStyleSettings;
import dev.raincatcoco.badinventory.core.BorrowService;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import dev.raincatcoco.badinventory.mixin.KeyMappingAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Dev harness for the 0.1.2beta_dev2 internal settings framework ({@code -Psettings}). */
@EventBusSubscriber(modid = BadInventory.MOD_ID, value = Dist.CLIENT)
public final class DevSettingsCheck {
    private static int ticks;
    private static int phase;
    private static int wait;
    private static int pass;
    private static int failures;
    private static String originalMergeJson;
    private static int originalToggle;
    private static boolean finished;

    private DevSettingsCheck() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (finished || !Boolean.getBoolean("badinventory.devSettings")) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        ticks++;
        if (wait > 0) {
            wait--;
            return;
        }
        if (phase == 0) {
            if (ticks < 250 || minecraft.screen != null || !ClientState.isBarAvailable()) {
                return;
            }
            originalMergeJson = InventoryMergeConfig.overridesJson();
            originalToggle = ClientInputSettings.toggleKeyCode();
            ClientConfig.resetGuiSettings();
            ClientInputSettings.resetDefaults();
            InventoryMergeConfig.resetPlayerPriorities();
            InventoryMergeApi.reloadConfig();
            staticModelChecks();
            minecraft.setScreen(new SettingsScreen());
            phase = 10;
            wait = 2;
        } else if (phase == 10) {
            SettingsScreen screen = minecraft.screen instanceof SettingsScreen s ? s : null;
            if (screen == null) {
                fail("settings screen did not open for the key-group render check");
                finish(minecraft);
                return;
            }
            int keysRow = screen.devGroupRowTop(1);
            screen.mouseClicked(10, keysRow + 5, GLFW.GLFW_MOUSE_BUTTON_LEFT);
            screen.mouseReleased(10, keysRow + 5, GLFW.GLFW_MOUSE_BUTTON_LEFT);
            check(screen.devSelectedGroup() == 1,
                    "clicking the 按键 group selects it before the render check");
            phase = 11;
            wait = 3;
        } else if (phase == 11) {
            SettingsScreen screen = minecraft.screen instanceof SettingsScreen s ? s : null;
            if (screen == null) {
                fail("settings screen did not open");
                finish(minecraft);
                return;
            }
            int guiRow = screen.devGroupRowTop(0);
            screen.mouseClicked(10, guiRow + 5, GLFW.GLFW_MOUSE_BUTTON_LEFT);
            screen.mouseReleased(10, guiRow + 5, GLFW.GLFW_MOUSE_BUTTON_LEFT);
            check(screen.devSelectedGroup() == 0,
                    "the key group rendered several frames without crashing and GUI can be reselected");
            screenChecks(minecraft, screen);
            screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            check(minecraft.screen == null, "Esc closes the settings screen");
            RadialMenu.open(System.currentTimeMillis() - 400);
            phase = 2;
            wait = 6;
        } else if (phase == 2) {
            RadialScreen radial = minecraft.screen instanceof RadialScreen r ? r : null;
            if (radial == null) {
                fail("radial did not open for the settings-entry check");
                finish(minecraft);
                return;
            }
            check(radial.isRevealed(), "the radial is revealed for the settings entry check");
            radial.mouseClicked(8, 8, GLFW.GLFW_MOUSE_BUTTON_LEFT);
            SettingsScreen settings = minecraft.screen instanceof SettingsScreen s ? s : null;
            check(settings != null, "the setting.png icon at the radial top-left opens the settings screen");
            if (settings != null) {
                int toggle = ClientInputSettings.toggleKeyCode();
                settings.keyReleased(toggle, 0, 0);
                check(minecraft.screen == settings,
                        "releasing the radial shortcut does not close the settings screen");
                settings.keyPressed(toggle, 0, 0);
                check(minecraft.screen == null,
                        "pressing the radial shortcut again closes the settings screen");
            }
            reopenAndTestInventoryKey(minecraft);
            testComboHandler(minecraft);
            testClientTierResolution(minecraft);
            restore();
            finish(minecraft);
        }
    }

    private static void staticModelChecks() {
        List<SettingGroup> groups = ModSettings.groups();
        check(groups.size() >= 3 && groups.get(0).id.equals(ModSettings.GUI_GROUP)
                        && groups.get(1).id.equals(ModSettings.KEY_GROUP)
                        && groups.get(2).id.equals(ModSettings.FUNCTION_GROUP),
                "settings model has the GUI / 按键 / 功能 groups in order");
        for (SettingGroup group : groups) {
            SettingItem last = group.items().get(group.items().size() - 1);
            check(last.id.endsWith(".reset")
                            && last.options().size() == 1
                            && last.options().get(0).kind() == SettingOption.Kind.ACTION,
                    "group " + group.id + " ends with a restore-defaults action");
        }
        check(option(ModSettings.GUI_GROUP, "radial_size", "radial.size").kind() == SettingOption.Kind.SLIDER,
                "轮盘大小 is a slider option");
        check(option(ModSettings.GUI_GROUP, "radial_style", "wheel.opacity").kind() == SettingOption.Kind.SLIDER
                        && option(ModSettings.GUI_GROUP, "radial_style", "wheel.outline").kind() == SettingOption.Kind.TOGGLE
                        && option(ModSettings.GUI_GROUP, "radial_style", "wheel.background").kind() == SettingOption.Kind.OVERLAY,
                "轮盘显示形式 uses slider, toggle and overlay palette option kinds");
        check(option(ModSettings.GUI_GROUP, "radial_style", "wheel.background").enabled(),
                "without a supplying pack the wheel background is editable");
        check(option(ModSettings.GUI_GROUP, "resource_pack", "resource_pack.global").kind() == SettingOption.Kind.TOGGLE,
                "材质包调整 has a global apply toggle");
        check(option(ModSettings.GUI_GROUP, "resource_pack", "resource_pack.pattern").kind() == SettingOption.Kind.TOGGLE
                        && option(ModSettings.GUI_GROUP, "resource_pack", "resource_pack.slot_textures").kind() == SettingOption.Kind.TOGGLE,
                "材质包调整 exposes per-item toggles for pattern and slot textures");
        check(option(ModSettings.KEY_GROUP, "slot_keys", "key.slot.0").kind() == SettingOption.Kind.KEY
                        && option(ModSettings.KEY_GROUP, "toggle_key", "key.toggle").kind() == SettingOption.Kind.KEY,
                "按键 group exposes the toggle key and per-slot key capture");
        SettingOption picker = option(ModSettings.KEY_GROUP, "picker_keys", "key.picker.left");
        check(picker.kind() == SettingOption.Kind.CHOICE && picker.presets().size() == 4
                        && picker.presets().stream().allMatch(p -> p.label().matches("[1-4]")),
                "picker keys are preset choices limited to 1/2/3/4");
        SettingOption mouse = option(ModSettings.KEY_GROUP, "mouse_gestures", "mouse.primary");
        check(mouse.kind() == SettingOption.Kind.CHOICE && mouse.presets().size() == 5,
                "mouse gestures are preset choices limited to the five mouse buttons");
        int choiceCount = 0;
        boolean allChoicesReadable = true;
        try {
            for (SettingGroup group : groups) {
                for (SettingItem item : group.items()) {
                    for (SettingOption choice : item.options()) {
                        if (choice.kind() == SettingOption.Kind.CHOICE) {
                            choiceCount++;
                            allChoicesReadable &= choice.choice() != null && !choice.presets().isEmpty();
                        }
                    }
                }
            }
        } catch (RuntimeException failure) {
            allChoicesReadable = false;
        }
        check(allChoicesReadable && choiceCount == 9,
                "all CHOICE options expose their current value without NPE (keys render path)");

        // Style values and the resource-pack application switch.
        check(WheelStyleSettings.effective(mc().getResourceManager()).equals(RadialStyle.DEFAULT),
                "the manual defaults reproduce the original wheel style");
        SettingOption background = option(ModSettings.GUI_GROUP, "radial_style", "wheel.background");
        check(WheelStyleSettings.parseRgbText("#123456") != null
                        && WheelStyleSettings.parseRgbText("not-a-color") == null,
                "color hex parsing validates values for the overlay palette");
        background.setText("#123456");
        check(ClientConfig.wheelRgb() == 0x123456
                        && WheelStyleSettings.effective(mc().getResourceManager()).wheel().fillArgb()
                        == new RadialStyle.Layer(0x123456, 0.4f, false, 1f, 0xFFFFFFFF).fillArgb(),
                "a manual custom color becomes the effective wheel background");
        ClientConfig.setWheelOpacity(0.25);
        check(WheelStyleSettings.effective(mc().getResourceManager()).wheel().opacity() == 0.25f,
                "manual opacity is applied when no pack supplies the field");
        ClientConfig.setApplyResourcePackStyle(false);
        check(!WheelStyleSettings.lockedByPack(mc().getResourceManager(), WheelStyleSettings.WHEEL_BACKGROUND),
                "turning off resource-pack application unlocks manual style options");
        check(WheelStyleSettings.packValueAllowed(true, true, true)
                        && !WheelStyleSettings.packValueAllowed(false, true, true)
                        && !WheelStyleSettings.packValueAllowed(true, false, true)
                        && !WheelStyleSettings.packValueAllowed(true, true, false),
                "a pack value wins only when globally applied, per-item enabled and actually supplied");
        ClientConfig.resetGuiSettings();
        check(ClientConfig.applyResourcePackStyle() && ClientConfig.radialSizePercent() == 100
                        && WheelStyleSettings.effective(mc().getResourceManager()).equals(RadialStyle.DEFAULT),
                "GUI restore-defaults restores size, style and pack toggles");

        // Keys: uniqueness by swapping, free custom slot key, and HUD prompt.
        ClientInputSettings.setSlotKey(0, GLFW.GLFW_KEY_G);
        check(ClientInputSettings.slotKey(0) == GLFW.GLFW_KEY_G
                        && ClientInputSettings.slotForKey(GLFW.GLFW_KEY_G) == 0
                        && ClientInputSettings.slotPrompt(0).equals(ClientInputSettings.keyName(GLFW.GLFW_KEY_G))
                        && SideBarHud.slotLabel(0, true).equals(ClientInputSettings.keyName(GLFW.GLFW_KEY_G))
                        && SideBarHud.slotLabel(0, false).equals("1"),
                "a custom side-slot key changes both mapping and the armed HUD prompt (idle keeps the slot number)");
        ClientInputSettings.setSlotKey(1, GLFW.GLFW_KEY_G);
        check(ClientInputSettings.slotKey(1) == GLFW.GLFW_KEY_G
                        && ClientInputSettings.slotKey(0) == GLFW.GLFW_KEY_F2
                        && unique(ClientConfig.slotKeys(), 12),
                "assigning a used side-slot key swaps with its previous owner; no duplicates remain");
        ClientInputSettings.resetDefaults();
        ClientInputSettings.setSlotKey(0, GLFW.GLFW_KEY_G, GLFW.GLFW_MOD_SHIFT);
        check(ClientInputSettings.slotKey(0) == GLFW.GLFW_KEY_G
                        && ClientInputSettings.slotModifiers(0) == GLFW.GLFW_MOD_SHIFT
                        && ClientInputSettings.slotForKey(GLFW.GLFW_KEY_G) == -1
                        && ClientInputSettings.slotForKey(GLFW.GLFW_KEY_G, GLFW.GLFW_MOD_SHIFT) == 0
                        && ClientInputSettings.slotPrompt(0).equals("Shift+G")
                        && SideBarHud.slotLabel(0, true).equals("Shift+G"),
                "key-type options capture modifier combinations (Shift+G) and render them in the HUD");
        ClientConfig.load();
        check(ClientInputSettings.slotKey(0) == GLFW.GLFW_KEY_G
                        && ClientInputSettings.slotModifiers(0) == GLFW.GLFW_MOD_SHIFT,
                "the packed slot combo survives a client config save/load round trip");
        ClientInputSettings.setSlotKey(1, GLFW.GLFW_KEY_G, GLFW.GLFW_MOD_SHIFT);
        check(ClientInputSettings.slotKey(1) == GLFW.GLFW_KEY_G
                        && ClientInputSettings.slotModifiers(1) == GLFW.GLFW_MOD_SHIFT
                        && ClientInputSettings.slotKey(0) == GLFW.GLFW_KEY_F2
                        && ClientInputSettings.slotModifiers(0) == 0
                        && unique(ClientConfig.slotKeys(), 12),
                "a duplicate combo swaps with its owner and keeps the combo domain duplicate-free");
        ClientInputSettings.resetDefaults();
        ClientInputSettings.setPickerKey(ClientInputSettings.PICKER_LEFT, GLFW.GLFW_KEY_2);
        check(ClientInputSettings.pickerKey(ClientInputSettings.PICKER_LEFT) == GLFW.GLFW_KEY_2
                        && ClientInputSettings.pickerKey(ClientInputSettings.PICKER_UP) == GLFW.GLFW_KEY_1
                        && unique(ClientConfig.pickerKeys(), 4),
                "picker keys stay a duplicate-free permutation of 1..4 via swap");
        ClientInputSettings.resetDefaults();
        ClientInputSettings.setMouseButton(ClientInputSettings.MouseAction.PRIMARY.ordinal(),
                GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        check(ClientInputSettings.mouseAction(GLFW.GLFW_MOUSE_BUTTON_RIGHT)
                        == ClientInputSettings.MouseAction.PRIMARY
                        && ClientInputSettings.mouseAction(GLFW.GLFW_MOUSE_BUTTON_LEFT)
                        == ClientInputSettings.MouseAction.SECONDARY
                        && unique(ClientConfig.mouseButtons(), 5),
                "mouse gestures stay a duplicate-free mapping over left/right/middle/side1/side2");
        ClientInputSettings.resetDefaults();
        ClientInputSettings.setToggleKey(GLFW.GLFW_KEY_H);
        check(ClientInputSettings.toggleKeyCode() == GLFW.GLFW_KEY_H
                        && ClientInputSettings.isToggleKey(GLFW.GLFW_KEY_H, 0),
                "the mod toggle key can be changed through the key option");
        ClientInputSettings.resetDefaults();
        ClientInputSettings.setToggleCombo(ClientInputSettings.packCombo(GLFW.GLFW_KEY_H,
                GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SHIFT));
        check(ClientInputSettings.toggleKeyCode() == GLFW.GLFW_KEY_H
                        && ClientInputSettings.toggleModifiers()
                        == (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SHIFT)
                        && ClientInputSettings.toggleKeyName().equals("Ctrl+Shift+H")
                        && ClientInputSettings.isToggleKey(GLFW.GLFW_KEY_H, 0,
                        GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SHIFT)
                        && !ClientInputSettings.isToggleKey(GLFW.GLFW_KEY_H, 0, 0),
                "the toggle key accepts modifier combinations and displays them");
        ClientConfig.load();
        check(ClientInputSettings.toggleModifiers()
                        == (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SHIFT),
                "toggle modifiers survive a client config save/load round trip");
        ClientInputSettings.resetDefaults();
        check(ClientInputSettings.toggleKeyCode() == GLFW.GLFW_KEY_CAPS_LOCK
                        && ClientInputSettings.slotKey(0) == GLFW.GLFW_KEY_F1,
                "key restore-defaults restores the toggle and slot defaults");

        // Priorities: player override leaves the API default untouched.
        List<InventoryMergeApi.SourcePriorityInfo> infos = InventoryMergeApi.sourcePriorities();
        check(!infos.isEmpty(), "registered inventory sources are listed in the function group");
        if (!infos.isEmpty()) {
            InventoryMergeApi.SourcePriorityInfo info = infos.get(infos.size() - 1);
            int oldDefault = info.defaultPriority();
            InventoryMergeConfig.setSourcePriority(info.mode(), info.id(), 7);
            InventoryMergeApi.reloadConfig();
            InventoryMergeApi.SourcePriorityInfo changed = InventoryMergeApi.sourcePriorities().stream()
                    .filter(i -> i.mode() == info.mode() && i.id().equals(info.id())).findFirst().orElse(null);
            check(changed != null && changed.priority() == 7 && changed.defaultPriority() == oldDefault,
                    "a player source-priority edit changes the effective value but not the API default");
            InventoryMergeConfig.setTierPriority(InventoryMergeConfig.TIER_REMOTE, 0);
            InventoryMergeApi.reloadConfig();
            check(InventoryMergeConfig.tierPriority(InventoryMergeConfig.TIER_REMOTE) == 0
                            && InventoryMergeConfig.tierBefore(InventoryMergeConfig.TIER_REMOTE,
                            InventoryMergeConfig.TIER_LOCAL),
                    "player tier priorities can put a remote tier ahead of the local tier");
            InventoryMergeConfig.resetPlayerPriorities();
            InventoryMergeApi.reloadConfig();
            InventoryMergeApi.SourcePriorityInfo restored = InventoryMergeApi.sourcePriorities().stream()
                    .filter(i -> i.mode() == info.mode() && i.id().equals(info.id())).findFirst().orElse(null);
            check(restored != null && restored.priority() == restored.defaultPriority()
                            && InventoryMergeConfig.tierPriority(InventoryMergeConfig.TIER_LOCAL) == 1,
                    "function restore-defaults removes player overrides and returns to API defaults");
        }
    }

    private static void screenChecks(Minecraft minecraft, SettingsScreen screen) {
        int right = screen.width - 2;
        check(screen.devGroups().size() >= 3 && screen.devSelectedGroup() == 0
                        && screen.width > 200 && screen.height > 100,
                "settings screen lays out the directory and options for the current window");
        int max = screen.devOptionMaxScroll();
        check(max > 0, "the options pane content is taller than the viewport and can scroll");
        int before = screen.devOptionScroll();
        screen.mouseScrolled(right, screen.height / 2.0, 0, -10);
        check(screen.devOptionScroll() > before, "mouse wheel scrolls the options pane");
        screen.mouseScrolled(right, screen.height / 2.0, 0, 100);
        check(screen.devOptionScroll() == 0, "mouse wheel scrolls back to the top and clamps");
        screen.mouseClicked(right, screen.height - 20, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        screen.mouseDragged(right, screen.height - 60, GLFW.GLFW_MOUSE_BUTTON_LEFT, 0, -40);
        check(screen.devOptionScroll() > 0, "dragging inside the options pane scrolls it");
        screen.mouseReleased(right, screen.height - 60, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        screen.mouseScrolled(right, screen.height / 2.0, 0, 100);

        // Extend the directory to make it overflow and verify its independent scrolling.
        for (int i = 0; i < 10; i++) {
            ModSettings.registerGroup(new SettingGroup("dev_extra_" + i, Component.literal("额外 " + i),
                    List.of()));
        }
        screen.mouseScrolled(10, screen.height / 2.0, 0, -10);
        check(screen.devGroupScroll() > 0, "mouse wheel scrolls an overflowing directory pane");
        screen.mouseScrolled(10, screen.height / 2.0, 0, 100);
        for (int i = 0; i < 10; i++) {
            ModSettings.unregisterGroup("dev_extra_" + i);
        }
        screen.mouseScrolled(right, screen.height / 2.0, 0, 100);

        // Group selection by left-clicking row 1 (按键).
        int keysRow = screen.devGroupRowTop(1);
        screen.mouseClicked(10, keysRow + 5, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        screen.mouseReleased(10, keysRow + 5, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        check(screen.devSelectedGroup() == 1, "clicking a directory row selects the 按键 group");

        // Choice click with swap; operate on visible picker options after scrolling them into view.
        SettingsScreen.ControlHit picker = scrollTo(screen, "key.picker.left", SettingsScreen.HitKind.PRESET, "50");
        if (picker == null) {
            fail("could not find the picker key preset control");
        } else {
            screen.mouseClicked(centerX(picker.rect), centerY(picker.rect), GLFW.GLFW_MOUSE_BUTTON_LEFT);
            screen.mouseReleased(centerX(picker.rect), centerY(picker.rect), GLFW.GLFW_MOUSE_BUTTON_LEFT);
            check(ClientInputSettings.pickerKey(ClientInputSettings.PICKER_LEFT) == GLFW.GLFW_KEY_2
                            && unique(ClientConfig.pickerKeys(), 4),
                    "clicking a picker-key preset swaps duplicates without breaking uniqueness");
        }
        ClientInputSettings.resetDefaults();

        // Key capture through the UI.
        SettingsScreen.ControlHit slotKey = scrollTo(screen, "key.slot.0", SettingsScreen.HitKind.KEY, null);
        if (slotKey == null) {
            fail("could not find the slot-0 key control");
        } else {
            screen.mouseClicked(centerX(slotKey.rect), centerY(slotKey.rect), GLFW.GLFW_MOUSE_BUTTON_LEFT);
            screen.keyPressed(GLFW.GLFW_KEY_G, 0, 0);
            check(ClientInputSettings.slotKey(0) == GLFW.GLFW_KEY_G
                            && SideBarHud.slotLabel(0, true).equals(ClientInputSettings.keyName(GLFW.GLFW_KEY_G)),
                    "clicking a key option and pressing G captures the new slot key");
        }
        ClientInputSettings.resetDefaults();
        slotKey = scrollTo(screen, "key.slot.0", SettingsScreen.HitKind.KEY, null);
        if (slotKey == null) {
            fail("could not find the slot-0 key control for the combo test");
        } else {
            screen.mouseClicked(centerX(slotKey.rect), centerY(slotKey.rect), GLFW.GLFW_MOUSE_BUTTON_LEFT);
            check(screen.devCapturingKey() != null,
                    "clicking a 按键型 option enters its capture hint state");
            check(screen.devSelectedEdit() == screen.devCapturingKey(),
                    "the clicked 按键型 row is also the selected edit row for the darker hint");
            check(screen.devControlHit("key.slot.0", SettingsScreen.HitKind.KEY, null).option
                            == screen.devCapturingKey(),
                    "the settings option identity stays stable across a layout rebuild");
            check(screen.devRowHighlight("key.slot.0") == 0xFFFFFFFF,
                    "active key capture switches the editing row background to white");
            screen.keyPressed(GLFW.GLFW_KEY_LEFT_SHIFT, 0, GLFW.GLFW_MOD_SHIFT);
            check(screen.devCapturingKey() != null,
                    "pressing only a modifier keeps the 按键型 option waiting for its main key");
            screen.keyPressed(GLFW.GLFW_KEY_G, 0, GLFW.GLFW_MOD_SHIFT);
            check(ClientInputSettings.slotCombo(0)
                            == ClientInputSettings.packCombo(GLFW.GLFW_KEY_G, GLFW.GLFW_MOD_SHIFT)
                            && ClientInputSettings.slotForKey(GLFW.GLFW_KEY_G) == -1
                            && ClientInputSettings.slotForKey(GLFW.GLFW_KEY_G, GLFW.GLFW_MOD_SHIFT) == 0
                            && ClientInputSettings.slotPrompt(0).equals("Shift+G"),
                    "capturing Shift then G stores and displays the modifier combination");
            check(screen.devCapturingKey() == null && screen.devSelectedEdit() != null
                            && screen.devSelectedEdit().id.equals("key.slot.0"),
                    "after capture the 按键型 row stays selected with its new value instead of reverting to hover");
            check(screen.devRowHighlight("key.slot.0") == 0x55606060,
                    "after capture ends the row returns from the white edit background to the selected hint tint");
        }
        ClientInputSettings.resetDefaults();

        // GUI group: slider drag, toggle click, custom text.
        int guiRow = screen.devGroupRowTop(0);
        screen.mouseClicked(10, guiRow + 5, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        screen.mouseReleased(10, guiRow + 5, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        check(screen.devSelectedEdit() == null,
                "clicking another group clears the selected edit-row hint");
        screen.mouseScrolled(right, screen.height / 2.0, 0, 100);
        SettingsScreen.ControlHit size = screen.devControlHit("radial.size", SettingsScreen.HitKind.SLIDER, null);
        check(size != null, "the wheel-size slider is present in the GUI group");
        if (size != null) {
            screen.mouseClicked(size.rect.x2() - 1, centerY(size.rect), GLFW.GLFW_MOUSE_BUTTON_LEFT);
            screen.mouseDragged(size.rect.x2() - 1, centerY(size.rect),
                    GLFW.GLFW_MOUSE_BUTTON_LEFT, 0, 0);
            screen.mouseReleased(size.rect.x2() - 1, centerY(size.rect), GLFW.GLFW_MOUSE_BUTTON_LEFT);
            check(ClientConfig.radialSizePercent() >= 145,
                    "dragging the 轮盘大小 slider changes the radial size setting");
        }
        ClientConfig.resetGuiSettings();
        screen.mouseScrolled(right, screen.height / 2.0, 0, 100);
        SettingsScreen.ControlHit global = scrollTo(screen, "resource_pack.global",
                SettingsScreen.HitKind.TOGGLE, null);
        if (global != null) {
            screen.mouseClicked(centerX(global.rect), centerY(global.rect), GLFW.GLFW_MOUSE_BUTTON_LEFT);
            screen.mouseReleased(centerX(global.rect), centerY(global.rect), GLFW.GLFW_MOUSE_BUTTON_LEFT);
            check(!ClientConfig.applyResourcePackStyle(),
                    "clicking the material-pack global toggle turns pack application off");
        }
        ClientConfig.resetGuiSettings();

        screen.mouseScrolled(right, screen.height / 2.0, 0, 100);
        SettingsScreen.ControlHit background = scrollTo(screen, "wheel.background",
                SettingsScreen.HitKind.OVERLAY, null);
        if (background == null) {
            fail("could not find the wheel-background overlay control");
        } else {
            screen.mouseClicked(centerX(background.rect), centerY(background.rect), GLFW.GLFW_MOUSE_BUTTON_LEFT);
            ColorPaletteOverlay overlay = screen.devOverlay();
            check(overlay != null, "clicking a color option invokes the color-palette overlay");
            for (char c : "#234567".toCharArray()) {
                screen.charTyped(c, 0);
            }
            screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
            check(ClientConfig.wheelRgb() == 0x234567,
                    "typing #234567 in the overlay color-code field and Enter sets the manual color");
            check(screen.devOverlay() == null, "confirming the color overlay returns to the settings screen");
        }
        ClientConfig.resetGuiSettings();
        screen.mouseScrolled(right, screen.height / 2.0, 0, 100);
        background = scrollTo(screen, "wheel.background", SettingsScreen.HitKind.OVERLAY, null);
        if (background != null) {
            screen.mouseClicked(centerX(background.rect), centerY(background.rect), GLFW.GLFW_MOUSE_BUTTON_LEFT);
            ColorPaletteOverlay overlay = screen.devOverlay();
            if (overlay == null) {
                fail("color overlay did not reopen for the palette/swatch checks");
            } else {
                overlay.devLayout(screen.width, screen.height);
                SettingsScreen.Rect swatch = overlay.devSwatchRect(6);
                screen.mouseClicked(centerX(swatch), centerY(swatch), GLFW.GLFW_MOUSE_BUTTON_LEFT);
                check(overlay.rgbValue() == 0xFF0000 && overlay.hexBuffer().equals("#FF0000"),
                        "a quick palette swatch updates the overlay's current RGB color");
                SettingsScreen.Rect blueBar = overlay.devRgbBarRect(2);
                screen.mouseClicked(blueBar.x2(), centerY(blueBar), GLFW.GLFW_MOUSE_BUTTON_LEFT);
                check((overlay.rgbValue() & 0xFF) >= 250,
                        "dragging/clicking an RGB gradient bar sets that channel across its full range");
                SettingsScreen.Rect confirm = overlay.devConfirmRect();
                screen.mouseClicked(centerX(confirm), centerY(confirm), GLFW.GLFW_MOUSE_BUTTON_LEFT);
                check(screen.devOverlay() == null && ClientConfig.wheelRgb() == 0xFF00FF,
                        "the overlay confirm button applies the picked RGB color");
            }
        }
        ClientConfig.resetGuiSettings();
        screen.mouseScrolled(right, screen.height / 2.0, 0, 100);
        background = scrollTo(screen, "wheel.background", SettingsScreen.HitKind.OVERLAY, null);
        if (background != null) {
            screen.mouseClicked(centerX(background.rect), centerY(background.rect), GLFW.GLFW_MOUSE_BUTTON_LEFT);
            check(screen.devOverlay() != null, "color overlay opened for the cancel check");
            screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            check(screen.devOverlay() == null && minecraft.screen == screen
                            && ClientConfig.wheelRgb() == 0x000000,
                    "Esc cancels the color overlay without closing settings or applying a color");
        }
    }

    private static void reopenAndTestInventoryKey(Minecraft minecraft) {
        minecraft.setScreen(new SettingsScreen());
        SettingsScreen screen = minecraft.screen instanceof SettingsScreen s ? s : null;
        if (screen == null) {
            fail("settings screen did not reopen for the inventory-key close check");
            return;
        }
        int inv = ((KeyMappingAccessor) (Object) minecraft.options.keyInventory).badinventory$key().getValue();
        screen.keyPressed(inv, 0, 0);
        check(minecraft.screen == null, "pressing the vanilla inventory key closes the settings screen");
    }

    private static void testComboHandler(Minecraft minecraft) {
        boolean armedBefore = ClientState.isArmed();
        ClientState.setArmed(true);
        ClientInputSettings.setSlotKey(2, GLFW.GLFW_KEY_G, GLFW.GLFW_MOD_SHIFT);
        long window = minecraft.getWindow().getWindow();
        minecraft.keyboardHandler.keyPress(window, GLFW.GLFW_KEY_G, 0,
                GLFW.GLFW_PRESS, GLFW.GLFW_MOD_SHIFT);
        check(ClientState.selected() == 2,
                "the real KeyboardHandler routes a Shift+G combo to side slot 3");
        minecraft.keyboardHandler.keyPress(window, GLFW.GLFW_KEY_G, 0,
                GLFW.GLFW_RELEASE, GLFW.GLFW_MOD_SHIFT);
        ClientState.setArmed(armedBefore);
        ClientInputSettings.resetDefaults();
    }

    /**
     * The server may choose an opaque local/remote source even though the client found a lower
     * visible stack. Client-side getItemBySlot/resolveFor must follow the tier order too, using
     * the bound identity copy instead of handing out the inventory stack.
     */
    private static void testClientTierResolution(Minecraft minecraft) {
        var player = minecraft.player;
        var inventory = player.getInventory();
        var bindings = ClientState.bindings();
        PlayerBindings savedBindings = new PlayerBindings();
        savedBindings.copyFrom(bindings);
        ItemStack savedSlot = inventory.getItem(20).copy();
        ItemStack inventoryDiamonds = new ItemStack(Items.DIAMOND, 5);
        inventoryDiamonds.set(DataComponents.CUSTOM_NAME, Component.literal("dev-tier-probe"));
        inventory.setItem(20, inventoryDiamonds);
        bindings.set(11, inventoryDiamonds.copyWithCount(1));
        bindings.select(11);
        try {
            InventoryMergeConfig.resetPlayerPriorities();
            InventoryMergeConfig.setTierPriority(InventoryMergeConfig.TIER_REMOTE, 0);
            InventoryMergeConfig.setTierPriority(InventoryMergeConfig.TIER_VANILLA, 1);
            InventoryMergeConfig.setTierPriority(InventoryMergeConfig.TIER_LOCAL, 2);
            ItemStack remoteFirst = BorrowService.resolve(player, bindings);
            check(remoteFirst != inventoryDiamonds && remoteFirst.is(Items.DIAMOND)
                            && remoteFirst.getCount() == 1,
                    "client resolve uses the bound identity copy when remote outranks inventory");
            ItemStack hand = player.getMainHandItem();
            check(hand != inventoryDiamonds && hand.is(Items.DIAMOND) && hand.getCount() == 1,
                    "client main-hand (getItemBySlot) no longer returns the inventory stack when remote outranks it");
            ItemStack hudRemoteFirst = BorrowService.resolveFor(inventory, bindings, 11);
            check(hudRemoteFirst != inventoryDiamonds && hudRemoteFirst.getCount() == 1,
                    "client HUD/radial resolveFor also respects remote being ahead of inventory");

            InventoryMergeConfig.setTierPriority(InventoryMergeConfig.TIER_LOCAL, 0);
            InventoryMergeConfig.setTierPriority(InventoryMergeConfig.TIER_VANILLA, 1);
            InventoryMergeConfig.setTierPriority(InventoryMergeConfig.TIER_REMOTE, 2);
            ItemStack localFirst = BorrowService.resolve(player, bindings);
            check(localFirst != inventoryDiamonds && localFirst.is(Items.DIAMOND)
                            && localFirst.getCount() == 1,
                    "client resolve uses the identity copy when the hidden local source outranks inventory too");

            InventoryMergeConfig.resetPlayerPriorities();
            ItemStack defaultOrder = BorrowService.resolve(player, bindings);
            ItemStack defaultFor = BorrowService.resolveFor(inventory, bindings, 11);
            check(defaultOrder == inventoryDiamonds && defaultFor == inventoryDiamonds,
                    "default vanilla-first order still returns the live visible inventory stack to the client");
        } finally {
            InventoryMergeConfig.resetPlayerPriorities();
            inventory.setItem(20, savedSlot);
            bindings.copyFrom(savedBindings);
        }
    }

    private static SettingsScreen.ControlHit scrollTo(SettingsScreen screen, String optionId,
                                                      SettingsScreen.HitKind kind, String value) {
        for (int i = 0; i < 24; i++) {
            SettingsScreen.ControlHit hit = screen.devControlHit(optionId, kind, value);
            if (hit != null) {
                boolean visible = hit.rect.y1() >= screen.devContentTop() + 2
                        && hit.rect.y2() <= screen.height - 4;
                boolean fully = visible && hit.rect.x1() >= screen.devDirWidth() + 4
                        && hit.rect.x2() <= screen.width - 2;
                if (fully) {
                    return hit;
                }
                int direction = hit.rect.y1() < screen.devContentTop() + 2 ? 8 : -8;
                screen.mouseScrolled(screen.width - 2, screen.height / 2.0, 0, direction);
            } else {
                screen.mouseScrolled(screen.width - 2, screen.height / 2.0, 0, -8);
            }
        }
        return null;
    }

    private static double centerX(SettingsScreen.Rect rect) {
        return (rect.x1() + rect.x2()) / 2.0;
    }

    private static double centerY(SettingsScreen.Rect rect) {
        return (rect.y1() + rect.y2()) / 2.0;
    }

    private static SettingOption option(String groupId, String itemId, String optionId) {
        SettingGroup group = ModSettings.group(groupId);
        if (group == null) {
            return null;
        }
        for (SettingItem item : group.items()) {
            if (!item.id.equals(itemId)) {
                continue;
            }
            for (SettingOption option : item.options()) {
                if (option.id.equals(optionId)) {
                    return option;
                }
            }
        }
        return null;
    }

    private static boolean unique(int[] values, int expectedLength) {
        if (values == null || values.length != expectedLength) {
            return false;
        }
        HashSet<Integer> seen = new HashSet<>();
        for (int value : values) {
            if (!seen.add(value)) {
                return false;
            }
        }
        return true;
    }

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    private static void restore() {
        try {
            InventoryMergeConfig.applyOverridesJson(originalMergeJson);
            InventoryMergeApi.reloadConfig();
        } catch (RuntimeException ignored) {
        }
        ClientConfig.resetGuiSettings();
        ClientInputSettings.resetDefaults();
        if (originalToggle > 0) {
            ClientInputSettings.setToggleKey(originalToggle);
        }
    }

    private static void finish(Minecraft minecraft) {
        if (minecraft.screen instanceof SettingsScreen) {
            minecraft.setScreen(null);
        }
        finished = true;
        BadInventory.LOGGER.info("[devTest] settings checks finished: PASS={} FAIL={}", pass, failures);
    }

    private static void check(boolean condition, String label) {
        if (condition) {
            pass++;
        } else {
            failures++;
        }
        BadInventory.LOGGER.info("[devTest] {}: settings: {}", condition ? "PASS" : "FAIL", label);
    }

    private static void fail(String label) {
        failures++;
        BadInventory.LOGGER.info("[devTest] FAIL: settings: {}", label);
    }
}
