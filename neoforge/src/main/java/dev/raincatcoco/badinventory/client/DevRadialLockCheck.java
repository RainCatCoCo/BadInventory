package dev.raincatcoco.badinventory.client;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.api.radial.Radial;
import dev.raincatcoco.badinventory.api.radial.RadialApi;
import dev.raincatcoco.badinventory.api.radial.RadialBindingContext;
import dev.raincatcoco.badinventory.api.radial.RadialBindingKind;
import dev.raincatcoco.badinventory.api.radial.RadialBindingType;
import dev.raincatcoco.badinventory.api.radial.RadialGroup;
import dev.raincatcoco.badinventory.api.radial.RadialOption;
import dev.raincatcoco.badinventory.api.radial.RadialOptionType;
import dev.raincatcoco.badinventory.api.radial.RadialPresentation;
import dev.raincatcoco.badinventory.api.radial.RadialSelectionContext;
import dev.raincatcoco.badinventory.api.radial.RadialSelectionKind;
import dev.raincatcoco.badinventory.api.radial.RadialSelectionType;
import dev.raincatcoco.badinventory.client.radial.BuiltInRadials;
import dev.raincatcoco.badinventory.client.radial.RadialLock;
import dev.raincatcoco.badinventory.net.SelectSlotPayload;
import dev.raincatcoco.badinventory.platform.PlatformHolder;
import net.minecraft.client.KeyboardHandler;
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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Dev harness for the 0.1.1 radial additions ({@code -Dbadinventory.devRadialLock=true}):
 * non-editable radials, TEXT/GRAPHIC display options, GRAPHIC presentation, and the locked
 * side-bar radial with its direct-execute F1..F12 path.
 */
@EventBusSubscriber(modid = BadInventory.MOD_ID, value = Dist.CLIENT)
public final class DevRadialLockCheck {
    private static final ResourceLocation DEV_GROUP_ID = id("devtest_radial_lock");
    private static final int SELECTED_SLOT = 2;
    private static final int COUNTED_SELECTED_SLOT = 4;
    private static final int GRAPHIC_LOCKED_SLOT = 5;

    private static RadialGroup devGroup;
    private static Radial nonEditableSlot;
    private static Radial countedSlot;
    private static Radial graphicWheel;
    private static Radial textWheel;
    private static RadialBindingType probeBindingType;
    private static RadialSelectionType externalSelectionType;
    private static int bindingOpens;
    private static int externalSelections;
    private static int lastExternalOption = -1;
    private static Radial lastExternalRadial;
    private static int ticks;
    private static int wait;
    private static int phase;
    private static int retries;

    private DevRadialLockCheck() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("badinventory.devRadialLock")) {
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
            runRegistryChecks();
            PlatformHolder.get().sendToServer(new SelectSlotPayload(SELECTED_SLOT));
            next(1, 8);
        } else if (phase == 1) {
            if (ClientState.selected() != SELECTED_SLOT) {
                if (retry(120)) {
                    fail("the server did not select slot 3 before opening the wheel");
                }
                return;
            }
            check(RadialMenu.open(), "the radial opens for the editable/display/lock checks");
            next(2, 4);
        } else if (phase == 2) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial is not open after RadialMenu.open()");
                return;
            }
            if (!radial.isRevealed()) {
                next(2, 1);
                return;
            }
            check(radial.devRadialGroupId().equals(BuiltInRadials.GROUP_ID)
                            && radial.devRadialId().equals(BuiltInRadials.ITEM_SLOTS_ID),
                    "an unlocked wheel still opens on the built-in item wheel");
            check(radial.keyPressed(GLFW.GLFW_KEY_4, 0, 0)
                            && radial.devRadialGroupId().equals(DEV_GROUP_ID)
                            && radial.devRadialId().equals(nonEditableSlot.id()),
                    "down switches to the test group, starting on its non-editable SLOT radial");
            radial.devPinOpeningPointer(radial.width / 2.0, radial.height / 2.0);
            double[] target = radial.devSlotCenter(0);
            radial.devSetMouse(target[0], target[1]);
            next(3, 5);
        } else if (phase == 3) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the wheel closed before the non-editable interaction checks");
                return;
            }
            check(radial.devHighlight() == 0,
                    "moving onto the first option of the non-editable radial highlights it");
            double[] target = radial.devSlotCenter(0);
            radial.mouseClicked(target[0], target[1], GLFW.GLFW_MOUSE_BUTTON_LEFT);
            check(bindingOpens == 0 && radial.devBindingSlot() == -1
                            && Minecraft.getInstance().screen == radial,
                    "left-click on a non-editable radial does not open the binding interface");
            check(ClientState.selected() == SELECTED_SLOT,
                    "the side slot stays selected before the direct-execute bar is locked");

            double cx = radial.width / 2.0;
            double cy = radial.height / 2.0;
            boolean clicked = radial.mouseClicked(cx, cy, GLFW.GLFW_MOUSE_BUTTON_MIDDLE);
            check(clicked && ClientState.lockedRadial() == nonEditableSlot,
                    "middle click in the dead zone locks the SLOT+EXTERNAL radial");
            check(ClientState.selected() == -1 && radial.devKeptSlot() == -1
                            && radial.devWheelSlot() == -1,
                    "locking a SLOT radial with a non-ITEM executor clears the selected side slot"
                            + " and the kept/wheel choice");
            check(RadialLock.showsCounts(nonEditableSlot) == false
                            && RadialLock.isDirectExecute(nonEditableSlot),
                    "SLOT+EXTERNAL is a direct-execute bar that hides counts");

            radial.onClose();
            next(4, 3);
        } else if (phase == 4) {
            check(Minecraft.getInstance().screen == null,
                    "closing the wheel after locking returns to the world");
            check(ClientState.lockedRadial() == nonEditableSlot && ClientState.selected() == -1,
                    "the lock and cleared selection survive exiting the wheel");
            KeyboardHandler keyboard = Minecraft.getInstance().keyboardHandler;
            long window = Minecraft.getInstance().getWindow().getWindow();
            ClientState.setArmed(true);
            keyboard.keyPress(window, GLFW.GLFW_KEY_F3, 0, GLFW.GLFW_PRESS, 0);
            keyboard.keyPress(window, GLFW.GLFW_KEY_F3, 0, GLFW.GLFW_RELEASE, 0);
            ClientState.setArmed(false);
            check(externalSelections == 1 && lastExternalOption == 2
                            && lastExternalRadial == nonEditableSlot,
                    "armed F3 directly executes option 3 of the locked SLOT+EXTERNAL bar");
            check(ClientState.selected() == -1,
                    "armed F3 on a direct-execute bar does not select a side slot");
            next(5, 3);
        } else if (phase == 5) {
            check(RadialMenu.open(), "the wheel reopens while a radial is locked");
            next(6, 4);
        } else if (phase == 6) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the wheel did not reopen while locked");
                return;
            }
            if (!radial.isRevealed()) {
                next(6, 1);
                return;
            }
            check(radial.devRadialId().equals(nonEditableSlot.id()),
                    "opening the wheel again starts on the locked radial");
            check(radial.keyPressed(GLFW.GLFW_KEY_3, 0, 0)
                            && radial.devRadialId().equals(countedSlot.id()),
                    "right switches to the editable SLOT+ITEM radial");
            PlatformHolder.get().sendToServer(new SelectSlotPayload(COUNTED_SELECTED_SLOT));
            next(7, 5);
        } else if (phase == 7) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the wheel closed before the counted radial check");
                return;
            }
            if (ClientState.selected() != COUNTED_SELECTED_SLOT) {
                if (retry(120)) {
                    fail("the server did not select slot 5 before locking the counted radial");
                }
                return;
            }
            check(RadialLock.showsCounts(countedSlot) && !RadialLock.isDirectExecute(countedSlot),
                    "SLOT+ITEM is the only kind that shows counts and keeps selection semantics");
            radial.mouseClicked(radial.width / 2.0, radial.height / 2.0,
                    GLFW.GLFW_MOUSE_BUTTON_MIDDLE);
            check(ClientState.lockedRadial() == countedSlot
                            && ClientState.selected() == COUNTED_SELECTED_SLOT,
                    "locking the SLOT+ITEM radial keeps the selected side slot");
            radial.onClose();
            check(Minecraft.getInstance().screen == null, "the wheel closes after locking the counted radial");
            ClientState.setArmed(true);
            long window = Minecraft.getInstance().getWindow().getWindow();
            Minecraft.getInstance().keyboardHandler.keyPress(
                    window, GLFW.GLFW_KEY_F6, 0, GLFW.GLFW_PRESS, 0);
            Minecraft.getInstance().keyboardHandler.keyPress(
                    window, GLFW.GLFW_KEY_F6, 0, GLFW.GLFW_RELEASE, 0);
            ClientState.setArmed(false);
            next(8, 5);
        } else if (phase == 8) {
            check(ClientState.lockedRadial() == countedSlot
                            && ClientState.selected() == GRAPHIC_LOCKED_SLOT,
                    "armed F6 on the counted SLOT+ITEM bar still selects side slot 6");
            check(RadialMenu.open(), "the wheel reopens from the counted SLOT+ITEM lock");
            next(9, 4);
        } else if (phase == 9) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the wheel did not reopen from the counted bar");
                return;
            }
            if (!radial.isRevealed()) {
                next(9, 1);
                return;
            }
            check(radial.devRadialId().equals(countedSlot.id()),
                    "the locked counted radial is the starting page");
            check(radial.keyPressed(GLFW.GLFW_KEY_3, 0, 0)
                            && radial.devRadialId().equals(graphicWheel.id()),
                    "right switches to the GRAPHIC radial");
            next(10, 6);
        } else if (phase == 10) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the wheel closed before the graphic radial render check");
                return;
            }
            check(radial.devSectorPresentation(),
                    "a GRAPHIC radial uses the same sector layout as a text radial");
            check(radial.devGraphicDraws(0) > 0 && radial.devGraphicDraws(11) > 0,
                    "GRAPHIC options render their images in the sector info blocks");
            check(ClientState.selected() == GRAPHIC_LOCKED_SLOT,
                    "a side slot is selected before locking the GRAPHIC radial");
            radial.mouseClicked(radial.width / 2.0, radial.height / 2.0,
                    GLFW.GLFW_MOUSE_BUTTON_MIDDLE);
            check(ClientState.lockedRadial() == graphicWheel && ClientState.selected() == -1
                            && radial.devKeptSlot() == -1 && radial.devWheelSlot() == -1,
                    "locking the GRAPHIC radial clears the selected slot and does not keep a selection");
            check(!RadialLock.showsCounts(graphicWheel) && RadialLock.isDirectExecute(graphicWheel),
                    "a GRAPHIC bar is a direct-execute icon-only bar");
            radial.onClose();
            next(11, 3);
        } else if (phase == 11) {
            check(ClientState.lockedRadial() == graphicWheel && ClientState.selected() == -1,
                    "the GRAPHIC lock persists without a selected side slot");
            int before = externalSelections;
            ClientState.setArmed(true);
            long window = Minecraft.getInstance().getWindow().getWindow();
            Minecraft.getInstance().keyboardHandler.keyPress(
                    window, GLFW.GLFW_KEY_F1, 0, GLFW.GLFW_PRESS, 0);
            Minecraft.getInstance().keyboardHandler.keyPress(
                    window, GLFW.GLFW_KEY_F1, 0, GLFW.GLFW_RELEASE, 0);
            ClientState.setArmed(false);
            check(externalSelections == before + 1 && lastExternalOption == 0
                            && lastExternalRadial == graphicWheel,
                    "armed F1 directly executes option 1 through the GRAPHIC radial's executor");
            check(ClientState.selected() == -1,
                    "armed F1 on the GRAPHIC bar does not select a side slot");
            next(12, 3);
        } else if (phase == 12) {
            check(RadialMenu.open(), "the wheel reopens on the locked GRAPHIC radial");
            next(13, 4);
        } else if (phase == 13) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the wheel did not reopen on the GRAPHIC lock");
                return;
            }
            if (!radial.isRevealed()) {
                next(13, 1);
                return;
            }
            check(radial.devRadialId().equals(graphicWheel.id()),
                    "the GRAPHIC radial is the starting page while locked");
            radial.mouseClicked(radial.width / 2.0, radial.height / 2.0,
                    GLFW.GLFW_MOUSE_BUTTON_MIDDLE);
            check(ClientState.lockedRadial() == null,
                    "a second middle click on the locked GRAPHIC radial unlocks it");
            radial.onClose();
            check(Minecraft.getInstance().screen == null, "the wheel closes after unlocking");
            ClientState.setArmed(true);
            long window = Minecraft.getInstance().getWindow().getWindow();
            Minecraft.getInstance().keyboardHandler.keyPress(
                    window, GLFW.GLFW_KEY_F1, 0, GLFW.GLFW_PRESS, 0);
            Minecraft.getInstance().keyboardHandler.keyPress(
                    window, GLFW.GLFW_KEY_F1, 0, GLFW.GLFW_RELEASE, 0);
            ClientState.setArmed(false);
            next(14, 5);
        } else if (phase == 14) {
            check(ClientState.lockedRadial() == null && ClientState.selected() == 0,
                    "after unlocking, armed F1 selects side slot 1 through the normal path");
            check(RadialMenu.open(), "the wheel reopens after unlocking");
            next(15, 4);
        } else if (phase == 15) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the wheel did not reopen after unlocking");
                return;
            }
            if (!radial.isRevealed()) {
                next(15, 1);
                return;
            }
            check(radial.devRadialGroupId().equals(BuiltInRadials.GROUP_ID)
                            && radial.devRadialId().equals(BuiltInRadials.ITEM_SLOTS_ID),
                    "without a lock the wheel opens on the built-in item wheel again");
            radial.keyPressed(GLFW.GLFW_KEY_4, 0, 0);
            radial.keyPressed(GLFW.GLFW_KEY_3, 0, 0);
            radial.keyPressed(GLFW.GLFW_KEY_3, 0, 0);
            boolean reachedText = radial.keyPressed(GLFW.GLFW_KEY_3, 0, 0);
            check(reachedText && radial.devRadialId().equals(textWheel.id()),
                    "the fourth page of the test group is the TEXT radial");
            radial.devResetGraphicDraws();
            next(16, 6);
        } else if (phase == 16) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the wheel closed before the TEXT radial render check");
                return;
            }
            check(radial.devSectorPresentation(), "a TEXT radial uses sector presentation");
            List<String> lines = radial.devSectorInfoLines(0);
            check(!lines.isEmpty() && lines.get(0).equals("文字 1"),
                    "the TEXT option's supplied text is wrapped into its sector");
            check(radial.devGraphicDraws(RadialApi.MAX_OPTIONS - 1) > 0,
                    "an itemSlot option renders its item icon through the GRAPHIC display in a SECTOR");
            check(!RadialLock.isLockable(textWheel),
                    "a SECTOR/TEXT radial cannot be locked onto the side bar");
            radial.mouseClicked(radial.width / 2.0, radial.height / 2.0,
                    GLFW.GLFW_MOUSE_BUTTON_MIDDLE);
            check(ClientState.lockedRadial() == null,
                    "middle click in a TEXT radial's dead zone does not lock it");
            radial.onClose();
            log("RADIAL_LOCK_DONE");
            phase = 99;
        }
    }

    private static void runRegistryChecks() {
        BuiltInRadials.register();
        check(BuiltInRadials.itemSlots().editable() && BuiltInRadials.keyMappings().editable(),
                "the built-in radials stay editable by default");
        if (probeBindingType != null) {
            return;
        }
        probeBindingType = RadialApi.registerBindingType(new RadialBindingType() {
            private final ResourceLocation id = DevRadialLockCheck.id("devtest_lock_probe_binding");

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
                bindingOpens++;
            }
        });
        externalSelectionType = RadialApi.registerSelectionType(new RadialSelectionType() {
            private final ResourceLocation id = DevRadialLockCheck.id("devtest_lock_selection");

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
        devGroup = RadialApi.registerGroup(DEV_GROUP_ID, Component.literal("轮盘锁定自测组"));

        AtomicReference<Component> dynamic = new AtomicReference<>(Component.literal("甲"));
        RadialOption dynamicText = RadialOption.text(dynamic::get);
        check(dynamicText.type() == RadialOptionType.TEXT
                        && dynamicText.label().getString().equals("甲"),
                "RadialOption.text is a TEXT option with the supplied label");
        dynamic.set(Component.literal("乙"));
        check(dynamicText.label().getString().equals("乙")
                        && dynamicText.labelLines().size() == 1
                        && dynamicText.labelLines().get(0).getString().equals("乙"),
                "a TEXT option reads its supplied text live");
        RadialOption multiLine = RadialOption.textLines(() -> List.of(
                Component.literal("第一行"), Component.literal("第二行")));
        check(multiLine.type() == RadialOptionType.TEXT && multiLine.labelLines().size() == 2
                        && multiLine.labelLines().get(1).getString().equals("第二行")
                        && multiLine.label().getString().contains("第一行"),
                "RadialOption.textLines keeps its semantic lines (and joins them for label())");
        check(RadialPresentation.GRAPHIC != null
                        && RadialPresentation.GRAPHIC != RadialPresentation.SECTOR,
                "RadialPresentation adds the GRAPHIC overall presentation");

        List<RadialOption> fixedItems = new ArrayList<>();
        List<RadialOption> countedItems = new ArrayList<>();
        List<RadialOption> graphics = new ArrayList<>();
        List<RadialOption> texts = new ArrayList<>();
        ResourceLocation diamondTexture =
                ResourceLocation.withDefaultNamespace("textures/item/diamond.png");
        for (int i = 0; i < RadialApi.MAX_OPTIONS; i++) {
            int n = i + 1;
            fixedItems.add(RadialOption.itemSlot(() -> new ItemStack(Items.DIAMOND),
                    () -> Component.literal("固定物品 " + n), context -> {
                    }));
            countedItems.add(RadialOption.itemSlot(() -> new ItemStack(Items.EMERALD),
                    () -> Component.literal("计数物品 " + n), context -> {
                    }));
            graphics.add(RadialOption.graphic(diamondTexture, () -> Component.literal("图形 " + n)));
            texts.add(RadialOption.text(() -> Component.literal("文字 " + n)));
        }
        // The last option of the SECTOR radial is an item icon: item slots now use the GRAPHIC
        // display, so they draw their icon in the sector info block too.
        texts.set(RadialApi.MAX_OPTIONS - 1, RadialOption.itemSlot(
                () -> new ItemStack(Items.DIAMOND), () -> Component.literal("扇区物品图标"),
                context -> {
                }));
        nonEditableSlot = devGroup.registerRadial(id("devtest_locked_slot_external"),
                Component.literal("不可编辑的外置执行槽位"), fixedItems, probeBindingType,
                externalSelectionType, RadialPresentation.SLOT, false);
        countedSlot = devGroup.registerRadial(id("devtest_counted_slot"),
                Component.literal("可编辑的调取物品槽位"), countedItems, probeBindingType,
                BuiltInRadials.itemSelectionType(), RadialPresentation.SLOT, true);
        graphicWheel = devGroup.registerRadial(id("devtest_graphic_wheel"),
                Component.literal("图形轮盘"), graphics, probeBindingType, externalSelectionType,
                RadialPresentation.GRAPHIC, true);
        textWheel = devGroup.registerRadial(id("devtest_text_wheel"),
                Component.literal("文字轮盘"), texts, probeBindingType, externalSelectionType,
                RadialPresentation.SECTOR, true);

        check(nonEditableSlot.editable() == false && countedSlot.editable()
                        && graphicWheel.editable() && textWheel.editable(),
                "registerRadial accepts an explicit editable flag (default true)");
        check(nonEditableSlot.optionCount() == 12
                        && nonEditableSlot.options().stream()
                        .allMatch(option -> option.type() == RadialOptionType.GRAPHIC),
                "a non-editable radial defines all twelve options itself");
        check(countedSlot.presentation() == RadialPresentation.SLOT
                        && graphicWheel.presentation() == RadialPresentation.GRAPHIC
                        && textWheel.presentation() == RadialPresentation.SECTOR,
                "SLOT, GRAPHIC and SECTOR presentations are all retained by the radials");
        check(RadialLock.isLockable(nonEditableSlot) && RadialLock.isLockable(countedSlot)
                        && RadialLock.isLockable(graphicWheel) && !RadialLock.isLockable(textWheel),
                "only SLOT (item) and GRAPHIC radials are lockable");
        check(RadialLock.isDirectExecute(nonEditableSlot) && !RadialLock.isDirectExecute(countedSlot)
                        && RadialLock.isDirectExecute(graphicWheel) && !RadialLock.isDirectExecute(textWheel),
                "SLOT+non-ITEM and GRAPHIC radials are direct-execute bars");
        check(!RadialLock.showsCounts(nonEditableSlot) && RadialLock.showsCounts(countedSlot)
                        && !RadialLock.showsCounts(graphicWheel) && !RadialLock.showsCounts(textWheel),
                "only SLOT+ITEM radials show counts when locked");
        RadialOption graphicOption = graphicWheel.option(0);
        check(graphicOption.type() == RadialOptionType.GRAPHIC
                        && diamondTexture.equals(graphicOption.texture())
                        && graphicOption.label().getString().equals("图形 1")
                        && graphicOption.labelLines().size() == 1,
                "RadialOption.graphic exposes its texture and label as a GRAPHIC option");
        RadialOption textOption = textWheel.option(0);
        check(textOption.type() == RadialOptionType.TEXT
                        && textOption.label().getString().equals("文字 1")
                        && textOption.texture() == null && textOption.itemStack() == null,
                "RadialOption.text is a TEXT option without a texture or item stack");
        RadialOption sectorItem = textWheel.option(RadialApi.MAX_OPTIONS - 1);
        check(sectorItem.type() == RadialOptionType.GRAPHIC && sectorItem.texture() == null
                        && sectorItem.itemStack() != null && sectorItem.itemStack().is(Items.DIAMOND),
                "an itemSlot option reports the GRAPHIC display with an item icon and no texture");
        check(countedSlot.option(0).itemStack() != null
                        && countedSlot.option(0).itemStack().is(Items.EMERALD),
                "a GRAPHIC item-slot option exposes its current icon stack for count lookup");
        check(nonEditableSlot.selectionType() == externalSelectionType
                        && nonEditableSlot.selectionType().kind() == RadialSelectionKind.EXTERNAL
                        && countedSlot.selectionType() == BuiltInRadials.itemSelectionType(),
                "a non-editable radial still uses a registered selection executor (here EXTERNAL)");

        boolean shortNonEditableRejected = false;
        try {
            devGroup.registerRadial(id("devtest_short_non_editable"), Component.literal("短"),
                    List.of(RadialOption.text(() -> Component.literal("只有一个"))), probeBindingType,
                    externalSelectionType, RadialPresentation.SLOT, false);
        } catch (IllegalArgumentException expected) {
            shortNonEditableRejected = true;
        }
        check(shortNonEditableRejected,
                "a non-editable radial with fewer than twelve options is rejected");
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(BadInventory.MOD_ID, path);
    }

    private static RadialScreen radial() {
        return Minecraft.getInstance().screen instanceof RadialScreen radial ? radial : null;
    }

    private static void next(int newPhase, int ticksToWait) {
        phase = newPhase;
        wait = ticksToWait;
        retries = 0;
    }

    /** True when the phase waited too long for a server round trip. */
    private static boolean retry(int limit) {
        return ++retries > limit;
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
