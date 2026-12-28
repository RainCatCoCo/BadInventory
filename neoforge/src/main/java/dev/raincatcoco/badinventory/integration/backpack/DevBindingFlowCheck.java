package dev.raincatcoco.badinventory.integration.backpack;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.client.ClientState;
import dev.raincatcoco.badinventory.client.RadialMenu;
import dev.raincatcoco.badinventory.client.RadialScreen;
import dev.raincatcoco.badinventory.client.binding.ItemPicker;
import dev.raincatcoco.badinventory.net.BindItemPayload;
import dev.raincatcoco.badinventory.net.ClearAllPayload;
import dev.raincatcoco.badinventory.platform.PlatformHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.glfw.GLFW;

/**
 * Dev harness for the chooser's two slot gestures ({@code -Dbadinventory.devBinding=true}):
 *
 * <ol>
 *   <li>Middle-click binds the clicked item, keeps the chooser open and scrolls clockwise to the
 *       next empty slot (skipping filled ones, wrapping round);</li>
 *   <li>Left-click binds and closes the chooser, and the bound slot stays the selection until the
 *       mouse is dragged onto a different ring slot.</li>
 * </ol>
 *
 * <p>Slots 3 and 5 are left empty and the other ten hold distinct items; the clicked quartz cell is
 * the one the dev fixture puts in the inventory. Every bind goes through the real radial methods
 * and the real server, so the client's binding mirror is asserted too.</p>
 */
@EventBusSubscriber(modid = BadInventory.MOD_ID, value = Dist.CLIENT)
public final class DevBindingFlowCheck {
    /** Zero-based side slots filled for the fixture; 2 and 4 (slots 3 and 5) stay empty. */
    private static final int[] FILLED = {0, 1, 3, 5, 6, 7, 8, 9, 10, 11};
    private static final Item[] FILLERS = {
            Items.DIRT, Items.COBBLESTONE, Items.OAK_PLANKS, Items.GLASS, Items.IRON_INGOT,
            Items.GOLD_INGOT, Items.DIAMOND, Items.EMERALD, Items.COAL, Items.REDSTONE};

    private static int ticks;
    private static int wait;
    private static int phase;
    private static int quartzCell = -1;
    private static double clickX;
    private static double clickY;
    private static int hoverBefore = -1;
    private static int wheelBefore = -1;
    private static int bottomY = -1;
    private static int topY = -1;

    private DevBindingFlowCheck() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("badinventory.devBinding")) {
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
            PlatformHolder.get().sendToServer(new ClearAllPayload());
            log("binding flow: cleared all bindings for the fixture");
            next(1, 20);
        } else if (phase == 1) {
            check(countBound() == 0, "the fixture starts with every side slot empty");
            for (int i = 0; i < FILLED.length; i++) {
                PlatformHolder.get().sendToServer(
                        new BindItemPayload(FILLED[i], new ItemStack(FILLERS[i])));
            }
            log("binding flow: filled slots 1,2,4,6,7,8,9,10,11,12; slots 3 and 5 stay empty");
            next(2, 20);
        } else if (phase == 2) {
            boolean fixture = true;
            for (int i = 0; i < FILLED.length; i++) {
                fixture &= ClientState.bindings().get(FILLED[i]).is(FILLERS[i]);
            }
            fixture &= ClientState.bindings().isEmpty(2) && ClientState.bindings().isEmpty(4);
            check(fixture, "the fixture holds ten bindings and leaves slots 3 and 5 empty");
            check(ClientState.selected() == -1, "clearing left no slot selected");
            RadialMenu.open();
            next(3, 3);
        } else if (phase == 3) {
            RadialScreen radial = radial();
            if (radial == null) {
                log("FAIL: the radial did not open for the binding-flow checks");
                phase = 99;
                return;
            }
            radial.devSetMouse(radial.width / 2.0, radial.height / 2.0);
            // A stale centre-wheel choice must not beat the kept slot when the key is released.
            for (int i = 0; i < 4; i++) {
                radial.mouseScrolled(radial.width / 2.0, radial.height / 2.0, 0, 1);
            }
            wheelBefore = radial.devWheelSlot();
            radial.devStartBinding(2);
            next(4, 10);
        } else if (phase == 4) {
            RadialScreen radial = radial();
            if (radial == null || radial.devBindingSlot() != 2) {
                log("FAIL: locking slot 3 did not open the chooser (screen={})", minecraft.screen);
                phase = 99;
                return;
            }
            check(true, "left-clicking slot 3 opens the chooser on slot 3");
            check(!radial.devInventoryOnTop(),
                    "entering at slot 3 (upper half) puts the inventory at the bottom");
            bottomY = radial.devInventoryTopY();
            radial.mouseScrolled(0, 0, 0, -1);
            check(radial.devBindingSlot() == 3, "the wheel switches the locked slot to slot 4");
            check(!radial.devInventoryOnTop() && radial.devInventoryTopY() == bottomY,
                    "switching to a lower-half slot keeps the entry layout (inventory stays at the bottom)");
            radial.mouseScrolled(0, 0, 0, 1);
            check(radial.devBindingSlot() == 2, "the wheel switches the locked slot back to slot 3");
            if (!prepareQuartzCell(radial)) {
                phase = 99;
                return;
            }
            radial.mouseClicked(clickX, clickY, GLFW.GLFW_MOUSE_BUTTON_MIDDLE);
            check(radial.devBindingSlot() == 4,
                    "middle-click binds slot 3 and scrolls to the next empty slot (5)");
            check(radial.devKeptSlot() == -1, "the chooser stays open after a middle-click bind");
            next(5, 10);
        } else if (phase == 5) {
            check(ClientState.bindings().get(2).is(Items.QUARTZ_BLOCK)
                            && ClientState.bindings().isEmpty(4),
                    "the server echoes the middle-click bind (quartz in slot 3, slot 5 still empty)");
            RadialScreen radial = radial();
            if (radial == null || !prepareQuartzCell(radial)) {
                phase = 99;
                return;
            }
            radial.mouseClicked(clickX, clickY, GLFW.GLFW_MOUSE_BUTTON_MIDDLE);
            check(radial.devBindingSlot() == 2,
                    "the second middle-click moves the item and wraps to the slot it just emptied (3)");
            next(6, 10);
        } else if (phase == 6) {
            check(ClientState.bindings().get(4).is(Items.QUARTZ_BLOCK)
                            && ClientState.bindings().isEmpty(2),
                    "the server echoes the swap (quartz in slot 5, slot 3 empty again)");
            RadialScreen radial = radial();
            if (radial == null || !prepareQuartzCell(radial)) {
                phase = 99;
                return;
            }
            radial.mouseClicked(clickX, clickY, GLFW.GLFW_MOUSE_BUTTON_LEFT);
            check(radial.devKeptSlot() == 2, "a left-click bind exits the chooser and keeps slot 3");
            next(7, 10);
        } else if (phase == 7) {
            RadialScreen radial = radial();
            if (radial == null) {
                log("FAIL: the radial closed before the kept-selection checks");
                phase = 99;
                return;
            }
            check(radial.devBindingSlot() == -1, "the chooser is fully closed after a left-click bind");
            check(radial.devKeptSlot() == 2, "slot 3 is still the kept selection");
            check(radial.devHighlight() == 2,
                    "the ring highlights the kept slot even though the cursor sits elsewhere");
            hoverBefore = radial.devHoveredAt(clickX, clickY);
            log("binding flow: cursor would hover slot {} ({}), stale wheel choice = {}",
                    hoverBefore < 0 ? "none" : String.valueOf(hoverBefore + 1),
                    hoverBefore == 2 ? "the kept slot" : "a different slot",
                    wheelBefore < 0 ? "none" : String.valueOf(wheelBefore + 1));
            radial.keyReleased(GLFW.GLFW_KEY_CAPS_LOCK, 0, 0);
            next(8, 10);
        } else if (phase == 8) {
            check(minecraft.screen == null, "releasing the shortcut closes the ring");
            check(ClientState.selected() == 2,
                    "releasing with an unmoved cursor keeps the bound slot selected"
                            + " (hover=" + (hoverBefore + 1) + ", wheel=" + (wheelBefore + 1) + ")");
            RadialMenu.open();
            next(9, 3);
        } else if (phase == 9) {
            RadialScreen radial = radial();
            if (radial == null) {
                log("FAIL: the radial did not reopen for the drag check");
                phase = 99;
                return;
            }
            radial.devStartBinding(2);
            next(10, 10);
        } else if (phase == 10) {
            RadialScreen radial = radial();
            if (radial == null || !prepareQuartzCell(radial)) {
                phase = 99;
                return;
            }
            radial.mouseClicked(clickX, clickY, GLFW.GLFW_MOUSE_BUTTON_LEFT);
            check(radial.devKeptSlot() == 2, "the second left-click bind keeps slot 3 again");
            next(11, 10);
        } else if (phase == 11) {
            RadialScreen radial = radial();
            if (radial == null) {
                log("FAIL: the radial closed before the drag check");
                phase = 99;
                return;
            }
            check(radial.devBindingSlot() == -1 && radial.devKeptSlot() == 2,
                    "slot 3 is still kept while the cursor has not moved");
            double[] other = radial.devSlotCenter(5);
            radial.devSetMouse(other[0], other[1]);
            next(12, 2);
        } else if (phase == 12) {
            RadialScreen radial = radial();
            if (radial == null) {
                log("FAIL: the radial closed before the drag could be checked");
                phase = 99;
                return;
            }
            check(radial.devKeptSlot() == -1, "dragging onto another slot releases the kept slot");
            check(radial.devHighlight() == 5, "slot 6 becomes the highlighted slot after the drag");
            radial.keyReleased(GLFW.GLFW_KEY_CAPS_LOCK, 0, 0);
            next(13, 10);
        } else if (phase == 13) {
            check(minecraft.screen == null && ClientState.selected() == 5,
                    "releasing after the drag selects the hovered slot (6)");
            PlatformHolder.get().sendToServer(new ClearAllPayload());
            next(14, 10);
        } else if (phase == 14) {
            check(countBound() == 0, "the fixture bindings are cleared again");
            RadialMenu.open();
            next(15, 3);
        } else if (phase == 15) {
            RadialScreen radial = radial();
            if (radial == null) {
                log("FAIL: the radial did not reopen for the entry-layout check");
                phase = 99;
                return;
            }
            radial.devStartBinding(5);
            next(16, 10);
        } else if (phase == 16) {
            RadialScreen radial = radial();
            if (radial == null || radial.devBindingSlot() != 5) {
                log("FAIL: locking slot 6 did not open the chooser (screen={})", minecraft.screen);
                phase = 99;
                return;
            }
            check(radial.devInventoryOnTop() && radial.devInventoryTopY() < bottomY,
                    "re-entering at slot 6 (lower half) puts the inventory at the top");
            topY = radial.devInventoryTopY();
            radial.mouseScrolled(0, 0, 0, 1);
            check(radial.devBindingSlot() == 4, "the wheel switches the locked slot to slot 5");
            check(radial.devInventoryOnTop() && radial.devInventoryTopY() == topY,
                    "switching to an upper-half slot keeps the entry layout (inventory stays at the top)");
            radial.keyReleased(GLFW.GLFW_KEY_CAPS_LOCK, 0, 0);
            next(17, 10);
        } else if (phase == 17) {
            check(minecraft.screen == null, "releasing the shortcut closes the ring after the layout check");
            PlatformHolder.get().sendToServer(new ClearAllPayload());
            next(18, 10);
        } else if (phase == 18) {
            check(countBound() == 0, "the fixture bindings are still cleared");
            log("binding flow checks finished");
            phase = 99;
        }
    }

    private static void next(int newPhase, int ticksToWait) {
        phase = newPhase;
        wait = ticksToWait;
    }

    private static RadialScreen radial() {
        return Minecraft.getInstance().screen instanceof RadialScreen radial ? radial : null;
    }

    /** Finds the quartz cell in the picker and puts the harness cursor on it. */
    private static boolean prepareQuartzCell(RadialScreen radial) {
        quartzCell = findQuartzCell();
        if (quartzCell < 0) {
            log("FAIL: the dev inventory holds no quartz block for the picker");
            return false;
        }
        double[] cell = radial.devPickerCellCenter(quartzCell, false);
        clickX = cell[0];
        clickY = cell[1];
        radial.devSetMouse(cell[0], cell[1]);
        return true;
    }

    private static int findQuartzCell() {
        var cells = ItemPicker.inventoryCells();
        for (int i = 0; i < cells.size(); i++) {
            if (cells.get(i).is(Items.QUARTZ_BLOCK)) {
                return i;
            }
        }
        return -1;
    }

    private static int countBound() {
        int bound = 0;
        for (int i = 0; i < dev.raincatcoco.badinventory.core.PlayerBindings.SLOT_COUNT; i++) {
            if (!ClientState.bindings().isEmpty(i)) {
                bound++;
            }
        }
        return bound;
    }

    private static void check(boolean condition, String message) {
        log("{}: {}", condition ? "PASS" : "FAIL", message);
    }

    private static void log(String format, Object... args) {
        BadInventory.LOGGER.info("[devTest] " + format, args);
    }
}
