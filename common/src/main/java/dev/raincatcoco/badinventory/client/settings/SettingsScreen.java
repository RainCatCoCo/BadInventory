package dev.raincatcoco.badinventory.client.settings;

import dev.raincatcoco.badinventory.client.ClientInputSettings;
import dev.raincatcoco.badinventory.client.ClientLoop;
import dev.raincatcoco.badinventory.client.Keybinds;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Internal mod settings GUI. Left: scrollable directory of setting groups. Right: scrollable
 * settings items whose values can be sliders, toggles, preset choices, free text or captured keys.
 * Both panes scroll by mouse wheel or by dragging. While this screen is open the radial shortcut
 * may be released; pressing the shortcut again, the inventory key, or Esc closes it.
 */
public class SettingsScreen extends Screen {
    private static final int LEFT_TITLE_TOP = 10;
    private static final int CONTENT_TOP = 28;
    private static final int LEFT_TOP = 30;
    private static final int BOTTOM_PAD = 8;
    private static final int GROUP_ROW_HEIGHT = 20;
    private static final int ITEM_TITLE_HEIGHT = 15;
    private static final int ITEM_GAP = 8;
    private static final int DIVIDER_WIDTH = 4;
    private static final int HOVER_TINT = 0x55808080;
    private static final int EDIT_TINT = 0x55606060;
    private static final int FIELD_BASE_TINT = 0x33202020;
    private static final int FIELD_HOVER_TINT = 0x55202020;
    private static final int FIELD_EDIT_TINT = 0x55303030;
    private static final int FIELD_BORDER = 0x99FFFFFF;

    private enum Pane { NONE, GROUPS, OPTIONS }

    public enum HitKind { SLIDER, TOGGLE, TEXT, OVERLAY, KEY, ACTION, PRESET }

    public record Rect(int x1, int y1, int x2, int y2) {
        public boolean contains(double x, double y) {
            return x >= x1 && x < x2 && y >= y1 && y < y2;
        }
    }

    public static final class ControlHit {
        public final Rect rect;
        public final SettingOption option;
        public final HitKind kind;
        public final String value;
        public final String label;

        ControlHit(Rect rect, SettingOption option, HitKind kind, String value, String label) {
            this.rect = rect;
            this.option = option;
            this.kind = kind;
            this.value = value;
            this.label = label;
        }
    }

    public static final class OptionRow {
        public final SettingOption option;
        public final int top;
        public final int bottom;
        public final int labelX;
        public final int controlX;
        public final List<ControlHit> hits;

        OptionRow(SettingOption option, int top, int bottom, int labelX, int controlX,
                  List<ControlHit> hits) {
            this.option = option;
            this.top = top;
            this.bottom = bottom;
            this.labelX = labelX;
            this.controlX = controlX;
            this.hits = hits;
        }
    }

    private record GroupRow(SettingGroup group, int index, int top, int bottom) {
    }

    private record TitleRow(Component title, int y) {
    }

    private final List<GroupRow> groupRows = new ArrayList<>();
    private final List<OptionRow> optionRows = new ArrayList<>();
    private final List<TitleRow> titleRows = new ArrayList<>();
    private List<SettingGroup> groups = List.of();

    private int selectedGroup;
    private int groupScroll;
    private int optionScroll;
    private int groupMaxScroll;
    private int optionMaxScroll;
    private int dirWidth = 120;
    private int rightX = 136;
    private int rightRight = 300;
    private int labelColumn = 110;

    private Pane dragPane = Pane.NONE;
    private double dragStartY;
    private int dragStartScroll;
    private SettingOption activeSlider;
    private Rect activeSliderRect;
    private SettingOption editingText;
    private String editBuffer = "";
    private boolean editError;
    private SettingOption capturingKey;
    private SettingOption selectedEdit;
    private ColorPaletteOverlay overlay;
    private boolean ignoreToggleUntilRelease;

    public SettingsScreen() {
        super(Component.literal("Bad Inventory 设置"));
    }

    @Override
    protected void init() {
        super.init();
        this.ignoreToggleUntilRelease = Keybinds.toggle() != null
                && ClientLoop.physicallyHeldToggle();
        buildLayout();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // The screen paints its own translucent black backdrop; no blur or vanilla dirt tiles.
    }

    @Override
    public void tick() {
        super.tick();
        if (this.ignoreToggleUntilRelease && !ClientLoop.physicallyHeldToggle()) {
            this.ignoreToggleUntilRelease = false;
        }
    }

    private void buildLayout() {
        this.groups = ModSettings.groups();
        if (this.groups.isEmpty()) {
            this.selectedGroup = 0;
        } else if (this.selectedGroup < 0 || this.selectedGroup >= this.groups.size()) {
            this.selectedGroup = 0;
        }
        this.dirWidth = Mth.clamp(this.width * 24 / 100, 104, 170);
        this.rightX = this.dirWidth + DIVIDER_WIDTH + 12;
        this.rightRight = this.width - 12;
        int rightWidth = Math.max(80, this.rightRight - this.rightX);
        this.labelColumn = Mth.clamp(rightWidth * 42 / 100, 88, 210);

        this.groupRows.clear();
        int leftHeight = Math.max(1, this.height - LEFT_TOP - BOTTOM_PAD);
        this.groupMaxScroll = Math.max(0, this.groups.size() * GROUP_ROW_HEIGHT - leftHeight);
        this.groupScroll = Mth.clamp(this.groupScroll, 0, this.groupMaxScroll);
        int gy = LEFT_TOP - this.groupScroll;
        for (int i = 0; i < this.groups.size(); i++) {
            this.groupRows.add(new GroupRow(this.groups.get(i), i, gy, gy + GROUP_ROW_HEIGHT));
            gy += GROUP_ROW_HEIGHT;
        }

        if (this.groups.isEmpty()) {
            this.optionRows.clear();
            this.titleRows.clear();
            this.optionScroll = 0;
            this.optionMaxScroll = 0;
            return;
        }
        SettingGroup group = this.groups.get(this.selectedGroup);
        int controlX = this.rightX + this.labelColumn;
        int controlRight = this.rightRight;

        // First pass: measure without storing, so the scroll clamp is known before coordinates.
        int total = CONTENT_TOP;
        for (SettingItem item : group.items()) {
            total += ITEM_TITLE_HEIGHT;
            for (SettingOption option : item.options()) {
                total += measureOption(option, controlX, controlRight);
            }
            total += ITEM_GAP;
        }
        int optionHeight = Math.max(1, this.height - CONTENT_TOP - BOTTOM_PAD);
        this.optionMaxScroll = Math.max(0, total - CONTENT_TOP - optionHeight);
        this.optionScroll = Mth.clamp(this.optionScroll, 0, this.optionMaxScroll);

        this.optionRows.clear();
        this.titleRows.clear();
        int y = CONTENT_TOP - this.optionScroll;
        for (SettingItem item : group.items()) {
            this.titleRows.add(new TitleRow(item.title(), y + 2));
            y += ITEM_TITLE_HEIGHT;
            for (SettingOption option : item.options()) {
                OptionRow row = buildOptionRow(option, y, controlX, controlRight);
                this.optionRows.add(row);
                y = row.bottom;
            }
            y += ITEM_GAP;
        }
    }

    private int measureOption(SettingOption option, int controlX, int controlRight) {
        if (option.kind() != SettingOption.Kind.CHOICE) {
            return 18;
        }
        int available = Math.max(24, controlRight - controlX);
        int x = 0;
        int line = 0;
        for (SettingOption.Preset preset : option.presets()) {
            int width = this.font.width(preset.label()) + 10;
            if (x > 0 && x + width > available) {
                x = 0;
                line++;
            }
            x += width + 3;
        }
        return Math.max(18, line * 13 + 15);
    }

    private OptionRow buildOptionRow(SettingOption option, int top, int controlX, int controlRight) {
        int height = measureOption(option, controlX, controlRight);
        int labelX = this.rightX + 8;
        List<ControlHit> hits = new ArrayList<>();
        if (option.kind() == SettingOption.Kind.CHOICE) {
            int available = Math.max(24, controlRight - controlX);
            int x = controlX;
            int lineY = top + 3;
            for (SettingOption.Preset preset : option.presets()) {
                int width = this.font.width(preset.label()) + 10;
                if (x > controlX && x + width > controlX + available) {
                    x = controlX;
                    lineY += 13;
                }
                hits.add(new ControlHit(new Rect(x, lineY, x + width, lineY + 12),
                        option, HitKind.PRESET, preset.value(), preset.label()));
                x += width + 3;
            }
        } else if (option.kind() == SettingOption.Kind.SLIDER) {
            int available = Math.max(24, controlRight - controlX);
            int barWidth = Math.max(30, Math.min(120, available - 46));
            hits.add(new ControlHit(new Rect(controlX, top + 2, controlX + barWidth, top + 16),
                    option, HitKind.SLIDER, null, null));
        } else if (option.kind() == SettingOption.Kind.TOGGLE) {
            hits.add(new ControlHit(new Rect(controlX, top + 2, controlX + 46, top + 16),
                    option, HitKind.TOGGLE, null, null));
        } else if (option.kind() == SettingOption.Kind.TEXT) {
            int width = Math.max(44, Math.min(140, controlRight - controlX));
            hits.add(new ControlHit(new Rect(controlX, top + 2, controlX + width, top + 16),
                    option, HitKind.TEXT, null, null));
        } else if (option.kind() == SettingOption.Kind.OVERLAY) {
            int width = Math.max(64, Math.min(140, controlRight - controlX));
            hits.add(new ControlHit(new Rect(controlX, top + 2, controlX + width, top + 16),
                    option, HitKind.OVERLAY, null, null));
        } else if (option.kind() == SettingOption.Kind.KEY) {
            int width = Math.max(44, Math.min(140, controlRight - controlX));
            hits.add(new ControlHit(new Rect(controlX, top + 2, controlX + width, top + 16),
                    option, HitKind.KEY, null, null));
        } else if (option.kind() == SettingOption.Kind.ACTION) {
            int width = Math.max(52, Math.min(170, this.font.width(option.label().getString()) + 14));
            hits.add(new ControlHit(new Rect(controlX, top + 2, controlX + width, top + 16),
                    option, HitKind.ACTION, null, option.label().getString()));
        }
        return new OptionRow(option, top, top + height, labelX, controlX, hits);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        buildLayout();
        graphics.fill(0, 0, this.width, this.height, 0xA6000000);

        // White vertical separator: thick, continuous from top to bottom.
        graphics.fill(this.dirWidth, 0, this.dirWidth + DIVIDER_WIDTH, this.height, 0xFFFFFFFF);

        int white = 0xFFFFFFFF;
        drawUiText(graphics, "目录", 8, LEFT_TITLE_TOP, white, true);
        if (!this.groups.isEmpty()) {
            drawUiText(graphics, this.groups.get(this.selectedGroup).title(),
                    this.rightX, LEFT_TITLE_TOP, white, true);
        }

        // --- directory pane ---
        graphics.enableScissor(0, CONTENT_TOP, this.dirWidth, this.height);
        int hoveredGroup = groupAt(mouseX, mouseY);
        for (GroupRow row : this.groupRows) {
            if (row.bottom < CONTENT_TOP || row.top > this.height) {
                continue;
            }
            if (row.index == this.selectedGroup) {
                graphics.fill(4, row.top, this.dirWidth - 4, row.bottom, 0x66808080);
            } else if (row.index == hoveredGroup) {
                graphics.fill(4, row.top, this.dirWidth - 4, row.bottom, 0x33808080);
            }
            drawUiText(graphics, row.group.title(), 10, row.top + 6, white, true);
        }
        graphics.disableScissor();

        // --- options pane ---
        graphics.enableScissor(this.rightX, CONTENT_TOP, this.width, this.height);
        for (TitleRow title : this.titleRows) {
            if (title.y + 10 < CONTENT_TOP || title.y > this.height) {
                continue;
            }
            drawUiText(graphics, title.title(), this.rightX + 2, title.y, 0xFFE0E0E0, true);
        }
        OptionRow hovered = optionAt(mouseX, mouseY);
        for (OptionRow row : this.optionRows) {
            if (row.bottom < CONTENT_TOP || row.top > this.height) {
                continue;
            }
            SettingOption option = row.option;
            boolean editing = option == this.editingText || option == this.capturingKey;
            boolean selected = option == this.selectedEdit;
            if (editing) {
                // Active editing is special: a white field/row keeps the hint unmistakable.
                graphics.fill(this.rightX, row.top, this.rightRight, row.bottom, 0xFFFFFFFF);
            } else if (selected) {
                // The selected/editing option keeps a darker row underlay instead of the
                // hover tint (and remains visible after a key was captured or text committed).
                graphics.fill(this.rightX, row.top, this.rightRight, row.bottom, EDIT_TINT);
            } else if (row == hovered || option == this.activeSlider) {
                graphics.fill(this.rightX, row.top, this.rightRight, row.bottom, HOVER_TINT);
            }
            int textColor = editing ? 0xFF000000 : option.enabled() ? white : 0xFF9A9A9A;
            drawUiText(graphics, option.label(), row.labelX, row.top + 4, textColor, !editing);
            drawOption(graphics, row, textColor, editing ? 0xFF000000 : white, row == hovered);
        }
        graphics.disableScissor();

        if (this.editError) {
            drawUiText(graphics, "输入格式无效，按 Enter 重试，Esc 取消",
                    this.rightX, this.height - 12, 0xFFFF7777, true);
        }
        if (this.overlay != null) {
            this.overlay.render(graphics, mouseX, mouseY, this.width, this.height);
        }
    }

    /**
     * The colour overlay keeps the dev4 dimmed backdrop, but the settings text underneath must
     * not show through the translucent dim/panel: skip every settings-label/control-text draw
     * while the overlay is open. The overlay itself uses GuiGraphics#drawString directly.
     */
    private void drawUiText(GuiGraphics graphics, String text, int x, int y, int color,
                            boolean shadow) {
        if (this.overlay == null) {
            graphics.drawString(this.font, text, x, y, color, shadow);
        }
    }

    private void drawUiText(GuiGraphics graphics, Component text, int x, int y, int color,
                            boolean shadow) {
        if (this.overlay == null) {
            graphics.drawString(this.font, text, x, y, color, shadow);
        }
    }

    private void drawFieldBackground(GuiGraphics graphics, Rect r, boolean hovered, boolean active,
                                     boolean editing) {
        int fill;
        if (editing) {
            fill = 0xFFFFFFFF;
        } else if (active) {
            fill = FIELD_EDIT_TINT;
        } else if (hovered) {
            fill = FIELD_HOVER_TINT;
        } else {
            fill = FIELD_BASE_TINT;
        }
        graphics.fill(r.x1 - 2, r.y1 - 1, r.x2 + 2, r.y2 + 1, fill);
        if (hovered || active) {
            int border = editing ? 0xFF333333 : FIELD_BORDER;
            int x1 = r.x1 - 2;
            int y1 = r.y1 - 1;
            int x2 = r.x2 + 2;
            int y2 = r.y2 + 1;
            graphics.fill(x1, y1, x2, y1 + 1, border);
            graphics.fill(x1, y2 - 1, x2, y2, border);
            graphics.fill(x1, y1, x1 + 1, y2, border);
            graphics.fill(x2 - 1, y1, x2, y2, border);
        }
    }

    private void drawOption(GuiGraphics graphics, OptionRow row, int textColor, int white,
                            boolean rowHovered) {
        SettingOption option = row.option;
        for (ControlHit hit : row.hits) {
            Rect r = hit.rect;
            switch (hit.kind) {
                case SLIDER -> {
                    double fraction = option.max() > option.min()
                            ? (option.number() - option.min()) / (option.max() - option.min()) : 0.0;
                    fraction = Mth.clamp(fraction, 0.0, 1.0);
                    int mid = (r.y1 + r.y2) / 2;
                    graphics.fill(r.x1, mid - 1, r.x2, mid + 2, 0xFF666666);
                    int fillTo = r.x1 + (int) Math.round((r.x2 - r.x1) * fraction);
                    graphics.fill(r.x1, mid - 1, Math.max(r.x1 + 1, fillTo), mid + 2,
                            option.enabled() ? white : 0xFF9A9A9A);
                    drawUiText(graphics, option.numberText(), r.x2 + 6, row.top + 4,
                            textColor, true);
                }
                case TOGGLE -> {
                    boolean on = option.toggleValue();
                    int boxX = r.x1;
                    int boxY = row.top + 4;
                    graphics.fill(boxX, boxY, boxX + 26, boxY + 10,
                            on ? 0xFFB0B0B0 : 0xFF555555);
                    int knobX = on ? boxX + 16 : boxX + 2;
                    graphics.fill(knobX, boxY + 1, knobX + 8, boxY + 9, white);
                    drawUiText(graphics, on ? "开" : "关", boxX + 32, row.top + 4,
                            textColor, true);
                }
                case TEXT -> {
                    boolean editing = option == this.editingText;
                    boolean selected = option == this.selectedEdit;
                    drawFieldBackground(graphics, r, rowHovered && !editing,
                            editing || selected, editing);
                    if (editing) {
                        drawUiText(graphics, this.editBuffer, r.x1 + 2,
                                row.top + 4, this.editError ? 0xFFCC2222 : white, true);
                        if ((System.currentTimeMillis() / 500L) % 2 == 0) {
                            int caret = Math.min(r.x2 - 4,
                                    r.x1 + 2 + this.font.width(this.editBuffer));
                            graphics.fill(caret, row.top + 3, caret + 1, row.top + 12,
                                    this.editError ? 0xFFCC2222 : white);
                        }
                    } else {
                        drawUiText(graphics, option.text(), r.x1 + 2, row.top + 4,
                                textColor, true);
                    }
                }
                case OVERLAY -> {
                    Integer preview = WheelStyleSettings.parseArgbText(option.text());
                    int textX = r.x1 + 2;
                    if (preview != null) {
                        graphics.fill(r.x1 + 1, row.top + 4, r.x1 + 11, row.top + 14,
                                0xFF000000 | (preview & 0xFFFFFF));
                        textX = r.x1 + 15;
                    }
                    drawUiText(graphics, option.text(), textX, row.top + 4,
                            textColor, true);
                }
                case KEY -> {
                    boolean capturing = option == this.capturingKey;
                    boolean selected = option == this.selectedEdit;
                    drawFieldBackground(graphics, r, rowHovered && !capturing,
                            capturing || selected, capturing);
                    if (capturing) {
                        drawUiText(graphics, "按下按键…", r.x1 + 2, row.top + 4,
                                white, true);
                    } else {
                        drawUiText(graphics, option.keyText(),
                                r.x1 + 2, row.top + 4, textColor, true);
                    }
                }
                case ACTION -> {
                    graphics.fill(r.x1, r.y1, r.x2, r.y2, 0x55808080);
                    drawUiText(graphics, hit.label, r.x1 + 5, row.top + 4, white, true);
                }
                case PRESET -> {
                    boolean selected = hit.value.equals(option.choice());
                    graphics.fill(r.x1, r.y1, r.x2, r.y2,
                            selected ? 0x66808080 : 0x22808080);
                    drawUiText(graphics, hit.label, r.x1 + 5, r.y1 + 2,
                            textColor, true);
                }
            }
        }
    }

    private int groupAt(double mouseX, double mouseY) {
        if (mouseX < 0 || mouseX >= this.dirWidth) {
            return -1;
        }
        for (GroupRow row : this.groupRows) {
            if (mouseY >= row.top && mouseY < row.bottom) {
                return row.index;
            }
        }
        return -1;
    }

    private OptionRow optionAt(double mouseX, double mouseY) {
        if (mouseX < this.rightX || mouseX >= this.width || mouseY < CONTENT_TOP) {
            return null;
        }
        for (OptionRow row : this.optionRows) {
            if (mouseY >= row.top && mouseY < row.bottom) {
                return row;
            }
        }
        return null;
    }

    private ControlHit hitAt(double mouseX, double mouseY) {
        if (mouseX < this.rightX || mouseX >= this.width) {
            return null;
        }
        for (OptionRow row : this.optionRows) {
            if (mouseY < row.top || mouseY >= row.bottom) {
                continue;
            }
            for (ControlHit hit : row.hits) {
                if (hit.rect.contains(mouseX, mouseY)) {
                    return hit;
                }
            }
        }
        return null;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.overlay != null) {
            this.overlay.mouseClicked(mouseX, mouseY, button, this.width, this.height);
            if (!this.overlay.isOpen()) {
                this.overlay = null;
            }
            return true;
        }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        if (this.editingText != null) {
            tryCommitText();
            if (this.editingText != null) {
                return true;
            }
        }
        if (this.capturingKey != null) {
            this.capturingKey = null;
        }
        buildLayout();
        int group = groupAt(mouseX, mouseY);
        if (group >= 0) {
            this.selectedEdit = null;
            if (group != this.selectedGroup) {
                this.selectedGroup = group;
                this.optionScroll = 0;
                buildLayout();
            }
            this.dragPane = Pane.GROUPS;
            this.dragStartY = mouseY;
            this.dragStartScroll = this.groupScroll;
            return true;
        }
        if (mouseX >= this.dirWidth + DIVIDER_WIDTH) {
            ControlHit hit = hitAt(mouseX, mouseY);
            if (hit != null) {
                if (!hit.option.enabled()) {
                    return true;
                }
                this.selectedEdit = null;
                switch (hit.kind) {
                    case SLIDER -> {
                        this.activeSlider = hit.option;
                        this.activeSliderRect = hit.rect;
                        setSliderFromMouse(hit.option, hit.rect, mouseX);
                    }
                    case TOGGLE -> hit.option.toggle();
                    case TEXT -> {
                        this.editingText = hit.option;
                        this.selectedEdit = hit.option;
                        this.editBuffer = hit.option.text();
                        this.editError = false;
                    }
                    case OVERLAY -> this.overlay = new ColorPaletteOverlay(hit.option);
                    case KEY -> {
                        this.capturingKey = hit.option;
                        this.selectedEdit = hit.option;
                    }
                    case ACTION -> hit.option.runAction();
                    case PRESET -> hit.option.choose(hit.value);
                    default -> {
                    }
                }
                return true;
            }
            this.selectedEdit = null;
            this.dragPane = Pane.OPTIONS;
            this.dragStartY = mouseY;
            this.dragStartScroll = this.optionScroll;
            return true;
        }
        this.selectedEdit = null;
        return true;
    }

    private void setSliderFromMouse(SettingOption option, Rect rect, double mouseX) {
        double fraction = Mth.clamp((mouseX - rect.x1) / Math.max(1.0, rect.x2 - rect.x1), 0.0, 1.0);
        option.setNumber(option.min() + (option.max() - option.min()) * fraction);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (this.overlay != null) {
            this.overlay.mouseDragged(mouseX, mouseY);
            return true;
        }
        if (this.activeSlider != null && this.activeSliderRect != null) {
            setSliderFromMouse(this.activeSlider, this.activeSliderRect, mouseX);
            return true;
        }
        if (this.dragPane == Pane.GROUPS) {
            this.groupScroll = this.dragStartScroll - (int) Math.round(mouseY - this.dragStartY);
            buildLayout();
            return true;
        }
        if (this.dragPane == Pane.OPTIONS) {
            this.optionScroll = this.dragStartScroll - (int) Math.round(mouseY - this.dragStartY);
            buildLayout();
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (this.overlay != null) {
            this.overlay.mouseReleased();
        }
        this.activeSlider = null;
        this.activeSliderRect = null;
        this.dragPane = Pane.NONE;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (this.overlay != null) {
            return true;
        }
        if (scrollY == 0) {
            return true;
        }
        if (mouseX < this.dirWidth + DIVIDER_WIDTH) {
            this.groupScroll -= (int) Math.round(scrollY * GROUP_ROW_HEIGHT);
        } else {
            this.optionScroll -= (int) Math.round(scrollY * 24);
        }
        buildLayout();
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.overlay != null) {
            this.overlay.keyPressed(keyCode, scanCode, modifiers);
            if (!this.overlay.isOpen()) {
                this.overlay = null;
            }
            return true;
        }
        if (this.capturingKey != null) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                this.capturingKey = null;
                this.selectedEdit = null;
                return true;
            }
            if (keyCode > 0 && keyCode <= GLFW.GLFW_KEY_LAST
                    && !ClientInputSettings.isModifierKey(keyCode)) {
                this.capturingKey.setKey(ClientInputSettings.packCombo(keyCode, modifiers));
                this.capturingKey = null;
            }
            return true;
        }
        if (this.editingText != null) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                this.editingText = null;
                this.editError = false;
                this.selectedEdit = null;
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                tryCommitText();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_BACKSPACE) {
                if (!this.editBuffer.isEmpty()) {
                    this.editBuffer = this.editBuffer.substring(0, this.editBuffer.length() - 1);
                }
                this.editError = false;
                return true;
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            closeSettings();
            return true;
        }
        boolean toggle = ClientInputSettings.isToggleKey(keyCode, scanCode, modifiers);
        if (toggle && this.ignoreToggleUntilRelease) {
            return true;
        }
        if (toggle || this.minecraft.options.keyInventory.matches(keyCode, scanCode)) {
            closeSettings();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (this.overlay != null) {
            return this.overlay.charTyped(codePoint, modifiers);
        }
        if (this.editingText == null) {
            return super.charTyped(codePoint, modifiers);
        }
        if (!Character.isISOControl(codePoint) && this.editBuffer.length() < 24) {
            this.editBuffer += codePoint;
            this.editError = false;
        }
        return true;
    }

    private void tryCommitText() {
        if (this.editingText == null) {
            return;
        }
        String parsed = this.editingText.parseText(this.editBuffer);
        if (parsed == null) {
            this.editError = true;
            return;
        }
        this.editingText.setText(parsed);
        this.editingText = null;
        this.editBuffer = "";
        this.editError = false;
    }

    private void closeSettings() {
        ClientLoop.onRadialClosed();
        if (this.minecraft != null) {
            this.minecraft.setScreen(null);
        }
    }

    // --- dev hooks --------------------------------------------------------------------------

    public int devSelectedGroup() {
        return this.selectedGroup;
    }

    public int devOptionScroll() {
        return this.optionScroll;
    }

    public int devGroupScroll() {
        return this.groupScroll;
    }

    public int devOptionMaxScroll() {
        return this.optionMaxScroll;
    }

    public int devDirWidth() {
        return this.dirWidth;
    }

    public int devGroupRowTop(int index) {
        buildLayout();
        return index >= 0 && index < this.groupRows.size() ? this.groupRows.get(index).top : -1;
    }

    public int devContentTop() {
        return CONTENT_TOP;
    }

    public ColorPaletteOverlay devOverlay() {
        return this.overlay;
    }

    public SettingOption devEditingText() {
        return this.editingText;
    }

    public SettingOption devCapturingKey() {
        return this.capturingKey;
    }

    public SettingOption devSelectedEdit() {
        return this.selectedEdit;
    }

    public int devRowHighlight(String optionId) {
        buildLayout();
        for (OptionRow row : this.optionRows) {
            if (!row.option.id.equals(optionId)) {
                continue;
            }
            if (row.option == this.editingText || row.option == this.capturingKey) {
                return 0xFFFFFFFF;
            }
            if (row.option == this.selectedEdit) {
                return EDIT_TINT;
            }
            return 0;
        }
        return -1;
    }

    public List<SettingGroup> devGroups() {
        buildLayout();
        return this.groups;
    }

    public OptionRow devOptionRow(String optionId) {
        buildLayout();
        for (OptionRow row : this.optionRows) {
            if (row.option.id.equals(optionId)) {
                return row;
            }
        }
        return null;
    }

    public ControlHit devControlHit(String optionId, HitKind kind, String value) {
        buildLayout();
        for (OptionRow row : this.optionRows) {
            if (!row.option.id.equals(optionId)) {
                continue;
            }
            for (ControlHit hit : row.hits) {
                if (hit.kind == kind && (value == null || value.equals(hit.value))) {
                    return hit;
                }
            }
        }
        return null;
    }
}
