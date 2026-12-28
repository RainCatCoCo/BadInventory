package dev.raincatcoco.badinventory.client;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.net.BindItemPayload;
import dev.raincatcoco.badinventory.net.SelectSlotPayload;
import dev.raincatcoco.badinventory.platform.PlatformHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Dev harness for the radial's remembered selection and 41° selection ring
 * ({@code -Dbadinventory.devRing=true}). The 50 ms motion clock is frozen and advanced explicitly
 * so start, half-way and settled frames can be asserted deterministically even on a slow renderer.
 */
@EventBusSubscriber(modid = BadInventory.MOD_ID, value = Dist.CLIENT)
public final class DevRadialPresentationCheck {
    private static final int OPENED_SLOT = 2; // side slot 3
    private static final int STATIONARY_HOVER = 6; // side slot 7 under the untouched pointer
    private static final int FIRST_RING_SLOT = 6;
    private static final int SECOND_RING_SLOT = 7;
    private static final int AXIS_WRAP_SLOT = 11; // slot 12 at 360° / 0°
    private static final int THIRD_RING_SLOT = 0; // slot 1 at 30°, reached across the 12→1 wrap

    private static int ticks;
    private static int wait;
    private static int phase;
    private static double stationaryX;
    private static double stationaryY;
    private static double centerX;
    private static double centerY;
    private static double wheelRadius;
    private static double wheelOuter;
    private static double deadZone;
    private static double bonus;

    private DevRadialPresentationCheck() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("badinventory.devRing")) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        if (Boolean.getBoolean("badinventory.devRingShot")) {
            if (ticks == 0) {
                phase = 100;
            }
            ticks++;
            if (wait > 0) {
                wait--;
                return;
            }
            showcase(minecraft);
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
            PlatformHolder.get().sendToServer(new SelectSlotPayload(OPENED_SLOT));
            next(1, 12);
        } else if (phase == 1) {
            if (ClientState.selected() != OPENED_SLOT) {
                fail("the server did not select slot 3 before opening (selected="
                        + ClientState.selected() + ")");
                return;
            }
            RadialMenu.open();
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial did not open for the presentation checks");
                return;
            }
            // Freeze visual time at zero. The pointer is already physically on slot 7 when the
            // radial opens, but it has not moved: the remembered slot 3 must win.
            radial.devSetClockNanos(0L);
            double[] elsewhere = radial.devSlotCenter(STATIONARY_HOVER);
            stationaryX = elsewhere[0];
            stationaryY = elsewhere[1];
            radial.devPinOpeningPointer(stationaryX, stationaryY);
            next(2, 4);
        } else if (phase == 2) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial closed before reveal");
                return;
            }
            if (!radial.isRevealed()) {
                return;
            }
            next(3, 3);
        } else if (phase == 3) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial closed before the memory check");
                return;
            }
            check(radial.devOpenedSlot() == OPENED_SLOT, "opening remembers the selected slot 3");
            check(radial.devKeptSlot() == OPENED_SLOT,
                    "the remembered slot stays selected while the cursor is stationary");
            check(radial.devHighlight() == OPENED_SLOT,
                    "a stationary cursor over slot 7 does not replace the remembered slot 3");
            check(radial.devRingSlot() == -1 && radial.devRingAlpha() == 0.0f,
                    "no selection ring is drawn before the mouse enters the wheel");
            check(near(radial.devScale(STATIONARY_HOVER), 1.0),
                    "the stationary hovered slot is not enlarged without an open selection ring");

            centerX = radial.width / 2.0;
            centerY = radial.height / 2.0;
            wheelRadius = radial.devWheelRadius();
            wheelOuter = radial.devWheelOuterRadius();
            deadZone = radial.devDeadZoneRadius();
            bonus = wheelRadius * RadialScreen.devSelectionRadiusBonus();

            check(radial.devSelectionRingDegrees() == 41.0f,
                    "the selection ring spans 41°");
            check(near(radial.devOtherSectorDegrees(), 29.0),
                    "the other eleven sectors share 360° - 41° = 319°, 29° each");
            check(radial.devSelectionAnimMs() == 50.0f,
                    "all selection presentation transitions are capped at 50 ms");
            check(near(radial.devSelectionSlotScale(), 1.10),
                    "the selected slot grows to 110%");
            check(near(radial.devSelectionRadiusBonus(), 0.10),
                    "the wedge reaches 10% of the wheel radius past the outer edge");

            // A small real movement engages pointer selection. At t=0 the old geometry is still
            // frozen on screen, while the new hit geometry is already in effect.
            radial.devSetMouse(stationaryX + 2.0, stationaryY);
            next(4, 4);
        } else if (phase == 4) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial closed before the ring opened");
                return;
            }
            check(radial.devRingSlot() == FIRST_RING_SLOT,
                    "moving the pointer onto slot 7 opens its selection ring");
            check(radial.devHighlight() == FIRST_RING_SLOT,
                    "slot 7 becomes the highlighted selection after the pointer moves");
            check(radial.devKeptSlot() == -1, "the remembered opening selection yields to the moved pointer");
            check(radial.devRingAlpha() == 0.0f && near(radial.devScale(FIRST_RING_SLOT), 1.0),
                    "the selection-ring transition starts from the ordinary 30° / 100% presentation at t=0");

            radial.devSetClockNanos(25_000_000L);
            next(5, 4);
        } else if (phase == 5) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial closed half-way through the ring animation");
                return;
            }
            check(near(radial.devRingAlpha(), 0.875),
                    "half-way through: the white underlay is partially faded in");
            check(near(radial.devRingHalfDegrees(), 15.0 + 5.5 * 0.875),
                    "half-way through: the wedge is still widening toward 41°");
            check(near(radial.devRingExtension(), bonus * 0.875),
                    "half-way through: the wedge is still reaching toward the 10% bonus");
            check(near(radial.devScale(FIRST_RING_SLOT), 1.0875),
                    "half-way through: the selected slot is still growing toward 110%");
            check(near(radial.devOutward(FIRST_RING_SLOT), radial.devSlotPx() * 0.05 * 0.875),
                    "half-way through: the selected slot centre is moving outward");
            radial.devSetClockNanos(50_000_000L);
            next(6, 4);
        } else if (phase == 6) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial closed before the ring finished opening");
                return;
            }
            check(near(radial.devRingAlpha(), 1.0)
                            && near(radial.devRingHalfDegrees(), 20.5)
                            && near(radial.devRingExtension(), bonus),
                    "by 50 ms the wedge has reached 41° and the full 10% radial bonus");
            check(near(radial.devScale(FIRST_RING_SLOT), 1.10)
                            && near(radial.devTargetScale(FIRST_RING_SLOT), 1.10),
                    "by 50 ms the selected slot has grown to 110%");
            check(near(radial.devOutward(FIRST_RING_SLOT), radial.devSlotPx() * 0.05),
                    "the selected slot's centre has shifted outward by half its added size");
            check(near(distance(radial.devSlotVisualCenter(FIRST_RING_SLOT)), wheelRadius
                            + radial.devSlotPx() * 0.05),
                    "the selected slot's rendered centre sits at the outward-shifted radius");
            checkSectorLayout(radial, FIRST_RING_SLOT);
            checkExpandedHits(radial, FIRST_RING_SLOT);

            double[] nextSlot = radial.devSlotCenter(SECOND_RING_SLOT);
            radial.devSetMouse(nextSlot[0], nextSlot[1]);
            next(7, 4);
        } else if (phase == 7) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial closed before switching the ring");
                return;
            }
            check(radial.devRingSlot() == SECOND_RING_SLOT,
                    "moving onto slot 8 switches the selection ring to slot 8");
            check(near(radial.devScale(FIRST_RING_SLOT), 1.10)
                            && near(radial.devScale(SECOND_RING_SLOT), 1.0),
                    "switching selections starts from the previous frame (slot 7 still enlarged)");
            check(near(radial.devRingCenterDegrees(), 210.0),
                    "the switching wedge starts on the previous slot's axis");
            radial.devSetClockNanos(75_000_000L);
            next(8, 4);
        } else if (phase == 8) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial closed half-way through switching the ring");
                return;
            }
            check(near(radial.devScale(FIRST_RING_SLOT), 1.0125)
                            && near(radial.devScale(SECOND_RING_SLOT), 1.0875),
                    "switching selections animates both slots' sizes together");
            check(near(radial.devRingCenterDegrees(), 236.25),
                    "switching selections sweeps the wedge toward the new slot");
            radial.devSetClockNanos(100_000_000L);
            next(9, 4);
        } else if (phase == 9) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial closed before switching settled");
                return;
            }
            check(near(radial.devScale(FIRST_RING_SLOT), 1.0)
                            && near(radial.devScale(SECOND_RING_SLOT), 1.10)
                            && near(radial.devOutward(FIRST_RING_SLOT), 0.0),
                    "by 50 ms after the switch only slot 8 is enlarged and shifted outward");
            check(near(radial.devRingCenterDegrees(), 240.0),
                    "the selection wedge is centred on slot 8's 240° axis");
            checkSectorLayout(radial, SECOND_RING_SLOT);

            // Cross the 360°→0° seam: slot 12 then slot 1. Raw clock angles used to differ by
            // 360° here, so interpolating them sent a slot the long way around (a visible jump).
            double[] beforeWrap = radial.devSlotCenter(AXIS_WRAP_SLOT);
            radial.devSetMouse(beforeWrap[0], beforeWrap[1]);
            next(20, 4);
        } else if (phase == 20) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial closed before the wrap-switch started");
                return;
            }
            check(radial.devRingSlot() == AXIS_WRAP_SLOT,
                    "selection reaches slot 12 before crossing the clock seam");
            check(near(radial.devRingCenterDegrees(), 240.0)
                            && near(radial.devScale(SECOND_RING_SLOT), 1.10)
                            && near(radial.devScale(AXIS_WRAP_SLOT), 1.0),
                    "the slot-12 switch starts from slot 8's settled presentation");
            radial.devSetClockNanos(150_000_000L);
            next(21, 4);
        } else if (phase == 21) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial closed before slot 12 settled");
                return;
            }
            check(near(radial.devRingCenterDegrees(), 0.0)
                            && near(radial.devScale(AXIS_WRAP_SLOT), 1.10)
                            && near(radial.devScale(SECOND_RING_SLOT), 1.0),
                    "slot 12 settles on the 0°/360° axis and becomes the enlarged slot");
            checkAllAnglesMeetTarget(radial, AXIS_WRAP_SLOT, 0.02,
                    "slot 12's layout is correct at the clock seam");
            checkSectorLayout(radial, AXIS_WRAP_SLOT);

            double[] afterWrap = radial.devSlotCenter(THIRD_RING_SLOT);
            radial.devSetMouse(afterWrap[0], afterWrap[1]);
            next(22, 4);
        } else if (phase == 22) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial closed before the 12→1 switch started");
                return;
            }
            check(radial.devRingSlot() == THIRD_RING_SLOT,
                    "moving clockwise from slot 12 selects slot 1");
            check(near(radial.devRingCenterDegrees(), 0.0)
                            && near(radial.devScale(AXIS_WRAP_SLOT), 1.10)
                            && near(radial.devScale(THIRD_RING_SLOT), 1.0),
                    "the 12→1 switch starts from slot 12's settled presentation");
            radial.devSetClockNanos(175_000_000L);
            next(23, 4);
        } else if (phase == 23) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial closed half-way through the 12→1 switch");
                return;
            }
            double maxError = 0.0;
            for (int i = 0; i < 12; i++) {
                maxError = Math.max(maxError, Math.abs(normalizeSignedDegrees(
                        radial.devAngle(i) - radial.devTargetAngle(i))));
            }
            log("presentation: 12→1 half-way max angle error = {}° (slot 1 at {})",
                    maxError, radial.devAngle(THIRD_RING_SLOT));
            check(maxError < 2.0,
                    "half-way through 12→1 every slot stays next to its target instead of jumping across the seam");
            check(near(radial.devScale(AXIS_WRAP_SLOT), 1.0125)
                            && near(radial.devScale(THIRD_RING_SLOT), 1.0875),
                    "the 12→1 switch shrinks slot 12 and grows slot 1 together");
            check(near(radial.devRingCenterDegrees(), 26.25),
                    "the selection wedge sweeps 30° across the seam to slot 1's axis");
            radial.devSetClockNanos(200_000_000L);
            next(24, 4);
        } else if (phase == 24) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial closed before the 12→1 switch settled");
                return;
            }
            check(near(radial.devRingCenterDegrees(), 30.0)
                            && near(radial.devScale(THIRD_RING_SLOT), 1.10)
                            && near(radial.devScale(AXIS_WRAP_SLOT), 1.0),
                    "by 50 ms after 12→1 slot 1 is centred at 30° and enlarged, with no teleported slot");
            checkAllAnglesMeetTarget(radial, THIRD_RING_SLOT, 0.02,
                    "all twelve slots finish at their slot-1-selected angles across the seam");
            checkSectorLayout(radial, THIRD_RING_SLOT);
            checkExpandedHits(radial, THIRD_RING_SLOT);

            radial.devSetMouse(centerX, centerY);
            next(10, 4);
        } else if (phase == 10) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial closed before leaving the ring area");
                return;
            }
            check(radial.devRingSlot() == -1 && radial.devHoveredAt(centerX, centerY) == -1,
                    "the centre dead zone is not part of the wheel and carries no selection ring");
            check(near(radial.devRingAlpha(), 1.0)
                            && near(radial.devScale(THIRD_RING_SLOT), 1.10),
                    "leaving the ring starts the closing transition from the expanded presentation");
            radial.devSetClockNanos(225_000_000L);
            next(11, 4);
        } else if (phase == 11) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial closed half-way through hiding the ring");
                return;
            }
            check(near(radial.devRingAlpha(), 0.125),
                    "half-way through: the white underlay is fading out");
            check(near(radial.devScale(THIRD_RING_SLOT), 1.0125),
                    "half-way through: slot 1 is returning toward 100%");
            radial.devSetClockNanos(250_000_000L);
            next(12, 4);
        } else if (phase == 12) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial closed before the closing transition settled");
                return;
            }
            check(radial.devRingAlpha() == 0.0f
                            && near(radial.devRingHalfDegrees(), 15.0)
                            && near(radial.devRingExtension(), 0.0),
                    "by 50 ms after leaving there is no white underlay or radial bonus");
            boolean normal = true;
            for (int i = 0; i < 12; i++) {
                normal &= near(radial.devScale(i), 1.0)
                        && near(radial.devOutward(i), 0.0)
                        && near(radial.devTargetAngle(i), (i + 1) * 30.0);
            }
            check(normal, "by 50 ms after leaving all twelve slots are back to their 30° / 100% layout");

            radial.devSetClockNanos(null);
            radial.onClose();
            PlatformHolder.get().sendToServer(new SelectSlotPayload(0));
            next(13, 8);
        } else if (phase == 13) {
            check(Minecraft.getInstance().screen == null, "the presentation checks closed the radial cleanly");
            log("radial presentation checks finished");
            phase = 99;
        }
    }

    /** Dev-only screenshot fixture: fills the wheel, then holds either idle or expanded state. */
    private static void showcase(Minecraft minecraft) {
        if (phase == 100) {
            if (ticks < 250 || minecraft.screen != null || !ClientState.isBarAvailable()) {
                return;
            }
            Item[] showcase = {
                    Items.DIAMOND, Items.EMERALD, Items.QUARTZ_BLOCK, Items.GOLD_INGOT, Items.IRON_INGOT,
                    Items.OAK_PLANKS, Items.GLASS, Items.DIRT, Items.COBBLESTONE, Items.REDSTONE,
                    Items.COAL, Items.APPLE};
            for (int i = 0; i < showcase.length; i++) {
                PlatformHolder.get().sendToServer(new BindItemPayload(i, new ItemStack(showcase[i])));
            }
            next(101, 25);
        } else if (phase == 101) {
            PlatformHolder.get().sendToServer(new SelectSlotPayload(OPENED_SLOT));
            next(102, 15);
        } else if (phase == 102) {
            minecraft.getToasts().clear();
            RadialMenu.open();
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial did not open for the screenshot fixture");
                return;
            }
            radial.devSetClockNanos(0L);
            radial.devPinOpeningPointer(radial.width / 2.0, radial.height / 2.0);
            next(103, 4);
        } else if (phase == 103) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial closed before the screenshot fixture revealed");
                return;
            }
            if (!radial.isRevealed()) {
                return;
            }
            if (Boolean.getBoolean("badinventory.devRingIdle")) {
                log("RING_IDLE_READY (radial remains open with no selection wedge)");
                phase = 99;
                return;
            }
            double[] target = radial.devSlotCenter(FIRST_RING_SLOT);
            radial.devSetMouse(target[0], target[1]);
            next(104, 5);
        } else if (phase == 104) {
            RadialScreen radial = radial();
            if (radial == null) {
                fail("the radial closed before the screenshot fixture expanded");
                return;
            }
            radial.devSetClockNanos(50_000_000L);
            next(105, 5);
        } else if (phase == 105) {
            RadialScreen radial = radial();
            if (radial == null || radial.devRingSlot() != FIRST_RING_SLOT
                    || radial.devRingAlpha() < 0.999f) {
                fail("the screenshot fixture did not settle with the selection ring open");
                return;
            }
            log("RING_EXPANDED_READY (selection ring on slot 7, radial remains open)");
            phase = 99;
        }
    }

    /** Asserts the eleven regular slots are equally spaced through the 319° complement. */
    private static void checkSectorLayout(RadialScreen radial, int anchor) {
        double anchorAngle = (anchor + 1) * 30.0;
        boolean layout = near(radial.devTargetAngle(anchor), anchorAngle)
                && near(radial.devTargetScale(anchor), 1.10)
                && radial.devTargetOutward(anchor) > 0.0;
        for (int delta = 1; delta <= 11; delta++) {
            int slot = (anchor + delta) % 12;
            double expected = ((anchorAngle + 20.5 + 29.0 * (delta - 0.5)) % 360.0 + 360.0) % 360.0;
            double actual = ((radial.devTargetAngle(slot) % 360.0) + 360.0) % 360.0;
            layout &= near(actual, expected)
                    && near(radial.devTargetScale(slot), 1.0)
                    && near(radial.devTargetOutward(slot), 0.0);
        }
        check(layout, "slot " + (anchor + 1) + " holds the 41° wedge; the other eleven evenly fill 319°");
    }

    private static void checkAllAnglesMeetTarget(RadialScreen radial, int anchor, double tolerance,
                                                 String message) {
        double maxError = 0.0;
        for (int i = 0; i < 12; i++) {
            maxError = Math.max(maxError, Math.abs(normalizeSignedDegrees(
                    radial.devAngle(i) - radial.devTargetAngle(i))));
        }
        check(maxError < tolerance, message + " (anchor slot " + (anchor + 1)
                + ", max angular error " + maxError + "°)");
    }

    private static double normalizeSignedDegrees(double degrees) {
        return ((degrees + 540.0) % 360.0) - 180.0;
    }

    /** The expanded wedge is valid end-to-end, including its radial/angular overreach. */
    private static void checkExpandedHits(RadialScreen radial, int anchor) {
        double axis = (anchor + 1) * 30.0;
        check(hoveredAt(radial, polar(axis, wheelOuter + bonus - 0.25)) == anchor,
                "the selected ring's outward 10% overreach is still a valid hit");
        check(hoveredAt(radial, polar(axis, deadZone + 0.25)) == anchor,
                "the selection wedge is valid right up to the dead-zone edge");
        check(hoveredAt(radial, polar(axis + 20.1, wheelOuter + bonus - 0.25)) == anchor
                        && hoveredAt(radial, polar(axis - 20.1, wheelOuter + bonus - 0.25)) == anchor,
                "the whole 41° wedge is valid, including the part beyond the old 30° sector");
        check(hoveredAt(radial, polar(axis, wheelOuter + bonus + 0.75)) == -1,
                "just beyond the 10% bonus is outside the wheel again");
        check(hoveredAt(radial, polar(axis + 20.8, wheelOuter - 0.25)) == (anchor + 1) % 12,
                "past the wedge edge the next slot owns the 29° complement sector");
        for (int delta = 1; delta <= 11; delta++) {
            int slot = (anchor + delta) % 12;
            double angle = axis + 20.5 + 29.0 * (delta - 0.5);
            check(hoveredAt(radial, polar(angle, deadZone + 0.25)) == slot
                            && hoveredAt(radial, polar(angle, wheelOuter - 0.25)) == slot,
                    "complement sector " + (slot + 1) + " is valid from the dead zone to the normal outer edge");
        }
        check(hoveredAt(radial, polar(axis + 35.0, wheelOuter + 0.5)) == -1,
                "the 10% outward bonus belongs only to the selected wedge");
    }

    private static int hoveredAt(RadialScreen radial, double[] point) {
        return radial.devHoveredAt(point[0], point[1]);
    }

    private static double[] polar(double degrees, double radius) {
        double angle = Math.toRadians(degrees);
        return new double[]{centerX + radius * Math.sin(angle), centerY - radius * Math.cos(angle)};
    }

    private static double distance(double[] point) {
        double dx = point[0] - centerX;
        double dy = point[1] - centerY;
        return Math.sqrt(dx * dx + dy * dy);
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

    private static RadialScreen radial() {
        return Minecraft.getInstance().screen instanceof RadialScreen radial ? radial : null;
    }

    private static void check(boolean condition, String message) {
        log("{}: {}", condition ? "PASS" : "FAIL", message);
    }

    private static void log(String format, Object... args) {
        BadInventory.LOGGER.info("[devTest] " + format, args);
    }
}
