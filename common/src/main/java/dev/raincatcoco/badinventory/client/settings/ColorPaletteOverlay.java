package dev.raincatcoco.badinventory.client.settings;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

/**
 * Overlay-invoked RGB colour picker used by {@link SettingOption.Kind#OVERLAY} options.
 * It provides a full-hue palette, RGB gradient bars, quick swatches and a hex-code input.
 */
public final class ColorPaletteOverlay {
    private static final int[] SWATCHES = {
            0x000000, 0x404040, 0x808080, 0xB0B0B0, 0xFFFFFF, 0x8B4513,
            0xFF0000, 0xFF5555, 0xFF8800, 0xFFAA00, 0xFFFF00, 0xCCCC00,
            0x00AA00, 0x55DD55, 0x00AAAA, 0x00FFFF, 0x0055FF, 0x5599FF,
            0x0000AA, 0x5500AA, 0xAA00FF, 0xFF00FF, 0xFF66AA, 0x8B008B
    };
    private static final int PANEL_W = 330;
    private static final int PANEL_H = 220;
    private static final int HEX_FIELD_H = 14;
    private static final int BUTTON_H = 16;

    private final SettingOption option;
    private final boolean alphaMode;
    private int red;
    private int green;
    private int blue;
    private int alpha = 0xFF;
    private String hexBuffer;
    private boolean hexFocused = true;
    private boolean replaceOnType = true;
    private boolean hexError;
    private boolean open = true;
    private int drag = -1; // 0..2 RGB bar, 3 palette, -1 none

    private int panelX;
    private int panelY;
    private int panelWidth;
    private final SettingsScreen.Rect[] rgbBars = new SettingsScreen.Rect[3];
    private final SettingsScreen.Rect[] swatchRects = new SettingsScreen.Rect[SWATCHES.length];
    private SettingsScreen.Rect paletteRect;
    private SettingsScreen.Rect hexRect;
    private SettingsScreen.Rect confirmRect;
    private SettingsScreen.Rect cancelRect;

    public ColorPaletteOverlay(SettingOption option) {
        this.option = option;
        String raw = option.text() == null ? "#FFFFFF" : option.text().trim();
        String bare = raw.startsWith("#") ? raw.substring(1) : raw;
        this.alphaMode = bare.length() == 8;
        try {
            int value = (int) Long.parseUnsignedLong(bare, 16);
            if (alphaMode) {
                this.alpha = (value >>> 24) & 0xFF;
                this.red = (value >>> 16) & 0xFF;
                this.green = (value >>> 8) & 0xFF;
                this.blue = value & 0xFF;
            } else {
                this.red = (value >>> 16) & 0xFF;
                this.green = (value >>> 8) & 0xFF;
                this.blue = value & 0xFF;
            }
        } catch (RuntimeException ignored) {
            this.red = 0xFF;
            this.green = 0xFF;
            this.blue = 0xFF;
        }
        this.hexBuffer = output();
    }

    public boolean isOpen() {
        return open;
    }

    private void layout(int screenWidth, int screenHeight) {
        this.panelWidth = Math.min(PANEL_W, Math.max(250, screenWidth - 20));
        this.panelX = (screenWidth - panelWidth) / 2;
        this.panelY = Math.max(0, (screenHeight - PANEL_H) / 2);

        int px = panelX + 10;
        int py = panelY + 22;
        this.paletteRect = new SettingsScreen.Rect(px, py, px + 144, py + 72);

        int hx = panelX + 166;
        int hy = panelY + 62;
        this.hexRect = new SettingsScreen.Rect(hx, hy, Math.max(hx + 40, panelX + panelWidth - 10), hy + HEX_FIELD_H);

        for (int i = 0; i < 3; i++) {
            int y = panelY + 102 + i * 17;
            this.rgbBars[i] = new SettingsScreen.Rect(panelX + 28, y, panelX + panelWidth - 42, y + 7);
        }
        int cols = 12;
        int sw = 20;
        int gap = 4;
        for (int i = 0; i < SWATCHES.length; i++) {
            int row = i / cols;
            int col = i % cols;
            int x = panelX + 10 + col * (sw + gap);
            int y = panelY + 158 + row * 15;
            this.swatchRects[i] = new SettingsScreen.Rect(x, y, x + sw, y + 12);
        }
        int by = panelY + 196;
        this.cancelRect = new SettingsScreen.Rect(panelX + panelWidth - 66, by,
                panelX + panelWidth - 10, by + BUTTON_H);
        this.confirmRect = new SettingsScreen.Rect(panelX + panelWidth - 124, by,
                panelX + panelWidth - 72, by + BUTTON_H);
    }

    public void render(GuiGraphics graphics, int mouseX, int mouseY, int screenWidth, int screenHeight) {
        layout(screenWidth, screenHeight);
        Minecraft minecraft = Minecraft.getInstance();
        // dev4 backdrop and translucent panel; the settings text is suppressed by SettingsScreen.
        graphics.fill(0, 0, screenWidth, screenHeight, 0x66000000);
        graphics.fill(panelX - 1, panelY - 1, panelX + panelWidth + 1, panelY + PANEL_H + 1, 0xFFE0E0E0);
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + PANEL_H, 0xF0000000);
        graphics.drawString(minecraft.font, Component.literal("选择颜色"), panelX + 10, panelY + 7,
                0xFFFFFFFF, true);

        drawPalette(graphics);
        // preview
        int previewX = panelX + 166;
        int previewY = panelY + 24;
        graphics.fill(previewX - 1, previewY - 1, previewX + 57, previewY + 29, 0xFFBBBBBB);
        graphics.fill(previewX, previewY, previewX + 56, previewY + 28, 0xFF000000 | rgb());
        graphics.drawString(minecraft.font, "颜色编码", previewX, panelY + 52, 0xFFCCCCCC, true);

        graphics.fill(hexRect.x1(), hexRect.y1(), hexRect.x2(), hexRect.y2(),
                hexFocused ? 0xFF303030 : 0xFF181818);
        if (hexFocused) {
            graphics.fill(hexRect.x1(), hexRect.y1(), hexRect.x2(), hexRect.y1() + 1, 0xFFFFFFFF);
            graphics.fill(hexRect.x1(), hexRect.y2() - 1, hexRect.x2(), hexRect.y2(), 0xFFFFFFFF);
            graphics.fill(hexRect.x1(), hexRect.y1(), hexRect.x1() + 1, hexRect.y2(), 0xFFFFFFFF);
            graphics.fill(hexRect.x2() - 1, hexRect.y1(), hexRect.x2(), hexRect.y2(), 0xFFFFFFFF);
        }
        graphics.drawString(minecraft.font, hexBuffer, hexRect.x1() + 3, hexRect.y1() + 3,
                hexError ? 0xFFFF6666 : 0xFFFFFFFF, true);
        if (hexFocused && (System.currentTimeMillis() / 500L) % 2 == 0) {
            int caret = Math.min(hexRect.x2() - 5, hexRect.x1() + 3 + minecraft.font.width(hexBuffer));
            graphics.fill(caret, hexRect.y1() + 3, caret + 1, hexRect.y2() - 3, 0xFFFFFFFF);
        }

        for (int i = 0; i < 3; i++) {
            graphics.drawString(minecraft.font, i == 0 ? "R" : i == 1 ? "G" : "B",
                    panelX + 10, rgbBars[i].y1() - 1, 0xFFFFFFFF, true);
            drawRgbBar(graphics, i);
            graphics.drawString(minecraft.font, String.valueOf(channel(i)),
                    rgbBars[i].x2() + 4, rgbBars[i].y1() - 1, 0xFFFFFFFF, true);
        }
        for (int i = 0; i < SWATCHES.length; i++) {
            SettingsScreen.Rect r = swatchRects[i];
            graphics.fill(r.x1() - 1, r.y1() - 1, r.x2() + 1, r.y2() + 1, 0xFF888888);
            graphics.fill(r.x1(), r.y1(), r.x2(), r.y2(), 0xFF000000 | SWATCHES[i]);
        }
        drawButton(graphics, confirmRect, "确定");
        drawButton(graphics, cancelRect, "取消");
    }

    private void drawPalette(GuiGraphics graphics) {
        int cols = 48;
        int rows = 24;
        int w = paletteRect.x2() - paletteRect.x1();
        int h = paletteRect.y2() - paletteRect.y1();
        for (int row = 0; row < rows; row++) {
            int y1 = paletteRect.y1() + row * h / rows;
            int y2 = paletteRect.y1() + (row + 1) * h / rows;
            float value = 1.0f - (row / (float) (rows - 1)) * 0.85f;
            for (int col = 0; col < cols; col++) {
                int x1 = paletteRect.x1() + col * w / cols;
                int x2 = paletteRect.x1() + (col + 1) * w / cols;
                int color = hsvToRgb(col / (float) (cols - 1), 1.0f, value);
                graphics.fill(x1, y1, Math.max(x1 + 1, x2), y2, 0xFF000000 | color);
            }
        }
        graphics.fill(paletteRect.x1() - 1, paletteRect.y1() - 1, paletteRect.x2() + 1,
                paletteRect.y1(), 0xFFE0E0E0);
        graphics.fill(paletteRect.x1() - 1, paletteRect.y2(), paletteRect.x2() + 1,
                paletteRect.y2() + 1, 0xFFE0E0E0);
        graphics.fill(paletteRect.x1() - 1, paletteRect.y1(), paletteRect.x1(),
                paletteRect.y2(), 0xFFE0E0E0);
        graphics.fill(paletteRect.x2(), paletteRect.y1(), paletteRect.x2() + 1,
                paletteRect.y2(), 0xFFE0E0E0);
    }

    private void drawRgbBar(GuiGraphics graphics, int channel) {
        SettingsScreen.Rect r = rgbBars[channel];
        int segments = 64;
        int width = r.x2() - r.x1();
        for (int i = 0; i < segments; i++) {
            int x1 = r.x1() + i * width / segments;
            int x2 = r.x1() + (i + 1) * width / segments;
            int amount = Math.round(i * 255.0f / (segments - 1));
            int r0 = channel == 0 ? amount : red;
            int g0 = channel == 1 ? amount : green;
            int b0 = channel == 2 ? amount : blue;
            graphics.fill(x1, r.y1(), Math.max(x1 + 1, x2), r.y2(), 0xFF000000 | (r0 << 16) | (g0 << 8) | b0);
        }
        int value = channel(channel);
        int knobX = r.x1() + Math.round(width * value / 255.0f);
        graphics.fill(knobX - 1, r.y1() - 2, knobX + 2, r.y2() + 2, 0xFFFFFFFF);
    }

    private void drawButton(GuiGraphics graphics, SettingsScreen.Rect r, String label) {
        graphics.fill(r.x1(), r.y1(), r.x2(), r.y2(), 0xFF505050);
        graphics.fill(r.x1(), r.y1(), r.x2(), r.y1() + 1, 0xFFE0E0E0);
        graphics.fill(r.x1(), r.y2() - 1, r.x2(), r.y2(), 0xFFE0E0E0);
        graphics.fill(r.x1(), r.y1(), r.x1() + 1, r.y2(), 0xFFE0E0E0);
        graphics.fill(r.x2() - 1, r.y1(), r.x2(), r.y2(), 0xFFE0E0E0);
        Minecraft minecraft = Minecraft.getInstance();
        graphics.drawString(minecraft.font, label,
                (r.x1() + r.x2() - minecraft.font.width(label)) / 2, r.y1() + 4, 0xFFFFFFFF, true);
    }

    private int channel(int index) {
        return switch (index) {
            case 0 -> red;
            case 1 -> green;
            case 2 -> blue;
            default -> 0;
        };
    }

    private void setChannel(int index, int value) {
        value = Mth.clamp(value, 0, 255);
        switch (index) {
            case 0 -> red = value;
            case 1 -> green = value;
            case 2 -> blue = value;
            default -> {
            }
        }
    }

    private int rgb() {
        return (red << 16) | (green << 8) | blue;
    }

    private String output() {
        if (alphaMode) {
            return String.format(java.util.Locale.ROOT, "#%02X%02X%02X%02X", alpha, red, green, blue);
        }
        return String.format(java.util.Locale.ROOT, "#%02X%02X%02X", red, green, blue);
    }

    private void syncHexFromRgb() {
        hexBuffer = output();
        hexError = false;
    }

    private boolean applyHexBuffer() {
        String raw = hexBuffer == null ? "" : hexBuffer.trim();
        if (raw.startsWith("#")) {
            raw = raw.substring(1);
        }
        if (raw.length() != 6 && raw.length() != 8) {
            hexError = true;
            return false;
        }
        try {
            int value = (int) Long.parseUnsignedLong(raw, 16);
            if (raw.length() == 8) {
                alpha = alphaMode ? (value >>> 24) & 0xFF : 0xFF;
                red = (value >>> 16) & 0xFF;
                green = (value >>> 8) & 0xFF;
                blue = value & 0xFF;
            } else {
                red = (value >>> 16) & 0xFF;
                green = (value >>> 8) & 0xFF;
                blue = value & 0xFF;
                if (alphaMode) {
                    alpha = 0xFF;
                }
            }
            hexError = false;
            syncHexFromRgb();
            return true;
        } catch (RuntimeException invalid) {
            hexError = true;
            return false;
        }
    }

    private void setFromPalette(double mouseX, double mouseY) {
        float hue = (float) Mth.clamp((mouseX - paletteRect.x1()) / Math.max(1.0, paletteRect.x2() - paletteRect.x1()), 0.0, 1.0);
        float value = 1.0f - (float) Mth.clamp((mouseY - paletteRect.y1())
                / Math.max(1.0, paletteRect.y2() - paletteRect.y1()), 0.0, 1.0) * 0.85f;
        int color = hsvToRgb(hue, 1.0f, value);
        red = (color >>> 16) & 0xFF;
        green = (color >>> 8) & 0xFF;
        blue = color & 0xFF;
        syncHexFromRgb();
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
        layout(screenWidth, screenHeight);
        if (!open) {
            return false;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            open = false;
            return true;
        }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return true;
        }
        if (confirmRect.contains(mouseX, mouseY)) {
            if (applyHexBuffer()) {
                option.setText(output());
                open = false;
            }
            return true;
        }
        if (cancelRect.contains(mouseX, mouseY)) {
            open = false;
            return true;
        }
        if (hexRect.contains(mouseX, mouseY)) {
            hexFocused = true;
            replaceOnType = true;
            return true;
        }
        if (!panelContains(mouseX, mouseY)) {
            open = false;
            return true;
        }
        hexFocused = false;
        replaceOnType = false;
        for (int i = 0; i < SWATCHES.length; i++) {
            if (swatchRects[i].contains(mouseX, mouseY)) {
                int color = SWATCHES[i];
                red = (color >>> 16) & 0xFF;
                green = (color >>> 8) & 0xFF;
                blue = color & 0xFF;
                syncHexFromRgb();
                return true;
            }
        }
        if (paletteRect.contains(mouseX, mouseY)) {
            drag = 3;
            setFromPalette(mouseX, mouseY);
            return true;
        }
        for (int i = 0; i < 3; i++) {
            SettingsScreen.Rect r = rgbBars[i];
            if (r.contains(mouseX, mouseY) || (mouseX >= r.x1() && mouseX <= r.x2()
                    && mouseY >= r.y1() - 3 && mouseY <= r.y2() + 3)) {
                drag = i;
                setFromRgbBar(i, mouseX);
                return true;
            }
        }
        return true;
    }

    public boolean mouseDragged(double mouseX, double mouseY) {
        if (!open || drag < 0) {
            return false;
        }
        if (drag == 3) {
            setFromPalette(mouseX, mouseY);
        } else {
            setFromRgbBar(drag, mouseX);
        }
        return true;
    }

    public void mouseReleased() {
        drag = -1;
    }

    private boolean panelContains(double x, double y) {
        return x >= panelX && x < panelX + panelWidth && y >= panelY && y < panelY + PANEL_H;
    }

    private void setFromRgbBar(int index, double mouseX) {
        SettingsScreen.Rect r = rgbBars[index];
        double fraction = Mth.clamp((mouseX - r.x1()) / Math.max(1.0, r.x2() - r.x1()), 0.0, 1.0);
        setChannel(index, (int) Math.round(fraction * 255.0));
        syncHexFromRgb();
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!open) {
            return false;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            open = false;
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            if (applyHexBuffer()) {
                option.setText(output());
                open = false;
            }
            return true;
        }
        if (hexFocused && keyCode == GLFW.GLFW_KEY_BACKSPACE) {
            if (replaceOnType) {
                hexBuffer = "";
                replaceOnType = false;
            } else if (!hexBuffer.isEmpty()) {
                hexBuffer = hexBuffer.substring(0, hexBuffer.length() - 1);
            }
            hexError = false;
            return true;
        }
        if (hexFocused && keyCode == GLFW.GLFW_KEY_A
                && (modifiers & GLFW.GLFW_MOD_CONTROL) != 0) {
            replaceOnType = true;
            return true;
        }
        return true;
    }

    public boolean charTyped(char codePoint, int modifiers) {
        if (!open || !hexFocused) {
            return false;
        }
        boolean valid = (codePoint >= '0' && codePoint <= '9')
                || (codePoint >= 'a' && codePoint <= 'f')
                || (codePoint >= 'A' && codePoint <= 'F')
                || codePoint == '#';
        if (!valid) {
            return true;
        }
        if (replaceOnType) {
            hexBuffer = "";
            replaceOnType = false;
        }
        if (hexBuffer.length() < 9) {
            hexBuffer += codePoint;
        }
        hexError = false;
        return true;
    }

    public boolean isHexFocused() {
        return hexFocused;
    }

    public int rgbValue() {
        return rgb();
    }

    public String hexBuffer() {
        return hexBuffer;
    }

    // --- dev hooks --------------------------------------------------------------------------

    public void devLayout(int screenWidth, int screenHeight) {
        layout(screenWidth, screenHeight);
    }

    public SettingsScreen.Rect devPaletteRect() {
        return paletteRect;
    }

    public SettingsScreen.Rect devHexRect() {
        return hexRect;
    }

    public SettingsScreen.Rect devConfirmRect() {
        return confirmRect;
    }

    public SettingsScreen.Rect devCancelRect() {
        return cancelRect;
    }

    public SettingsScreen.Rect devRgbBarRect(int channel) {
        return rgbBars[channel];
    }

    public SettingsScreen.Rect devSwatchRect(int index) {
        return swatchRects[index];
    }

    public static int swatchColor(int index) {
        return SWATCHES[index];
    }

    public static int swatchCount() {
        return SWATCHES.length;
    }

    public static int hsvToRgb(float hue, float saturation, float value) {
        float h = (hue - (float) Math.floor(hue)) * 6.0f;
        int sector = (int) Math.floor(h);
        float f = h - sector;
        float p = value * (1.0f - saturation);
        float q = value * (1.0f - saturation * f);
        float t = value * (1.0f - saturation * (1.0f - f));
        return switch (sector % 6) {
            case 0 -> pack(value, t, p);
            case 1 -> pack(q, value, p);
            case 2 -> pack(p, value, t);
            case 3 -> pack(p, q, value);
            case 4 -> pack(t, p, value);
            default -> pack(value, p, q);
        };
    }

    private static int pack(float r, float g, float b) {
        return (Math.round(r * 255.0f) << 16) | (Math.round(g * 255.0f) << 8)
                | Math.round(b * 255.0f);
    }
}
