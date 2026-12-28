package dev.raincatcoco.badinventory.core;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

/**
 * The 12 side slots of one player. A slot holds a binding, which is an item identity
 * (item + components) with no count; the actual items stay in the main inventory.
 *
 * <p>Damageable items (tools, weapons, armour) are bound to the exact inventory slot they were
 * taken from, so a worn pickaxe binds to that pickaxe instead of every pickaxe of the same type.
 * Stackable items keep the aggregate identity behaviour.</p>
 */
public final class PlayerBindings {
    public static final int SLOT_COUNT = 12;
    private static final String KEY_SLOTS = "Slots";
    private static final String KEY_SELECTED = "Selected";
    private static final String KEY_REVISION = "Revision";

    private final ItemStack[] slots = new ItemStack[SLOT_COUNT];
    private int selected = -1;
    private int revision;
    /** Transient: the last resolve() actually produced a borrowed main-hand stack. */
    private transient int borrowedSelected = -1;
    private transient int borrowedRevision = -1;

    public PlayerBindings() {
        for (int i = 0; i < SLOT_COUNT; i++) {
            slots[i] = ItemStack.EMPTY;
        }
    }

    public ItemStack get(int index) {
        if (index < 0 || index >= SLOT_COUNT) {
            return ItemStack.EMPTY;
        }
        return slots[index];
    }

    public boolean isEmpty(int index) {
        return get(index).isEmpty();
    }

    /** Identity binding: the item (and its data components), never a slot. */
    public void set(int index, ItemStack reference) {
        if (index < 0 || index >= SLOT_COUNT) {
            return;
        }
        slots[index] = reference.isEmpty() ? ItemStack.EMPTY : reference.copyWithCount(1);
        this.revision++;
    }

    public void clear(int index) {
        set(index, ItemStack.EMPTY);
    }

    /**
     * Binds {@code stack} to {@code sideIndex}; when the same item already sits in another slot
     * the two slots swap, so re-binding moves an entry instead of duplicating it (ADR-0016).
     */
    public void bindWithSwap(int sideIndex, ItemStack stack) {
        if (sideIndex < 0 || sideIndex >= SLOT_COUNT || stack.isEmpty()) {
            return;
        }
        ItemStack incoming = stack.copyWithCount(1);
        int existing = -1;
        for (int i = 0; i < SLOT_COUNT; i++) {
            if (i != sideIndex && ItemStack.isSameItemSameComponents(slots[i], incoming)) {
                existing = i;
                break;
            }
        }
        ItemStack displaced = slots[sideIndex];
        set(sideIndex, incoming);
        if (existing >= 0) {
            if (displaced.isEmpty()) {
                clear(existing);
            } else {
                set(existing, displaced.copyWithCount(1));
            }
        }
    }

    /**
     * The first empty slot strictly clockwise after {@code from} (the ring runs 1..12 clockwise,
     * so indices increase), or -1 when every other slot is filled.
     */
    public int nextEmptyClockwise(int from) {
        for (int step = 1; step < SLOT_COUNT; step++) {
            int index = Math.floorMod(from + step, SLOT_COUNT);
            if (isEmpty(index)) {
                return index;
            }
        }
        return -1;
    }

    public void clearAll() {
        for (int i = 0; i < SLOT_COUNT; i++) {
            slots[i] = ItemStack.EMPTY;
        }
        this.selected = -1;
        this.revision++;
    }

    public int selected() {
        return selected;
    }

    public void select(int index) {
        int next = (index >= 0 && index < SLOT_COUNT) ? index : -1;
        if (next != selected) {
            this.selected = next;
            this.revision++;
        }
    }

    public int revision() {
        return revision;
    }

    void markBorrowed(int slot, int revision) {
        this.borrowedSelected = slot;
        this.borrowedRevision = revision;
    }

    void clearBorrowed() {
        this.borrowedSelected = -1;
        this.borrowedRevision = -1;
    }

    public boolean wasBorrowed(int slot, int revision) {
        return borrowedSelected == slot && borrowedRevision == revision;
    }

    public void copyFrom(PlayerBindings other) {
        for (int i = 0; i < SLOT_COUNT; i++) {
            slots[i] = other.slots[i].copy();
        }
        this.selected = other.selected;
        this.revision = other.revision;
        clearBorrowed();
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (ItemStack stack : slots) {
            list.add(stack.isEmpty() ? new CompoundTag() : stack.save(registries));
        }
        tag.put(KEY_SLOTS, list);
        tag.putInt(KEY_SELECTED, selected);
        tag.putInt(KEY_REVISION, revision);
        return tag;
    }

    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = tag.getList(KEY_SLOTS, Tag.TAG_COMPOUND);
        for (int i = 0; i < SLOT_COUNT; i++) {
            CompoundTag entry = i < list.size() ? list.getCompound(i) : new CompoundTag();
            slots[i] = entry.isEmpty() ? ItemStack.EMPTY : ItemStack.parseOptional(registries, entry);
        }
        selected = tag.getInt(KEY_SELECTED);
        if (selected >= SLOT_COUNT) {
            selected = -1;
        }
        revision = tag.getInt(KEY_REVISION);
        clearBorrowed();
    }
}
