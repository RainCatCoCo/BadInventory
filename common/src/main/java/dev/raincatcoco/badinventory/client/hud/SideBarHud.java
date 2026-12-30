package dev.raincatcoco.badinventory.client.hud;

import dev.raincatcoco.badinventory.api.radial.Radial;
import dev.raincatcoco.badinventory.api.radial.RadialOption;
import dev.raincatcoco.badinventory.client.ClientConfig;
import dev.raincatcoco.badinventory.client.ClientInputSettings;
import dev.raincatcoco.badinventory.client.ClientState;
import dev.raincatcoco.badinventory.client.radial.BuiltInRadials;
import dev.raincatcoco.badinventory.client.radial.RadialLock;
import dev.raincatcoco.badinventory.core.BorrowService;
import dev.raincatcoco.badinventory.core.CountFormat;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import dev.raincatcoco.badinventory.client.settings.WheelStyleSettings;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Draws the 12-slot column on the left edge. Slot pixels come from the mod's optional GUI
 * textures when a resource pack supplies them, otherwise from the vanilla hotbar sprites.
 */
public final class SideBarHud {
    /** Largest slot the column uses; smaller windows shrink it (see {@link #slotSize}). */
    private static final int SLOT = 20;
    private static final int MIN_SLOT = 8;
    private static final int COUNT = PlayerBindings.SLOT_COUNT;
    private static final int MARGIN = 4;
    /** Slot numbers match the radial's numerals, a little smaller so they fit the HUD column. */
    private static final float SLOT_LABEL_SCALE = 0.75f;
    /** Vanilla's gray text colour; the drop shadow keeps it readable over bright items. */
    private static final int SLOT_LABEL_COLOR = 0xFFAAAAAA;

    private static int frames;
    private static long hudNanos;
    private static int hudSamples;
    private static long lastRefreshMs;
    private static final int[] counts = new int[COUNT];
    private static final ItemStack[] displays = new ItemStack[COUNT];
    private static final int[] displaySlots = new int[COUNT];
    /** Counts for a locked radial with item presentation and the ITEM selection executor. */
    private static final int[] lockedCounts = new int[COUNT];
    private static Radial cachedLocked;

    private SideBarHud() {
    }

    /** Slot size that lets all twelve slots fit the current GUI height. */
    public static int slotSize(int guiHeight) {
        int available = guiHeight - MARGIN * 2;
        return net.minecraft.util.Mth.clamp(available / COUNT, MIN_SLOT, SLOT);
    }

    /**
     * Top of the 12-slot column in GUI pixels. The radial screen uses this too: its gather
     * animation has to start where the real column is.
     */
    public static int columnTop(int guiHeight, int slotSize) {
        int block = slotSize * COUNT;
        int top = Math.max(0, (guiHeight - block) / 2 + ClientConfig.hudYOffset());
        return top;
    }

    /** The radial replaces the side bar once it is actually shown (not during the tap window). */
    public static boolean replacedByRadial(net.minecraft.client.gui.screens.Screen screen) {
        return screen instanceof dev.raincatcoco.badinventory.client.RadialScreen radial && radial.isRevealed();
    }

    public static void render(GuiGraphics graphics, DeltaTracker tickCounter) {
        long perfStart = Boolean.getBoolean("badinventory.devPerf") ? dev.raincatcoco.badinventory.client.DevPerf.frameStart() : 0L;
        if (Boolean.getBoolean("badinventory.devTest") && frames++ % 120 == 0) {
            dev.raincatcoco.badinventory.BadInventory.LOGGER.info(
                    "HUD tick: available={} armed={} selected={}",
                    ClientState.isBarAvailable(), ClientState.isArmed(), ClientState.selected());
        }
        if (Boolean.getBoolean("badinventory.devPerf") && dev.raincatcoco.badinventory.client.DevPerf.hidden) {
            dev.raincatcoco.badinventory.client.DevPerf.recordHud(perfStart);
            return;
        }
        if (!ClientState.isBarAvailable() || !ClientConfig.hudVisible()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui) {
            return;
        }
        if (replacedByRadial(minecraft.screen)) {
            // The radial replaces the side bar only once it is actually drawn; while it is still
            // inside the tap window it draws nothing, so the side bar stays (ADR-0029).
            return;
        }

        long startedAt = System.nanoTime();
        // The ordinary item-slot wheel keeps the original binding/count path. A locked radial
        // replaces the side bar's content; its SLOT options render their own icon and (only for
        // item + ITEM selection) a count, while direct-execute bars show icons only.
        Radial locked = ClientState.lockedRadial();
        if (locked != null
                && (locked == BuiltInRadials.itemSlots() || !RadialLock.isLockable(locked))) {
            locked = null;
        }
        refreshCache(minecraft, locked);

        int x = MARGIN;
        int slot = slotSize(graphics.guiHeight());
        int y = columnTop(graphics.guiHeight(), slot);
        SideBarTextures.Selection textures = WheelStyleSettings.sidebarTextures(minecraft.getResourceManager());

        graphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);
        // Scope blending to the slot sprites, the same way vanilla's renderItemHotbar does:
        // GuiGraphics#blitSprite does not enable blend itself, and vanilla disables it again
        // before renderSlot draws the items.
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        // A direct-execute locked bar must not show a selection frame even if a stale server sync
        // briefly still reports an old selected index.
        int selectedForFrame = locked != null && RadialLock.isDirectExecute(locked)
                ? -1 : ClientState.selected();
        textures.drawSidebar(graphics, x, y, slot, selectedForFrame);
        // From here on leave blending exactly as vanilla leaves it before renderSlot: off.
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();

        if (locked == null) {
            for (int i = 0; i < COUNT; i++) {
                int slotY = y + i * slot;
                ItemStack reference = ClientState.bindings().get(i);
                if (!reference.isEmpty() && !Boolean.getBoolean("badinventory.devNoItems")) {
                    ItemStack display = displays[i];
                    if (display == null || display.isEmpty()) {
                        display = reference;
                    }
                    graphics.renderItem(display, x + (slot - 16) / 2, slotY + (slot - 16) / 2);
                }
            }
        } else {
            // Option renderers (notably GRAPHIC blits) assume GUI alpha blending like the radial.
            com.mojang.blaze3d.systems.RenderSystem.enableBlend();
            com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
            for (int i = 0; i < COUNT; i++) {
                RadialOption option = locked.option(i);
                if (option == null) {
                    continue;
                }
                graphics.pose().pushPose();
                graphics.pose().translate(x + slot / 2.0f, y + i * slot + slot / 2.0f, 0.0f);
                option.render(graphics, slot, false, 0.0f);
                graphics.pose().popPose();
            }
            com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        }

        // All items are already queued; draw the labels as a separate vanilla shaded-text pass.
        graphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);
        if (locked == null) {
            for (int i = 0; i < COUNT; i++) {
                if (ClientState.bindings().get(i).isEmpty()) {
                    continue;
                }
                drawCount(graphics, x, y + i * slot, slot, counts[i]);
            }
        } else if (RadialLock.showsCounts(locked)) {
            for (int i = 0; i < COUNT; i++) {
                if (locked.option(i) != null) {
                    drawCount(graphics, x, y + i * slot, slot, lockedCounts[i]);
                }
            }
        }

        // Position labels go in the top-right corner of every slot, matching the radial's
        // numerals. In the armed state the F-key prefix shows why the column is listening.
        boolean armed = ClientState.isArmed();
        for (int i = 0; i < COUNT; i++) {
            drawSlotLabel(graphics, minecraft, x, y + i * slot, slot, i, armed);
        }

        // drawString queued the count text in the managed GuiGraphics batch. When Xaero's
        // Minimap and World Map are installed together, the latter takes over the minimap and
        // leaves GL_BLEND disabled for the next HUD layer. An implicit flush (setColor() or the
        // frame's final flush) would then submit that text with blend off and drop the white
        // glyphs. Submit our batch here, with the standard GUI alpha blend explicitly enabled.
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        graphics.flush();
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        graphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);
        if (Boolean.getBoolean("badinventory.devPerf")) {
            dev.raincatcoco.badinventory.client.DevPerf.recordHud(perfStart);
        }
        hudNanos += System.nanoTime() - startedAt;
        if (Boolean.getBoolean("badinventory.devTest") && ++hudSamples % 60 == 0) {
            dev.raincatcoco.badinventory.BadInventory.LOGGER.info(
                    "[devTest] hud cost: avgMicros={} samples={}", (hudNanos / 1000.0) / hudSamples, hudSamples);
        }
    }

    /**
     * Armed slots show the actual configured key name at the left edge; idle slots keep their
     * right-aligned slot number (the old hard-coded "F" prefix is gone).
     */
    public static String slotLabel(int index, boolean armed) {
        return armed ? ClientInputSettings.slotPrompt(index) : String.valueOf(index + 1);
    }

    /**
     * 0.75 of the radial's font size; only very small slots (or a three-character armed label in
     * a narrow slot) shrink further so the label stays inside {@code slotPx - 3} pixels.
     */
    static float slotLabelScale(int slotPx, int textWidth) {
        float available = Math.max(1.0f, slotPx - 3.0f);
        return Math.min(SLOT_LABEL_SCALE, available / Math.max(1, textWidth));
    }

    static int slotLabelColor() {
        return SLOT_LABEL_COLOR;
    }

    private static void drawSlotLabel(GuiGraphics graphics, Minecraft minecraft, int slotX, int slotY,
                                      int slotPx, int index, boolean armed) {
        String text = slotLabel(index, armed);
        int textWidth = minecraft.font.width(text);
        float scale = armed
                ? CountFormat.countScale(slotPx, textWidth)
                : slotLabelScale(slotPx, textWidth);
        float drawX = armed ? slotX + 2 : slotX + slotPx - 2 - textWidth * scale;
        float drawY = slotY + 2.0f;
        graphics.pose().pushPose();
        graphics.pose().translate(drawX, drawY, 180.0f);
        graphics.pose().scale(scale, scale, 1.0f);
        graphics.drawString(minecraft.font, text, 0, 0, SLOT_LABEL_COLOR, true);
        graphics.pose().popPose();
    }

    /**
     * Draw the count as a plain shaded string at absolute screen coordinates, above the item.
     * Labels wider than a slot (three-digit and compact counts) are scaled down by just enough
     * to fit; shorter labels keep full size. When both Xaero mods are present, the world-map-
     * backed minimap leaves a depth state in which the old z=200/300 text has no visible pixels
     * at all; z=180 is above the item geometry and still visible in that environment. Its queued
     * batch is flushed with blending explicitly enabled in {@link #render}.
     */
    private static void drawCount(GuiGraphics graphics, int x, int slotY, int slot, int total) {
        Minecraft minecraft = Minecraft.getInstance();
        total = Math.max(0, total);
        String text = dev.raincatcoco.badinventory.core.CountFormat.compact(total);
        int textWidth = minecraft.font.width(text);
        float scale = dev.raincatcoco.badinventory.core.CountFormat.countScale(slot, textWidth);
        graphics.pose().pushPose();
        graphics.pose().translate(x + slot - 1 - textWidth * scale,
                slotY + slot - 8.0f * scale, 180.0f);
        graphics.pose().scale(scale, scale, 1.0f);
        graphics.drawString(minecraft.font, text, 0, 0, 0xFFFFFFFF, true);
        graphics.pose().popPose();
    }

    /**
     * One inventory scan per 200ms for all twelve bindings instead of two scans per slot per frame.
     */
    private static void refreshCache(Minecraft minecraft, Radial locked) {
        long now = System.currentTimeMillis();
        if (now - lastRefreshMs < 200 && locked == cachedLocked) {
            return;
        }
        lastRefreshMs = now;
        cachedLocked = locked;
        Inventory inventory = minecraft.player.getInventory();
        PlayerBindings bindings = ClientState.bindings();
        for (int i = 0; i < COUNT; i++) {
            // The server owns the unified view; a carried backpack's contents never reach the
            // client on their own, so its counts win whenever they have arrived. The main
            // inventory is always locally known though: keep that value as a floor so a delayed
            // or zero server snapshot cannot hide an item the player can see in their inventory.
            int local = BorrowService.countFor(inventory, bindings, i);
            counts[i] = dev.raincatcoco.badinventory.core.SyncedCounts.effectiveCount(
                    local, dev.raincatcoco.badinventory.core.SyncedCounts.get(i),
                    dev.raincatcoco.badinventory.core.SyncedCounts.valid());
            displays[i] = BorrowService.resolveFor(inventory, bindings, i);
        }
        if (locked != null) {
            for (int i = 0; i < COUNT; i++) {
                RadialOption option = locked.option(i);
                ItemStack stack = option == null ? null : option.itemStack();
                lockedCounts[i] = stack == null || stack.isEmpty()
                        ? 0 : Math.max(0, BorrowService.count(inventory, stack));
            }
        } else {
            java.util.Arrays.fill(lockedCounts, 0);
        }
        if (Boolean.getBoolean("badinventory.devTest")) {
            // Proves whether the client's own copy of a carried backpack has real contents: the
            // unified view is resolved client-side for HUD counts and for the inventory pages.
            boolean applies = dev.raincatcoco.badinventory.api.InventoryMergeApi.applies(inventory);
            int stacks = applies
                    ? dev.raincatcoco.badinventory.api.InventoryMergeApi.stacks(inventory).size()
                    : 0;
            if (applies != lastLogApplied || stacks != lastLogStacks) {
                lastLogApplied = applies;
                lastLogStacks = stacks;
                dev.raincatcoco.badinventory.BadInventory.LOGGER.info(
                        "[devTest] client unified view: applies={} extraStacks={}", applies, stacks);
            }
        }
    }

    private static boolean lastLogApplied;
    private static int lastLogStacks = -1;
}
