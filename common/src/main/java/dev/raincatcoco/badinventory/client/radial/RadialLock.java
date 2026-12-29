package dev.raincatcoco.badinventory.client.radial;

import dev.raincatcoco.badinventory.api.radial.Radial;
import dev.raincatcoco.badinventory.api.radial.RadialApi;
import dev.raincatcoco.badinventory.api.radial.RadialPresentation;
import dev.raincatcoco.badinventory.api.radial.RadialSelectionContext;
import dev.raincatcoco.badinventory.api.radial.RadialSelectionKind;
import dev.raincatcoco.badinventory.client.ClientState;
import dev.raincatcoco.badinventory.net.ClearSelectionPayload;
import dev.raincatcoco.badinventory.platform.PlatformHolder;
import net.minecraft.client.Minecraft;

/**
 * Client-side rules for the side bar's locked radial content.
 *
 * <p>A radial with the {@code SLOT} (item) or {@code GRAPHIC} presentation can be locked onto
 * the side bar by middle-clicking the radial's dead zone. Locking replaces the side bar's
 * ordinary twelve item bindings until the player locks another radial (or middle-clicks the
 * locked radial again to unlock). Text-like {@code SECTOR} radials are not lockable.</p>
 *
 * <p>Locked radials that use the {@code GRAPHIC} presentation, as well as {@code SLOT} radials
 * whose selected-option executor is not the {@code ITEM} executor, become direct-execute bars:
 * they draw icons only (no counts), clear any selected side slot, and while the side bar is
 * armed an F1..F12 press executes that slot through the radial's
 * {@link dev.raincatcoco.badinventory.api.radial.RadialSelectionType} instead of selecting a
 * side slot.</p>
 */
public final class RadialLock {
    private RadialLock() {
    }

    /** Whether the dead zone's middle click may lock this radial onto the side bar. */
    public static boolean isLockable(Radial radial) {
        if (radial == null) {
            return false;
        }
        RadialPresentation presentation = radial.presentation();
        return presentation == RadialPresentation.SLOT || presentation == RadialPresentation.GRAPHIC;
    }

    /**
     * Whether a locked bar of this radial directly executes an option on its slot hotkey rather
     * than selecting a side-hotbar slot: every {@code GRAPHIC} radial and every {@code SLOT}
     * radial whose selection executor is not the {@code ITEM} one.
     */
    public static boolean isDirectExecute(Radial radial) {
        if (radial == null) {
            return false;
        }
        if (radial.presentation() == RadialPresentation.GRAPHIC) {
            return true;
        }
        return radial.presentation() == RadialPresentation.SLOT
                && radial.selectionType().kind() != RadialSelectionKind.ITEM;
    }

    /**
     * Whether a locked bar of this radial draws inventory counts. Only item-presentation radials
     * that use the ITEM ("take the item") selection executor show counts; the other locked bars
     * show icons only.
     */
    public static boolean showsCounts(Radial radial) {
        return radial != null
                && radial.presentation() == RadialPresentation.SLOT
                && radial.selectionType().kind() == RadialSelectionKind.ITEM;
    }

    public static boolean isLocked(Radial radial) {
        return radial != null && ClientState.lockedRadial() == radial;
    }

    /**
     * Lock {@code radial}, replacing any previous lock; locking the radial that is already
     * locked unlocks it again. Direct-execute bars clear the selected side slot when locked.
     */
    public static void toggle(Radial radial) {
        if (!isLockable(radial)) {
            return;
        }
        if (ClientState.lockedRadial() == radial) {
            ClientState.setLockedRadial(null);
            return;
        }
        ClientState.setLockedRadial(radial);
        if (isDirectExecute(radial)) {
            clearSideSelection();
        }
    }

    /** Return the side bar to its ordinary item bindings. */
    public static void unlock() {
        ClientState.setLockedRadial(null);
    }

    /**
     * Deselect the selected side-hotbar slot (server payload + optimistic local selection). A
     * direct-execute locked bar must never leave a side slot selected.
     */
    public static void clearSideSelection() {
        if (ClientState.selected() < 0) {
            return;
        }
        PlatformHolder.get().sendToServer(new ClearSelectionPayload());
        ClientState.selectOptimistically(-1);
    }

    /**
     * Called by the armed F1..F12 handler. Returns true when the key belongs to a direct-execute
     * locked bar (the key is consumed even if that option is empty); otherwise false so the
     * caller keeps the original "select side slot" path. The option is executed through the
     * radial's registered selection executor with the current screen as its owner, which is
     * {@code null} in the ordinary in-world case.
     */
    public static boolean executeLockedSlot(int slot) {
        Radial radial = ClientState.lockedRadial();
        if (radial == null || !isDirectExecute(radial)) {
            return false;
        }
        if (slot >= 0 && slot < RadialApi.MAX_OPTIONS && radial.option(slot) != null) {
            Minecraft minecraft = Minecraft.getInstance();
            radial.selectionType().execute(new RadialSelectionContext(
                    minecraft, minecraft.screen, radial, slot));
        }
        return true;
    }
}
