package dev.raincatcoco.badinventory.client;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.api.radial.RadialActionContext;
import dev.raincatcoco.badinventory.api.radial.RadialBindingKind;
import dev.raincatcoco.badinventory.api.radial.RadialOptionInteraction;
import dev.raincatcoco.badinventory.api.radial.RadialOptionType;
import dev.raincatcoco.badinventory.api.radial.RadialPresentation;
import dev.raincatcoco.badinventory.client.radial.BuiltInRadials;
import dev.raincatcoco.badinventory.client.radial.KeyMappingBindings;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Dev checks for the key-mapping binding interface and the built-in mapping radial
 * ({@code -Pmappingbinding}). It appends deterministic fake mappings to the live list, exercises
 * the real radial/binding input paths, saves and restores the player's mapping-binding file, then
 * leaves the mapping picker open for a screenshot.
 */
@EventBusSubscriber(modid = BadInventory.MOD_ID, value = Dist.CLIENT)
public final class DevMappingBindingCheck {
    private static final String PREFIX = "key.badinventory.devtest.";
    private static final String LONG_NAME = PREFIX + "this_is_a_very_long_function_name_that_"
            + "must_scroll_when_hovered_in_its_card";

    private static int ticks;
    private static int wait;
    private static int phase;
    private static KeyMapping[] originalMappings;
    private static List<String> originalBindings;
    private static KeyMapping longMapping;
    private static KeyMapping sameKeyA;
    private static KeyMapping sameKeyB;
    private static final List<KeyMapping> extraMappings = new ArrayList<>();
    private static int originalWheelCenter;
    private static int longMappingPage;
    private static int longMappingCard;
    private static boolean longMappingFound;

    private DevMappingBindingCheck() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("badinventory.devMappingBinding")) {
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
            installFixture(minecraft);
            minecraft.getToasts().clear();
            RadialMenu.open();
            next(1, 4);
        } else if (phase == 1) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial did not open for the mapping-binding checks");
                return;
            }
            if (!radial.isRevealed()) {
                wait = 1;
                return;
            }
            check(radial.devRadialId().equals(BuiltInRadials.ITEM_SLOTS_ID),
                    "the opening page is still the original item radial");
            check(radial.keyPressed(GLFW.GLFW_KEY_3, 0, 0)
                            && radial.devRadialId().equals(BuiltInRadials.KEY_MAPPINGS_ID),
                    "right turns to the built-in key-mapping radial in the default group");
            check(BuiltInRadials.keyMappings().bindingType().kind() == RadialBindingKind.KEY_MAPPING
                            && BuiltInRadials.keyMappings().bindingType().id().equals(
                            dev.raincatcoco.badinventory.client.radial.binding.KeyMappingBindingType.ID),
                    "the mapping radial registered the KEY_MAPPING binding interface");
            check(BuiltInRadials.keyMappings().optionCount() == 12
                            && BuiltInRadials.keyMappings().options().stream()
                            .allMatch(option -> option.type() == RadialOptionType.TEXT),
                    "the mapping radial displays its twelve mapping options through the TEXT display");
            check(BuiltInRadials.keyMappings().option(0).label().getString().equals("[未绑定]")
                            && BuiltInRadials.keyMappings().option(11).label().getString().equals("[未绑定]"),
                    "unbound mapping slots display [未绑定] instead of an item");
            check(BuiltInRadials.itemSlots().presentation() == RadialPresentation.SLOT
                            && BuiltInRadials.keyMappings().presentation() == RadialPresentation.SECTOR
                            && radial.devSectorPresentation(),
                    "the mapping radial opts into the text-only SECTOR presentation; item slots stay SLOT");
            List<Component> unboundLines = BuiltInRadials.keyMappings().option(0).labelLines();
            check(unboundLines.size() == 2 && unboundLines.get(0).getString().isEmpty()
                            && unboundLines.get(1).getString().equals("[未绑定]"),
                    "an unbound mapping supplies two semantic lines: empty category then [未绑定]");

            originalWheelCenter = (int) Math.round(radial.devWheelCenterX());
            radial.devPinOpeningPointer(radial.width / 2.0, radial.height / 2.0);
            double[] target = radial.devSlotCenter(0);
            radial.devSetMouse(target[0], target[1]);
            next(2, 10);
        } else if (phase == 2) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the mapping radial closed before opening its binding screen");
                return;
            }
            check(radial.devBindingSlot() == -1 && radial.devBindingKind() == null,
                    "the mapping radial starts without an open binding screen");
            double[] target = radial.devSlotCenter(0);
            boolean clicked = radial.mouseClicked(target[0], target[1], GLFW.GLFW_MOUSE_BUTTON_LEFT);
            check(clicked && radial.devBindingSlot() == 0
                            && radial.devBindingKind() == RadialBindingKind.KEY_MAPPING,
                    "left-clicking a mapping slot opens the registered KEY_MAPPING binding screen");
            int pageCount = radial.devMappingPageCount();
            int totalPages = radial.devMappingTotalPages();
            int perScreen = radial.devMappingPagesPerScreen();
            int visiblePages = radial.devMappingVisiblePageCount();
            log("mapping fixture: {} mappings in {} groups, {} pages in {} screens of <= {},"
                            + " visible={}, areaLeft={} wheelCenter={}",
                    KeyMappingBindings.allMappings().size(), KeyMappingBindings.groups().size(),
                    totalPages, pageCount, perScreen, visiblePages, radial.devMappingAreaLeft(),
                    radial.devWheelCenterX());
            check(perScreen == 3 && visiblePages == Math.min(3, totalPages)
                            && pageCount == (totalPages + 2) / 3,
                    "the mapping chooser shows at most three page columns on one screen ("
                            + visiblePages + " visible, " + totalPages + " pages, " + pageCount
                            + " screens)");
            check(pageCount >= 2,
                    "the fixture spans more than one screen so screen-by-screen paging is exercised");
            int[] firstCard = radial.devMappingCardRect(0);
            int areaWidth = radial.devMappingAreaRight() - radial.devMappingAreaLeft();
            double oldCardWidth = (areaWidth - 4) / 2.0;
            check(firstCard[2] <= oldCardWidth / 3.0 + 3.0 && firstCard[2] >= oldCardWidth / 3.0 - 3.0,
                    "each mapping card is narrowed to about one third of the former width ("
                            + firstCard[2] + " vs old " + oldCardWidth + ")");
            check(radial.devMappingSeparatorCount() == visiblePages - 1
                            && radial.devMappingSeparatorXs().length == visiblePages - 1,
                    "a separator is present between every two adjacent visible page columns");
            var headerStyle = radial.devMappingHeaderStyleSample().getStyle();
            check(headerStyle.isBold() && headerStyle.isUnderlined()
                            && headerStyle.getColor() != null
                            && (headerStyle.getColor().getValue() & 0xFFFFFF) == 0xFFFFFF,
                    "mapping category headings are bold, underlined and white");
            check(RadialScreen.devMappingHeaderTopLineGap() == 2
                            && RadialScreen.devMappingHeaderBottomLineGap() == 1,
                    "category headings reserve two lines above and one line below");

            Set<String> seen = new HashSet<>();
            for (int page = 0; page < pageCount; page++) {
                for (int card = 0; card < radial.devMappingCardCount(); card++) {
                    seen.add(radial.devMappingCardName(card));
                }
                if (page + 1 < pageCount) {
                    boolean turned = radial.keyPressed(GLFW.GLFW_KEY_3, 0, 0);
                    check(turned, "right turns one whole screen of mapping cards at a time");
                }
            }
            Set<String> expected = new HashSet<>();
            for (KeyMapping mapping : KeyMappingBindings.allMappings()) {
                expected.add(mapping.getName());
            }
            check(seen.equals(expected),
                    "the mapping screens cover every current key mapping exactly by identity");
            while (radial.devMappingPage() > 0) {
                radial.keyPressed(GLFW.GLFW_KEY_1, 0, 0);
            }
            check(radial.devMappingPage() == 0,
                    "left turns back through the mapping screens to the first one");
            int[] nextArrow = radial.devMappingArrowRect(true);
            boolean arrowNext = nextArrow.length == 4 && radial.mouseClicked(
                    nextArrow[0] + nextArrow[2] / 2.0, nextArrow[1] + nextArrow[3] / 2.0,
                    GLFW.GLFW_MOUSE_BUTTON_LEFT);
            check(arrowNext && radial.devMappingPage() == 1,
                    "the right pager arrow turns one whole mapping screen");
            int[] prevArrow = radial.devMappingArrowRect(false);
            boolean arrowPrev = prevArrow.length == 4 && radial.mouseClicked(
                    prevArrow[0] + prevArrow[2] / 2.0, prevArrow[1] + prevArrow[3] / 2.0,
                    GLFW.GLFW_MOUSE_BUTTON_LEFT);
            check(arrowPrev && radial.devMappingPage() == 0,
                    "the left pager arrow turns back one whole mapping screen");

            int foundPage = findPageWithMapping(radial, longMapping.getName());
            check(foundPage >= 0, "the long synthetic mapping appears in the current environment");
            longMappingPage = Math.max(0, foundPage);
            int index = -1;
            for (int i = 0; i < radial.devMappingCardCount(); i++) {
                if (radial.devMappingCardName(i).equals(longMapping.getName())) {
                    index = i;
                    break;
                }
            }
            longMappingCard = index;
            longMappingFound = index >= 0;
            check(longMappingFound, "a card is available for the hover marquee check");
            if (!longMappingFound) {
                fail("cannot continue mapping checks without the long card");
                return;
            }
            int[] rect = radial.devMappingCardRect(longMappingCard);
            int[] other = null;
            for (int i = 0; i < radial.devMappingCardCount(); i++) {
                int[] candidate = radial.devMappingCardRect(i);
                if (candidate[1] == rect[1] && candidate[0] != rect[0]) {
                    other = candidate;
                    break;
                }
            }
            check(other != null && other[2] == rect[2] && other[1] == rect[1],
                    "two-card rows share the same width and vertical alignment");
            int[] pageCard = rect;
            check(pageCard[2] <= areaWidth / 6 + 1,
                    "three page columns keep two equal cards per page row at about one third width");
            radial.devSetClockNanos(0L);
            radial.devSetMouse(rect[0] + rect[2] / 2.0, rect[1] + rect[3] / 2.0);
            next(3, 8);
        } else if (phase == 3) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the mapping binding screen closed before the hover checks");
                return;
            }
            check(radial.devWheelCenterX() < originalWheelCenter
                            && radial.devWheelCenterX() < radial.width / 2.0,
                    "the wheel shrinks and moves toward the left edge while mapping binding is open");
            check(radial.devMappingAreaLeft() > radial.devWheelCenterX()
                            && radial.devMappingCardCount() > 0,
                    "the remaining screen area is laid out as mapping cards to the right of the wheel");
            check(radial.devMappingHoveredCard() == longMappingCard,
                    "the card under the cursor is the selected mapping card");
            check(RadialScreen.devMappingScrollOffset(100.0, 0L) == 0.0
                            && RadialScreen.devMappingScrollOffset(100.0, MAPPING_PAUSE_NS) == 0.0,
                    "a long name pauses at its left edge before scrolling");
            double travelling = RadialScreen.devMappingScrollOffset(100.0, 1_000_000_000L);
            double atEdge = RadialScreen.devMappingScrollOffset(100.0, 5_000_000_000L);
            double returning = RadialScreen.devMappingScrollOffset(100.0, 6_000_000_000L);
            check(travelling > 0.0 && travelling <= 100.0,
                    "hovering scrolls an overflowing name instead of truncating it");
            check(atEdge == 100.0 && returning > 0.0 && returning < 100.0,
                    "the marquee reaches the right edge and then reverses");
            radial.devSetClockNanos(1_000_000_000L);
            check(radial.devMappingHoverOffset() > 0.0,
                    "the real hovered card uses the same animated scroll offset");

            int[] rect = radial.devMappingCardRect(longMappingCard);
            boolean clicked = radial.mouseClicked(rect[0] + rect[2] / 2.0,
                    rect[1] + rect[3] / 2.0, GLFW.GLFW_MOUSE_BUTTON_LEFT);
            check(clicked && KeyMappingBindings.storedName(0).equals(longMapping.getName()),
                    "left-clicking a mapping card binds it and starts closing the chooser");
            next(4, 20);
        } else if (phase == 4) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the mapping radial closed after binding its first mapping");
                return;
            }
            check(radial.devBindingSlot() == -1 && radial.devBindingKind() == null
                            && radial.devRadialId().equals(BuiltInRadials.KEY_MAPPINGS_ID),
                    "the mapping chooser closes back to the mapping radial after the binding (slot="
                            + radial.devBindingSlot() + ", kind=" + radial.devBindingKind()
                            + ", radial=" + radial.devRadialId() + ")");
            check(BuiltInRadials.keyMappings().option(0).label().getString()
                            .equals(Component.translatable(longMapping.getName()).getString())
                            && BuiltInRadials.keyMappings().option(1).label().getString()
                            .equals("[未绑定]"),
                    "a bound mapping slot shows its function name; an empty slot shows [未绑定]");
            List<Component> boundLines = BuiltInRadials.keyMappings().option(0).labelLines();
            check(boundLines.size() == 2
                            && boundLines.get(0).getString().equals(
                            Component.translatable(longMapping.getCategory()).getString())
                            && boundLines.get(1).getString().equals(
                            Component.translatable(longMapping.getName()).getString()),
                    "a bound mapping supplies two semantic lines: category first, function second");
            KeyMappingBindings.load();
            check(KeyMappingBindings.mappingAt(0) == longMapping,
                    "the mapping binding is written to the client file and resolves after reload");

            check(radial.devSectorOutlineVisible(),
                    "a remembered mapping selection shows the 30-degree sector outline while the"
                            + " selection wedge is closed");
            List<String> sectorLines = radial.devSectorInfoLines(0);
            int sectorWidth = radial.devSectorInfoWidth();
            check(!sectorLines.isEmpty() && sectorLines.size() <= radial.devSectorInfoMaxLines()
                            && sectorLines.stream().allMatch(line ->
                            Minecraft.getInstance().font.width(line) <= sectorWidth),
                    "the two semantic lines wrap inside the sector at normal font size");
            check(sectorLines.get(sectorLines.size() - 1).endsWith("..."),
                    "wrapped slot info still too long is ellipsized in the sector");
            List<String> deadZoneLines = radial.devDeadZoneInfoLines();
            check(!deadZoneLines.isEmpty()
                            && deadZoneLines.size() <= radial.devDeadZoneInfoMaxLines()
                            && deadZoneLines.stream().allMatch(line ->
                            Minecraft.getInstance().font.width(line) <= radial.devDeadZoneInfoWidth()),
                    "the dead-zone copy uses the same wrapping and normal font size");
            check(deadZoneLines.get(deadZoneLines.size() - 1).endsWith("..."),
                    "an overlong dead-zone slot info is ellipsized after wrapping");
            String functionName = BuiltInRadials.keyMappings().option(0).label().getString();
            String firstDeadZoneCore = deadZoneLines.get(0).endsWith("...")
                    ? deadZoneLines.get(0).substring(0, deadZoneLines.get(0).length() - 3)
                    : deadZoneLines.get(0);
            check(functionName.startsWith(firstDeadZoneCore)
                            && deadZoneLines.stream().noneMatch(line ->
                            line.contains(Component.translatable(longMapping.getCategory()).getString())),
                    "a mapping-wheel centre is based on the wheel type: the mapping function name,"
                            + " not the category/labelLines");
            double[] numberCenter = radial.devSectorNumberCenter(0);
            double numberDx = numberCenter[0] - radial.width / 2.0;
            double numberDy = numberCenter[1] - radial.height / 2.0;
            double numberRadius = Math.hypot(numberDx, numberDy);
            double expectedNumberRadius = radial.devDeadZoneRadius()
                    + Minecraft.getInstance().font.lineHeight / 2.0 + 2.0;
            double numberAngle = Math.toDegrees(Math.atan2(numberDx, -numberDy));
            if (numberAngle < 0) {
                numberAngle += 360.0;
            }
            double angleDelta = Math.abs(numberAngle - radial.devAngle(0));
            angleDelta = Math.min(angleDelta, 360.0 - angleDelta);
            check(Math.abs(numberRadius - expectedNumberRadius) < 0.01 && angleDelta < 0.01,
                    "slot numbers sit at the centre of each sector's inner edge");

            radial.devSetClockNanos(null);
            radial.devSetMouse(radial.devSlotCenter(0)[0], radial.devSlotCenter(0)[1]);
            next(40, 6);
        } else if (phase == 40) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial mapping page closed before the selection-outline checks");
                return;
            }
            check(radial.devRingAlpha() > 0.002f,
                    "moving onto the mapping slot opens the normal animated selection ring");
            check(!radial.devSectorOutlineVisible(),
                    "the 30-degree outline is hidden while the selection ring is displayed");
            check(Math.abs(radial.devScale(0) - RadialScreen.devSelectionSlotScale()) < 0.001,
                    "the highlighted mapping text keeps the 110% selection scale");

            // Another slot: middle-click binds, keeps the chooser open and advances clockwise.
            radial.openKeyMappingBinding(1);
            radial.mouseScrolled(radial.width / 2.0, radial.height / 2.0, 0.0, -1.0);
            check(radial.devBindingSlot() == 2,
                    "scrolling in the mapping chooser moves to the next binding target slot");
            radial.mouseScrolled(radial.width / 2.0, radial.height / 2.0, 0.0, 1.0);
            check(radial.devBindingSlot() == 1,
                    "scrolling back returns the mapping chooser to the original target slot");
            next(5, 5);
        } else if (phase == 5) {
            RadialScreen radial = radial();
            if (radial == null || radial.devBindingKind() != RadialBindingKind.KEY_MAPPING) {
                fail("the mapping chooser did not reopen on slot 2");
                return;
            }
            check(radial.devBindingSlot() == 1, "the second mapping binding targets slot 2");
            int page = findPageWithMapping(radial, sameKeyA.getName());
            check(page >= 0, "the second synthetic mapping is available on a mapping screen");
            int index = pageCardIndex(radial, sameKeyA.getName());
            int[] rect = radial.devMappingCardRect(index);
            boolean middle = radial.mouseClicked(rect[0] + rect[2] / 2.0,
                    rect[1] + rect[3] / 2.0, GLFW.GLFW_MOUSE_BUTTON_MIDDLE);
            check(middle && KeyMappingBindings.storedName(1).equals(sameKeyA.getName())
                            && radial.devBindingSlot() == 2
                            && radial.devBindingKind() == RadialBindingKind.KEY_MAPPING,
                    "middle-clicking binds slot 2, keeps the chooser open and advances to slot 3");
            check(KeyMappingBindings.storedName(2) == null,
                    "the next empty mapping slot is the actual target after the middle click");
            radial.mouseClicked(0, 0, GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            next(6, 20);
        } else if (phase == 6) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the mapping radial vanished after cancelling its chooser");
                return;
            }
            check(radial.devBindingSlot() == -1 && radial.devBindingKind() == null,
                    "right-clicking cancels the mapping chooser like the item chooser (slot="
                            + radial.devBindingSlot() + ", kind=" + radial.devBindingKind() + ")");
            check(KeyMappingBindings.storedName(1).equals(sameKeyA.getName()),
                    "cancelling keeps the already committed mapping binding");

            KeyMappingBindings.bindWithSwap(3, sameKeyA);
            check(KeyMappingBindings.storedName(3).equals(sameKeyA.getName())
                            && KeyMappingBindings.storedName(1) == null,
                    "binding the same mapping identity into an empty slot moves it like the item rules");
            KeyMappingBindings.bindWithSwap(1, sameKeyA);
            check(KeyMappingBindings.storedName(1).equals(sameKeyA.getName())
                            && KeyMappingBindings.storedName(3) == null,
                    "re-binding the same mapping back restores it to the requested slot");

            // Direct activation through the radial's registered KEY_MAPPING selection method:
            // only the specific mapping's click counter changes, not the other mapping that
            // shares its physical key.
            radial.executeSelection(1);
            check(sameKeyA.consumeClick() && !sameKeyB.consumeClick(),
                    "SELECT activates only the bound mapping via its own consume-click counter,"
                            + " without pressing the shared physical key");
            check(sameKeyA.isDown() && !sameKeyB.isDown(),
                    "SELECT also pulses only that mapping's held state for the next tick");
            BuiltInRadials.keyMappings().option(0).activate(new RadialActionContext(
                    Minecraft.getInstance(), radial, BuiltInRadials.keyMappings(), 0,
                    RadialOptionInteraction.RIGHT_CLICK));
            check(KeyMappingBindings.storedName(0) == null,
                    "right-clicking the mapping radial option clears that slot");
            next(7, 2);
        } else if (phase == 7) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the mapping radial vanished before the synthetic hold release check");
                return;
            }
            check(!sameKeyA.isDown() && !sameKeyB.isDown(),
                    "the synthetic isDown hold is released after one client tick");
            double[] slotCenter = radial.devSlotCenter(1);
            radial.devSetMouse(slotCenter[0], slotCenter[1]);
            next(8, 6);
        } else if (phase == 8) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the mapping radial vanished before the real release-path check");
                return;
            }
            check(radial.devHighlight() == 1,
                    "hovering the bound mapping slot selects it before the shortcut is released");
            int toggleKey = ((dev.raincatcoco.badinventory.mixin.KeyMappingAccessor) (Object)
                    Keybinds.toggle()).badinventory$key().getValue();
            boolean released = radial.keyReleased(toggleKey, 0, 0);
            check(released && Minecraft.getInstance().screen == null,
                    "releasing the radial shortcut closes the wheel after applying the mapping");
            check(sameKeyA.consumeClick() && !sameKeyB.consumeClick(),
                    "the real release path activates only the selected mapping, not its same-key peer");

            KeyMappingBindings.restore(originalBindings);
            check(KeyMappingBindings.snapshot().equals(originalBindings),
                    "the original client mapping bindings are restored after the checks");
            RadialMenu.open();
            next(9, 4);
        } else if (phase == 9) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("could not reopen the radial for the mapping screenshot state");
                return;
            }
            if (!radial.isRevealed()) {
                wait = 1;
                return;
            }
            check(radial.keyPressed(GLFW.GLFW_KEY_3, 0, 0)
                            && radial.devRadialId().equals(BuiltInRadials.KEY_MAPPINGS_ID),
                    "the reopened radial returns to the mapping wheel for the screenshot");
            radial.openKeyMappingBinding(0);
            int page = findPageWithMapping(radial, longMapping.getName());
            int index = pageCardIndex(radial, longMapping.getName());
            if (page >= 0 && index >= 0) {
                longMappingCard = index;
                int[] rect = radial.devMappingCardRect(index);
                radial.devSetClockNanos(1_000_000_000L);
                radial.devSetMouse(rect[0] + rect[2] / 2.0, rect[1] + rect[3] / 2.0);
                log("MAPPING_BINDING_READY (mapping chooser open; long name hovered)");
            } else {
                fail("could not set up the mapping binding screenshot state");
            }
            phase = 99;
        }
    }

    private static final long MAPPING_PAUSE_NS = 600_000_000L;

    private static void installFixture(Minecraft minecraft) {
        originalMappings = minecraft.options.keyMappings.clone();
        originalBindings = KeyMappingBindings.snapshot();
        KeyMappingBindings.clearAll();
        extraMappings.clear();
        longMapping = new KeyMapping(LONG_NAME, GLFW.GLFW_KEY_F9, "key.categories.badinventory");
        sameKeyA = new KeyMapping(PREFIX + "shared_key_slot_1", GLFW.GLFW_KEY_F9,
                "key.categories.badinventory");
        sameKeyB = new KeyMapping(PREFIX + "shared_key_slot_2", GLFW.GLFW_KEY_F9,
                "key.categories.badinventory");
        extraMappings.add(longMapping);
        extraMappings.add(sameKeyA);
        extraMappings.add(sameKeyB);
        for (int i = 0; i < 18; i++) {
            extraMappings.add(new KeyMapping(PREFIX + "extra_mapping_function_" + i,
                    GLFW.GLFW_KEY_F9, "key.categories.badinventory"));
        }
        KeyMapping[] extended = new KeyMapping[originalMappings.length + extraMappings.size()];
        System.arraycopy(originalMappings, 0, extended, 0, originalMappings.length);
        for (int i = 0; i < extraMappings.size(); i++) {
            extended[originalMappings.length + i] = extraMappings.get(i);
        }
        minecraft.options.keyMappings = extended;
    }

    /** Returns the page containing the mapping and leaves the chooser on that page. */
    private static int findPageWithMapping(RadialScreen radial, String name) {
        int pages = radial.devMappingPageCount();
        for (int page = 0; page < pages; page++) {
            for (int i = 0; i < radial.devMappingCardCount(); i++) {
                if (radial.devMappingCardName(i).equals(name)) {
                    return radial.devMappingPage();
                }
            }
            if (page + 1 < pages) {
                radial.keyPressed(GLFW.GLFW_KEY_3, 0, 0);
            }
        }
        return -1;
    }

    private static int pageCardIndex(RadialScreen radial, String name) {
        for (int i = 0; i < radial.devMappingCardCount(); i++) {
            if (radial.devMappingCardName(i).equals(name)) {
                return i;
            }
        }
        return -1;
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
