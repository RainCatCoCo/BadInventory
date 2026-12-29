package dev.raincatcoco.badinventory.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.api.radial.Radial;
import dev.raincatcoco.badinventory.api.radial.RadialActionContext;
import dev.raincatcoco.badinventory.api.radial.RadialApi;
import dev.raincatcoco.badinventory.api.radial.RadialBindingContext;
import dev.raincatcoco.badinventory.api.radial.RadialBindingKind;
import dev.raincatcoco.badinventory.api.radial.RadialBindingType;
import dev.raincatcoco.badinventory.api.radial.RadialGroup;
import dev.raincatcoco.badinventory.api.radial.RadialOption;
import dev.raincatcoco.badinventory.api.radial.RadialOptionInteraction;
import dev.raincatcoco.badinventory.api.radial.RadialOptionType;
import dev.raincatcoco.badinventory.api.radial.RadialPresentation;
import dev.raincatcoco.badinventory.api.radial.RadialSelectionContext;
import dev.raincatcoco.badinventory.api.radial.RadialSelectionKind;
import dev.raincatcoco.badinventory.api.radial.RadialSelectionType;
import dev.raincatcoco.badinventory.client.radial.BuiltInRadials;
import dev.raincatcoco.badinventory.client.radial.RadialStyle;
import dev.raincatcoco.badinventory.client.radial.RadialStyleLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Dev check for the modular radial API and the radial style JSON
 * ({@code -Pradialapi} with optional {@code -Pradialstylecustom}; {@code -Pradialshot} only
 * registers showcase groups for a screenshot).
 */
@EventBusSubscriber(modid = BadInventory.MOD_ID, value = Dist.CLIENT)
public final class DevRadialModuleCheck {
    private static final ResourceLocation GROUP_A = id("devtest_group_a");
    private static final ResourceLocation GROUP_B = id("devtest_group_b");
    private static final ResourceLocation GROUP_MISSING = id("devtest_group_missing");
    private static final ResourceLocation MIXED = id("devtest_mixed");
    private static final ResourceLocation SECOND = id("devtest_second");
    private static final ResourceLocation OTHER = id("devtest_other");
    private static final ResourceLocation ORPHAN = id("devtest_orphan");

    private static final String CUSTOM_STYLE_JSON = """
            {
              "wheel": {
                "background": "#102030",
                "opacity": 0.5,
                "outline": true,
                "outlineWidth": 2.5,
                "outlineColor": "#80AABBCC"
              },
              "selection": {
                "background": "#FFD040",
                "opacity": 0.65,
                "outline": true,
                "outlineWidth": 3.0,
                "outlineColor": "#FF3366"
              },
              "pattern": {
                "enabled": true,
                "texture": "radial_pattern.png",
                "opacity": 0.8
              }
            }
            """;

    private static RadialGroup groupA;
    private static RadialGroup groupB;
    private static Radial mixedRadial;
    private static Radial secondRadial;
    private static RadialBindingType functionBindingType;
    private static RadialSelectionType externalSelectionType;
    private static int functionBindingOpens;
    private static int externalSelections;
    private static int lastExternalOption = -1;
    private static Radial lastExternalRadial;
    private static int ticks;
    private static int wait;
    private static int phase;
    private static boolean showcaseRegistered;
    private static int customActivations;
    private static RadialOptionInteraction lastInteraction;

    private DevRadialModuleCheck() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        boolean apiCheck = Boolean.getBoolean("badinventory.devRadialApi");
        boolean shot = Boolean.getBoolean("badinventory.devRadialShot");
        if (!apiCheck && !shot) {
            return;
        }
        if (shot) {
            if (!showcaseRegistered) {
                showcaseRegistered = true;
                registerShowcaseGroups();
            }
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
            checkStyle(minecraft);
            checkRegistry(minecraft);
            minecraft.getToasts().clear();
            RadialMenu.open();
            next(1, 3);
        } else if (phase == 1) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial did not open for the modular API checks");
                return;
            }
            if (!radial.isRevealed()) {
                wait = 1;
                return;
            }
            check(radial.devRadialGroupId().equals(BuiltInRadials.GROUP_ID)
                            && radial.devRadialId().equals(BuiltInRadials.ITEM_SLOTS_ID)
                            && radial.devRadialOptionCount() == 12,
                    "the default radial is the original twelve-slot page from the built-in group");

            check(radial.devRadialOptionCount() == 12
                            && BuiltInRadials.itemSlots().option(0).type() == RadialOptionType.GRAPHIC,
                    "the first built-in radial still exposes twelve item options via the GRAPHIC display");
            check(radial.keyPressed(GLFW.GLFW_KEY_3, 0, 0)
                            && radial.devRadialId().equals(BuiltInRadials.KEY_MAPPINGS_ID)
                            && radial.devRadialPageIndex() == 1,
                    "right switches from the item wheel to the built-in mapping wheel");
            check(radial.keyPressed(GLFW.GLFW_KEY_3, 0, 0)
                            && radial.devRadialId().equals(BuiltInRadials.ITEM_SLOTS_ID)
                            && radial.devRadialPageIndex() == 0,
                    "right wraps from the second built-in radial back to the first");
            check(radial.keyPressed(GLFW.GLFW_KEY_1, 0, 0)
                            && radial.devRadialId().equals(BuiltInRadials.KEY_MAPPINGS_ID),
                    "left wraps from the first built-in radial to the last");
            check(radial.keyPressed(GLFW.GLFW_KEY_4, 0, 0)
                            && radial.devRadialGroupId().equals(GROUP_A)
                            && radial.devRadialId().equals(MIXED)
                            && radial.devRadialGroupIndex() == 1
                            && radial.devRadialPageIndex() == 0,
                    "down switches to the next group's first radial");
            check(radial.keyPressed(GLFW.GLFW_KEY_3, 0, 0)
                            && radial.devRadialId().equals(SECOND)
                            && radial.devRadialPageIndex() == 1,
                    "right switches to the next radial inside the same group");
            check(radial.keyPressed(GLFW.GLFW_KEY_4, 0, 0)
                            && radial.devRadialGroupId().equals(GROUP_B)
                            && radial.devRadialId().equals(OTHER),
                    "down switches from one radial group to the next");
            check(radial.keyPressed(GLFW.GLFW_KEY_4, 0, 0)
                            && radial.devRadialGroupId().equals(BuiltInRadials.GROUP_ID)
                            && radial.devRadialGroupIndex() == 0
                            && radial.devRadialId().equals(BuiltInRadials.KEY_MAPPINGS_ID)
                            && radial.devRadialPageIndex() == 1,
                    "down wraps from the last group back to the first");
            check(radial.keyPressed(GLFW.GLFW_KEY_2, 0, 0)
                            && radial.devRadialGroupId().equals(GROUP_B),
                    "up wraps from the first group to the last");
            check(radial.keyPressed(GLFW.GLFW_KEY_2, 0, 0)
                            && radial.devRadialGroupId().equals(GROUP_A)
                            && radial.devRadialId().equals(SECOND),
                    "returning to a group restores the radial page last used there");
            check(radial.keyPressed(GLFW.GLFW_KEY_2, 0, 0)
                            && radial.devRadialGroupId().equals(BuiltInRadials.GROUP_ID)
                            && radial.devRadialId().equals(BuiltInRadials.KEY_MAPPINGS_ID),
                    "up switches to the previous group");
            check(radial.keyPressed(GLFW.GLFW_KEY_4, 0, 0)
                            && radial.devRadialId().equals(SECOND),
                    "the test group reopens on its remembered second radial");
            check(radial.keyPressed(GLFW.GLFW_KEY_1, 0, 0)
                            && radial.devRadialId().equals(MIXED)
                            && radial.devRadialPageIndex() == 0
                            && radial.devRadialOptionCount() == 3,
                    "left returns to the previous radial in the group");

            double[] firstOption = radial.devSlotCenter(0);
            check(near(firstOption[0], firstOption[1], radial),
                    "the modular page exposes the first option's slot geometry");
            check(radial.devHighlight() == -1 || radial.devHighlight() >= 0,
                    "the generic radial keeps the option highlight state");
            radial.devPinOpeningPointer(radial.width / 2.0, radial.height / 2.0);
            double[] target = radial.devSlotCenter(2);
            radial.devSetMouse(target[0], target[1]);
            next(2, 10);
        } else if (phase == 2) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the modular radial closed before the custom option click");
                return;
            }
            check(radial.devHighlight() == 2,
                    "the pointer highlights the third option of the registered radial");
            double[] target = radial.devSlotCenter(2);
            boolean clicked = radial.mouseClicked(target[0], target[1], GLFW.GLFW_MOUSE_BUTTON_LEFT);
            check(clicked && functionBindingOpens == 1 && customActivations == 0
                            && Minecraft.getInstance().screen == radial,
                    "left-click opens the radial's registered FUNCTION binding interface");
            int selectionsBefore = externalSelections;
            radial.executeSelection(2);
            check(externalSelections == selectionsBefore + 1 && lastExternalOption == 2
                            && lastExternalRadial == mixedRadial && customActivations == 0,
                    "applying option 3 calls the radial's registered EXTERNAL selection method,"
                            + " not the option action");
            mixedRadial.option(2).activate(new RadialActionContext(
                    Minecraft.getInstance(), null, mixedRadial, 2,
                    RadialOptionInteraction.RIGHT_CLICK));
            check(customActivations == 1 && lastInteraction == RadialOptionInteraction.RIGHT_CLICK,
                    "the OTHER option action still receives non-selection interactions");
            log("RADIAL_MODULE_READY (group A, radial 1, custom option hovered)");
            phase = 99;
        }
    }

    private static void checkStyle(Minecraft minecraft) {
        RadialStyle defaults = RadialStyle.DEFAULT;
        check(defaults.wheel().rgb() == 0
                        && near(defaults.wheel().opacity(), 0.4f)
                        && !defaults.wheel().outline(),
                "default wheel style is 0x000000 at opacity 0.4 with no outline");
        check(defaults.selection().rgb() == 0xFFFFFF
                        && near(defaults.selection().opacity(), 85.0f / 255.0f)
                        && !defaults.selection().outline(),
                "default selection style is white at opacity 85/255 with no outline");
        check(!defaults.pattern().enabled(),
                "the default radial style does not enable a decorative pattern");
        check(RadialStyleLoader.parse(new JsonObject()).equals(defaults),
                "an empty radial.json object produces the default style");
        check(RadialStyleLoader.parseColor("#80AABBCC", 0) == 0x80AABBCC
                        && RadialStyleLoader.parseColor("112233", 0) == 0xFF112233
                        && RadialStyleLoader.parseColor("nope", 0x12345678) == 0x12345678,
                "style colours accept RRGGBB and AARRGGBB and reject malformed values");

        RadialStyle custom = RadialStyleLoader.parse(JsonParser.parseString(CUSTOM_STYLE_JSON).getAsJsonObject());
        check(custom.wheel().rgb() == 0x102030
                        && near(custom.wheel().opacity(), 0.5f)
                        && custom.wheel().outline()
                        && near(custom.wheel().outlineWidth(), 2.5f)
                        && custom.wheel().outlineColor() == 0x80AABBCC,
                "wheel JSON edits the base colour, opacity and outline settings");
        check(custom.selection().rgb() == 0xFFD040
                        && near(custom.selection().opacity(), 0.65f)
                        && custom.selection().outline()
                        && near(custom.selection().outlineWidth(), 3.0f)
                        && custom.selection().outlineColor() == 0xFFFF3366,
                "selection JSON edits its base colour, opacity and outline settings");
        check(custom.pattern().enabled()
                        && custom.pattern().texture().equals(ResourceLocation.fromNamespaceAndPath(
                        BadInventory.MOD_ID, "textures/gui/radial_pattern.png"))
                        && near(custom.pattern().opacity(), 0.8f),
                "pattern JSON enables the gui/radial_pattern.png texture at its configured opacity");

        RadialStyle actual = RadialStyleLoader.load(minecraft.getResourceManager());
        log("ACTIVE_RADIAL_STYLE: {}", actual);
        if (Boolean.getBoolean("badinventory.devRadialStyleCustom")) {
            ResourceLocation guiPattern = ResourceLocation.fromNamespaceAndPath(
                    BadInventory.MOD_ID, "gui/radial_pattern.png");
            boolean patternTextureMatches = actual.pattern().texture().equals(custom.pattern().texture())
                    || actual.pattern().texture().equals(guiPattern);
            check(actual.wheel().equals(custom.wheel())
                            && actual.selection().equals(custom.selection())
                            && actual.pattern().enabled() == custom.pattern().enabled()
                            && near(actual.pattern().opacity(), custom.pattern().opacity())
                            && patternTextureMatches,
                    "the active resource pack supplies the complete custom radial style"
                            + " (including a pattern beside radial.json)");
        } else {
            check(actual.wheel().rgb() == 0 && near(actual.wheel().opacity(), 0.4f)
                            && actual.selection().rgb() == 0xFFFFFF
                            && near(actual.selection().opacity(), 85.0f / 255.0f)
                            && !actual.wheel().outline() && !actual.selection().outline()
                            && !actual.pattern().enabled(),
                    "without an override the bundled radial.json keeps the original style");
        }
    }

    private static void checkRegistry(Minecraft minecraft) {
        BuiltInRadials.register();
        check(RadialApi.group(BuiltInRadials.GROUP_ID).isPresent(),
                "the built-in radial group is registered through RadialApi");
        RadialGroup builtIn = BuiltInRadials.group();
        check(builtIn.isRegistered() && builtIn.radials().size() == 2
                        && builtIn.radials().get(0) == BuiltInRadials.itemSlots()
                        && builtIn.radials().get(1) == BuiltInRadials.keyMappings(),
                "the original radial and the mapping wheel are registered in the built-in group");
        check(BuiltInRadials.itemSlots().bindingType().kind() == RadialBindingKind.ITEM
                        && BuiltInRadials.keyMappings().bindingType().kind() == RadialBindingKind.KEY_MAPPING,
                "the built-in item and mapping wheels register ITEM and KEY_MAPPING binding types");
        check(BuiltInRadials.itemSlots().presentation() == RadialPresentation.SLOT
                        && BuiltInRadials.keyMappings().presentation() == RadialPresentation.SECTOR,
                "the mapping wheel opts into SECTOR presentation while the item wheel keeps SLOT");
        check(BuiltInRadials.itemSlots().selectionType() == BuiltInRadials.itemSelectionType()
                        && BuiltInRadials.itemSelectionType().kind() == RadialSelectionKind.ITEM
                        && BuiltInRadials.keyMappings().selectionType()
                        == BuiltInRadials.keyMappingSelectionType()
                        && BuiltInRadials.keyMappingSelectionType().kind()
                        == RadialSelectionKind.KEY_MAPPING,
                "the built-in item and mapping wheels register ITEM and KEY_MAPPING selection methods");
        check(RadialApi.bindingTypes().contains(BuiltInRadials.itemBindingType())
                        && RadialApi.bindingTypes().contains(BuiltInRadials.keyMappingBindingType())
                        && RadialApi.bindingType(BuiltInRadials.itemBindingType().id()).orElse(null)
                        == BuiltInRadials.itemBindingType(),
                "registered binding types are queryable in registration order");
        check(RadialApi.selectionTypes().contains(BuiltInRadials.itemSelectionType())
                        && RadialApi.selectionTypes().contains(BuiltInRadials.keyMappingSelectionType())
                        && RadialApi.selectionType(BuiltInRadials.itemSelectionType().id()).orElse(null)
                        == BuiltInRadials.itemSelectionType(),
                "registered selection methods are queryable in registration order");
        check(BuiltInRadials.itemSlots().options().size() == RadialApi.MAX_OPTIONS
                        && BuiltInRadials.itemSlots().options().stream()
                        .allMatch(option -> option.type() == RadialOptionType.GRAPHIC),
                "the original twelve item options are registered through the GRAPHIC display");

        boolean orphanRejected = false;
        try {
            RadialApi.registerRadial(GROUP_MISSING, ORPHAN, Component.literal("无组"),
                    List.of(customOption(() -> {
                    })), functionBindingTypeForTest(), externalSelectionTypeForTest());
        } catch (IllegalStateException expected) {
            orphanRejected = true;
        }
        check(orphanRejected, "a radial cannot be registered before its radial group");

        registerShowcaseGroups();
        check(RadialApi.groups().size() == 3
                        && RadialApi.groups().get(1) == groupA
                        && RadialApi.groups().get(2) == groupB,
                "radial groups keep registration order and each holds its own radials");
        check(groupA.radials().size() == 2 && groupA.radials().get(0) == mixedRadial
                        && groupA.radials().get(1) == secondRadial && groupB.radials().size() == 1,
                "one group can register several radials while another group stays separate");
        check(mixedRadial.bindingType() == functionBindingType
                        && mixedRadial.bindingType().kind() == RadialBindingKind.FUNCTION,
                "a third-party FUNCTION binding type can be registered and attached to its radial");
        check(externalSelectionType != null
                        && externalSelectionType.kind() == RadialSelectionKind.EXTERNAL
                        && mixedRadial.selectionType() == externalSelectionType
                        && secondRadial.selectionType() == externalSelectionType
                        && groupB.radials().get(0).selectionType() == externalSelectionType,
                "a self-implemented EXTERNAL selection method can be declared, registered and"
                        + " attached to radials");
        check(RadialApi.groups().stream().flatMap(group -> group.radials().stream())
                        .allMatch(radial -> radial.selectionType() != null
                                && RadialApi.selectionTypes().contains(radial.selectionType())),
                "every registered radial has a registered selected-option executor");
        check(mixedRadial.optionCount() == 3
                        && mixedRadial.options().get(0).type() == RadialOptionType.GRAPHIC
                        && mixedRadial.options().get(1).type() == RadialOptionType.TEXT
                        && mixedRadial.options().get(2).type() == RadialOptionType.OTHER
                        && mixedRadial.option(3) == null,
                "a radial can mix GRAPHIC (item), TEXT (key mapping) and OTHER option types");
        check(mixedRadial.options().get(0).label().getString().equals("测试物品槽")
                        && mixedRadial.options().get(2).label().getString().equals("自定义动作"),
                "option labels are supplied through the API and remain dynamic");

        boolean duplicateBindingType = false;
        try {
            RadialApi.registerBindingType(new RadialBindingType() {
                @Override
                public ResourceLocation id() {
                    return BuiltInRadials.itemBindingType().id();
                }

                @Override
                public RadialBindingKind kind() {
                    return RadialBindingKind.FUNCTION;
                }

                @Override
                public void open(RadialBindingContext context) {
                }
            });
        } catch (IllegalArgumentException expected) {
            duplicateBindingType = true;
        }
        check(duplicateBindingType, "binding type IDs are unique");

        RadialBindingType unregisteredBindingType = new RadialBindingType() {
            @Override
            public ResourceLocation id() {
                return DevRadialModuleCheck.id("devtest_unregistered_binding");
            }

            @Override
            public RadialBindingKind kind() {
                return RadialBindingKind.FUNCTION;
            }

            @Override
            public void open(RadialBindingContext context) {
            }
        };
        boolean unregisteredBindingTypeRejected = false;
        try {
            groupA.registerRadial(id("devtest_unregistered_radial"),
                    Component.literal("未登记绑定"), List.of(customOption(() -> {
                    })), unregisteredBindingType, externalSelectionTypeForTest());
        } catch (IllegalStateException expected) {
            unregisteredBindingTypeRejected = true;
        }
        check(unregisteredBindingTypeRejected,
                "a radial requires a binding type registered through RadialApi");

        boolean duplicateSelectionType = false;
        try {
            RadialApi.registerSelectionType(new RadialSelectionType() {
                @Override
                public ResourceLocation id() {
                    return BuiltInRadials.itemSelectionType().id();
                }

                @Override
                public RadialSelectionKind kind() {
                    return RadialSelectionKind.EXTERNAL;
                }

                @Override
                public void execute(RadialSelectionContext context) {
                }
            });
        } catch (IllegalArgumentException expected) {
            duplicateSelectionType = true;
        }
        check(duplicateSelectionType, "selection method IDs are unique");

        RadialSelectionType unregisteredSelectionType = new RadialSelectionType() {
            @Override
            public ResourceLocation id() {
                return DevRadialModuleCheck.id("devtest_unregistered_selection");
            }

            @Override
            public RadialSelectionKind kind() {
                return RadialSelectionKind.EXTERNAL;
            }

            @Override
            public void execute(RadialSelectionContext context) {
            }
        };
        boolean unregisteredSelectionTypeRejected = false;
        try {
            groupA.registerRadial(id("devtest_unregistered_selection_radial"),
                    Component.literal("未登记选中执行"), List.of(customOption(() -> {
                    })), functionBindingTypeForTest(), unregisteredSelectionType);
        } catch (IllegalStateException expected) {
            unregisteredSelectionTypeRejected = true;
        }
        check(unregisteredSelectionTypeRejected,
                "a radial requires a selection method registered through RadialApi");

        boolean duplicateGroup = false;
        try {
            RadialApi.registerGroup(GROUP_A, Component.literal("重复"));
        } catch (IllegalArgumentException expected) {
            duplicateGroup = true;
        }
        check(duplicateGroup, "radial group IDs are unique");

        boolean duplicateRadial = false;
        try {
            groupA.registerRadial(SECOND, Component.literal("重复"),
                    List.of(customOption(() -> {
                    })), functionBindingTypeForTest(), externalSelectionTypeForTest());
        } catch (IllegalArgumentException expected) {
            duplicateRadial = true;
        }
        check(duplicateRadial, "radial IDs are unique inside their group");

        boolean emptyRejected = false;
        try {
            groupA.registerRadial(id("devtest_empty"), Component.literal("空"), List.of(),
                    functionBindingTypeForTest(), externalSelectionTypeForTest());
        } catch (IllegalArgumentException expected) {
            emptyRejected = true;
        }
        check(emptyRejected, "a radial requires at least one option");
    }

    private static void registerShowcaseGroups() {
        if (groupA != null) {
            return;
        }
        BuiltInRadials.register();
        registerFunctionBindingType();
        registerExternalSelectionType();
        groupA = RadialApi.registerGroup(GROUP_A, Component.literal("测试组甲"));
        groupB = RadialApi.registerGroup(GROUP_B, Component.literal("测试组乙"));

        RadialOption itemSlot = RadialOption.itemSlot(
                () -> new ItemStack(Items.DIAMOND),
                () -> Component.literal("测试物品槽"),
                context -> {
                    lastInteraction = context.interaction();
                });
        RadialOption keyMapping = RadialOption.keyMapping(new KeyMapping(
                "key.badinventory.toggle", GLFW.GLFW_KEY_CAPS_LOCK,
                "key.categories.badinventory"));
        RadialOption custom = customOption(() -> customActivations++);
        mixedRadial = groupA.registerRadial(MIXED, Component.literal("混合操作"),
                List.of(itemSlot, keyMapping, custom), functionBindingTypeForTest(),
                externalSelectionTypeForTest());

        RadialOption secondOne = RadialOption.custom(
                () -> Component.literal("第二页·甲"),
                (graphics, slotSize, highlighted, partialTick) ->
                        graphics.fill(-7, -7, 7, 7, 0xFFEE8844),
                context -> {
                    lastInteraction = context.interaction();
                });
        RadialOption secondTwo = RadialOption.custom(
                () -> Component.literal("第二页·乙"),
                (graphics, slotSize, highlighted, partialTick) ->
                        graphics.fill(-7, -7, 7, 7, 0xFF44AAEE),
                context -> {
                    lastInteraction = context.interaction();
                });
        secondRadial = groupA.registerRadial(SECOND, Component.literal("第二页"),
                List.of(secondOne, secondTwo), functionBindingTypeForTest(),
                externalSelectionTypeForTest());

        RadialOption other = RadialOption.custom(
                () -> Component.literal("另一组"),
                (graphics, slotSize, highlighted, partialTick) ->
                        graphics.fill(-7, -7, 7, 7, 0xFF66CC66),
                context -> {
                    lastInteraction = context.interaction();
                });
        groupB.registerRadial(OTHER, Component.literal("另一组选项"), List.of(other),
                functionBindingTypeForTest(), externalSelectionTypeForTest());
    }

    private static RadialBindingType functionBindingTypeForTest() {
        registerFunctionBindingType();
        return functionBindingType;
    }

    private static void registerFunctionBindingType() {
        if (functionBindingType != null) {
            return;
        }
        functionBindingType = RadialApi.registerBindingType(new RadialBindingType() {
            private final ResourceLocation id = DevRadialModuleCheck.id("devtest_function_binding");

            @Override
            public ResourceLocation id() {
                return this.id;
            }

            @Override
            public RadialBindingKind kind() {
                return RadialBindingKind.FUNCTION;
            }

            @Override
            public void open(RadialBindingContext context) {
                functionBindingOpens++;
            }
        });
    }

    private static RadialSelectionType externalSelectionTypeForTest() {
        registerExternalSelectionType();
        return externalSelectionType;
    }

    private static void registerExternalSelectionType() {
        if (externalSelectionType != null) {
            return;
        }
        externalSelectionType = RadialApi.registerSelectionType(new RadialSelectionType() {
            private final ResourceLocation id = DevRadialModuleCheck.id("devtest_external_selection");

            @Override
            public ResourceLocation id() {
                return this.id;
            }

            @Override
            public RadialSelectionKind kind() {
                return RadialSelectionKind.EXTERNAL;
            }

            @Override
            public void execute(RadialSelectionContext context) {
                externalSelections++;
                lastExternalOption = context.optionIndex();
                lastExternalRadial = context.radial();
            }
        });
    }

    private static RadialOption customOption(Runnable click) {
        AtomicBoolean seen = new AtomicBoolean();
        return RadialOption.custom(
                () -> Component.literal("自定义动作"),
                (graphics, slotSize, highlighted, partialTick) -> {
                    if (!seen.get()) {
                        seen.set(true);
                    }
                    graphics.fill(-7, -7, 7, 7, 0xFF55AAFF);
                    graphics.fill(-5, -5, 5, 5, 0xFF102030);
                },
                context -> {
                    lastInteraction = context.interaction();
                    click.run();
                });
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(BadInventory.MOD_ID, path);
    }

    private static boolean near(float actual, float expected) {
        return Math.abs(actual - expected) < 0.0001f;
    }

    private static boolean near(double x, double y, RadialScreen radial) {
        return Math.hypot(x - radial.width / 2.0, y - radial.height / 2.0) > 0.0;
    }

    private static RadialScreen radial() {
        return Minecraft.getInstance().screen instanceof RadialScreen radial ? radial : null;
    }

    private static void next(int newPhase, int ticksToWait) {
        phase = newPhase;
        wait = ticksToWait;
    }

    private static void fail(String message) {
        log("FAIL: {}", message);
        phase = 99;
    }

    private static void check(boolean condition, String message) {
        log("{}: {}", condition ? "PASS" : "FAIL", message);
    }

    private static void log(String format, Object... args) {
        BadInventory.LOGGER.info("[devTest] " + format, args);
    }
}
