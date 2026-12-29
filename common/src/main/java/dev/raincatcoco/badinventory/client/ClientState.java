package dev.raincatcoco.badinventory.client;

import dev.raincatcoco.badinventory.api.radial.Radial;
import dev.raincatcoco.badinventory.core.BindingAccess;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;

/** Client-side mirror of the server state. */
public final class ClientState {
    private static boolean barAvailable;
    private static boolean armed;
    private static int revision = -1;
    /**
     * The radial whose content the side bar currently shows, or null for the default item-slot
     * bindings. This is a client-session choice (cleared on join/disconnect), not server state.
     */
    private static Radial lockedRadial;

    private ClientState() {
    }

    public static boolean isBarAvailable() {
        return barAvailable;
    }

    public static void setBarAvailable(boolean value) {
        barAvailable = value;
    }

    public static boolean isArmed() {
        return armed;
    }

    public static void setArmed(boolean value) {
        armed = value;
        dev.raincatcoco.badinventory.BadInventory.LOGGER.info("[devTest] armed={}", value);
    }

    public static int selected() {
        return BindingAccess.clientBindings().selected();
    }

    public static Radial lockedRadial() {
        return lockedRadial;
    }

    public static void setLockedRadial(Radial radial) {
        lockedRadial = radial;
    }

    public static PlayerBindings bindings() {
        return BindingAccess.clientBindings();
    }

    /** Keeps immediate follow-up actions (notably Z quick-bind) on the newly chosen slot. */
    public static void selectOptimistically(int index) {
        BindingAccess.clientBindings().select(index);
    }

    public static void applySync(int newRevision, int selected, CompoundTag data, HolderLookup.Provider registries) {
        revision = newRevision;
        PlayerBindings bindings = new PlayerBindings();
        bindings.load(data, registries);
        bindings.select(selected);
        BindingAccess.setClientBindings(bindings);
        barAvailable = true;
        int bound = 0;
        for (int i = 0; i < PlayerBindings.SLOT_COUNT; i++) {
            if (!bindings.isEmpty(i)) {
                bound++;
            }
        }
        dev.raincatcoco.badinventory.BadInventory.LOGGER.info(
                "Bindings sync: revision={} selected={} bound={}", newRevision, selected, bound);
    }

    public static void reset() {
        barAvailable = false;
        armed = false;
        revision = -1;
        lockedRadial = null;
        BindingAccess.setClientBindings(new PlayerBindings());
    }
}
