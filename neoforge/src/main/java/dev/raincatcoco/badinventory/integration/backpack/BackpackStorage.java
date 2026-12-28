package dev.raincatcoco.badinventory.integration.backpack;

import dev.raincatcoco.badinventory.api.InventoryMergeItemData;
import dev.raincatcoco.badinventory.api.InventoryMergeTarget;
import dev.raincatcoco.badinventory.api.LocalInventorySource;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackItem;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.IBackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.upgrades.deposit.DepositUpgradeWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.upgrades.restock.RestockUpgradeWrapper;
import net.p3pp3rf1y.sophisticatedcore.inventory.InventoryHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.UpgradeHandler;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Treats a carried backpack as extra inventory space - but only when it is actually wired to move
 * items in and out of itself: restock upgrade <em>and</em> deposit upgrade. Without both, the
 * backpack is just another item and stays out of the unified view.
 *
 * <p>There is only one runtime model: one target per qualifying root backpack, identified by its
 * contents UUID. The untargeted API is the ordered concatenation of these target views. A target
 * view flattens its own nested backpacks (contents only, the inner backpack item itself is not
 * offered as a stack), with a depth limit and the shared contents-UUID guard. Qualification comes
 * from {@link #inspectItem(ItemStack)}, the same item-data path callers use through
 * {@code InventoryMergeApi.queryItem}; there is no second upgrade check here.</p>
 *
 * <p>The cache is per thread: in a single-player client the render thread (HUD, inventory pages)
 * and the server thread both ask, and they hold different {@code Inventory} objects. A shared cache
 * made every call rebuild for the other side and could hand back the other side's (empty) view.</p>
 */
final class BackpackStorage implements LocalInventorySource {
    /** The 12-slot HUD and the main-hand path both call in; rebuilding 4x a second is plenty. */
    private static final long TTL_MS = 250L;
    private static final int MAX_DEPTH = 3;

    private static final class SlotRef {
        private final ItemStackHandler handler;
        private final int index;
        private final ItemStack stack;
        private final DataComponentPatch components;
        private int count;
        private int damage;

        private SlotRef(ItemStackHandler handler, int index, ItemStack stack) {
            this.handler = handler;
            this.index = index;
            this.stack = stack;
            this.components = stack.getComponentsPatch();
            this.count = stack.getCount();
            this.damage = stack.getDamageValue();
        }
    }

    /** One qualifying root backpack: the only place that owns slots and their live stacks. */
    private static final class TargetView {
        private final UUID owner;
        private final InventoryMergeTarget target;
        private final List<SlotRef> slots;
        private final List<ItemStack> stacks;

        private TargetView(UUID owner, InventoryMergeTarget target, List<SlotRef> slots) {
            this.owner = owner;
            this.target = target;
            this.slots = List.copyOf(slots);
            List<ItemStack> view = new ArrayList<>(slots.size());
            for (SlotRef ref : slots) {
                view.add(ref.stack);
            }
            this.stacks = List.copyOf(view);
        }
    }

    private static final class Cache {
        private Inventory inventory;
        private long builtAt;
        private List<TargetView> targets = List.of();
    }

    private final ThreadLocal<Cache> caches = ThreadLocal.withInitial(Cache::new);

    @Override
    public String id() {
        return dev.raincatcoco.badinventory.api.InventoryMergeApi.BUILTIN_SOPHISTICATED_BACKPACKS_ID;
    }

    @Override
    public boolean applies(Inventory inventory) {
        refresh(inventory);
        return !caches.get().targets.isEmpty();
    }

    @Override
    public List<ItemStack> stacks(Inventory inventory) {
        refresh(inventory);
        return aggregateStacks(caches.get().targets);
    }

    @Override
    public boolean applies(Inventory inventory, InventoryMergeTarget target) {
        refresh(inventory);
        return findTarget(caches.get(), target) != null;
    }

    @Override
    public List<ItemStack> stacks(Inventory inventory, InventoryMergeTarget target) {
        refresh(inventory);
        TargetView view = findTarget(caches.get(), target);
        return view == null ? List.of() : view.stacks;
    }

    @Override
    public List<ItemStack> borrowable(Inventory inventory, InventoryMergeTarget target) {
        return stacks(inventory, target);
    }

    @Override
    public Optional<InventoryMergeItemData> inspectItem(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof BackpackItem)) {
            return Optional.empty();
        }
        try {
            return describe(wrapperFor(stack));
        } catch (RuntimeException malformed) {
            // A malformed backpack item is not a usable medium; the query API itself never throws.
            return Optional.empty();
        }
    }

    /** The one definition of the item-side requirements and the address of a backpack. */
    private Optional<InventoryMergeItemData> describe(IBackpackWrapper wrapper) {
        UpgradeHandler upgrades = wrapper.getUpgradeHandler();
        boolean restock = !upgrades.getWrappersThatImplement(RestockUpgradeWrapper.class).isEmpty();
        boolean deposit = !upgrades.getWrappersThatImplement(DepositUpgradeWrapper.class).isEmpty();
        UUID contentsId = wrapper.getContentsUuid().orElse(null);
        Map<String, Boolean> requirements = new LinkedHashMap<>();
        requirements.put(InventoryMergeItemData.RESTOCK_UPGRADE, restock);
        requirements.put(InventoryMergeItemData.DEPOSIT_UPGRADE, deposit);
        return Optional.of(new InventoryMergeItemData(id(), mode(),
                restock && deposit, requirements,
                contentsId == null ? Optional.empty()
                        : Optional.of(new InventoryMergeTarget(this, contentsId))));
    }

    private static IBackpackWrapper wrapperFor(ItemStack stack) {
        return BackpackWrapper.fromStack(stack);
    }

    /** Drops the cached view for the calling thread (tests change upgrades without a tick). */
    void invalidate() {
        Cache cache = caches.get();
        cache.inventory = null;
        cache.builtAt = 0L;
    }

    @Override
    public void flush(Inventory inventory) {
        for (TargetView target : caches.get().targets) {
            flushSlots(target.slots);
        }
    }

    @Override
    public void flush(Inventory inventory, InventoryMergeTarget target) {
        TargetView view = findTarget(caches.get(), target);
        if (view != null) {
            flushSlots(view.slots);
        }
    }

    private void flushSlots(List<SlotRef> slots) {
        boolean changed = false;
        for (SlotRef ref : slots) {
            ItemStack live = ref.handler.getStackInSlot(ref.index);
            if (live != ref.stack) {
                // The slot now holds another stack (moved/looted/replaced); the old view is stale and
                // must not be handed out again for the rest of the TTL.
                changed = true;
                continue;
            }
            // Compare the component patch by value: ItemStack#getComponents returns the same mutable
            // map object, so its identity cannot detect energy drained from an AE2 terminal.
            if (live.getCount() != ref.count || live.getDamageValue() != ref.damage
                    || !live.getComponentsPatch().equals(ref.components)) {
                // The borrowed stack was consumed or damaged in place; hand it back so the storage
                // marks itself dirty and the change survives saving.
                ref.handler.setStackInSlot(ref.index, live);
                changed = true;
            }
        }
        if (changed) {
            invalidate();
        }
    }

    @Override
    public boolean swapBorrowed(Inventory inventory, ItemStack borrowed, ItemStack replacement) {
        refresh(inventory);
        for (TargetView target : caches.get().targets) {
            if (swapIn(target.slots, borrowed, replacement)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean swapBorrowed(Inventory inventory, InventoryMergeTarget target,
                                ItemStack borrowed, ItemStack replacement) {
        refresh(inventory);
        TargetView view = findTarget(caches.get(), target);
        return view != null && swapIn(view.slots, borrowed, replacement);
    }

    private boolean swapIn(List<SlotRef> slots, ItemStack borrowed, ItemStack replacement) {
        for (SlotRef ref : slots) {
            if (ref.stack == borrowed && ref.handler.getStackInSlot(ref.index) == borrowed) {
                ref.handler.setStackInSlot(ref.index, replacement);
                invalidate();
                return true;
            }
        }
        return false;
    }

    @Override
    public void forgetPlayer(Player player) {
        Cache cache = caches.get();
        if (cache.inventory == player.getInventory()) {
            invalidate();
        }
    }

    private void refresh(Inventory inventory) {
        Cache cache = caches.get();
        long now = System.currentTimeMillis();
        if (inventory == cache.inventory && now - cache.builtAt < TTL_MS) {
            return;
        }
        if (cache.inventory != null) {
            flush(cache.inventory);
        }
        cache.inventory = inventory;
        cache.builtAt = now;

        List<TargetView> targets = new ArrayList<>();
        // The worn backpack comes first (it wins ties), then whatever the player carries.
        List<ItemStack> candidates = new ArrayList<>();
        ItemStack worn = equippedStack(inventory);
        if (!worn.isEmpty()) {
            candidates.add(worn);
        }
        for (int i = 0; i < 36; i++) {
            candidates.add(inventory.getItem(i));
        }
        Set<UUID> seen = new HashSet<>();
        for (ItemStack candidate : candidates) {
            if (candidate.isEmpty() || !(candidate.getItem() instanceof BackpackItem)) {
                continue;
            }
            try {
                IBackpackWrapper wrapper = wrapperFor(candidate);
                Optional<InventoryMergeItemData> data = describe(wrapper);
                if (data.isEmpty() || !data.get().qualified()) {
                    continue;
                }
                UUID rootId = targetId(data.get().target().orElse(null));
                if (rootId == null || seen.contains(rootId)) {
                    continue;
                }
                List<SlotRef> collected = new ArrayList<>();
                collect(wrapper, collected, seen, 0);
                targets.add(new TargetView(rootId,
                        new InventoryMergeTarget(this, rootId), collected));
            } catch (RuntimeException e) {
                if (Boolean.getBoolean("badinventory.devTest")) {
                    dev.raincatcoco.badinventory.BadInventory.LOGGER.warn(
                            "[devTest] backpack failed to read: {}", e.toString());
                }
            }
        }
        cache.targets = List.copyOf(targets);
    }

    /** A target usable by this source, or null when it is foreign, stale or a malformed parameter. */
    private TargetView findTarget(Cache cache, InventoryMergeTarget target) {
        UUID owner = targetOwner(target);
        if (owner == null) {
            return null;
        }
        for (TargetView view : cache.targets) {
            if (view.owner.equals(owner) && view.target.equals(target)) {
                return view;
            }
        }
        return null;
    }

    private UUID targetOwner(InventoryMergeTarget target) {
        if (target == null || target.source() != this) {
            return null;
        }
        // The API already checks the issuing source instance; checking the parameter type here
        // keeps direct calls from a misaddressed target from reading another storage.
        return targetId(target);
    }

    private static UUID targetId(InventoryMergeTarget target) {
        return target != null && target.parameter() instanceof UUID owner ? owner : null;
    }

    private static List<ItemStack> aggregateStacks(List<TargetView> targets) {
        if (targets.isEmpty()) {
            return List.of();
        }
        if (targets.size() == 1) {
            return targets.get(0).stacks;
        }
        List<ItemStack> stacks = new ArrayList<>();
        for (TargetView target : targets) {
            stacks.addAll(target.stacks);
        }
        return List.copyOf(stacks);
    }

    /** The worn backpack, resolved only server-side (the client's copy has no contents anyway). */
    private static ItemStack equippedStack(Inventory inventory) {
        if (inventory.player == null || inventory.player.level().isClientSide()) {
            return ItemStack.EMPTY;
        }
        return BackpackIntegration.equipped(inventory.player);
    }

    /** Non-empty stacks only, attributed to the root target being walked. */
    private static void collect(IBackpackWrapper wrapper, List<SlotRef> out, Set<UUID> seen, int depth) {
        if (alreadySeen(wrapper, seen)) {
            return;
        }
        InventoryHandler handler = wrapper.getInventoryHandler();
        for (int i = 0; i < handler.getSlots(); i++) {
            ItemStack stack = handler.getStackInSlot(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.getItem() instanceof BackpackItem && depth < MAX_DEPTH) {
                try {
                    collect(wrapperFor(stack), out, seen, depth + 1);
                } catch (RuntimeException ignored) {
                    // A malformed nested backpack must not take the whole view down.
                }
                continue;
            }
            out.add(new SlotRef(handler, i, stack));
        }
    }

    /** Guards recursion by contents UUID, adding each backpack to the walk once. */
    private static boolean alreadySeen(IBackpackWrapper wrapper, Set<UUID> seen) {
        Optional<UUID> id = wrapper.getContentsUuid();
        return id.isPresent() && !seen.add(id.get());
    }
}
