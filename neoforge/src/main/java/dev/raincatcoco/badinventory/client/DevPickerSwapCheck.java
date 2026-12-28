package dev.raincatcoco.badinventory.client;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.client.binding.ItemPicker;
import dev.raincatcoco.badinventory.core.Bindable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.glfw.GLFW;

/**
 * Dev harness / screenshot fixture for the picker controls ({@code -Ppickerswap} with fake
 * bookmarks): 1/3 turn JEI favourites pages, 2/4 swap the centered and docked sections. The 50 ms
 * clock is frozen so start, half-way and settled layouts can be asserted exactly.
 */
@EventBusSubscriber(modid = BadInventory.MOD_ID, value = Dist.CLIENT)
public final class DevPickerSwapCheck {
    private static final int FIRST_SLOT = 2; // slot 3: upper half -> inventory docked at the bottom
    private static final int SECOND_SLOT = 5; // slot 6: lower half -> inventory docked at the top
    private static final int INVENTORY_HEIGHT = 4 * ItemPicker.CELL;
    private static final int TITLE_END = 4 + ItemPicker.TITLE_HEIGHT;
    private static final int GAP = 4;
    private static final int HEADER = 11;
    /** Space below the bottom-docked JEI grid kept for its lower dashed rule. */
    private static final int BOTTOM_RULE_MARGIN = 6;

    private static int ticks;
    private static int wait;
    private static int phase;

    private static int height;
    private static int defaultRows;
    private static int defaultInventoryTop;
    private static int defaultBookmarkTop;
    private static int defaultDashed;
    private static int defaultOuterDashed;
    private static int swappedInventoryTop;
    private static int swappedBookmarkTop;
    private static int swappedDashed;
    private static int swappedOuterDashed;
    private static int anchorY;

    private DevPickerSwapCheck() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("badinventory.devPickerSwap")) {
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
        RadialScreen radial = radial();
        if (phase == 0) {
            if (ticks < 250 || minecraft.screen != null || !ClientState.isBarAvailable()) {
                return;
            }
            // Dev screenshot fixture: give the local inventory enough distinct bindable stacks
            // that all 36 cells are visibly filled in the swapped (centered) inventory grid.
            int filled = 0;
            for (Item item : BuiltInRegistries.ITEM) {
                ItemStack stack = new ItemStack(item);
                if (!stack.isEmpty() && Bindable.canBind(stack)) {
                    minecraft.player.getInventory().setItem(filled, stack);
                    if (++filled == ItemPicker.INVENTORY_SLOTS) {
                        break;
                    }
                }
            }
            // Keep the screenshot fixture focused on the picker headers and page arrows.
            minecraft.getToasts().clear();
            RadialMenu.open();
            next(1, 3);
        } else if (phase == 1) {
            if (radial == null) {
                fail("the radial did not open");
                return;
            }
            radial.devSetClockNanos(0L);
            radial.devStartBinding(FIRST_SLOT);
            next(2, 8);
        } else if (phase == 2) {
            if (!checkOpen(radial)) {
                return;
            }
            height = radial.height;
            check(ItemPicker.hasBookmarks() && ItemPicker.bookmarkRows() > 4,
                    "the fake-favourites fixture starts with more than four rows (" + ItemPicker.bookmarkRows() + ")");
            check(!radial.devInventoryOnTop(), "entering at slot 3 docks the inventory at the bottom");
            defaultRows = ItemPicker.bookmarkRows();
            defaultInventoryTop = radial.devInventoryTopY();
            defaultBookmarkTop = radial.devBookmarkTopY();
            defaultDashed = radial.devDashedY();
            defaultOuterDashed = radial.devOuterDashedY();
            anchorY = radial.devAnchorY();
            check(defaultInventoryTop == height - 4 - INVENTORY_HEIGHT,
                    "default: inventory hugs the bottom edge");
            check(defaultBookmarkTop < defaultInventoryTop && defaultDashed < defaultInventoryTop,
                    "default: the JEI favourites sit above the bottom-docked inventory");
            check(radial.devOuterDashedY() == defaultBookmarkTop - HEADER - GAP,
                    "default bottom-docked inventory: a dashed rule sits above JEI's upper boundary");
            check(radial.devPickerSwapped() == false
                            && radial.devInventoryVisualTopY() == defaultInventoryTop
                            && radial.devBookmarkVisualTopY() == defaultBookmarkTop,
                    "default: the picker opens unswapped with no animation in flight");
            check(RadialScreen.devPickerLayoutAnimMs() == 50.0f,
                    "the layout swap is specified as a 50 ms transform");

            int pickerX = radial.devPickerX();
            int pickerWidth = ItemPicker.width();
            Minecraft client = Minecraft.getInstance();
            String bookmarkCaption = "JEI 收藏 " + ItemPicker.pageLabel();
            int bookmarkCaptionWidth = client.font.width(bookmarkCaption);
            int bookmarkCaptionX = radial.devBookmarkCaptionX();
            int bookmarkCaptionEnd = bookmarkCaptionX + bookmarkCaptionWidth;
            check(radial.devPreviousArrowX() == pickerX
                            && radial.devNextArrowX() + 10 == pickerX + pickerWidth,
                    "the page arrows sit on the left and right edges of the JEI header");
            check(bookmarkCaptionX == pickerX + (pickerWidth - bookmarkCaptionWidth) / 2,
                    "the JEI caption is centred over the picker grid");
            check(radial.devPreviousArrowX() + 10 < bookmarkCaptionX
                            && radial.devNextArrowX() > bookmarkCaptionEnd,
                    "the left and right page arrows flank the centred JEI caption");
            int inventoryCaptionWidth = client.font.width("物品栏");
            check(radial.devInventoryCaptionX() == pickerX + (pickerWidth - inventoryCaptionWidth) / 2,
                    "the inventory caption is centred over the picker grid");

            int arrowMidY = radial.devArrowY() + 5;
            check(radial.mouseClicked(pickerX + 5, arrowMidY, GLFW.GLFW_MOUSE_BUTTON_LEFT)
                            && ItemPicker.page() == 0 && !radial.devPickerSwapped(),
                    "clicking the far-left page arrow clamps at the first JEI favourites page");
            check(radial.mouseClicked(pickerX + pickerWidth - 5, arrowMidY, GLFW.GLFW_MOUSE_BUTTON_LEFT)
                            && ItemPicker.page() == 1 && !radial.devPickerSwapped(),
                    "clicking the far-right page arrow advances JEI favourites without swapping");
            check(radial.mouseClicked(pickerX + 5, arrowMidY, GLFW.GLFW_MOUSE_BUTTON_LEFT)
                            && ItemPicker.page() == 0 && !radial.devPickerSwapped(),
                    "clicking the far-left page arrow returns to the previous JEI favourites page");

            check(radial.keyPressed(GLFW.GLFW_KEY_3, 0, 0)
                            && ItemPicker.page() == 1 && !radial.devPickerSwapped()
                            && !radial.devPickerLayoutAnimating(),
                    "key 3 (right) turns to the next JEI favourites page without swapping");
            check(radial.keyPressed(GLFW.GLFW_KEY_3, 0, 0)
                            && ItemPicker.page() == ItemPicker.pageCount() - 1
                            && !radial.devPickerSwapped(),
                    "key 3 stays consumed and clamps at the last favourites page");
            check(radial.keyPressed(GLFW.GLFW_KEY_1, 0, 0)
                            && ItemPicker.page() == 0 && !radial.devPickerSwapped(),
                    "key 1 (left) returns to the previous JEI favourites page without swapping");
            check(radial.keyPressed(GLFW.GLFW_KEY_1, 0, 0)
                            && ItemPicker.page() == 0 && !radial.devPickerSwapped(),
                    "key 1 stays consumed and clamps at the first favourites page");

            check(radial.keyPressed(GLFW.GLFW_KEY_4, 0, 0),
                    "key 4 (down) is consumed in the binding screen");
            swappedInventoryTop = radial.devInventoryTopY();
            swappedBookmarkTop = radial.devBookmarkTopY();
            swappedDashed = radial.devDashedY();
            swappedOuterDashed = radial.devOuterDashedY();
            int minInventoryTop = TITLE_END + GAP + HEADER;
            int maxInventoryTop = Math.max(minInventoryTop,
                    swappedDashed - GAP - INVENTORY_HEIGHT);
            int expectedInventoryTop = Math.max(minInventoryTop,
                    Math.min(maxInventoryTop, anchorY - INVENTORY_HEIGHT / 2));
            check(radial.devPickerSwapped() && ItemPicker.bookmarkRows() == 4
                            && ItemPicker.bookmarkRowCap() == 4,
                    "key 4 swaps the layout and reduces JEI to at most four rows per page");
            boolean centered = anchorY - INVENTORY_HEIGHT / 2 >= minInventoryTop
                    && anchorY - INVENTORY_HEIGHT / 2 <= swappedDashed - GAP - INVENTORY_HEIGHT;
            check(swappedInventoryTop == expectedInventoryTop
                            && (!centered || swappedInventoryTop + INVENTORY_HEIGHT / 2 == anchorY)
                            && swappedInventoryTop < defaultInventoryTop,
                    "swapped: the inventory moves up into the centered role (clamped only when the screen is short)");
            check(swappedBookmarkTop == height - BOTTOM_RULE_MARGIN - 4 * ItemPicker.CELL
                            && swappedBookmarkTop + 4 * ItemPicker.CELL == height - BOTTOM_RULE_MARGIN,
                    "swapped: JEI takes the old bottom dock and leaves room for its lower dashed rule");
            check(swappedDashed > swappedInventoryTop + INVENTORY_HEIGHT && swappedDashed < swappedBookmarkTop,
                    "swapped: the dashed rule sits between the centered inventory and docked JEI");
            check(radial.devOuterDashedY() == swappedBookmarkTop + 4 * ItemPicker.CELL + GAP
                            && radial.devOuterDashedY() == height - 2,
                    "swapped bottom JEI: the second dashed rule isolates JEI's lower boundary");
            check(ItemPicker.pageCount() == 3 && ItemPicker.bookmarkCells().size() == 36,
                    "four-row pages hold 36 of the 90 fake favourites (three pages)");

            check(radial.devPickerLayoutAnimating(),
                    "the swap starts a 50 ms transform instead of jumping instantly");
            check(radial.devInventoryVisualTopY() == defaultInventoryTop
                            && radial.devBookmarkVisualTopY() == defaultBookmarkTop
                            && radial.devDashedVisualY() == defaultDashed,
                    "at t=0 the visuals are still at the old layout while the new layout is already logical");

            radial.devSetClockNanos(25_000_000L);
            next(3, 8);
        } else if (phase == 3) {
            if (!checkOpen(radial)) {
                return;
            }
            double eased = 1.0 - 0.5 * 0.5 * 0.5;
            check(near(radial.devInventoryVisualTopY(), lerp(defaultInventoryTop, swappedInventoryTop, eased)),
                    "half-way: the inventory is between its bottom dock and the centered position");
            check(near(radial.devBookmarkVisualTopY(), lerp(defaultBookmarkTop, swappedBookmarkTop, eased))
                            && near(radial.devDashedVisualY(), lerp(defaultDashed, swappedDashed, eased)),
                    "half-way: JEI favourites and the dashed rule move together");
            check(near(radial.devOuterDashedVisualY(),
                            lerp(defaultOuterDashed, swappedOuterDashed, eased)),
                    "half-way: the second (JEI outer edge) dashed rule moves with the swap");
            check(radial.devInventoryTopY() == swappedInventoryTop
                            && radial.devBookmarkTopY() == swappedBookmarkTop,
                    "half-way: hit-testing already uses the target layout");
            radial.devSetClockNanos(50_000_000L);
            next(4, 8);
        } else if (phase == 4) {
            if (!checkOpen(radial)) {
                return;
            }
            check(!radial.devPickerLayoutAnimating()
                            && radial.devInventoryVisualTopY() == swappedInventoryTop
                            && radial.devBookmarkVisualTopY() == swappedBookmarkTop
                            && radial.devDashedVisualY() == swappedDashed
                            && radial.devOuterDashedVisualY() == swappedOuterDashed,
                    "by 50 ms the swapped layout has settled exactly");

            check(radial.keyPressed(GLFW.GLFW_KEY_3, 0, 0)
                            && ItemPicker.page() == 1 && radial.devPickerSwapped()
                            && !radial.devPickerLayoutAnimating(),
                    "key 3 still turns to the next favourites page in the swapped layout");
            check(radial.keyPressed(GLFW.GLFW_KEY_1, 0, 0)
                            && ItemPicker.page() == 0 && radial.devPickerSwapped()
                            && !radial.devPickerLayoutAnimating(),
                    "key 1 still returns a favourites page in the swapped layout without swapping back");

            check(radial.keyPressed(GLFW.GLFW_KEY_2, 0, 0),
                    "key 2 (up) is consumed in the binding screen");
            check(!radial.devPickerSwapped() && ItemPicker.bookmarkRows() == defaultRows
                            && ItemPicker.bookmarkRowCap() == 12,
                    "key 2 swaps back to the default layout and restores the larger page row count");
            check(radial.devPickerLayoutAnimating()
                            && radial.devInventoryVisualTopY() == swappedInventoryTop
                            && radial.devBookmarkVisualTopY() == swappedBookmarkTop,
                    "the reverse swap also starts a 50 ms motion from its current layout");
            radial.devSetClockNanos(75_000_000L);
            next(5, 8);
        } else if (phase == 5) {
            if (!checkOpen(radial)) {
                return;
            }
            double eased = 1.0 - 0.5 * 0.5 * 0.5;
            check(near(radial.devInventoryVisualTopY(), lerp(swappedInventoryTop, defaultInventoryTop, eased))
                            && near(radial.devBookmarkVisualTopY(), lerp(swappedBookmarkTop, defaultBookmarkTop, eased)),
                    "half-way through the reverse swap both sections move back together");
            radial.devSetClockNanos(100_000_000L);
            next(6, 8);
        } else if (phase == 6) {
            if (!checkOpen(radial)) {
                return;
            }
            check(!radial.devPickerLayoutAnimating() && !radial.devPickerSwapped()
                            && radial.devInventoryTopY() == defaultInventoryTop
                            && radial.devBookmarkTopY() == defaultBookmarkTop
                            && radial.devDashedY() == defaultDashed
                            && radial.devInventoryVisualTopY() == defaultInventoryTop
                            && radial.devBookmarkVisualTopY() == defaultBookmarkTop,
                    "by 50 ms after key 2 the default layout is fully restored");
            radial.devSetClockNanos(null);
            radial.onClose();
            next(7, 5);
        } else if (phase == 7) {
            if (minecraft.screen != null) {
                return;
            }
            RadialMenu.open();
            RadialScreen reopened = radial();
            if (reopened == null) {
                fail("the radial did not reopen for the lower-half entry check");
                return;
            }
            reopened.devSetClockNanos(100_000_000L);
            reopened.devStartBinding(SECOND_SLOT);
            next(8, 8);
        } else if (phase == 8) {
            if (!checkOpen(radial)) {
                return;
            }
            check(radial.devInventoryOnTop() && !radial.devPickerSwapped()
                            && ItemPicker.bookmarkRows() == defaultRows,
                    "reopening at slot 6 resets to the default layout with the inventory docked at the top");
            defaultInventoryTop = radial.devInventoryTopY();
            defaultBookmarkTop = radial.devBookmarkTopY();
            defaultDashed = radial.devDashedY();
            defaultOuterDashed = radial.devOuterDashedY();
            anchorY = radial.devAnchorY();
            check(defaultInventoryTop == TITLE_END + GAP + HEADER,
                    "lower-half default: inventory hugs the top edge below its caption");
            check(radial.devOuterDashedY() == defaultBookmarkTop + defaultRows * ItemPicker.CELL + GAP,
                    "default top-docked inventory: a dashed rule sits below JEI's lower boundary");
            check(radial.devDashedY() != radial.devOuterDashedY(),
                    "the between-sections rule and the new JEI edge rule are two distinct lines");

            check(radial.keyPressed(GLFW.GLFW_KEY_2, 0, 0),
                    "key 2 (up) is accepted for the lower-half entry too");
            swappedInventoryTop = radial.devInventoryTopY();
            swappedBookmarkTop = radial.devBookmarkTopY();
            swappedDashed = radial.devDashedY();
            swappedOuterDashed = radial.devOuterDashedY();
            check(radial.devPickerSwapped() && ItemPicker.bookmarkRows() == 4,
                    "key 2 swaps the layout and caps JEI at four rows for the top-docked case");
            check(swappedBookmarkTop == TITLE_END + GAP + HEADER
                            && swappedDashed == swappedBookmarkTop + 4 * ItemPicker.CELL + GAP,
                    "swapped: JEI takes the old top dock just below the title");
            check(radial.devOuterDashedY() == swappedBookmarkTop - HEADER - GAP,
                    "swapped top JEI: the second dashed rule isolates JEI's upper boundary");
            int minInventoryTop = swappedDashed + GAP + HEADER;
            int maxInventoryTop = Math.max(minInventoryTop, height - 4 - INVENTORY_HEIGHT);
            int expectedInventoryTop = Math.max(minInventoryTop,
                    Math.min(maxInventoryTop, anchorY - INVENTORY_HEIGHT / 2));
            check(swappedInventoryTop == expectedInventoryTop
                            && swappedInventoryTop + INVENTORY_HEIGHT / 2 == anchorY,
                    "swapped: the inventory is centered on the lower-half clicked slot axis");
            check(radial.devPickerLayoutAnimating()
                            && radial.devInventoryVisualTopY() == defaultInventoryTop
                            && radial.devBookmarkVisualTopY() == defaultBookmarkTop,
                    "the top-docked swap starts from the old layout at t=0");
            radial.devSetClockNanos(125_000_000L);
            next(9, 8);
        } else if (phase == 9) {
            if (!checkOpen(radial)) {
                return;
            }
            double eased = 1.0 - 0.5 * 0.5 * 0.5;
            check(near(radial.devInventoryVisualTopY(), lerp(defaultInventoryTop, swappedInventoryTop, eased))
                            && near(radial.devBookmarkVisualTopY(), lerp(defaultBookmarkTop, swappedBookmarkTop, eased)),
                    "top-docked swap: half-way both sections are in motion");
            check(near(radial.devOuterDashedVisualY(),
                            lerp(defaultOuterDashed, swappedOuterDashed, eased)),
                    "top-docked swap: half-way the new JEI outer rule is in motion too");
            radial.devSetClockNanos(150_000_000L);
            next(10, 8);
        } else if (phase == 10) {
            if (!checkOpen(radial)) {
                return;
            }
            check(!radial.devPickerLayoutAnimating()
                            && radial.devInventoryVisualTopY() == swappedInventoryTop
                            && radial.devBookmarkVisualTopY() == swappedBookmarkTop
                            && radial.devDashedVisualY() == swappedDashed
                            && radial.devOuterDashedVisualY() == swappedOuterDashed,
                    "top-docked swap: the 50 ms transform has settled");
            log("picker swap checks finished");
            log("PICKER_SWAP_READY (slot 6, inventory centered, JEI docked at top with four rows)");
            phase = 99;
        }
    }

    private static boolean checkOpen(RadialScreen radial) {
        if (radial == null || radial.devBindingSlot() < 0) {
            fail("the radial picker closed unexpectedly");
            return false;
        }
        return true;
    }

    private static RadialScreen radial() {
        return Minecraft.getInstance().screen instanceof RadialScreen radial ? radial : null;
    }

    private static double lerp(double from, double to, double t) {
        return from + (to - from) * t;
    }

    private static boolean near(double actual, double expected) {
        return Math.abs(actual - expected) < 0.02;
    }

    private static void fail(String message) {
        log("FAIL: {}", message);
        phase = 99;
    }

    private static void next(int newPhase, int ticksToWait) {
        phase = newPhase;
        wait = ticksToWait;
    }

    private static void check(boolean condition, String message) {
        log("{}: {}", condition ? "PASS" : "FAIL", message);
    }

    private static void log(String format, Object... args) {
        BadInventory.LOGGER.info("[devTest] " + format, args);
    }
}
