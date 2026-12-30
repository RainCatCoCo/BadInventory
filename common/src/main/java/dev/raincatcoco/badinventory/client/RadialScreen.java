package dev.raincatcoco.badinventory.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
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
import dev.raincatcoco.badinventory.client.binding.ItemPicker;
import dev.raincatcoco.badinventory.client.hud.SideBarHud;
import dev.raincatcoco.badinventory.client.hud.SideBarTextures;
import dev.raincatcoco.badinventory.client.radial.BuiltInRadials;
import dev.raincatcoco.badinventory.client.radial.KeyMappingBindings;
import dev.raincatcoco.badinventory.client.radial.RadialLock;
import dev.raincatcoco.badinventory.client.radial.RadialStyle;
import dev.raincatcoco.badinventory.client.settings.SettingsScreen;
import dev.raincatcoco.badinventory.client.settings.WheelStyleSettings;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import dev.raincatcoco.badinventory.net.ClearAllPayload;
import dev.raincatcoco.badinventory.net.ClearSelectionPayload;
import dev.raincatcoco.badinventory.net.ClearSlotPayload;
import dev.raincatcoco.badinventory.net.SelectSlotPayload;
import dev.raincatcoco.badinventory.platform.PlatformHolder;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The clock-face radial: slot N sits at hour N (12 at the top, 3 right, 6 bottom, 9 left).
 *
 * <p>Left-clicking a slot locks it and slides the item chooser in from the left while the ring
 * shrinks towards the right edge (100 ms both ways). Choosing an item binds it, plays the animation
 * backwards and returns to the plain ring. Releasing the shortcut key closes everything.</p>
 */
public class RadialScreen extends Screen {
    private static final int COUNT = PlayerBindings.SLOT_COUNT;
    private static final int MARGIN = 4;
    /** GUI pixels the cursor must travel before the kept selection yields to the hovered slot. */
    private static final double KEEP_YIELD_PX = 1.0;
    private static final float ANIM_MS = 100.0f;
    private static final float OPEN_SCALE = 0.72f;
    private static final int HOVER_TINT = 0x55FFFFFF;
    /** Width of the selected wedge, in degrees. The other eleven slots share the remaining 319. */
    private static final float SELECTION_RING_DEG = 41.0f;
    private static final float SELECTION_RING_HALF_DEG = SELECTION_RING_DEG / 2.0f;
    private static final float OTHER_SECTOR_DEG = (360.0f - SELECTION_RING_DEG) / (COUNT - 1);
    /** The selected wedge reaches this fraction of the wheel radius past the normal outer edge. */
    private static final float SELECTION_RADIUS_BONUS = 0.10f;
    /** The selected slot's whole slot (frame, icon and number) grows to this scale. */
    private static final float SELECTION_SLOT_SCALE = 1.10f;
    /** Every presentation change caused by selection completes within this many milliseconds. */
    private static final float SELECTION_ANIM_MS = 50.0f;
    /** Swapping the two picker sections is also a 50 ms transform. */
    private static final float PICKER_LAYOUT_ANIM_MS = 50.0f;
    /** With JEI docked, its page height shrinks to four rows. */
    private static final int PICKER_DOCKED_BOOKMARK_ROWS = 4;
    /** Settings entry in the top-left corner of the wheel GUI; texture is 16x16 GUI pixels. */
    public static final ResourceLocation SETTINGS_ICON = ResourceLocation.fromNamespaceAndPath(
            dev.raincatcoco.badinventory.BadInventory.MOD_ID, "textures/gui/setting.png");
    public static final int SETTINGS_ICON_SIZE = 16;
    /** Same translucent black, limited to the picker's actual clickable grids. */
    private static final int PICKER_BACKDROP_TINT = 0x66000000;
    /** When the toggle key actually went down: the tap window and the reveal are timed from it. */
    private final long openedAtMs;
    /**
     * Start of the gather animation. Set when the radial first draws, so the animation starts at
     * the moment the radial becomes visible instead of running invisibly during the tap window.
     */
    private long openedAt;
    /** True once the radial has drawn at least once. */
    private boolean revealed;
    private int hovered = -1;
    private int wheelSlot = -1;
    /** Selection remembered at the moment the radial opens, before the pointer can take over. */
    private final int openedSlot;
    private double lastMouseX;
    private double lastMouseY;
    private int lastHighlight = -1;
    private boolean pointerEngaged;
    private boolean openingPointerKnown;
    private double openingMouseX;
    private double openingMouseY;
    /** Dev-only cursor override; null in normal play. */
    private double[] devMouse;
    private boolean clearAllArmed;
    private long clearAllArmedAt;

    /** Registered radial groups in up/down order, snapshotted when this screen opens. */
    private final List<RadialGroup> radialGroups;
    private int radialGroupIndex;
    private int radialPageIndex;
    private Radial currentRadial;
    /** Last radial page used in each group, remembered while this screen is open. */
    private final Map<ResourceLocation, Integer> radialPageMemory = new HashMap<>();
    /** Resource-pack radial presentation for the current frame. */
    private RadialStyle radialStyle = RadialStyle.DEFAULT;

    /** Slot being bound, or -1 when the chooser is closed. */
    private int bindingSlot = -1;
    /** Which built-in binding UI owns {@link #bindingSlot}; null while it is closed. */
    private RadialBindingKind bindingKind;
    /**
     * Slot that stays selected after the chooser closes, until the player drags the mouse onto a
     * different slot (or picks one another way). -1 when nothing is kept.
     */
    private int keptSlot = -1;
    private double keptMouseX;
    private double keptMouseY;
    /**
     * Whether the inventory hugs the top edge. Decided once when the chooser opens (from the slot
     * clicked to enter), never per locked slot: switching slots inside the chooser must not flip
     * the whole panel around. Re-entering the chooser recomputes it.
     */
    private boolean pickerInventoryTop;
    /** True after 2/4 swaps the centered/docked roles of the inventory and JEI favourites. */
    private boolean pickerSwapped;
    private boolean pickerLayoutAnimating;
    private long pickerLayoutAnimStartNs;
    private float pickerInventoryFrom;
    private float pickerInventoryTo;
    private float pickerBookmarkFrom;
    private float pickerBookmarkTo;
    private float pickerDashedFrom;
    private float pickerDashedTo;
    private float pickerOuterDashedFrom;
    private float pickerOuterDashedTo;
    private float pickerInventoryTopNow;
    private float pickerBookmarkTopNow;
    private float pickerDashedNow;
    private float pickerOuterDashedNow;
    /** Frame captured from before the swap, used to cross-fade the bookmark rows/pages. */
    private int pickerOldBookmarkRows;
    private List<ItemStack> pickerOldBookmarkCells = List.of();
    private String pickerOldPageLabel = "";
    /**
     * The twelve bindings as this chooser session expects them. Binding sends a payload and the
     * server answers a tick later; the continuous mode needs to know right now which slot is the
     * next empty one, so the session mirrors every bind it sends.
     */
    private PlayerBindings sessionBindings;

    private float animFrom;
    private float animTo;
    private long animStart = System.currentTimeMillis();
    private boolean closing;

    // --- selection-ring presentation -------------------------------------------------------
    /** Slot whose 41° wedge is currently open (and therefore the anchor of the hit geometry). */
    private int ringSlot = -1;
    private boolean ringAnimInit;
    private long ringAnimStartNs;
    private float ringAlphaFrom;
    private float ringAlphaTo;
    private float ringHalfFrom;
    private float ringHalfTo;
    private float ringExtFrom;
    private float ringExtTo;
    private float ringCenterFrom;
    private float ringCenterTo;
    private float ringAlphaNow;
    private float ringHalfNow = 15.0f;
    private float ringExtNow;
    private float ringCenterNow;

    private boolean slotAnimInit;
    private long slotAnimStartNs;
    private final double[] slotAngleFrom = new double[COUNT];
    private final double[] slotAngleTo = new double[COUNT];
    private final double[] slotOutwardFrom = new double[COUNT];
    private final double[] slotOutwardTo = new double[COUNT];
    private final double[] slotScaleFrom = new double[COUNT];
    private final double[] slotScaleTo = new double[COUNT];
    private final double[] slotAngleNow = new double[COUNT];
    private final double[] slotOutwardNow = new double[COUNT];
    private final double[] slotScaleNow = new double[COUNT];
    /** Dev-only: how many frames drew each GRAPHIC option's image in sector layout. */
    private final int[] graphicDraws = new int[COUNT];
    private static final double ANIM_EPSILON = 1.0e-5;
    /** Dev-only animation clock override (nanoseconds), null in normal play. */
    private Long devClockNanos;

    // Layout, recomputed per frame.
    private int slotPx;
    private double centerX;
    private double centerY;
    private double radiusNow;
    private int pickerX;
    /** Where the locked slot sat when it was clicked: the chooser centres on that line. */
    private int anchorX;
    /** Vertical position of the clicked slot: the JEI bookmark grid centres on this line. */
    private int anchorY;
    private int bookmarkTop;
    private int dashedY;
    /** Dashed rule on the JEI edge away from the inventory; -1 without JEI. */
    private int outerDashedY;
    private int inventoryTop;

    // --- key-mapping binding UI -------------------------------------------------------------
    private static final int MAPPING_BORDER = 0xFF808080;
    private static final int MAPPING_HOVER = 0x55FFFFFF;
    private static final int MAPPING_PAGES_PER_SCREEN = 3;
    private static final int MAPPING_PAGE_GAP = 6;
    private static final int MAPPING_MIN_PAGE_WIDTH = 64;
    private static final int MAPPING_ROW_HEIGHT = 10;
    private static final int MAPPING_ROW_GAP = 0;
    private static final int MAPPING_COLUMN_GAP = 2;
    private static final int MAPPING_HEADER_TOP_LINES = 2;
    private static final int MAPPING_HEADER_BOTTOM_LINES = 1;
    private static final long MAPPING_SCROLL_PAUSE_NS = 600_000_000L;
    private static final double MAPPING_SCROLL_SPEED = 24.0; // GUI pixels per second
    private List<MappingPage> mappingPages = List.of();
    private int mappingPage;
    private int mappingPagesPerScreen = MAPPING_PAGES_PER_SCREEN;
    private int mappingHoveredCard = -1;
    private long mappingHoverStartNs;
    private int mappingAreaLeft;
    private int mappingAreaTop;
    private int mappingAreaRight;
    private int mappingAreaBottom;

    private static final class MappingPage {
        private int x;
        private int width;
        private final List<MappingHeader> headers = new ArrayList<>();
        private final List<MappingCard> cards = new ArrayList<>();
    }

    private record MappingHeader(List<String> lines, int x, int y, int width) {
    }

    private record MappingCard(KeyMapping mapping, int x, int y, int width, int height) {
    }

    public RadialScreen() {
        this(System.currentTimeMillis());
    }

    public RadialScreen(long pressedAtMs) {
        super(Component.translatable("screen.badinventory.radial"));
        BuiltInRadials.register();
        this.radialGroups = RadialApi.groups();
        RadialGroup initialGroup = BuiltInRadials.group();
        int initialIndex = this.radialGroups.indexOf(initialGroup);
        int initialPage = 0;
        // When a radial is locked onto the side bar, open the wheel on that radial again so the
        // player can inspect, relock or unlock it without hunting through the pages.
        Radial locked = ClientState.lockedRadial();
        if (locked != null) {
            boolean found = false;
            for (int groupIndex = 0; groupIndex < this.radialGroups.size(); groupIndex++) {
                List<Radial> pages = this.radialGroups.get(groupIndex).radials();
                for (int pageIndex = 0; pageIndex < pages.size(); pageIndex++) {
                    if (pages.get(pageIndex) == locked) {
                        initialIndex = groupIndex;
                        initialPage = pageIndex;
                        found = true;
                        break;
                    }
                }
                if (found) {
                    break;
                }
            }
        }
        if (initialIndex < 0 || initialGroup.radials().isEmpty()) {
            initialIndex = 0;
            initialPage = 0;
            while (initialIndex < this.radialGroups.size()
                    && this.radialGroups.get(initialIndex).radials().isEmpty()) {
                initialIndex++;
            }
            if (initialIndex >= this.radialGroups.size()) {
                throw new IllegalStateException("No radial has been registered");
            }
        }
        this.radialGroupIndex = initialIndex;
        this.radialPageIndex = initialPage;
        this.currentRadial = this.radialGroups.get(initialIndex).radials().get(initialPage);
        this.radialPageMemory.put(this.currentRadial.group().id(), initialPage);
        this.openedAtMs = pressedAtMs;
        this.openedAt = pressedAtMs;
        // Remember the selection at the instant of opening. Merely opening the radial must not
        // reselect whatever happens to sit under a stationary cursor.
        this.openedSlot = ClientState.bindings().selected();
        this.keptSlot = this.openedSlot;
        this.ringCenterNow = (float) baseAngle(0);
        this.ringCenterFrom = this.ringCenterNow;
        this.ringCenterTo = this.ringCenterNow;
    }

    private boolean tapWindowOver() {
        return System.currentTimeMillis() - this.openedAtMs >= ClientLoop.LONG_PRESS_MS;
    }

    /**
     * True once the radial is actually shown. Until then the press may still be a tap: the screen
     * draws nothing and the side bar (other GUI) stays on screen (ADR-0029).
     */
    public boolean isRevealed() {
        return this.revealed || this.bindingSlot >= 0 || tapWindowOver();
    }

    @Override
    public void onClose() {
        // A direct-execute locked bar must never leave a side slot selected after the wheel exits
        // (even if something selected one while the wheel was open).
        if (RadialLock.isDirectExecute(ClientState.lockedRadial())) {
            RadialLock.clearSideSelection();
        }
        ClientLoop.onRadialClosed();
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Deliberately empty: the radial owns no full-screen mask or blur. Only the wheel annulus
        // itself is dimmed (drawn in render), so every other HUD layer/overlay stays visible.
    }

    // --- geometry ---------------------------------------------------------------------------

    private static double baseAngle(int slot) {
        return (slot + 1) * 30.0;
    }

    private int slotSize() {
        int base = Mth.clamp(Math.round(Math.min(this.width, this.height) / 22.0f), 20, 28);
        return Math.max(6, Math.round(base * radialSizeScale()));
    }

    private float radialSizeScale() {
        return ClientConfig.radialSizePercent() / 100.0f;
    }

    private double cancelRadius() {
        return Math.min(this.width, this.height) * ClientConfig.radialCancelRadius() * radialSizeScale();
    }

    private double preferredRadius() {
        return Math.max(Math.min(this.width, this.height) * 0.32 * radialSizeScale(),
                cancelRadius() + slotSize() * 1.6);
    }

    /** Outer edge of the ordinary wheel, and therefore the outer edge of its 11 regular sectors. */
    private double wheelOuterRadius() {
        return this.radiusNow + this.slotPx * 0.9;
    }

    /** Extra reach of the expanded selection wedge: 10% of the wheel radius. */
    private double selectionBonusRadius() {
        return this.radiusNow * SELECTION_RADIUS_BONUS;
    }

    private int otherDelta(int slot, int anchor) {
        return Math.floorMod(slot - anchor, COUNT);
    }

    /** Target angle for a slot while {@code anchor >= 0} has its selection wedge open. */
    private double targetAngle(int slot, int anchor) {
        if (anchor < 0) {
            return baseAngle(slot);
        }
        if (slot == anchor) {
            return baseAngle(anchor);
        }
        int delta = otherDelta(slot, anchor);
        // 41° selected wedge followed by eleven 29° sectors in the remaining 319°.
        return baseAngle(anchor) + SELECTION_RING_HALF_DEG + OTHER_SECTOR_DEG * (delta - 0.5);
    }

    private double targetOutward(int slot, int anchor) {
        return anchor >= 0 && slot == anchor ? this.slotPx * (SELECTION_SLOT_SCALE - 1.0) / 2.0 : 0.0;
    }

    private double targetScale(int slot, int anchor) {
        return anchor >= 0 && slot == anchor ? SELECTION_SLOT_SCALE : 1.0;
    }

    private double currentAngle(int slot) {
        return this.slotAnimInit ? this.slotAngleNow[slot] : baseAngle(slot);
    }

    private double currentOutward(int slot) {
        return this.slotAnimInit ? this.slotOutwardNow[slot] : 0.0;
    }

    private double currentScale(int slot) {
        return this.slotAnimInit ? this.slotScaleNow[slot] : 1.0;
    }

    private static float ease(float x) {
        return 1 - (1 - x) * (1 - x) * (1 - x);
    }

    private float animValue() {
        float t = Mth.clamp((System.currentTimeMillis() - animStart) / ANIM_MS, 0.0f, 1.0f);
        return animFrom + (animTo - animFrom) * ease(t);
    }

    private void animateTo(float target) {
        animFrom = animValue();
        animTo = target;
        animStart = System.currentTimeMillis();
    }

    private void layout() {
        this.slotPx = slotSize();
        float p = animValue();
        double normal = preferredRadius();
        double pickerWidth = ItemPicker.width();
        int targetX = Mth.clamp(this.anchorX - ItemPicker.width() / 2, MARGIN,
                Math.max(MARGIN, this.width - ItemPicker.width() - MARGIN));
        this.pickerX = (int) (-pickerWidth + (targetX + pickerWidth) * p);

        // The ring shrinks and moves to whichever side the chooser leaves free.
        double outerPad = slotPx * 0.9;
        double open = Math.max(cancelRadius() + slotPx * 0.5, normal * OPEN_SCALE);
        double centerOpen = this.width / 2.0;
        if (this.bindingSlot >= 0) {
            if (this.bindingKind == RadialBindingKind.KEY_MAPPING) {
                // Mapping binding keeps the whole right side for the grid and pins the shrunken
                // wheel to the screen's left edge.
                open = Math.max(cancelRadius() + slotPx * 0.5, normal * 0.58);
                centerOpen = MARGIN + outerPad + open;
            } else {
                boolean ringLeft = targetX + pickerWidth / 2 > this.width / 2;
                double free = ringLeft ? targetX : this.width - (targetX + pickerWidth);
                double available = free / 2.0 - MARGIN / 2.0;
                // Shrink the ring's slot size too. Radius alone cannot fit a 20px ring outside the
                // dead zone and outside the chooser on narrow (e.g. 360x202) GUI sizes.
                double largestSlotThatFits = (available - cancelRadius()) / 1.4;
                if (largestSlotThatFits < slotPx) {
                    this.slotPx = Math.max(6, (int) Math.floor(largestSlotThatFits));
                    slotPx = this.slotPx;
                    outerPad = slotPx * 0.9;
                }
                double minClickableRadius = cancelRadius() + slotPx * 0.5;
                open = Math.max(minClickableRadius, normal * OPEN_SCALE);
                double maxRadius = available - outerPad;
                open = maxRadius >= minClickableRadius
                        ? Math.min(open, maxRadius)
                        // On extremely narrow windows a correctly clickable ring is more important
                        // than avoiding the grid visually; the click handler gives the top-drawn ring
                        // priority in that fallback.
                        : minClickableRadius;
                centerOpen = ringLeft
                        ? MARGIN + outerPad + open
                        : this.width - MARGIN - outerPad - open;
            }
        }
        this.radiusNow = normal + (open - normal) * p;
        this.centerX = this.width / 2.0 + (centerOpen - this.width / 2.0) * p;
        this.centerY = this.height / 2.0;

        if (this.bindingSlot >= 0 && this.bindingKind == RadialBindingKind.KEY_MAPPING) {
            layoutKeyMappingBinding(normal);
            return;
        }

        ItemPicker.refreshIfStale(this.minecraft, this.height, pickerBookmarkCap());
        int titleEnd = MARGIN + ItemPicker.TITLE_HEIGHT;
        int inventoryHeight = (ItemPicker.INVENTORY_SLOTS / ItemPicker.COLUMNS) * ItemPicker.CELL;
        int gap = 4;
        int header = 11; // section caption/arrows sit in the 11px above their grid
        if (ItemPicker.hasBookmarks()) {
            // Lower half of the ring (4-9): the inventory hugs the top edge and the bookmarks sit
            // below it; upper half (10, 11, 12, 1, 2, 3): the inventory hugs the bottom edge and
            // the bookmarks sit above it. The side is frozen when the chooser opens, so switching
            // the locked slot inside it never flips the panel.
            boolean top = this.bindingSlot >= 0 && this.pickerInventoryTop;
            int bookmarksHeight = ItemPicker.bookmarkRows() * ItemPicker.CELL;
            // The section below JEI needs room for a dashed outer rule below its grid.
            int bottomMargin = MARGIN + (isBookmarksBelowInventory(top) ? 2 : 0);
            if (!this.pickerSwapped && top) {
                // Default, inventory docked at the top; JEI sits below it with the new outer
                // rule on JEI's bottom edge.
                this.inventoryTop = titleEnd + gap + header;
                this.dashedY = this.inventoryTop + inventoryHeight + gap;
                int minTop = this.dashedY + gap + header;
                int maxTop = this.height - bottomMargin - bookmarksHeight;
                this.bookmarkTop = Math.max(minTop, Math.min(Math.max(minTop, maxTop),
                        this.anchorY - bookmarksHeight / 2));
                this.outerDashedY = this.bookmarkTop + bookmarksHeight + gap;
            } else if (!this.pickerSwapped) {
                // Default, inventory docked at the bottom; JEI sits above it and gets the new
                // outer rule on its top edge.
                this.inventoryTop = this.height - MARGIN - inventoryHeight;
                this.dashedY = this.inventoryTop - header - gap;
                int minTop = titleEnd + gap + header;
                int maxTop = this.dashedY - gap - bookmarksHeight;
                this.bookmarkTop = Math.max(minTop, Math.min(Math.max(minTop, maxTop),
                        this.anchorY - bookmarksHeight / 2));
                this.outerDashedY = this.bookmarkTop - header - gap;
            } else if (top) {
                // Swapped, inventory was docked at the top: JEI now hugs the top edge and the
                // inventory takes the centered role around the clicked slot's vertical axis.
                this.bookmarkTop = titleEnd + gap + header;
                this.dashedY = this.bookmarkTop + bookmarksHeight + gap;
                this.outerDashedY = this.bookmarkTop - header - gap;
                int minTop = this.dashedY + gap + header;
                int maxTop = Math.max(minTop, this.height - MARGIN - inventoryHeight);
                this.inventoryTop = Math.max(minTop, Math.min(maxTop,
                        this.anchorY - inventoryHeight / 2));
            } else {
                // Swapped, inventory was docked at the bottom: JEI takes that bottom dock and the
                // centered inventory sits above the rule; JEI gains a rule under its bottom edge.
                this.bookmarkTop = this.height - bottomMargin - bookmarksHeight;
                this.dashedY = this.bookmarkTop - header - gap;
                this.outerDashedY = this.bookmarkTop + bookmarksHeight + gap;
                int maxTop = this.dashedY - gap - inventoryHeight;
                int minTop = titleEnd + gap + header;
                this.inventoryTop = Math.max(minTop, Math.min(Math.max(minTop, maxTop),
                        this.anchorY - inventoryHeight / 2));
            }
        } else {
            this.bookmarkTop = -1;
            this.dashedY = -1;
            this.outerDashedY = -1;
            // No JEI: keep the four-row inventory centered as before, with its caption above it.
            this.inventoryTop = Math.max(titleEnd + gap + header, (this.height - inventoryHeight) / 2);
        }
    }

    /** Lay out the mapping cards in the space to the right of the left-pinned wheel. */
    private void layoutKeyMappingBinding(double normal) {
        int oldPage = this.mappingPage;
        double outerPad = this.slotPx * 0.9;
        double open = Math.max(cancelRadius() + this.slotPx * 0.5, normal * 0.58);
        double centerOpen = MARGIN + outerPad + open;
        this.mappingAreaLeft = Math.max(1, (int) Math.ceil(centerOpen + open + outerPad + 8));
        this.mappingAreaRight = Math.max(this.mappingAreaLeft + 1, this.width - MARGIN);
        this.mappingAreaTop = MARGIN + 12;
        this.mappingAreaBottom = Math.max(this.mappingAreaTop + 1, this.height - MARGIN - 12);

        List<KeyMappingBindings.KeyGroup> groups = KeyMappingBindings.groups();
        int areaWidth = this.mappingAreaRight - this.mappingAreaLeft;
        int perScreen = MAPPING_PAGES_PER_SCREEN;
        int neededWidth = perScreen * MAPPING_MIN_PAGE_WIDTH
                + (perScreen - 1) * MAPPING_PAGE_GAP;
        if (areaWidth < neededWidth) {
            perScreen = Math.max(1, Math.min(MAPPING_PAGES_PER_SCREEN,
                    (areaWidth + MAPPING_PAGE_GAP)
                            / (MAPPING_MIN_PAGE_WIDTH + MAPPING_PAGE_GAP)));
        }
        this.mappingPagesPerScreen = perScreen;
        int pageWidth = Math.max(1, (areaWidth - (perScreen - 1) * MAPPING_PAGE_GAP)
                / perScreen);
        int columns = pageWidth >= 2 * 28 + MAPPING_COLUMN_GAP ? 2 : 1;
        List<MappingPage> pages;
        if (groups.isEmpty() || areaWidth < 24 || pageWidth < 24) {
            pages = List.of(newMappingPage(0, pageWidth));
        } else {
            pages = buildMappingPages(groups, columns, MAPPING_ROW_HEIGHT,
                    MAPPING_COLUMN_GAP, MAPPING_ROW_GAP, perScreen, pageWidth);
        }
        this.mappingPages = pages;
        int screens = this.mappingScreenCount();
        if (this.mappingPage >= screens) {
            this.mappingPage = screens - 1;
        }
        if (this.mappingPage < 0) {
            this.mappingPage = 0;
        }
        if (this.mappingPage != oldPage) {
            this.mappingHoveredCard = -1;
            this.mappingHoverStartNs = 0L;
        }
    }

    private MappingPage newMappingPage(int pageIndex, int pageWidth) {
        MappingPage page = new MappingPage();
        int perScreen = Math.max(1, this.mappingPagesPerScreen);
        page.x = this.mappingAreaLeft
                + (pageIndex % perScreen) * (pageWidth + MAPPING_PAGE_GAP);
        page.width = pageWidth;
        return page;
    }

    private List<MappingPage> buildMappingPages(List<KeyMappingBindings.KeyGroup> groups,
                                                int columns, int rowHeight, int columnGap,
                                                int rowGap, int pagesPerScreen, int pageWidth) {
        int columnWidth = columns == 1 ? pageWidth
                : (pageWidth - columnGap * (columns - 1)) / columns;
        int availableBottom = this.mappingAreaBottom;
        List<MappingPage> pages = new ArrayList<>();
        MappingPage page = newMappingPage(0, pageWidth);
        pages.add(page);
        int y = this.mappingAreaTop;
        int headerTopPad = MAPPING_HEADER_TOP_LINES * this.font.lineHeight;
        int headerBottomPad = MAPPING_HEADER_BOTTOM_LINES * this.font.lineHeight;
        for (KeyMappingBindings.KeyGroup group : groups) {
            List<KeyMapping> mappings = group.mappings();
            List<String> titleLines = mappingHeaderLines(group.title(), pageWidth);
            int headerHeight = headerTopPad + titleLines.size() * this.font.lineHeight
                    + headerBottomPad;
            boolean headerPresent = false;
            for (int start = 0; start < mappings.size(); start += columns) {
                int needed = (headerPresent ? 0 : headerHeight) + rowHeight;
                if (y + needed > availableBottom) {
                    page = newMappingPage(pages.size(), pageWidth);
                    pages.add(page);
                    y = this.mappingAreaTop;
                    headerPresent = false;
                }
                if (!headerPresent) {
                    page.headers.add(new MappingHeader(titleLines, page.x, y + headerTopPad,
                            pageWidth));
                    y += headerHeight;
                    headerPresent = true;
                }
                for (int column = 0; column < columns && start + column < mappings.size(); column++) {
                    page.cards.add(new MappingCard(mappings.get(start + column),
                            page.x + column * (columnWidth + columnGap),
                            y, columnWidth, rowHeight));
                }
                y += rowHeight + rowGap;
            }
        }
        return pages;
    }

    private List<String> mappingHeaderLines(Component title, int maxWidth) {
        Component styled = title.copy().withStyle(ChatFormatting.BOLD, ChatFormatting.UNDERLINE);
        List<String> lines = new ArrayList<>();
        for (var wrapped : this.font.getSplitter().splitLines(styled, Math.max(1, maxWidth),
                Style.EMPTY)) {
            lines.add(wrapped.getString());
        }
        if (lines.isEmpty()) {
            lines.add("");
        }
        return List.copyOf(lines);
    }

    private int mappingScreenCount() {
        return Math.max(1, (this.mappingPages.size() + this.mappingPagesPerScreen - 1)
                / Math.max(1, this.mappingPagesPerScreen));
    }

    private List<MappingPage> visibleMappingPages() {
        if (this.mappingPages.isEmpty()) {
            return List.of();
        }
        int first = Math.max(0, this.mappingPage * this.mappingPagesPerScreen);
        int end = Math.min(this.mappingPages.size(), first + this.mappingPagesPerScreen);
        return first < end ? this.mappingPages.subList(first, end) : List.of();
    }

    private List<MappingCard> visibleMappingCards() {
        List<MappingCard> visible = new ArrayList<>();
        for (MappingPage page : visibleMappingPages()) {
            visible.addAll(page.cards);
        }
        return visible;
    }

    /** Whether the JEI grid currently sits below the inventory grid (including after a swap). */
    private boolean isBookmarksBelowInventory(boolean inventoryOriginallyTop) {
        return this.pickerSwapped ? !inventoryOriginallyTop : inventoryOriginallyTop;
    }

    private int pickerBookmarkCap() {
        return this.pickerSwapped ? PICKER_DOCKED_BOOKMARK_ROWS : 12;
    }

    /**
     * Advances the 50 ms swap motion. The logical layout fields are always the target (so hit
     * testing follows the new layout at once); only the drawn top edges interpolate.
     */
    private void updatePickerLayoutAnimation(long nowNs) {
        if (!this.pickerLayoutAnimating) {
            snapPickerVisualsToLayout();
            return;
        }
        float t = progress(this.pickerLayoutAnimStartNs, nowNs, PICKER_LAYOUT_ANIM_MS);
        float eased = easeOutCubic(t);
        this.pickerInventoryTopNow = this.pickerInventoryFrom
                + (this.pickerInventoryTo - this.pickerInventoryFrom) * eased;
        this.pickerBookmarkTopNow = this.pickerBookmarkFrom
                + (this.pickerBookmarkTo - this.pickerBookmarkFrom) * eased;
        this.pickerDashedNow = this.pickerDashedFrom
                + (this.pickerDashedTo - this.pickerDashedFrom) * eased;
        this.pickerOuterDashedNow = this.pickerOuterDashedFrom
                + (this.pickerOuterDashedTo - this.pickerOuterDashedFrom) * eased;
        if (t >= 1.0f) {
            this.pickerLayoutAnimating = false;
            snapPickerVisualsToLayout();
        }
    }

    private void snapPickerVisualsToLayout() {
        this.pickerInventoryTopNow = this.inventoryTop;
        this.pickerBookmarkTopNow = this.bookmarkTop;
        this.pickerDashedNow = this.dashedY;
        this.pickerOuterDashedNow = this.outerDashedY;
    }

    /** Keys 1 (left/previous) and 3 (right/next) turn the JEI favourites page. */
    private void onPickerPageKey(boolean next) {
        if (next) {
            ItemPicker.nextPage();
        } else {
            ItemPicker.previousPage();
        }
        if (Boolean.getBoolean("badinventory.devTest")) {
            dev.raincatcoco.badinventory.BadInventory.LOGGER.info(
                    "[devTest] picker page: {} (key {})",
                    ItemPicker.pageLabel(), next ? "3/right" : "1/left");
        }
    }

    /**
     * Keys 2 (up) and 4 (down) swap the centered and docked sections. The direction is kept as
     * operation semantics; either key toggles the two layouts just like the old 1/3 binding.
     */
    private void onPickerSwapKey(boolean up) {
        if (this.bindingSlot < 0 || !ItemPicker.hasBookmarks()) {
            return;
        }
        long nowNs = animationNanos();
        layout();
        updatePickerLayoutAnimation(nowNs);
        float oldInventory = this.pickerInventoryTopNow;
        float oldBookmark = this.pickerBookmarkTopNow;
        float oldDashed = this.pickerDashedNow;
        float oldOuterDashed = this.pickerOuterDashedNow;
        this.pickerOldBookmarkRows = ItemPicker.bookmarkRows();
        this.pickerOldBookmarkCells = List.copyOf(ItemPicker.bookmarkCells());
        this.pickerOldPageLabel = ItemPicker.pageLabel();

        this.pickerSwapped = !this.pickerSwapped;
        ItemPicker.refresh(this.minecraft, this.height, pickerBookmarkCap());
        layout();

        this.pickerInventoryFrom = oldInventory;
        this.pickerInventoryTo = this.inventoryTop;
        this.pickerBookmarkFrom = oldBookmark;
        this.pickerBookmarkTo = this.bookmarkTop;
        this.pickerDashedFrom = oldDashed;
        this.pickerDashedTo = this.dashedY;
        this.pickerOuterDashedFrom = oldOuterDashed;
        this.pickerOuterDashedTo = this.outerDashedY;
        this.pickerLayoutAnimStartNs = nowNs;
        this.pickerLayoutAnimating = true;
        updatePickerLayoutAnimation(nowNs);
        if (Boolean.getBoolean("badinventory.devTest")) {
            dev.raincatcoco.badinventory.BadInventory.LOGGER.info(
                    "[devTest] picker layout: {} (key {}, rows {}, page {})",
                    this.pickerSwapped ? "swapped" : "default", up ? "2/up" : "4/down",
                    ItemPicker.bookmarkRows(), ItemPicker.pageLabel());
        }
    }

    /** Keys 1/3 move between the radials in the current group. */
    private boolean turnRadialPage(boolean next) {
        List<Radial> pages = this.currentRadial.group().radials();
        if (pages.size() <= 1) {
            return false;
        }
        int page = Math.floorMod(this.radialPageIndex + (next ? 1 : -1), pages.size());
        selectRadial(pages.get(page), page);
        return true;
    }

    /** Keys 2/4 move between radial groups, restoring each group's remembered page. */
    private boolean turnRadialGroup(boolean up) {
        if (this.radialGroups.size() <= 1) {
            return false;
        }
        this.radialPageMemory.put(this.currentRadial.group().id(), this.radialPageIndex);
        int step = up ? -1 : 1;
        int candidate = this.radialGroupIndex;
        for (int attempts = 1; attempts < this.radialGroups.size(); attempts++) {
            candidate = Math.floorMod(candidate + step, this.radialGroups.size());
            RadialGroup group = this.radialGroups.get(candidate);
            if (group.radials().isEmpty()) {
                continue;
            }
            int page = Math.max(0, Math.min(group.radials().size() - 1,
                    this.radialPageMemory.getOrDefault(group.id(), 0)));
            this.radialGroupIndex = candidate;
            selectRadial(group.radials().get(page), page);
            return true;
        }
        return false;
    }

    private void selectRadial(Radial radial, int pageIndex) {
        this.currentRadial = radial;
        this.radialPageIndex = pageIndex;
        this.radialPageMemory.put(radial.group().id(), pageIndex);
        this.hovered = -1;
        this.wheelSlot = -1;
        this.keptSlot = -1;
        this.ringSlot = -1;
        this.lastHighlight = -1;
        this.clearAllArmed = false;
        this.bindingKind = null;
        if (Boolean.getBoolean("badinventory.devTest")) {
            dev.raincatcoco.badinventory.BadInventory.LOGGER.info(
                    "[devTest] radial page: group={} ({}/{}) radial={} ({}/{})",
                    radial.group().id(), this.radialGroupIndex + 1, this.radialGroups.size(),
                    radial.id(), pageIndex + 1, radial.group().radials().size());
        }
    }

    /**
     * Lower-half slots 4-9 put the inventory at the top; upper-half slots 10, 11, 12, 1, 2, 3
     * put it at the bottom. (The first cut had this the other way round.)
     */
    public static boolean inventoryOnTop(int sideSlot) {
        int number = sideSlot + 1;
        return number >= 4 && number <= 9;
    }

    private int validOption(int index) {
        return this.currentRadial != null && this.currentRadial.option(index) != null ? index : -1;
    }

    private int slotAt(double mouseX, double mouseY) {
        double dx = mouseX - this.centerX;
        double dy = mouseY - this.centerY;
        double distance = Math.sqrt(dx * dx + dy * dy);
        double inner = cancelRadius();
        double outer = wheelOuterRadius();
        if (distance < inner || distance > outer + selectionBonusRadius()) {
            return -1;
        }
        double degrees = Math.toDegrees(Math.atan2(dx, -dy));
        if (degrees < 0) {
            degrees += 360;
        }
        if (this.ringSlot < 0) {
            // No selection wedge: the ordinary twelve 30° sectors are in effect.
            if (distance > outer) {
                return -1;
            }
            int hour = (int) Math.round(degrees / 30.0) % 12;
            return validOption((hour == 0 ? 12 : hour) - 1);
        }

        // A selection wedge is open. Its whole 41° annulus is valid, including the part outside
        // the normal 30° sector and the 10% reach past the regular outer edge.
        double anchorAngle = baseAngle(this.ringSlot);
        double diff = ((degrees - anchorAngle + 540.0) % 360.0) - 180.0;
        if (Math.abs(diff) <= SELECTION_RING_HALF_DEG) {
            return distance <= outer + selectionBonusRadius() ? validOption(this.ringSlot) : -1;
        }

        // The other eleven slots contract into the remaining 319°, 29° apiece.
        if (distance > outer) {
            return -1;
        }
        double clockwise = (degrees - anchorAngle + 360.0) % 360.0;
        double relative = clockwise - SELECTION_RING_HALF_DEG;
        if (relative <= 0.0 || relative >= 360.0 - SELECTION_RING_DEG) {
            return -1;
        }
        int sector = Math.min(COUNT - 2, (int) (relative / OTHER_SECTOR_DEG));
        return validOption((this.ringSlot + sector + 1) % COUNT);
    }

    /**
     * The slot locked when the chooser closed stays the selection until the player drags the mouse
     * onto a different slot. The chooser has to be fully closed first: while it animates away the
     * ring slides back under a cursor that did not move, and that must not count as choosing.
     */
    private void releaseKeptIfMoved(double mouseX, double mouseY, int hover) {
        if (this.keptSlot < 0 || this.bindingSlot >= 0) {
            return;
        }
        boolean moved = Math.abs(mouseX - this.keptMouseX) > KEEP_YIELD_PX
                || Math.abs(mouseY - this.keptMouseY) > KEEP_YIELD_PX;
        if (moved && hover >= 0 && hover != this.keptSlot) {
            this.keptSlot = -1;
        }
    }

    private double[] sidebarPosition(int i, int slot) {
        int hudSlot = SideBarHud.slotSize(this.height);
        int baseY = SideBarHud.columnTop(this.height, hudSlot);
        return new double[]{MARGIN + hudSlot / 2.0, baseY + i * hudSlot + hudSlot / 2.0};
    }

    private double[] ringPosition(int i) {
        double angle = Math.toRadians(currentAngle(i));
        double radius = this.radiusNow + currentOutward(i);
        return new double[]{this.centerX + radius * Math.sin(angle),
                this.centerY - radius * Math.cos(angle)};
    }

    private double[] targetRingPosition(int i) {
        double angle = Math.toRadians(targetAngle(i, this.ringSlot));
        double radius = this.radiusNow + targetOutward(i, this.ringSlot);
        return new double[]{this.centerX + radius * Math.sin(angle),
                this.centerY - radius * Math.cos(angle)};
    }

    private static double ease(double x) {
        return 1 - Math.pow(1 - x, 3);
    }

    private double animationT() {
        return Math.min(1.0, (System.currentTimeMillis() - openedAt)
                / (double) Math.max(1, ClientConfig.radialAnimationMs()));
    }

    // --- selection-ring animation (50 ms cap) -----------------------------------------------

    private long animationNanos() {
        return this.devClockNanos != null ? this.devClockNanos : System.nanoTime();
    }

    private static float easeOutCubic(float t) {
        float rest = 1.0f - Mth.clamp(t, 0.0f, 1.0f);
        return 1.0f - rest * rest * rest;
    }

    private static float progress(long startNs, long nowNs, float durationMs) {
        return Mth.clamp((nowNs - startNs) / (durationMs * 1_000_000.0f), 0.0f, 1.0f);
    }

    private static double normalizeSignedDegrees(double degrees) {
        double value = ((degrees + 540.0) % 360.0) - 180.0;
        return value;
    }

    /** Initialise the selection motion at the ordinary twelve-slot geometry. */
    private void initSelectedMotion() {
        if (this.slotAnimInit) {
            return;
        }
        long now = animationNanos();
        for (int i = 0; i < COUNT; i++) {
            double angle = baseAngle(i);
            this.slotAngleFrom[i] = angle;
            this.slotAngleTo[i] = angle;
            this.slotAngleNow[i] = angle;
            this.slotOutwardFrom[i] = 0.0;
            this.slotOutwardTo[i] = 0.0;
            this.slotOutwardNow[i] = 0.0;
            this.slotScaleFrom[i] = 1.0;
            this.slotScaleTo[i] = 1.0;
            this.slotScaleNow[i] = 1.0;
        }
        this.slotAnimStartNs = now;
        this.slotAnimInit = true;

        this.ringAnimInit = true;
        this.ringAnimStartNs = now;
        this.ringAlphaFrom = this.ringAlphaTo = this.ringAlphaNow = 0.0f;
        this.ringHalfFrom = this.ringHalfTo = this.ringHalfNow = 15.0f;
        this.ringExtFrom = this.ringExtTo = this.ringExtNow = 0.0f;
        this.ringCenterFrom = this.ringCenterTo = this.ringCenterNow = (float) baseAngle(0);
    }

    /** Start a fresh 50 ms motion whenever the target anchor (or slot size) changes. */
    private void updateSelectedMotion(long nowNs) {
        initSelectedMotion();
        int anchor = this.ringSlot;

        boolean slotsChanged = false;
        for (int i = 0; i < COUNT; i++) {
            slotsChanged |= Math.abs(normalizeSignedDegrees(
                    targetAngle(i, anchor) - this.slotAngleTo[i])) > ANIM_EPSILON
                    || Math.abs(targetOutward(i, anchor) - this.slotOutwardTo[i]) > ANIM_EPSILON
                    || Math.abs(targetScale(i, anchor) - this.slotScaleTo[i]) > ANIM_EPSILON;
        }
        if (slotsChanged) {
            sampleSlotMotion(nowNs);
            for (int i = 0; i < COUNT; i++) {
                // Keep each slot's angle unwrapped relative to where it is drawn right now. The
                // raw clock angles wrap from 360° to 0°; interpolating those raw numbers made a
                // switch across 12→1 spin a slot the long way round (visually teleporting).
                double from = this.slotAngleNow[i];
                double delta = normalizeSignedDegrees(targetAngle(i, anchor) - from);
                this.slotAngleFrom[i] = from;
                this.slotAngleTo[i] = from + delta;
                this.slotOutwardFrom[i] = this.slotOutwardNow[i];
                this.slotOutwardTo[i] = targetOutward(i, anchor);
                this.slotScaleFrom[i] = this.slotScaleNow[i];
                this.slotScaleTo[i] = targetScale(i, anchor);
            }
            this.slotAnimStartNs = nowNs;
        }
        sampleSlotMotion(nowNs);

        float targetAlpha = anchor >= 0 ? 1.0f : 0.0f;
        float targetHalf = anchor >= 0 ? SELECTION_RING_HALF_DEG : 15.0f;
        float targetExt = anchor >= 0 ? (float) selectionBonusRadius() : 0.0f;
        boolean ringChanged = Math.abs(targetAlpha - this.ringAlphaTo) > ANIM_EPSILON
                || Math.abs(targetHalf - this.ringHalfTo) > ANIM_EPSILON
                || Math.abs(targetExt - this.ringExtTo) > ANIM_EPSILON
                || (anchor >= 0 && Math.abs(normalizeSignedDegrees(baseAngle(anchor) - this.ringCenterTo))
                > ANIM_EPSILON);
        if (ringChanged) {
            sampleRingMotion(nowNs);
            this.ringAlphaFrom = this.ringAlphaNow;
            this.ringHalfFrom = this.ringHalfNow;
            this.ringExtFrom = this.ringExtNow;
            this.ringCenterFrom = this.ringCenterNow;
            this.ringAlphaTo = targetAlpha;
            this.ringHalfTo = targetHalf;
            this.ringExtTo = targetExt;
            if (anchor >= 0) {
                // Move the wedge the short way around the circle.
                this.ringCenterTo = this.ringCenterNow
                        + (float) normalizeSignedDegrees(baseAngle(anchor) - this.ringCenterNow);
            } else {
                // While fading out it stays where it was last selected.
                this.ringCenterTo = this.ringCenterNow;
            }
            this.ringAnimStartNs = nowNs;
        }
        sampleRingMotion(nowNs);
    }

    private void sampleSlotMotion(long nowNs) {
        float eased = easeOutCubic(progress(this.slotAnimStartNs, nowNs, SELECTION_ANIM_MS));
        for (int i = 0; i < COUNT; i++) {
            this.slotAngleNow[i] = this.slotAngleFrom[i]
                    + (this.slotAngleTo[i] - this.slotAngleFrom[i]) * eased;
            this.slotOutwardNow[i] = this.slotOutwardFrom[i]
                    + (this.slotOutwardTo[i] - this.slotOutwardFrom[i]) * eased;
            this.slotScaleNow[i] = this.slotScaleFrom[i]
                    + (this.slotScaleTo[i] - this.slotScaleFrom[i]) * eased;
        }
    }

    private void sampleRingMotion(long nowNs) {
        float eased = easeOutCubic(progress(this.ringAnimStartNs, nowNs, SELECTION_ANIM_MS));
        this.ringAlphaNow = this.ringAlphaFrom + (this.ringAlphaTo - this.ringAlphaFrom) * eased;
        this.ringHalfNow = this.ringHalfFrom + (this.ringHalfTo - this.ringHalfFrom) * eased;
        this.ringExtNow = this.ringExtFrom + (this.ringExtTo - this.ringExtFrom) * eased;
        this.ringCenterNow = this.ringCenterFrom + (this.ringCenterTo - this.ringCenterFrom) * eased;
    }

    private double[] animatedPosition(int i, double t, int slot) {
        double[] start = sidebarPosition(i, slot);
        double[] target = ringPosition(i);
        final double split = 2.0 / 3.0;
        if (t < split) {
            double p = ease(t / split);
            return new double[]{start[0] + (this.centerX - start[0]) * p,
                    start[1] + (this.centerY - start[1]) * p};
        }
        double p = ease((t - split) / (1 - split));
        return new double[]{this.centerX + (target[0] - this.centerX) * p,
                this.centerY + (target[1] - this.centerY) * p};
    }

    private boolean isSectorPresentation() {
        if (this.currentRadial == null) {
            return false;
        }
        RadialPresentation presentation = this.currentRadial.presentation();
        return presentation == RadialPresentation.SECTOR || presentation == RadialPresentation.GRAPHIC;
    }

    /** Width of one sector's text block, kept below the spacing of adjacent option centres. */
    private int sectorInfoWidth() {
        return Math.max(24, (int) Math.floor(2.0 * Math.PI * this.radiusNow / COUNT * 0.94));
    }

    private int sectorInfoMaxLines() {
        return Math.max(1, Math.round(this.slotPx * 2.0f / this.font.lineHeight));
    }

    private int deadZoneInfoWidth() {
        return Math.max(28, (int) Math.floor(cancelRadius() * 2.05));
    }

    private int deadZoneInfoMaxLines() {
        return Math.max(1, (int) Math.floor(cancelRadius() * 1.5f / this.font.lineHeight));
    }

    /**
     * Flow the semantic option lines (category first, function second), wrapping to the available
     * width and ellipsizing the last visible line only when the line budget is exhausted.
     */
    private List<String> wrappedInfoLines(RadialOption option, int maxWidth, int maxLines) {
        if (option == null) {
            return List.of();
        }
        return wrappedLines(option.labelLines(), maxWidth, maxLines);
    }

    /**
     * The dead-zone information belongs to the wheel's semantic type, not to the visual display
     * mode (SLOT/SECTOR/GRAPHIC) or the option's TEXT/GRAPHIC type. Mapping wheels show the
     * mapping function name, item wheels the item/slot description, function wheels their
     * function label; {@link RadialOption#label()} is the type-provided description for all three.
     */
    private List<Component> centerInfoParts(RadialOption option) {
        if (option == null || this.currentRadial == null) {
            return List.of();
        }
        RadialBindingKind kind = this.currentRadial.bindingType().kind();
        return switch (kind) {
            case ITEM, KEY_MAPPING, FUNCTION -> List.of(option.label());
        };
    }

    private List<String> wrappedCenterInfoLines(RadialOption option, int maxWidth, int maxLines) {
        if (option == null) {
            return List.of();
        }
        return wrappedLines(centerInfoParts(option), maxWidth, maxLines);
    }

    private List<String> wrappedLines(List<Component> parts, int maxWidth, int maxLines) {
        List<String> result = new ArrayList<>();
        if (parts == null || maxWidth <= 0 || maxLines <= 0) {
            return result;
        }
        for (Component part : parts) {
            String text = part == null ? "" : part.getString();
            if (text.isEmpty()) {
                result.add("");
                continue;
            }
            for (var wrapped : this.font.getSplitter().splitLines(part, maxWidth, Style.EMPTY)) {
                result.add(wrapped.getString());
            }
        }
        if (result.isEmpty()) {
            return result;
        }
        if (result.size() > maxLines) {
            List<String> clipped = new ArrayList<>(result.subList(0, maxLines));
            int last = clipped.size() - 1;
            clipped.set(last, ellipsize(clipped.get(last), maxWidth));
            return clipped;
        }
        return result;
    }

    private void drawInfoBlock(GuiGraphics graphics, List<String> lines,
                               double centerX, double centerY) {
        int lineHeight = this.font.lineHeight;
        double startY = centerY - lines.size() * lineHeight / 2.0;
        for (int line = 0; line < lines.size(); line++) {
            String text = lines.get(line);
            if (text.isEmpty()) {
                continue;
            }
            int x = (int) Math.round(centerX - this.font.width(text) / 2.0);
            int y = (int) Math.round(startY + line * lineHeight);
            graphics.drawString(this.font, text, x, y, 0xFFFFFFFF, true);
        }
    }

    /** Text-only per-sector info, drawn in the slot's local (110%-scaled) pose. */
    private void drawSectorOptionInfo(GuiGraphics graphics, RadialOption option) {
        List<String> lines = wrappedInfoLines(option, sectorInfoWidth(), sectorInfoMaxLines());
        drawInfoBlock(graphics, lines, 0.0, 0.0);
    }

    /**
     * Draw the image of a GRAPHIC option centered in a {@code size} × {@code size} box around the
     * current pose origin. A GRAPHIC option carries either a PNG texture (RadialOption.graphic)
     * or an item icon (RadialOption.itemSlot); both use this same GRAPHIC display. Returns false
     * when this is not a graphic with drawable content.
     */
    private boolean drawOptionGraphic(GuiGraphics graphics, RadialOption option, int size) {
        if (option.type() != RadialOptionType.GRAPHIC) {
            return false;
        }
        if (option.renderTexture(graphics, -size / 2, -size / 2, size, size)) {
            return true;
        }
        ItemStack icon = option.itemStack();
        if (icon != null && !icon.isEmpty()) {
            float scale = size / 16.0f;
            graphics.pose().pushPose();
            graphics.pose().scale(scale, scale, 1.0f);
            graphics.renderItem(icon, -8, -8);
            graphics.pose().popPose();
            return true;
        }
        return false;
    }

    /**
     * Draw a sector's content: a GRAPHIC option's image (PNG texture or item icon) centered in
     * the same info block that text options use (so both scale, wrap area and numbering match),
     * or the wrapped text lines of a TEXT/OTHER option.
     */
    private void drawSectorOptionDisplay(GuiGraphics graphics, RadialOption option, int index) {
        int size = Math.max(4, Math.min(sectorInfoWidth(), sectorInfoMaxLines() * this.font.lineHeight));
        if (drawOptionGraphic(graphics, option, size)) {
            this.graphicDraws[index]++;
            return;
        }
        drawSectorOptionInfo(graphics, option);
    }

    /** Put the number at the centre of the sector's inner edge (inside the ring). */
    private void drawSectorNumber(GuiGraphics graphics, int index, double[] pos, double scale) {
        String number = String.valueOf(index + 1);
        double[] center = sectorNumberCenter(index);
        double localX = (center[0] - Math.round(pos[0])) / scale;
        double localY = (center[1] - Math.round(pos[1])) / scale;
        float x = (float) (localX - this.font.width(number) / 2.0);
        float y = (float) (localY - this.font.lineHeight / 2.0);
        graphics.drawString(this.font, number, Math.round(x), Math.round(y), 0xCCFFFFFF, false);
    }

    private double[] sectorNumberCenter(int index) {
        double angle = Math.toRadians(this.currentAngle(index));
        double radius = cancelRadius() + this.font.lineHeight / 2.0 + 2.0;
        return new double[]{
                this.centerX + radius * Math.sin(angle),
                this.centerY - radius * Math.cos(angle)};
    }

    /**
     * The borderless wheel's remembered-selection marker: the outline of that option's 30° sector
     * on the wheel ring. Hidden whenever the animated selection wedge is visible.
     */
    private void drawSectorSelectionOutline(GuiGraphics graphics, int index) {
        double inner = cancelRadius();
        double outer = wheelOuterRadius();
        if (outer <= inner) {
            return;
        }
        double width = Math.min(1.0f, (outer - inner) / 2.0);
        if (width <= 0.0) {
            return;
        }
        double center = baseAngle(index);
        double half = 180.0 / COUNT;
        double start = center - half;
        double end = center + half;
        int white = 0xFFFFFFFF;
        VertexConsumer consumer = graphics.bufferSource().getBuffer(RenderType.gui());
        Matrix4f matrix = graphics.pose().last().pose();
        addAnnularSector(consumer, matrix, this.centerX, this.centerY,
                inner, inner + width, start, end, white);
        addAnnularSector(consumer, matrix, this.centerX, this.centerY,
                outer - width, outer, start, end, white);
        addRadialOutline(consumer, matrix, this.centerX, this.centerY, start,
                inner, outer, (float) width, white);
        addRadialOutline(consumer, matrix, this.centerX, this.centerY, end,
                inner, outer, (float) width, white);
        graphics.flush();
    }

    // --- rendering --------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (!this.revealed) {
            if (this.bindingSlot < 0 && !tapWindowOver()) {
                // Still inside the tap window (or a dev shortcut opened the picker): draw nothing at
                // all. The screen is already set, so the radial appears on the first frame after the
                // threshold, without waiting for a delayed setScreen call.
                return;
            }
            this.revealed = true;
            this.openedAt = System.currentTimeMillis();
        }
        if (this.devMouse != null) {
            mouseX = (int) Math.round(this.devMouse[0]);
            mouseY = (int) Math.round(this.devMouse[1]);
        }
        // Screen#render is what calls renderBackground. Calling it here (and then again through
        // super.render at the end) painted the dark overlay twice, the second time over the ring.
        super.render(graphics, mouseX, mouseY, partialTick);
        layout();
        long nowNs = animationNanos();
        updatePickerLayoutAnimation(nowNs);
        float p = animValue();
        if (this.closing && p <= 0.001f) {
            this.closing = false;
            this.bindingSlot = -1;
            this.bindingKind = null;
            this.mappingPages = List.of();
            this.mappingHoveredCard = -1;
            this.sessionBindings = null;
            this.animFrom = 0.0f;
            this.animTo = 0.0f;
        }

        int slot = this.slotPx;
        double cx = this.centerX;
        double cy = this.centerY;

        if (this.clearAllArmed
                && System.currentTimeMillis() - this.clearAllArmedAt > ClientConfig.clearAllTimeoutMs()) {
            this.clearAllArmed = false;
        }
        if (this.clearAllArmed && !BuiltInRadials.isItemSlots(this.currentRadial)
                && !BuiltInRadials.isKeyMappings(this.currentRadial)) {
            this.clearAllArmed = false;
        }

        this.lastMouseX = mouseX;
        this.lastMouseY = mouseY;
        if (!this.openingPointerKnown) {
            rememberOpeningPointer(mouseX, mouseY);
        }
        if (!this.pointerEngaged
                && (Math.abs(mouseX - this.openingMouseX) > KEEP_YIELD_PX
                || Math.abs(mouseY - this.openingMouseY) > KEEP_YIELD_PX)) {
            this.pointerEngaged = true;
        }

        // With the ring moved aside the slots stay clickable, so hovering keeps working. Until the
        // pointer actually moves, the slot remembered at opening stays selected and no wedge opens.
        this.hovered = this.pointerEngaged ? slotAt(mouseX, mouseY) : -1;
        releaseKeptIfMoved(mouseX, mouseY, this.hovered);

        int desiredRing = -1;
        if (this.hovered >= 0) {
            if (this.bindingSlot >= 0) {
                if (this.hovered == this.bindingSlot) {
                    desiredRing = this.bindingSlot;
                }
            } else if (this.keptSlot >= 0) {
                if (this.hovered == this.keptSlot) {
                    desiredRing = this.keptSlot;
                }
            } else {
                desiredRing = this.hovered;
            }
        }
        this.ringSlot = validOption(desiredRing);
        updateSelectedMotion(nowNs);

        // Only the wheel annulus is dimmed. The screen background stays fully transparent (see
        // renderBackground), and the white selection wedge is layered behind the slots.
        this.radialStyle = WheelStyleSettings.effective(this.minecraft.getResourceManager());
        drawWheelBackdrop(graphics);
        drawWheelPattern(graphics);
        drawSelectionRing(graphics);
        drawWheelOutline(graphics);
        drawSelectionOutline(graphics);

        // Same as the vanilla hotbar: blitSprite ignores sprite alpha unless blending is on.
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        SideBarTextures.Selection textures =
                WheelStyleSettings.sidebarTextures(this.minecraft.getResourceManager());
        if (p > 0.02f && this.bindingSlot >= 0) {
            if (this.bindingKind == RadialBindingKind.KEY_MAPPING) {
                renderKeyMappingBinding(graphics, mouseX, mouseY);
            } else {
                renderPicker(graphics, mouseX, mouseY);
            }
        }

        double animT = animationT();
        int highlight = this.bindingSlot >= 0
                ? this.bindingSlot
                : (this.keptSlot >= 0 ? this.keptSlot
                : (this.hovered >= 0 ? this.hovered : this.wheelSlot));
        if (highlight < 0 || this.currentRadial.option(highlight) == null) {
            highlight = -1;
        }
        this.lastHighlight = highlight;
        boolean sectorPresentation = this.isSectorPresentation();
        if (sectorPresentation && highlight >= 0 && this.ringAlphaNow <= 0.002f) {
            drawSectorSelectionOutline(graphics, highlight);
        }

        for (int i = 0; i < COUNT; i++) {
            double[] pos = animatedPosition(i, animT, slot);
            int left = -slot / 2;
            int top = -slot / 2;
            double scale = currentScale(i);
            graphics.pose().pushPose();
            graphics.pose().translate((float) Math.round(pos[0]), (float) Math.round(pos[1]), 0.0f);
            graphics.pose().scale((float) scale, (float) scale, 1.0f);

            RadialOption option = this.currentRadial.option(i);
            if (!sectorPresentation) {
                textures.drawRadialSlot(graphics, left, top, slot);
                if (i == highlight && option != null) {
                    textures.drawSelection(graphics, left, top, slot);
                }
            }
            if (option != null && sectorPresentation) {
                drawSectorOptionDisplay(graphics, option, i);
                drawSectorNumber(graphics, i, pos, scale);
            } else if (option != null) {
                option.render(graphics, slot, i == highlight, partialTick);
            }
            graphics.pose().popPose();
        }

        if (!sectorPresentation) {
            for (int i = 0; i < COUNT; i++) {
                if (this.currentRadial.option(i) == null) {
                    continue;
                }
                double[] pos = animatedPosition(i, animT, slot);
                double scale = currentScale(i);
                graphics.pose().pushPose();
                graphics.pose().translate((float) Math.round(pos[0]), (float) Math.round(pos[1]), 300.0f);
                graphics.pose().scale((float) scale, (float) scale, 1.0f);
                graphics.drawString(this.font, String.valueOf(i + 1), -slot / 2 + 2, -slot / 2 + 2,
                        0xCCFFFFFF, false);
                graphics.pose().popPose();
            }
        }

        if (this.bindingSlot < 0) {
            String keyName = ClientInputSettings.toggleKeyName();
            String center = null;
            int centerColor;
            if (this.clearAllArmed) {
                center = "再右键中心清空全部";
                centerColor = 0xFFFF5555;
            } else if (highlight >= 0) {
                RadialOption option = this.currentRadial.option(highlight);
                if (sectorPresentation && option != null) {
                    List<String> lines = wrappedCenterInfoLines(option, deadZoneInfoWidth(),
                            deadZoneInfoMaxLines());
                    float scale = (float) this.currentScale(highlight);
                    graphics.pose().pushPose();
                    graphics.pose().translate((float) cx, (float) cy, 0.0f);
                    graphics.pose().scale(scale, scale, 1.0f);
                    // The centre always shows the wheel-type description (e.g. a mapping
                    // function name), never a GRAPHIC option's picture preview or labelLines.
                    drawInfoBlock(graphics, lines, 0.0, 0.0);
                    graphics.pose().popPose();
                    centerColor = 0xFFFFFFFF;
                } else {
                    center = option == null ? "" : option.label().getString();
                    centerColor = 0xFFFFFFFF;
                }
            } else {
                center = "松开 " + keyName + " 应用";
                centerColor = 0xFFAAAAAA;
            }
            if (center != null) {
                graphics.drawString(this.font, center, (int) (cx - this.font.width(center) / 2.0),
                        (int) cy - 12, centerColor, true);
            }
            String hint;
            if (BuiltInRadials.isItemSlots(this.currentRadial)) {
                hint = "左键槽位进入绑定 · 滚轮中心循环选择 · 右键外侧清空全部";
            } else if (BuiltInRadials.isKeyMappings(this.currentRadial)) {
                hint = "左键槽位进入映射绑定 · 滚轮中心循环选择 · 右键外侧清空全部";
            } else if (this.currentRadial.editable()) {
                hint = "左键打开绑定界面 · 滚轮中心循环选择";
            } else {
                hint = "滚轮中心循环选择";
            }
            if (RadialLock.isLockable(this.currentRadial)) {
                hint += RadialLock.isLocked(this.currentRadial)
                        ? " · 中键中心解除锁定" : " · 中键中心锁定轮盘";
            }
            int hintY = sectorPresentation
                    ? this.height - MARGIN - this.font.lineHeight
                    : (int) cy + 6;
            graphics.drawString(this.font, hint, (int) (cx - this.font.width(hint) / 2.0),
                    hintY, 0xCCE0E0E0, true);
            drawRadialPageLabel(graphics, cy);
        }
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        if (this.bindingSlot < 0) {
            drawSettingsIcon(graphics, mouseX, mouseY);
        }
    }

    private void drawSettingsIcon(GuiGraphics graphics, int mouseX, int mouseY) {
        boolean hovered = mouseX >= MARGIN && mouseY >= MARGIN
                && mouseX < MARGIN + SETTINGS_ICON_SIZE && mouseY < MARGIN + SETTINGS_ICON_SIZE;
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        if (hovered) {
            graphics.fill(MARGIN - 1, MARGIN - 1, MARGIN + SETTINGS_ICON_SIZE + 1,
                    MARGIN + SETTINGS_ICON_SIZE + 1, 0x55FFFFFF);
        }
        graphics.blit(SETTINGS_ICON, MARGIN, MARGIN, 0.0f, 0.0f, SETTINGS_ICON_SIZE,
                SETTINGS_ICON_SIZE, SETTINGS_ICON_SIZE, SETTINGS_ICON_SIZE);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }

    /**
     * Resource-pack-styled wheel annulus from the dead zone to the normal outer edge. Nothing is
     * drawn outside it, so the GUI is transparent apart from the wheel itself.
     */
    private void drawWheelBackdrop(GuiGraphics graphics) {
        double inner = cancelRadius();
        double outer = wheelOuterRadius();
        if (outer <= inner) {
            return;
        }
        VertexConsumer consumer = graphics.bufferSource().getBuffer(RenderType.gui());
        Matrix4f matrix = graphics.pose().last().pose();
        int fill = this.radialStyle.wheel().fillArgb();
        int alpha = fill >>> 24;
        if (alpha <= 0) {
            return;
        }
        if (this.ringAlphaNow <= 0.002f) {
            addAnnularSector(consumer, matrix, this.centerX, this.centerY,
                    inner, outer, 0.0, 360.0, fill);
        } else {
            // The selection ring must not sit on top of the wheel's base fill. Cut the current
            // (animated) wedge out of the annulus. While the wedge opens/closes, its share of the
            // wheel fill fades in the opposite direction to the selection underlay, so closing
            // does not make the wheel fill suddenly pop back.
            double start = this.ringCenterNow - this.ringHalfNow;
            double end = this.ringCenterNow + this.ringHalfNow;
            addAnnularSector(consumer, matrix, this.centerX, this.centerY,
                    inner, outer, end, start + 360.0, fill);
            int fadedAlpha = Math.round(alpha * (1.0f - this.ringAlphaNow));
            if (fadedAlpha > 0) {
                addAnnularSector(consumer, matrix, this.centerX, this.centerY,
                        inner, outer, start, end, (fadedAlpha << 24) | (fill & 0xFFFFFF));
            }
        }
        graphics.flush();
    }

    /** The selected wedge, animated in width, reach, centre and opacity. */
    private void drawSelectionRing(GuiGraphics graphics) {
        if (this.ringAlphaNow <= 0.002f) {
            return;
        }
        int base = this.radialStyle.selection().fillArgb();
        int alpha = Math.round((base >>> 24) * this.ringAlphaNow);
        if (alpha <= 0) {
            return;
        }
        double inner = cancelRadius();
        double outer = wheelOuterRadius() + this.ringExtNow;
        if (outer <= inner) {
            return;
        }
        int color = (alpha << 24) | (base & 0x00FFFFFF);
        VertexConsumer consumer = graphics.bufferSource().getBuffer(RenderType.gui());
        addAnnularSector(consumer, graphics.pose().last().pose(), this.centerX, this.centerY,
                inner, outer, this.ringCenterNow - this.ringHalfNow,
                this.ringCenterNow + this.ringHalfNow, color);
        graphics.flush();
    }

    /** Centred page/group caption, shown only when the registered API has something to switch to. */
    private void drawRadialPageLabel(GuiGraphics graphics, double cy) {
        int pages = this.currentRadial.group().radials().size();
        int groups = this.radialGroups.size();
        if (pages <= 1 && groups <= 1) {
            return;
        }
        StringBuilder text = new StringBuilder();
        if (groups > 1) {
            text.append("组 ").append(this.radialGroupIndex + 1).append('/').append(groups)
                    .append(" · ").append(this.currentRadial.group().title().getString())
                    .append(" · ");
        }
        text.append(this.currentRadial.title().getString());
        if (pages > 1) {
            text.append(' ').append(this.radialPageIndex + 1).append('/').append(pages);
            text.append(" · 1/3 左右换页");
        }
        if (groups > 1) {
            text.append(" · 2/4 上下换组");
        }
        String label = text.toString();
        int maxWidth = Math.max(1, this.width - 8);
        float scale = Math.min(1.0f, maxWidth / (float) Math.max(1, this.font.width(label)));
        int y = Math.max(2, Math.round((float) (cy - wheelOuterRadius())) - 13);
        graphics.pose().pushPose();
        graphics.pose().translate(this.width / 2.0f, y, 300.0f);
        graphics.pose().scale(scale, scale, 1.0f);
        graphics.drawString(this.font, label, Math.round(-this.font.width(label) / 2.0f), 0,
                0xFFE6E6E6, true);
        graphics.pose().popPose();
    }

    /** Tessellates an annular sector as quads; 0° is up and angles grow clockwise. */
    private static void addAnnularSector(VertexConsumer consumer, Matrix4f matrix,
                                         double centerX, double centerY, double inner, double outer,
                                         double startDeg, double endDeg, int argb) {
        double span = endDeg - startDeg;
        int segments = Math.max(2, (int) Math.ceil(Math.abs(span) / (span > 180.0 ? 3.0 : 2.5)));
        for (int step = 0; step < segments; step++) {
            double a0 = Math.toRadians(startDeg + span * step / segments);
            double a1 = Math.toRadians(startDeg + span * (step + 1) / segments);
            float s0 = (float) Math.sin(a0);
            float c0 = (float) Math.cos(a0);
            float s1 = (float) Math.sin(a1);
            float c1 = (float) Math.cos(a1);

            float ix0 = (float) centerX + (float) inner * s0;
            float iy0 = (float) centerY - (float) inner * c0;
            float ox0 = (float) centerX + (float) outer * s0;
            float oy0 = (float) centerY - (float) outer * c0;
            float ix1 = (float) centerX + (float) inner * s1;
            float iy1 = (float) centerY - (float) inner * c1;
            float ox1 = (float) centerX + (float) outer * s1;
            float oy1 = (float) centerY - (float) outer * c1;

            // RenderType.gui() is a QUADS buffer: each annular step is one quad.
            consumer.addVertex(matrix, ix0, iy0, 0.0f).setColor(argb);
            consumer.addVertex(matrix, ix1, iy1, 0.0f).setColor(argb);
            consumer.addVertex(matrix, ox1, oy1, 0.0f).setColor(argb);
            consumer.addVertex(matrix, ox0, oy0, 0.0f).setColor(argb);
        }
    }

    /** A decorative image sampled as one full sheet over the wheel's outer bounding square. */
    private void drawWheelPattern(GuiGraphics graphics) {
        RadialStyle.Pattern pattern = this.radialStyle.pattern();
        if (!pattern.enabled() || pattern.opacity() <= 0.002f) {
            return;
        }
        double inner = cancelRadius();
        double outer = wheelOuterRadius();
        if (outer <= inner) {
            return;
        }
        int alpha = Math.round(pattern.opacity() * 255.0f);
        if (alpha <= 0) {
            return;
        }
        com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(0, pattern.texture());
        com.mojang.blaze3d.systems.RenderSystem.setShader(
                net.minecraft.client.renderer.GameRenderer::getPositionTexColorShader);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        com.mojang.blaze3d.vertex.BufferBuilder buffer = com.mojang.blaze3d.vertex.Tesselator.getInstance()
                .begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS,
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR);
        addTexturedAnnularSector(buffer, graphics.pose().last().pose(), this.centerX, this.centerY,
                inner, outer, 0.0, 360.0, outer, (alpha << 24) | 0xFFFFFF);
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(buffer.buildOrThrow());
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }

    private static void addTexturedAnnularSector(VertexConsumer consumer, Matrix4f matrix,
                                                  double centerX, double centerY,
                                                  double inner, double outer,
                                                  double startDeg, double endDeg,
                                                  double uvExtent, int argb) {
        double span = endDeg - startDeg;
        int segments = Math.max(2, (int) Math.ceil(Math.abs(span) / (span > 180.0 ? 3.0 : 2.5)));
        for (int step = 0; step < segments; step++) {
            double a0 = Math.toRadians(startDeg + span * step / segments);
            double a1 = Math.toRadians(startDeg + span * (step + 1) / segments);
            float s0 = (float) Math.sin(a0);
            float c0 = (float) Math.cos(a0);
            float s1 = (float) Math.sin(a1);
            float c1 = (float) Math.cos(a1);
            float ix0 = (float) (centerX + inner * s0);
            float iy0 = (float) (centerY - inner * c0);
            float ox0 = (float) (centerX + outer * s0);
            float oy0 = (float) (centerY - outer * c0);
            float ix1 = (float) (centerX + inner * s1);
            float iy1 = (float) (centerY - inner * c1);
            float ox1 = (float) (centerX + outer * s1);
            float oy1 = (float) (centerY - outer * c1);
            addTexturedVertex(consumer, matrix, ix0, iy0, centerX, centerY, uvExtent, argb);
            addTexturedVertex(consumer, matrix, ix1, iy1, centerX, centerY, uvExtent, argb);
            addTexturedVertex(consumer, matrix, ox1, oy1, centerX, centerY, uvExtent, argb);
            addTexturedVertex(consumer, matrix, ox0, oy0, centerX, centerY, uvExtent, argb);
        }
    }

    private static void addTexturedVertex(VertexConsumer consumer, Matrix4f matrix,
                                          float x, float y, double centerX, double centerY,
                                          double uvExtent, int argb) {
        float u = (float) ((x - centerX + uvExtent) / (2.0 * uvExtent));
        float v = (float) ((y - centerY + uvExtent) / (2.0 * uvExtent));
        consumer.addVertex(matrix, x, y, 0.0f).setUv(
                Mth.clamp(u, 0.0f, 1.0f), Mth.clamp(v, 0.0f, 1.0f)).setColor(argb);
    }

    /** Outline both circular boundaries of the wheel, inside the configured opacity/width. */
    private void drawWheelOutline(GuiGraphics graphics) {
        RadialStyle.Layer layer = this.radialStyle.wheel();
        if (!layer.outline() || layer.outlineWidth() <= 0.0f) {
            return;
        }
        int argb = layer.outlineArgb(1.0f);
        if ((argb >>> 24) <= 0) {
            return;
        }
        double inner = cancelRadius();
        double outer = wheelOuterRadius();
        double width = Math.min(layer.outlineWidth(), (outer - inner) / 2.0);
        if (width <= 0.0) {
            return;
        }
        VertexConsumer consumer = graphics.bufferSource().getBuffer(RenderType.gui());
        Matrix4f matrix = graphics.pose().last().pose();
        addAnnularSector(consumer, matrix, this.centerX, this.centerY,
                inner, inner + width, 0.0, 360.0, argb);
        addAnnularSector(consumer, matrix, this.centerX, this.centerY,
                outer - width, outer, 0.0, 360.0, argb);
        graphics.flush();
    }

    /** Outline the selected wedge's two arcs and two radial sides. */
    private void drawSelectionOutline(GuiGraphics graphics) {
        RadialStyle.Layer layer = this.radialStyle.selection();
        if (!layer.outline() || layer.outlineWidth() <= 0.0f || this.ringAlphaNow <= 0.002f) {
            return;
        }
        int argb = layer.outlineArgb(this.ringAlphaNow);
        if ((argb >>> 24) <= 0) {
            return;
        }
        double inner = cancelRadius();
        double outer = wheelOuterRadius() + this.ringExtNow;
        double width = Math.min(layer.outlineWidth(), (outer - inner) / 2.0);
        if (width <= 0.0) {
            return;
        }
        double start = this.ringCenterNow - this.ringHalfNow;
        double end = this.ringCenterNow + this.ringHalfNow;
        VertexConsumer consumer = graphics.bufferSource().getBuffer(RenderType.gui());
        Matrix4f matrix = graphics.pose().last().pose();
        addAnnularSector(consumer, matrix, this.centerX, this.centerY,
                inner, inner + width, start, end, argb);
        addAnnularSector(consumer, matrix, this.centerX, this.centerY,
                outer - width, outer, start, end, argb);
        addRadialOutline(consumer, matrix, this.centerX, this.centerY, start,
                inner, outer, (float) width, argb);
        addRadialOutline(consumer, matrix, this.centerX, this.centerY, end,
                inner, outer, (float) width, argb);
        graphics.flush();
    }

    private static void addRadialOutline(VertexConsumer consumer, Matrix4f matrix,
                                         double centerX, double centerY, double angleDeg,
                                         double inner, double outer, float width, int argb) {
        double radians = Math.toRadians(angleDeg);
        double dx = Math.sin(radians);
        double dy = -Math.cos(radians);
        double tx = Math.cos(radians);
        double ty = Math.sin(radians);
        float half = width / 2.0f;
        float ix = (float) (centerX + dx * inner);
        float iy = (float) (centerY + dy * inner);
        float ox = (float) (centerX + dx * outer);
        float oy = (float) (centerY + dy * outer);
        consumer.addVertex(matrix, (float) (ix - tx * half), (float) (iy - ty * half), 0.0f)
                .setColor(argb);
        consumer.addVertex(matrix, (float) (ix + tx * half), (float) (iy + ty * half), 0.0f)
                .setColor(argb);
        consumer.addVertex(matrix, (float) (ox + tx * half), (float) (oy + ty * half), 0.0f)
                .setColor(argb);
        consumer.addVertex(matrix, (float) (ox - tx * half), (float) (oy - ty * half), 0.0f)
                .setColor(argb);
    }

    /** The key-mapping chooser: a category grid filling the area right of the left-pinned wheel. */
    private void renderKeyMappingBinding(GuiGraphics graphics, int mouseX, int mouseY) {
        String current = KeyMappingBindings.labelAt(this.bindingSlot).getString();
        String title = "正在绑定 " + (this.bindingSlot + 1) + " 号映射 · " + current + " →";
        int areaCenter = (this.mappingAreaLeft + this.mappingAreaRight) / 2;
        graphics.drawString(this.font, title, areaCenter - this.font.width(title) / 2, MARGIN,
                0xFFFFE08A, false);

        if (this.mappingPages.isEmpty()) {
            return;
        }
        List<MappingPage> visible = visibleMappingPages();
        int hovered = -1;
        int index = 0;
        for (MappingPage page : visible) {
            for (MappingCard card : page.cards) {
                if (insideRect(mouseX, mouseY, card.x(), card.y(), card.width(), card.height())) {
                    hovered = index;
                }
                index++;
            }
        }
        if (hovered != this.mappingHoveredCard) {
            this.mappingHoveredCard = hovered;
            this.mappingHoverStartNs = animationNanos();
        }

        // One white rule between every two visible page columns.
        for (int page = 0; page + 1 < visible.size(); page++) {
            int separatorX = visible.get(page).x + visible.get(page).width
                    + MAPPING_PAGE_GAP / 2;
            graphics.fill(separatorX, this.mappingAreaTop, separatorX + 1, this.mappingAreaBottom,
                    0xFFFFFFFF);
        }

        index = 0;
        for (MappingPage page : visible) {
            for (MappingHeader header : page.headers) {
                drawMappingHeader(graphics, header);
            }
            for (MappingCard card : page.cards) {
                drawMappingCard(graphics, card, index == hovered);
                index++;
            }
        }
        drawMappingPager(graphics, mouseX, mouseY);
        if (visibleMappingCards().isEmpty()) {
            String empty = "当前环境没有可用按键功能";
            graphics.drawString(this.font, empty, areaCenter - this.font.width(empty) / 2,
                    (this.mappingAreaTop + this.mappingAreaBottom) / 2, 0xFFCCCCCC, false);
        }
    }

    private void drawMappingHeader(GuiGraphics graphics, MappingHeader header) {
        for (int line = 0; line < header.lines().size(); line++) {
            Component styled = styledMappingHeaderLine(header.lines().get(line));
            graphics.drawString(this.font, styled, header.x() + 1,
                    header.y() + line * this.font.lineHeight, 0xFFFFFFFF, false);
        }
    }

    private Component styledMappingHeaderLine(String line) {
        return Component.literal(line)
                .withStyle(ChatFormatting.BOLD, ChatFormatting.UNDERLINE)
                .withStyle(style -> style.withColor(0xFFFFFFFF));
    }

    private void drawMappingCard(GuiGraphics graphics, MappingCard card, boolean hovered) {
        int x = card.x();
        int y = card.y();
        int width = card.width();
        int height = card.height();
        if (hovered) {
            graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, MAPPING_HOVER);
        }
        // Exactly one GUI pixel of gray border on every side.
        graphics.fill(x, y, x + width, y + 1, MAPPING_BORDER);
        graphics.fill(x, y + height - 1, x + width, y + height, MAPPING_BORDER);
        graphics.fill(x, y + 1, x + 1, y + height - 1, MAPPING_BORDER);
        graphics.fill(x + width - 1, y + 1, x + width, y + height - 1, MAPPING_BORDER);

        int innerLeft = x + 3;
        int innerRight = x + width - 3;
        if (innerRight <= innerLeft || height <= 2) {
            return;
        }
        String name = Component.translatable(card.mapping().getName()).getString();
        int maxWidth = innerRight - innerLeft;
        int innerTop = y + 1;
        int innerHeight = height - 2;
        float textScale = Math.min(1.0f, innerHeight / (float) this.font.lineHeight);
        int textY = Math.round((innerHeight - this.font.lineHeight * textScale) / 2.0f);
        graphics.enableScissor(innerLeft, innerTop, innerRight, y + height - 1);
        int textWidth = this.font.width(name);
        int textX = 0;
        if (textWidth <= maxWidth) {
            // Drawn in the card-local pose below.
        } else if (hovered) {
            double overflow = textWidth - maxWidth;
            double offset = mappingScrollOffset(overflow,
                    animationNanos() - this.mappingHoverStartNs);
            textX = -(int) Math.round(offset / textScale);
        } else {
            name = ellipsize(name, maxWidth);
        }
        graphics.pose().pushPose();
        graphics.pose().translate(innerLeft, innerTop, 0.0f);
        graphics.pose().scale(textScale, textScale, 1.0f);
        graphics.drawString(this.font, name, textX, textY, 0xFFFFFFFF, false);
        graphics.pose().popPose();
        graphics.disableScissor();
    }

    private String ellipsize(String text, int maxWidth) {
        if (maxWidth <= 0) {
            return "";
        }
        String dots = "...";
        int dotsWidth = this.font.width(dots);
        if (maxWidth <= dotsWidth) {
            return this.font.plainSubstrByWidth(text, maxWidth);
        }
        return this.font.plainSubstrByWidth(text, maxWidth - dotsWidth) + dots;
    }

    /** Bounce-scroll: pause at the left edge, travel right, pause, travel back. */
    private static double mappingScrollOffset(double overflow, long elapsedNs) {
        if (overflow <= 0.0) {
            return 0.0;
        }
        double pause = MAPPING_SCROLL_PAUSE_NS / 1.0e9;
        double travel = overflow / MAPPING_SCROLL_SPEED;
        double cycle = 2.0 * (pause + travel);
        double t = (Math.max(0L, elapsedNs) / 1.0e9) % cycle;
        if (t < pause) {
            return 0.0;
        }
        if (t < pause + travel) {
            return overflow * (t - pause) / travel;
        }
        if (t < 2.0 * pause + travel) {
            return overflow;
        }
        return overflow * (1.0 - (t - 2.0 * pause - travel) / travel);
    }

    private void drawMappingPager(GuiGraphics graphics, int mouseX, int mouseY) {
        String label = this.mappingPagerLabel();
        int center = (this.mappingAreaLeft + this.mappingAreaRight) / 2;
        int y = this.height - MARGIN - 8;
        int labelX = center - this.font.width(label) / 2;
        graphics.drawString(this.font, label, labelX, y, 0xFFE6E6E6, true);
        if (this.mappingScreenCount() <= 1) {
            return;
        }
        int[] prev = mappingArrowRect(false);
        int[] next = mappingArrowRect(true);
        boolean overPrev = insideRect(mouseX, mouseY, prev[0], prev[1], prev[2], prev[3]);
        boolean overNext = insideRect(mouseX, mouseY, next[0], next[1], next[2], next[3]);
        if (overPrev) {
            graphics.fill(prev[0], prev[1], prev[0] + prev[2], prev[1] + prev[3], HOVER_TINT);
        }
        if (overNext) {
            graphics.fill(next[0], next[1], next[0] + next[2], next[1] + next[3], HOVER_TINT);
        }
        graphics.drawString(this.font, "<", prev[0] + 3, y, 0xFFFFFFFF, true);
        graphics.drawString(this.font, ">", next[0] + 3, y, 0xFFFFFFFF, true);
    }

    /** Hit box of one pager arrow, or null when the mapping grid has only one page. */
    private int[] mappingArrowRect(boolean next) {
        if (this.mappingScreenCount() <= 1) {
            return null;
        }
        String label = this.mappingPagerLabel();
        int center = (this.mappingAreaLeft + this.mappingAreaRight) / 2;
        int labelX = center - this.font.width(label) / 2;
        int x = next ? labelX + this.font.width(label) + 7 : labelX - 16;
        return new int[]{x, this.height - MARGIN - 9, 10, 10};
    }

    private String mappingPagerLabel() {
        int total = Math.max(1, this.mappingPages.size());
        int perScreen = Math.max(1, this.mappingPagesPerScreen);
        int first = this.mappingPage * perScreen + 1;
        int last = Math.min(total, (this.mappingPage + 1) * perScreen);
        return "屏 " + (this.mappingPage + 1) + "/" + this.mappingScreenCount()
                + " · 页 " + first + "-" + last + "/" + total;
    }

    private static boolean insideRect(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    private void renderPicker(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = this.pickerX;
        int width = ItemPicker.width();

        String title = "正在绑定 " + (this.bindingSlot + 1) + " 号槽 · " + bindingName() + " →";
        graphics.drawString(this.font, title, x + (width - this.font.width(title)) / 2, MARGIN,
                0xFFFFE08A, false);

        int inventoryY = Math.round(this.pickerInventoryTopNow);
        int bookmarkY = Math.round(this.pickerBookmarkTopNow);
        int dashedNow = Math.round(this.pickerDashedNow);
        int outerDashedNow = Math.round(this.pickerOuterDashedNow);
        if (ItemPicker.hasBookmarks()) {
            int bookmarkRows = ItemPicker.bookmarkRows();
            if (this.pickerLayoutAnimating) {
                float eased = easeOutCubic(progress(this.pickerLayoutAnimStartNs,
                        animationNanos(), PICKER_LAYOUT_ANIM_MS));
                float oldAlpha = 1.0f - eased;
                if (oldAlpha > 0.01f) {
                    drawBookmarkBackdrop(graphics, x, bookmarkY, this.pickerOldBookmarkRows, oldAlpha);
                    drawBookmarkLayer(graphics, x, bookmarkY, this.pickerOldBookmarkCells,
                            mouseX, mouseY, oldAlpha);
                    drawBookmarkLabel(graphics, bookmarkY, this.pickerOldPageLabel, oldAlpha);
                }
                if (eased > 0.01f) {
                    drawBookmarkBackdrop(graphics, x, bookmarkY, bookmarkRows, eased);
                    drawBookmarkLayer(graphics, x, bookmarkY, ItemPicker.bookmarkCells(),
                            mouseX, mouseY, eased);
                    drawBookmarkLabel(graphics, bookmarkY, "JEI 收藏 " + ItemPicker.pageLabel(), eased);
                }
                setPickerAlpha(graphics, 1.0f);
            } else {
                drawBookmarkBackdrop(graphics, x, bookmarkY, bookmarkRows, 1.0f);
                drawBookmarkLayer(graphics, x, bookmarkY, ItemPicker.bookmarkCells(),
                        mouseX, mouseY, 1.0f);
                drawBookmarkLabel(graphics, bookmarkY, "JEI 收藏 " + ItemPicker.pageLabel(), 1.0f);
            }
            drawSeparator(graphics, x, dashedNow, width);
            if (outerDashedNow >= 0) {
                drawSeparator(graphics, x, outerDashedNow, width);
            }
            drawPageArrows(graphics, mouseX, mouseY);
        }

        // The inventory's actual clickable grid (all 36 cells, including empty ones) is dimmed;
        // its caption stays outside the backdrop just like the JEI caption.
        graphics.fill(x, inventoryY, x + width, inventoryY + 4 * ItemPicker.CELL, PICKER_BACKDROP_TINT);
        String inventoryLabel = "物品栏";
        graphics.drawString(this.font, inventoryLabel, pickerCenteredTextX(inventoryLabel),
                inventoryY - 10, 0xFFBBBBBB, false);
        var cells = ItemPicker.inventoryCells();
        for (int i = 0; i < cells.size(); i++) {
            int cellX = x + (i % ItemPicker.COLUMNS) * ItemPicker.CELL;
            int cellY = inventoryY + (i / ItemPicker.COLUMNS) * ItemPicker.CELL;
            drawCell(graphics, cellX, cellY, cells.get(i), mouseX, mouseY);
        }
    }

    private void drawBookmarkBackdrop(GuiGraphics graphics, int x, int top, int rows, float alpha) {
        if (rows <= 0 || alpha <= 0.01f) {
            return;
        }
        int a = Math.round((PICKER_BACKDROP_TINT >>> 24) * Mth.clamp(alpha, 0.0f, 1.0f));
        if (a <= 0) {
            return;
        }
        graphics.fill(x, top, x + ItemPicker.width(), top + rows * ItemPicker.CELL, a << 24);
    }

    private void drawBookmarkLayer(GuiGraphics graphics, int x, int top, List<ItemStack> cells,
                                   int mouseX, int mouseY, float alpha) {
        setPickerAlpha(graphics, alpha);
        for (int i = 0; i < cells.size(); i++) {
            int cellX = x + (i % ItemPicker.COLUMNS) * ItemPicker.CELL;
            int cellY = top + (i / ItemPicker.COLUMNS) * ItemPicker.CELL;
            drawCell(graphics, cellX, cellY, cells.get(i), mouseX, mouseY);
        }
    }

    private void drawBookmarkLabel(GuiGraphics graphics, int top, String text, float alpha) {
        setPickerAlpha(graphics, alpha);
        graphics.drawString(this.font, text, pickerCenteredTextX(text), top - 10,
                0xFFBBBBBB, false);
        setPickerAlpha(graphics, 1.0f);
    }

    /** Section captions are centred over the shared 162px grid. */
    private int pickerCenteredTextX(String text) {
        return this.pickerX + (ItemPicker.width() - this.font.width(text)) / 2;
    }

    private static void setPickerAlpha(GuiGraphics graphics, float alpha) {
        graphics.setColor(1.0f, 1.0f, 1.0f, Mth.clamp(alpha, 0.0f, 1.0f));
    }

    /** The grid backdrop is already drawn; only the hovered cell gets the white highlight. */
    private void drawCell(GuiGraphics graphics, int cellX, int cellY, ItemStack stack, int mouseX, int mouseY) {
        boolean here = mouseX >= cellX && mouseX < cellX + 18 && mouseY >= cellY && mouseY < cellY + 18;
        if (here) {
            graphics.fill(cellX, cellY, cellX + 18, cellY + 18, HOVER_TINT);
        }
        if (!stack.isEmpty()) {
            graphics.renderItem(stack, cellX + 1, cellY + 1);
        }
    }

    private void drawSeparator(GuiGraphics graphics, int x, int y, int width) {
        for (int dx = 0; dx < width; dx += 4) {
            graphics.fill(x + dx, y, x + dx + 2, y + 1, 0x88FFFFFF);
        }
    }

    /** The page controls sit on the left and right edges of the JEI caption bar. */
    private int arrowPrevX() {
        return this.pickerX;
    }

    private int arrowNextX() {
        return this.pickerX + ItemPicker.width() - 10;
    }

    private int arrowY() {
        return Math.round(this.pickerBookmarkTopNow) - 11;
    }

    private void drawPageArrows(GuiGraphics graphics, int mouseX, int mouseY) {
        int y = arrowY();
        boolean overPrev = mouseX >= arrowPrevX() && mouseX < arrowPrevX() + 10
                && mouseY >= y && mouseY < y + 10;
        boolean overNext = mouseX >= arrowNextX() && mouseX < arrowNextX() + 10
                && mouseY >= y && mouseY < y + 10;
        if (overPrev) {
            graphics.fill(arrowPrevX(), y, arrowPrevX() + 10, y + 10, HOVER_TINT);
        }
        if (overNext) {
            graphics.fill(arrowNextX(), y, arrowNextX() + 10, y + 10, HOVER_TINT);
        }
        graphics.drawString(this.font, "<", arrowPrevX() + 3, y + 1, 0xFFFFFFFF, false);
        graphics.drawString(this.font, ">", arrowNextX() + 3, y + 1, 0xFFFFFFFF, false);
    }

    private String bindingName() {
        ItemStack reference = ClientState.bindings().get(this.bindingSlot);
        return reference.isEmpty() ? "空" : reference.getHoverName().getString();
    }

    /** Dev-only: opens the chooser without a real click. */
    public void devStartBinding(int slot) {
        startBinding(slot);
    }

    public int devPickerPage() {
        return ItemPicker.page();
    }

    void devSetHovered(int index) {
        this.hovered = index;
    }

    public int devWheelSlot() {
        return this.wheelSlot;
    }

    /** Dev-only: which slot the last frame highlighted. */
    public int devHighlight() {
        return this.lastHighlight;
    }

    /** Dev-only: the slot locked by the chooser, or -1 when it is closed. */
    public int devBindingSlot() {
        return this.bindingSlot;
    }

    /** Dev-only: the slot kept as the selection after the chooser closed, or -1. */
    public int devKeptSlot() {
        return this.keptSlot;
    }

    /** Dev-only: the selection remembered when the radial opened, or -1. */
    public int devOpenedSlot() {
        return this.openedSlot;
    }

    /** Dev-only: anchor of the currently open 41° selection wedge, or -1 when none is open. */
    public int devRingSlot() {
        return this.ringSlot;
    }

    public float devRingAlpha() {
        return this.ringAlphaNow;
    }

    public float devRingHalfDegrees() {
        return this.ringHalfNow;
    }

    public float devRingExtension() {
        return this.ringExtNow;
    }

    public float devRingCenterDegrees() {
        double normalized = this.ringCenterNow % 360.0;
        if (normalized < 0.0) {
            normalized += 360.0;
        }
        return (float) normalized;
    }

    public double devWheelRadius() {
        layout();
        return this.radiusNow;
    }

    public double devWheelOuterRadius() {
        layout();
        return wheelOuterRadius();
    }

    public double devDeadZoneRadius() {
        return cancelRadius();
    }

    public int devSlotPx() {
        layout();
        return this.slotPx;
    }

    public double devScale(int slot) {
        return currentScale(slot);
    }

    /** Dev-only: the angle a slot is actually drawn at right now, normalised to [0, 360). */
    public double devAngle(int slot) {
        double angle = currentAngle(slot) % 360.0;
        return angle < 0.0 ? angle + 360.0 : angle;
    }

    public double devOutward(int slot) {
        return currentOutward(slot);
    }

    public double devTargetAngle(int slot) {
        return targetAngle(slot, this.ringSlot);
    }

    public double devTargetOutward(int slot) {
        layout();
        return targetOutward(slot, this.ringSlot);
    }

    public double devTargetScale(int slot) {
        return targetScale(slot, this.ringSlot);
    }

    public static float devSelectionRingDegrees() {
        return SELECTION_RING_DEG;
    }

    public static float devSelectionAnimMs() {
        return SELECTION_ANIM_MS;
    }

    public static float devSelectionSlotScale() {
        return SELECTION_SLOT_SCALE;
    }

    public static float devSelectionRadiusBonus() {
        return SELECTION_RADIUS_BONUS;
    }

    public static float devOtherSectorDegrees() {
        return OTHER_SECTOR_DEG;
    }

    /** Dev-only: freeze or release the 50 ms motion clock (nanoseconds, null = system clock). */
    public void devSetClockNanos(Long nanos) {
        this.devClockNanos = nanos;
    }

    /**
     * Dev-only: pretend the radial opened with a stationary pointer at this position. Used to
     * verify that the remembered opening selection is not replaced by whatever is under the cursor.
     */
    public void devPinOpeningPointer(double x, double y) {
        this.devMouse = new double[]{x, y};
        this.openingPointerKnown = true;
        this.openingMouseX = x;
        this.openingMouseY = y;
        this.pointerEngaged = false;
        if (this.keptSlot >= 0) {
            this.keptMouseX = x;
            this.keptMouseY = y;
        }
    }

    /** Dev-only: where a ring slot will sit at the current target layout, in GUI coordinates. */
    public double[] devSlotCenter(int slot) {
        layout();
        return targetRingPosition(slot);
    }

    /** Dev-only: where a ring slot is drawn at the instant this method is called (no gather). */
    public double[] devSlotVisualCenter(int slot) {
        layout();
        return ringPosition(slot);
    }

    /** Dev-only: centre of a picker cell (the original click path then decides what it means). */
    public double[] devPickerCellCenter(int index, boolean bookmark) {
        layout();
        int top = bookmark ? this.bookmarkTop : this.inventoryTop;
        return new double[]{
                this.pickerX + (index % ItemPicker.COLUMNS) * ItemPicker.CELL + ItemPicker.CELL / 2.0,
                top + (index / ItemPicker.COLUMNS) * ItemPicker.CELL + ItemPicker.CELL / 2.0};
    }

    /** Dev-only: reads the cursor from this position instead of the window while set. */
    public void devSetMouse(double x, double y) {
        this.devMouse = new double[]{x, y};
    }

    /** Dev-only: which ring slot a position falls on with the current layout (-1 = none). */
    public int devHoveredAt(double x, double y) {
        layout();
        return slotAt(x, y);
    }

    /** Dev-only: whether the chooser's inventory currently hugs the top edge. */
    public boolean devInventoryOnTop() {
        return this.pickerInventoryTop;
    }

    /** Dev-only: top edge of the chooser's inventory grid with the current layout. */
    public int devInventoryTopY() {
        layout();
        return this.inventoryTop;
    }

    public boolean devPickerSwapped() {
        return this.pickerSwapped;
    }

    public int devBookmarkTopY() {
        layout();
        return this.bookmarkTop;
    }

    public int devDashedY() {
        layout();
        return this.dashedY;
    }

    public int devOuterDashedY() {
        layout();
        return this.outerDashedY;
    }

    /** Dev-only: left edge of the picker grid column. */
    public int devPickerX() {
        layout();
        return this.pickerX;
    }

    public int devPreviousArrowX() {
        layout();
        return arrowPrevX();
    }

    public int devNextArrowX() {
        layout();
        return arrowNextX();
    }

    public int devArrowY() {
        layout();
        return arrowY();
    }

    public int devBookmarkCaptionX() {
        layout();
        return pickerCenteredTextX("JEI 收藏 " + ItemPicker.pageLabel());
    }

    public int devInventoryCaptionX() {
        layout();
        return pickerCenteredTextX("物品栏");
    }

    public int devAnchorY() {
        return this.anchorY;
    }

    public float devInventoryVisualTopY() {
        layout();
        updatePickerLayoutAnimation(animationNanos());
        return this.pickerInventoryTopNow;
    }

    public float devBookmarkVisualTopY() {
        layout();
        updatePickerLayoutAnimation(animationNanos());
        return this.pickerBookmarkTopNow;
    }

    public float devDashedVisualY() {
        layout();
        updatePickerLayoutAnimation(animationNanos());
        return this.pickerDashedNow;
    }

    public float devOuterDashedVisualY() {
        layout();
        updatePickerLayoutAnimation(animationNanos());
        return this.pickerOuterDashedNow;
    }

    public boolean devPickerLayoutAnimating() {
        return this.pickerLayoutAnimating;
    }

    public static float devPickerLayoutAnimMs() {
        return PICKER_LAYOUT_ANIM_MS;
    }

    public ResourceLocation devRadialGroupId() {
        return this.currentRadial.group().id();
    }

    public ResourceLocation devRadialId() {
        return this.currentRadial.id();
    }

    public int devRadialGroupIndex() {
        return this.radialGroupIndex;
    }

    public int devRadialPageIndex() {
        return this.radialPageIndex;
    }

    public int devRadialOptionCount() {
        return this.currentRadial.optionCount();
    }

    public RadialStyle devRadialStyle() {
        return this.radialStyle;
    }

    public RadialBindingKind devBindingKind() {
        return this.bindingKind;
    }

    public int devMappingPage() {
        return this.mappingPage;
    }

    public int devMappingPageCount() {
        return this.mappingScreenCount();
    }

    public int devMappingTotalPages() {
        return Math.max(1, this.mappingPages.size());
    }

    public int devMappingPagesPerScreen() {
        return Math.max(1, this.mappingPagesPerScreen);
    }

    public int devMappingVisiblePageCount() {
        return this.visibleMappingPages().size();
    }

    public int devMappingCardCount() {
        return this.visibleMappingCards().size();
    }

    public String devMappingCardName(int index) {
        List<MappingCard> cards = this.visibleMappingCards();
        return index >= 0 && index < cards.size() ? cards.get(index).mapping().getName() : "";
    }

    /** Dev-only: x, y, width, height of one card on the current mapping page. */
    public int[] devMappingCardRect(int index) {
        List<MappingCard> cards = this.visibleMappingCards();
        if (index < 0 || index >= cards.size()) {
            return new int[0];
        }
        MappingCard card = cards.get(index);
        return new int[]{card.x(), card.y(), card.width(), card.height()};
    }

    public int devMappingAreaLeft() {
        layout();
        return this.mappingAreaLeft;
    }

    public int devMappingAreaRight() {
        layout();
        return this.mappingAreaRight;
    }

    public double devWheelCenterX() {
        layout();
        return this.centerX;
    }

    public int devMappingHoveredCard() {
        return this.mappingHoveredCard;
    }

    public double devMappingHoverOffset() {
        if (this.mappingPages.isEmpty() || this.mappingHoveredCard < 0) {
            return 0.0;
        }
        List<MappingCard> cards = this.visibleMappingCards();
        if (this.mappingHoveredCard >= cards.size()) {
            return 0.0;
        }
        MappingCard card = cards.get(this.mappingHoveredCard);
        String name = Component.translatable(card.mapping().getName()).getString();
        int overflow = this.font.width(name) - (card.width() - 6);
        return mappingScrollOffset(overflow, animationNanos() - this.mappingHoverStartNs);
    }

    public static double devMappingScrollOffset(double overflow, long elapsedNs) {
        return mappingScrollOffset(overflow, elapsedNs);
    }

    /** Dev-only: hit box of the previous/next page arrow on the current mapping page. */
    public int[] devMappingArrowRect(boolean next) {
        int[] rect = mappingArrowRect(next);
        return rect == null ? new int[0] : rect.clone();
    }

    public int devMappingSeparatorCount() {
        return Math.max(0, this.visibleMappingPages().size() - 1);
    }

    /** x coordinate of each visible white page separator, for layout checks. */
    public int[] devMappingSeparatorXs() {
        List<MappingPage> visible = this.visibleMappingPages();
        int[] result = new int[Math.max(0, visible.size() - 1)];
        for (int i = 0; i < result.length; i++) {
            result[i] = visible.get(i).x + visible.get(i).width + MAPPING_PAGE_GAP / 2;
        }
        return result;
    }

    public boolean devSectorPresentation() {
        return this.isSectorPresentation();
    }

    /** Dev-only: how many frames drew this GRAPHIC option's image in sector layout. */
    public int devGraphicDraws(int index) {
        return index >= 0 && index < COUNT ? this.graphicDraws[index] : 0;
    }

    /** Dev-only: zero the per-option GRAPHIC draw counters before a render-path assertion. */
    public void devResetGraphicDraws() {
        java.util.Arrays.fill(this.graphicDraws, 0);
    }

    public int devSectorInfoWidth() {
        layout();
        return this.sectorInfoWidth();
    }

    public int devSectorInfoMaxLines() {
        layout();
        return this.sectorInfoMaxLines();
    }

    public List<String> devSectorInfoLines(int index) {
        layout();
        return this.wrappedInfoLines(this.currentRadial.option(index),
                this.sectorInfoWidth(), this.sectorInfoMaxLines());
    }

    public List<String> devDeadZoneInfoLines() {
        layout();
        if (this.lastHighlight < 0) {
            return List.of();
        }
        return this.wrappedCenterInfoLines(this.currentRadial.option(this.lastHighlight),
                this.deadZoneInfoWidth(), this.deadZoneInfoMaxLines());
    }

    public int devDeadZoneInfoWidth() {
        return this.deadZoneInfoWidth();
    }

    public int devDeadZoneInfoMaxLines() {
        return this.deadZoneInfoMaxLines();
    }

    public double[] devSectorNumberCenter(int index) {
        layout();
        return this.sectorNumberCenter(index);
    }

    public boolean devSectorOutlineVisible() {
        return this.isSectorPresentation() && this.lastHighlight >= 0
                && this.ringAlphaNow <= 0.002f;
    }

    public static float devSectorOutlineDegrees() {
        return 360.0f / COUNT;
    }

    /** A styled sample identical to one rendered mapping-header line, for dev assertions. */
    public Component devMappingHeaderStyleSample() {
        return styledMappingHeaderLine("按键组");
    }

    public static int devMappingHeaderTopLineGap() {
        return MAPPING_HEADER_TOP_LINES;
    }

    public static int devMappingHeaderBottomLineGap() {
        return MAPPING_HEADER_BOTTOM_LINES;
    }

    // --- input ------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!isRevealed()) {
            // Invisible during the tap window: do not let blind clicks fire ring/picker actions.
            return true;
        }
        if (this.bindingSlot < 0 && button == GLFW.GLFW_MOUSE_BUTTON_LEFT
                && mouseX >= MARGIN && mouseY >= MARGIN
                && mouseX < MARGIN + SETTINGS_ICON_SIZE
                && mouseY < MARGIN + SETTINGS_ICON_SIZE) {
            openSettings();
            return true;
        }
        this.lastMouseX = mouseX;
        this.lastMouseY = mouseY;
        layout();
        updatePickerLayoutAnimation(animationNanos());
        ClientInputSettings.MouseAction gesture = ClientInputSettings.mouseAction(button);
        if (gesture == ClientInputSettings.MouseAction.SCROLL_UP
                || gesture == ClientInputSettings.MouseAction.SCROLL_DOWN) {
            return scrollAt(mouseX, mouseY, gesture == ClientInputSettings.MouseAction.SCROLL_UP ? 1.0 : -1.0);
        }
        if (gesture == null) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        boolean primary = gesture == ClientInputSettings.MouseAction.PRIMARY;
        boolean secondary = gesture == ClientInputSettings.MouseAction.SECONDARY;
        boolean auxiliary = gesture == ClientInputSettings.MouseAction.AUX;
        double dx = mouseX - this.centerX;
        double dy = mouseY - this.centerY;
        double dist = Math.sqrt(dx * dx + dy * dy);
        double inner = cancelRadius();

        if (this.bindingSlot >= 0) {
            if (this.bindingKind == RadialBindingKind.KEY_MAPPING) {
                if (primary) {
                    clickKeyMappingBinding(mouseX, mouseY, false);
                } else if (secondary) {
                    cancelPicker();
                } else if (auxiliary) {
                    clickKeyMappingBinding(mouseX, mouseY, true);
                }
                return true;
            }
            if (primary) {
                // The ring is drawn above the chooser. Prefer a ring hit when the fallback layout
                // has to overlap them on an unusually narrow window.
                int other = slotAt(mouseX, mouseY);
                if (other >= 0) {
                    startBinding(other);
                    return true;
                }
                if (clickPicker(mouseX, mouseY, false)) {
                    return true;
                }
                return true;
            }
            if (secondary) {
                cancelPicker();
                return true;
            }
            if (auxiliary) {
                // Middle-click binds and keeps the chooser open for the next slot.
                clickPicker(mouseX, mouseY, true);
                return true;
            }
            return true;
        }

        // Middle click in the dead zone locks this radial's content onto the side bar. Only the
        // item (SLOT) and GRAPHIC presentations can be locked; text-only radials ignore it.
        if (auxiliary && dist < inner
                && RadialLock.isLockable(this.currentRadial)) {
            boolean wasLocked = RadialLock.isLocked(this.currentRadial);
            boolean directExecute = RadialLock.isDirectExecute(this.currentRadial);
            RadialLock.toggle(this.currentRadial);
            if (wasLocked || directExecute) {
                // The old kept/wheel slot must not be applied when the shortcut is released.
                // A direct-execute bar also clears the selected side slot when it is locked.
                this.keptSlot = -1;
                this.wheelSlot = -1;
            }
            return true;
        }

        if (primary && dist < inner) {
            if (BuiltInRadials.isItemSlots(this.currentRadial)) {
                PlatformHolder.get().sendToServer(new ClearSelectionPayload());
                ClientState.selectOptimistically(-1);
                this.onClose();
            }
            return true;
        }

        if (secondary) {
            boolean itemRadial = BuiltInRadials.isItemSlots(this.currentRadial);
            boolean mappingRadial = BuiltInRadials.isKeyMappings(this.currentRadial);
            if ((itemRadial || mappingRadial)
                    && dist > wheelOuterRadius() + (this.ringSlot >= 0 ? selectionBonusRadius() : 0.0)) {
                this.clearAllArmed = true;
                this.clearAllArmedAt = System.currentTimeMillis();
                return true;
            }
            if ((itemRadial || mappingRadial) && dist < inner && this.clearAllArmed) {
                if (itemRadial) {
                    PlatformHolder.get().sendToServer(new ClearAllPayload());
                } else {
                    KeyMappingBindings.clearAll();
                }
                this.clearAllArmed = false;
                this.onClose();
                return true;
            }
            if (this.hovered >= 0) {
                activateOption(this.hovered, RadialOptionInteraction.RIGHT_CLICK);
                return true;
            }
        }

        if (auxiliary && this.hovered >= 0) {
            activateOption(this.hovered, RadialOptionInteraction.MIDDLE_CLICK);
            return true;
        }

        if (primary && this.hovered >= 0) {
            if (this.currentRadial.editable()) {
                openBindingForOption(this.hovered);
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void openSettings() {
        if (this.minecraft == null) {
            return;
        }
        this.onClose();
        this.minecraft.setScreen(new SettingsScreen());
    }

    /** Left-click opens the binding-interface type registered with the current radial. */
    private void openBindingForOption(int index) {
        if (!this.currentRadial.editable()) {
            return;
        }
        RadialBindingType bindingType = this.currentRadial.bindingType();
        bindingType.open(new RadialBindingContext(this.minecraft, this, this.currentRadial, index));
    }

    /** Execute one option through the public API. */
    private void activateOption(int index, RadialOptionInteraction interaction) {
        RadialOption option = this.currentRadial.option(index);
        if (option == null) {
            return;
        }
        option.activate(new RadialActionContext(
                this.minecraft, this, this.currentRadial, index, interaction));
    }

    /**
     * The built-in item-slot action: preserve the original select/bind/clear behavior while the
     * actual option registration and dispatch now go through the radial API.
     */
    public void activateItemSlot(RadialActionContext context) {
        if (!BuiltInRadials.isItemSlots(context.radial())) {
            return;
        }
        int slot = context.optionIndex();
        if (slot < 0 || slot >= COUNT) {
            return;
        }
        switch (context.interaction()) {
            case LEFT_CLICK -> startBinding(slot);
            case RIGHT_CLICK -> PlatformHolder.get().sendToServer(new ClearSlotPayload(slot));
            case MIDDLE_CLICK -> {
                if (this.minecraft.player != null) {
                    ItemStack held = this.minecraft.player.getInventory()
                            .getItem(this.minecraft.player.getInventory().selected);
                    HoverBinder.bind(slot, held, "radial");
                }
            }
        }
    }

    /** Execute a radial's registered selected-option method for one option index. */
    public void executeSelection(int optionIndex) {
        if (this.currentRadial == null || this.currentRadial.option(optionIndex) == null) {
            return;
        }
        this.currentRadial.selectionType().execute(new RadialSelectionContext(
                this.minecraft, this, this.currentRadial, optionIndex));
    }

    /**
     * Select a side-hotbar slot through the same server payload and optimistic local selection
     * used by the original item wheel. Called by {@code ItemSelectionType}.
     */
    public void selectItemSlot(int slot) {
        if (slot < 0 || slot >= COUNT) {
            return;
        }
        PlatformHolder.get().sendToServer(new SelectSlotPayload(slot));
        ClientState.selectOptimistically(slot);
    }

    /** Binding-interface entry point for the built-in item wheel. */
    public void openItemBinding(int optionIndex) {
        if (this.currentRadial.option(optionIndex) != null) {
            startBinding(optionIndex);
        }
    }

    /** Binding-interface entry point for the built-in key-mapping wheel. */
    public void openKeyMappingBinding(int optionIndex) {
        if (this.currentRadial.option(optionIndex) != null) {
            startKeyMappingBinding(optionIndex, true);
        }
    }

    private void startKeyMappingBinding(int slot, boolean fresh) {
        if (slot < 0 || this.currentRadial.option(slot) == null) {
            return;
        }
        boolean opening = this.bindingSlot < 0 || this.bindingKind != RadialBindingKind.KEY_MAPPING;
        this.bindingSlot = slot;
        this.bindingKind = RadialBindingKind.KEY_MAPPING;
        this.keptSlot = -1;
        if (opening || fresh) {
            this.mappingPage = 0;
            this.mappingHoveredCard = -1;
            this.mappingHoverStartNs = 0L;
            this.closing = false;
            animateTo(1.0f);
            layout();
            KeyMapping current = KeyMappingBindings.mappingAt(slot);
            if (current != null) {
                for (int page = 0; page < this.mappingPages.size(); page++) {
                    boolean found = this.mappingPages.get(page).cards.stream()
                            .anyMatch(card -> card.mapping().getName().equals(current.getName()));
                    if (found) {
                        this.mappingPage = page / Math.max(1, this.mappingPagesPerScreen);
                        break;
                    }
                }
            }
        }
        this.hovered = -1;
        if (Boolean.getBoolean("badinventory.devTest")) {
            dev.raincatcoco.badinventory.BadInventory.LOGGER.info(
                    "[devTest] mapping binding page open slot={} screen={}/{} pages={} perScreen={}",
                    slot + 1, this.mappingPage + 1, this.mappingScreenCount(),
                    this.mappingPages.size(), this.mappingPagesPerScreen);
        }
    }

    private boolean clickKeyMappingBinding(double mouseX, double mouseY, boolean keepOpen) {
        if (this.mappingPages.isEmpty()) {
            return false;
        }
        if (!keepOpen && this.mappingScreenCount() > 1) {
            int[] prev = mappingArrowRect(false);
            int[] next = mappingArrowRect(true);
            if (insideRect(mouseX, mouseY, prev[0], prev[1], prev[2], prev[3])) {
                turnMappingPage(false);
                return true;
            }
            if (insideRect(mouseX, mouseY, next[0], next[1], next[2], next[3])) {
                turnMappingPage(true);
                return true;
            }
        }
        for (MappingPage page : visibleMappingPages()) {
            for (MappingCard card : page.cards) {
                if (insideRect(mouseX, mouseY, card.x(), card.y(), card.width(), card.height())) {
                    bindKeyMapping(card.mapping(), keepOpen);
                    return true;
                }
            }
        }
        return false;
    }

    private void turnMappingPage(boolean next) {
        int screens = this.mappingScreenCount();
        if (screens <= 1) {
            return;
        }
        this.mappingPage = next ? Math.min(screens - 1, this.mappingPage + 1)
                : Math.max(0, this.mappingPage - 1);
        this.mappingHoveredCard = -1;
        this.mappingHoverStartNs = 0L;
    }

    private void bindKeyMapping(KeyMapping mapping, boolean keepOpen) {
        KeyMappingBindings.bindWithSwap(this.bindingSlot, mapping);
        if (Boolean.getBoolean("badinventory.devTest")) {
            dev.raincatcoco.badinventory.BadInventory.LOGGER.info(
                    "[devTest] mapping binding slot {} -> {} ({})", this.bindingSlot + 1,
                    mapping.getName(), keepOpen ? "middle, continue" : "left, close");
        }
        if (!keepOpen) {
            cancelPicker();
            return;
        }
        int next = nextEmptyMappingSlot(this.bindingSlot);
        if (next >= 0) {
            startKeyMappingBinding(next, false);
        }
    }

    private static int nextEmptyMappingSlot(int from) {
        for (int step = 1; step < KeyMappingBindings.SLOT_COUNT; step++) {
            int index = Math.floorMod(from + step, KeyMappingBindings.SLOT_COUNT);
            if (KeyMappingBindings.storedName(index) == null) {
                return index;
            }
        }
        return -1;
    }

    private void startBinding(int slot) {
        boolean opening = this.bindingSlot < 0;
        this.bindingSlot = slot;
        this.bindingKind = RadialBindingKind.ITEM;
        this.keptSlot = -1;
        if (opening) {
            // Only the first slot decides where the chooser sits; switching slots later must not
            // make it jump around under the cursor.
            double angle = Math.toRadians((slot + 1) * 30.0);
            double r = preferredRadius();
            this.anchorX = (int) Math.round(this.width / 2.0 + r * Math.sin(angle));
            this.anchorY = (int) Math.round(this.height / 2.0 - r * Math.cos(angle));
            // The session mirrors what this chooser binds so "next empty slot" is known at once.
            this.sessionBindings = new PlayerBindings();
            this.sessionBindings.copyFrom(ClientState.bindings());
            // The top/bottom placement belongs to the entry, like the chooser's horizontal anchor.
            this.pickerInventoryTop = inventoryOnTop(slot);
            // Every freshly opened chooser starts in the default layout (inventory docked,
            // favourites centered) and with no swap motion carried over from the last session.
            this.pickerSwapped = false;
            this.pickerLayoutAnimating = false;
            this.pickerOldBookmarkRows = 0;
            this.pickerOldBookmarkCells = List.of();
            this.pickerOldPageLabel = "";
        }
        // Locking the slot means selecting it: the binding target is always the selection.
        PlatformHolder.get().sendToServer(new SelectSlotPayload(slot));
        ClientState.selectOptimistically(slot);
        this.closing = false;
        ItemPicker.refresh(this.minecraft, this.height, pickerBookmarkCap());
        animateTo(1.0f);
        this.hovered = -1;
        if (Boolean.getBoolean("badinventory.devTest")) {
            dev.raincatcoco.badinventory.BadInventory.LOGGER.info(
                    "[devTest] radial binding slot {} (items={} page={}) bridge: {}",
                    slot + 1, ItemPicker.bookmarkCells().size(), ItemPicker.pageLabel(),
                    dev.raincatcoco.badinventory.client.binding.BookmarkBridge.debug());
        }
    }

    /** Plays the animation backwards; the locked slot stays the selection until the mouse picks another. */
    private void cancelPicker() {
        if (this.bindingSlot < 0) {
            return;
        }
        this.keptSlot = this.bindingSlot;
        this.keptMouseX = this.lastMouseX;
        this.keptMouseY = this.lastMouseY;
        this.mappingHoveredCard = -1;
        this.mappingHoverStartNs = 0L;
        this.closing = true;
        animateTo(0.0f);
    }

    private boolean clickPicker(double mouseX, double mouseY, boolean keepOpen) {
        if (ItemPicker.hasBookmarks() && !keepOpen) {
            int y = arrowY();
            if (mouseY >= y && mouseY < y + 10) {
                if (mouseX >= arrowPrevX() && mouseX < arrowPrevX() + 10) {
                    ItemPicker.previousPage();
                    return true;
                }
                if (mouseX >= arrowNextX() && mouseX < arrowNextX() + 10) {
                    ItemPicker.nextPage();
                    return true;
                }
            }
        }
        if (ItemPicker.hasBookmarks()) {
            var bookmarks = ItemPicker.bookmarkCells();
            for (int i = 0; i < bookmarks.size(); i++) {
                int cellX = this.pickerX + (i % ItemPicker.COLUMNS) * ItemPicker.CELL;
                int cellY = this.bookmarkTop + (i / ItemPicker.COLUMNS) * ItemPicker.CELL;
                if (inside(mouseX, mouseY, cellX, cellY)) {
                    bind(bookmarks.get(i), keepOpen);
                    return true;
                }
            }
        }

        var cells = ItemPicker.inventoryCells();
        for (int i = 0; i < cells.size(); i++) {
            int cellX = this.pickerX + (i % ItemPicker.COLUMNS) * ItemPicker.CELL;
            int cellY = this.inventoryTop + (i / ItemPicker.COLUMNS) * ItemPicker.CELL;
            if (inside(mouseX, mouseY, cellX, cellY)) {
                bind(cells.get(i), keepOpen);
                return true;
            }
        }
        return false;
    }

    private static boolean inside(double mouseX, double mouseY, int cellX, int cellY) {
        return mouseX >= cellX && mouseX < cellX + 18 && mouseY >= cellY && mouseY < cellY + 18;
    }

    /**
     * Binds the clicked cell. A left click closes the chooser; a middle click keeps it open and
     * scrolls clockwise to the next empty slot, so several slots can be bound in a row.
     */
    private void bind(ItemStack stack, boolean keepOpen) {
        boolean cleared = stack.isEmpty();
        boolean sent;
        if (cleared) {
            PlatformHolder.get().sendToServer(new ClearSlotPayload(this.bindingSlot));
            sent = true;
        } else {
            sent = HoverBinder.bind(this.bindingSlot, stack, "picker");
        }
        if (sent && this.sessionBindings != null) {
            if (cleared) {
                this.sessionBindings.clear(this.bindingSlot);
            } else {
                this.sessionBindings.bindWithSwap(this.bindingSlot, stack);
            }
        }
        if (Boolean.getBoolean("badinventory.devTest")) {
            dev.raincatcoco.badinventory.BadInventory.LOGGER.info(
                    "[devTest] picker bound slot {} to {} ({})", this.bindingSlot + 1,
                    cleared ? "empty" : stack.getHoverName().getString(),
                    keepOpen ? "middle, continue" : "left, close");
        }
        if (!keepOpen) {
            cancelPicker();
            return;
        }
        int next = this.sessionBindings == null ? -1
                : this.sessionBindings.nextEmptyClockwise(this.bindingSlot);
        if (Boolean.getBoolean("badinventory.devTest")) {
            dev.raincatcoco.badinventory.BadInventory.LOGGER.info(
                    "[devTest] picker continue: next empty clockwise = {}",
                    next < 0 ? "none" : String.valueOf(next + 1));
        }
        if (next >= 0) {
            startBinding(next);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!isRevealed()) {
            return true;
        }
        layout();
        if (scrollY != 0 && scrollAt(mouseX, mouseY, scrollY)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /** One scroll step, shared by the physical wheel and the configurable scroll gesture buttons. */
    private boolean scrollAt(double mouseX, double mouseY, double scrollY) {
        if (scrollY == 0) {
            return false;
        }
        if (this.bindingSlot >= 0) {
            // While binding, the wheel switches which slot is locked (pages use the arrows).
            int next = Math.floorMod(this.bindingSlot + (scrollY > 0 ? -1 : 1),
                    this.currentRadial.optionCount());
            if (this.bindingKind == RadialBindingKind.KEY_MAPPING) {
                startKeyMappingBinding(next, false);
            } else {
                startBinding(next);
            }
            return true;
        }
        double dx = mouseX - this.centerX;
        double dy = mouseY - this.centerY;
        if (Math.sqrt(dx * dx + dy * dy) < cancelRadius()) {
            int optionCount = this.currentRadial.optionCount();
            if (this.keptSlot >= 0) {
                // A scroll is a new pick: start from the kept slot, the next scroll steps on.
                this.wheelSlot = this.keptSlot;
                this.keptSlot = -1;
            } else if (this.wheelSlot < 0) {
                // Start from whatever is selected, not from slot 1.
                int selected = BuiltInRadials.isItemSlots(this.currentRadial)
                        ? ClientState.bindings().selected() : 0;
                this.wheelSlot = selected >= 0 && selected < optionCount ? selected : 0;
            } else {
                this.wheelSlot = Math.floorMod(this.wheelSlot + (scrollY > 0 ? -1 : 1), optionCount);
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (Keybinds.toggle() != null
                && keyCode == ((dev.raincatcoco.badinventory.mixin.KeyMappingAccessor) (Object)
                Keybinds.toggle()).badinventory$key().getValue()) {
            finishRelease();
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (Keybinds.toggle() != null) {
            var key = ((dev.raincatcoco.badinventory.mixin.KeyMappingAccessor) (Object)
                    Keybinds.toggle()).badinventory$key();
            if (key.getType() == com.mojang.blaze3d.platform.InputConstants.Type.MOUSE
                    && key.getValue() == button) {
                finishRelease();
                return true;
            }
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void finishRelease() {
        // Releasing the shortcut closes the ring, chooser included: nothing is pinned any more.
        if (this.bindingSlot >= 0) {
            this.bindingSlot = -1;
            this.bindingKind = null;
            this.mappingPages = List.of();
            this.mappingHoveredCard = -1;
            this.sessionBindings = null;
            this.keptSlot = -1;
            this.animFrom = 0.0f;
            this.animTo = 0.0f;
            this.closing = false;
            this.onClose();
            return;
        }
        long held = System.currentTimeMillis() - this.openedAtMs;
        if (held < ClientLoop.LONG_PRESS_MS) {
            // Released inside the tap window: nothing was drawn, so this press was a tap and only
            // toggles the armed state.
            this.onClose();
            ClientLoop.onTapRelease(held);
            return;
        }
        syncMouseFromWindow();
        layout();
        int hover = slotAt(this.lastMouseX, this.lastMouseY);
        releaseKeptIfMoved(this.lastMouseX, this.lastMouseY, hover);
        int chosen;
        if (this.keptSlot >= 0) {
            // The chooser closed on this slot: keep it until the mouse picks another one.
            chosen = this.keptSlot;
        } else {
            chosen = hover;
            if (chosen < 0) {
                chosen = this.wheelSlot;
            }
        }
        if (chosen >= 0 && this.currentRadial.option(chosen) != null) {
            executeSelection(chosen);
        }
        if (this.minecraft.screen == this) {
            this.onClose();
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        int leftKey = ClientInputSettings.pickerKey(ClientInputSettings.PICKER_LEFT);
        int rightKey = ClientInputSettings.pickerKey(ClientInputSettings.PICKER_RIGHT);
        int upKey = ClientInputSettings.pickerKey(ClientInputSettings.PICKER_UP);
        int downKey = ClientInputSettings.pickerKey(ClientInputSettings.PICKER_DOWN);
        if (this.bindingSlot >= 0 && this.bindingKind == RadialBindingKind.KEY_MAPPING) {
            boolean left = keyCode == leftKey || keyCode == GLFW.GLFW_KEY_LEFT;
            boolean right = keyCode == rightKey || keyCode == GLFW.GLFW_KEY_RIGHT;
            if (left || right) {
                turnMappingPage(right);
                return true;
            }
        }
        if (this.bindingSlot >= 0 && this.bindingKind != RadialBindingKind.KEY_MAPPING
                && ItemPicker.hasBookmarks()) {
            if (keyCode == leftKey || keyCode == rightKey) {
                onPickerPageKey(keyCode == rightKey);
                return true;
            }
            if (keyCode == upKey || keyCode == downKey) {
                onPickerSwapKey(keyCode == upKey);
                return true;
            }
        }
        if (this.bindingSlot < 0 && isRevealed()) {
            boolean left = keyCode == leftKey || keyCode == GLFW.GLFW_KEY_LEFT;
            boolean right = keyCode == rightKey || keyCode == GLFW.GLFW_KEY_RIGHT;
            boolean up = keyCode == upKey || keyCode == GLFW.GLFW_KEY_UP;
            boolean down = keyCode == downKey || keyCode == GLFW.GLFW_KEY_DOWN;
            if ((left || right) && turnRadialPage(right)) {
                return true;
            }
            if ((up || down) && turnRadialGroup(up)) {
                return true;
            }
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (this.bindingSlot >= 0) {
                cancelPicker();
                return true;
            }
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void syncMouseFromWindow() {
        if (this.devMouse != null) {
            this.lastMouseX = this.devMouse[0];
            this.lastMouseY = this.devMouse[1];
            return;
        }
        if (this.minecraft == null) {
            return;
        }
        long win = this.minecraft.getWindow().getWindow();
        double[] x = new double[1];
        double[] y = new double[1];
        GLFW.glfwGetCursorPos(win, x, y);
        double scale = this.minecraft.getWindow().getGuiScale();
        if (scale > 0) {
            this.lastMouseX = x[0] / scale;
            this.lastMouseY = y[0] / scale;
        }
    }

    private void rememberOpeningPointer(double mouseX, double mouseY) {
        this.openingPointerKnown = true;
        this.openingMouseX = mouseX;
        this.openingMouseY = mouseY;
        if (this.keptSlot >= 0) {
            this.keptMouseX = mouseX;
            this.keptMouseY = mouseY;
        }
    }

    @Override
    public void init() {
        super.init();
        syncMouseFromWindow();
        if (!this.openingPointerKnown) {
            rememberOpeningPointer(this.lastMouseX, this.lastMouseY);
        }
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        this.lastMouseX = mouseX;
        this.lastMouseY = mouseY;
        super.mouseMoved(mouseX, mouseY);
    }
}
