package dev.raincatcoco.badinventory.api;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Registry and query facade for the modular inventory-merge API.
 *
 * <p>Sources are split by mode so their capabilities cannot be confused. The three tier order is
 * configurable by the player ({@code vanilla}, {@code local}, {@code remote}; defaults 0,1,2) and
 * within a tier sources are ordered by the player's priority override, falling back to the
 * immutable priority passed at registration (the API default; smaller wins), then registration
 * order. Built-in source defaults use priority 0; other source defaults use 1 or higher.
 * {@link InventoryMergeConfig} stores only player overrides.</p>
 *
 * <p>All methods are safe to call from either logical side. External mods register an
 * implementation during client/server setup and keep the returned {@link Registration} to remove
 * it again (for example on reload).</p>
 */
public final class InventoryMergeApi {
    /** Reserved id/priority-0 slot for the built-in Sophisticated Backpacks local source. */
    public static final String BUILTIN_SOPHISTICATED_BACKPACKS_ID = "sophisticatedbackpacks";
    /** Reserved id/priority-0 slot for the built-in ME-network remote source. */
    public static final String BUILTIN_ME_ID = "me";
    private static final Object LOCK = new Object();
    private static final List<Entry> LOCAL_SOURCES = new ArrayList<>();
    private static final List<Entry> REMOTE_SOURCES = new ArrayList<>();
    private static long nextSequence;

    private InventoryMergeApi() {
    }

    /** Handle for one registration; closing it removes exactly that registration. */
    public interface Registration extends AutoCloseable {
        InventoryMergeMode mode();

        InventoryMergeSource source();

        String id();

        /** Effective priority after applying the configured value. */
        int priority();

        /** Immutable API-default priority; player overrides never modify this value. */
        int defaultPriority();

        boolean isActive();

        @Override
        void close();
    }

    /** Read-only priority snapshot used by the client settings screen. */
    public record SourcePriorityInfo(InventoryMergeMode mode, String id, int defaultPriority,
                                     int priority, InventoryMergeSource source) {
    }

    private static final class Entry {
        private final InventoryMergeSource source;
        private final String id;
        private final int defaultPriority;
        private final long sequence;
        private int priority;
        private boolean active = true;

        private Entry(InventoryMergeSource source, String id, int defaultPriority, int priority,
                      long sequence) {
            this.source = source;
            this.id = id;
            this.defaultPriority = defaultPriority;
            this.priority = priority;
            this.sequence = sequence;
        }
    }

    private static final class Handle implements Registration {
        private final InventoryMergeMode mode;
        private final Entry entry;

        private Handle(InventoryMergeMode mode, Entry entry) {
            this.mode = mode;
            this.entry = entry;
        }

        @Override
        public InventoryMergeMode mode() {
            return mode;
        }

        @Override
        public InventoryMergeSource source() {
            return entry.source;
        }

        @Override
        public String id() {
            return entry.id;
        }

        @Override
        public int priority() {
            synchronized (LOCK) {
                return entry.priority;
            }
        }

        @Override
        public int defaultPriority() {
            synchronized (LOCK) {
                return entry.defaultPriority;
            }
        }

        @Override
        public boolean isActive() {
            synchronized (LOCK) {
                return entry.active;
            }
        }

        @Override
        public void close() {
            synchronized (LOCK) {
                if (!entry.active) {
                    return;
                }
                entry.active = false;
                List<Entry> list = mode == InventoryMergeMode.LOCAL ? LOCAL_SOURCES : REMOTE_SOURCES;
                for (int i = 0; i < list.size(); i++) {
                    if (list.get(i) == entry) {
                        list.remove(i);
                        break;
                    }
                }
            }
        }
    }

    /** Registers a source according to its {@link InventoryMergeSource#mode()}. */
    public static Registration register(InventoryMergeSource source) {
        return register(source, defaultPriority(source));
    }

    /** Registers a source with an explicit priority (0 only for the reserved built-ins, else >= 1). */
    public static Registration register(InventoryMergeSource source, int priority) {
        Objects.requireNonNull(source, "source");
        if (source instanceof LocalInventorySource local && source.mode() == InventoryMergeMode.LOCAL) {
            return registerLocal(local, priority);
        }
        if (source instanceof RemoteInventorySource remote && source.mode() == InventoryMergeMode.REMOTE) {
            return registerRemote(remote, priority);
        }
        throw new IllegalArgumentException(
                "source must implement the interface matching its mode: " + source.getClass().getName());
    }

    /** Registers a local-mode (live-stack) source at the default non-built-in priority (1). */
    public static Registration registerLocal(LocalInventorySource source) {
        return registerLocal(source, defaultPriority(source));
    }

    /** Registers a local-mode (live-stack) source at an explicit priority. */
    public static Registration registerLocal(LocalInventorySource source, int priority) {
        Objects.requireNonNull(source, "source");
        if (source.mode() != InventoryMergeMode.LOCAL) {
            throw new IllegalArgumentException("local source must report mode LOCAL");
        }
        return add(LOCAL_SOURCES, source, InventoryMergeMode.LOCAL, priority);
    }

    /** Registers a remote-mode (stock + token) source at the default non-built-in priority (1). */
    public static Registration registerRemote(RemoteInventorySource source) {
        return registerRemote(source, defaultPriority(source));
    }

    /** Registers a remote-mode (stock + token) source at an explicit priority. */
    public static Registration registerRemote(RemoteInventorySource source, int priority) {
        Objects.requireNonNull(source, "source");
        if (source.mode() != InventoryMergeMode.REMOTE) {
            throw new IllegalArgumentException("remote source must report mode REMOTE");
        }
        return add(REMOTE_SOURCES, source, InventoryMergeMode.REMOTE, priority);
    }

    private static int defaultPriority(InventoryMergeSource source) {
        Objects.requireNonNull(source, "source");
        String id = normalizedId(source);
        return isReservedBuiltin(source.mode(), id) ? 0 : 1;
    }

    private static String normalizedId(InventoryMergeSource source) {
        String raw = source.id();
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("source id must not be blank");
        }
        return raw.trim();
    }

    private static boolean isReservedBuiltin(InventoryMergeMode mode, String id) {
        return (mode == InventoryMergeMode.LOCAL && BUILTIN_SOPHISTICATED_BACKPACKS_ID.equals(id))
                || (mode == InventoryMergeMode.REMOTE && BUILTIN_ME_ID.equals(id));
    }

    private static void validateRequestedPriority(InventoryMergeMode mode, String id, int priority) {
        if (isReservedBuiltin(mode, id)) {
            if (priority != 0) {
                throw new IllegalArgumentException("built-in source " + id + " must use priority 0");
            }
        } else if (priority < 1) {
            throw new IllegalArgumentException("non-built-in source " + id + " must use priority >= 1");
        }
    }

    private static int effectivePriority(InventoryMergeMode mode, String id, int defaultPriority) {
        if (isReservedBuiltin(mode, id)) {
            defaultPriority = 0;
        }
        Integer configured = InventoryMergeConfig.configured(mode, id);
        if (configured != null) {
            return configured;
        }
        return defaultPriority;
    }

    private static Registration add(List<Entry> list, InventoryMergeSource source, InventoryMergeMode mode,
                                    int priority) {
        synchronized (LOCK) {
            String id = normalizedId(source);
            validateRequestedPriority(mode, id, priority);
            InventoryMergeConfig.ensureLoaded();
            int effective = effectivePriority(mode, id, priority);
            for (Entry entry : list) {
                if (entry.source == source) {
                    throw new IllegalArgumentException("source already registered: " + source.getClass().getName());
                }
                if (entry.id.equals(id)) {
                    throw new IllegalArgumentException(
                            "source id already registered in " + mode + ": " + id);
                }
            }
            Entry entry = new Entry(source, id, priority, effective, nextSequence++);
            list.add(entry);
            return new Handle(mode, entry);
        }
    }

    /**
     * Re-reads {@link InventoryMergeConfig} and applies its values to all active registrations.
     * Built-ins are kept at 0; non-built-ins fall back to their registered default when the file
     * contains a missing or invalid value. Call this after editing the config by hand if the
     * ordering should change without restarting.
     */
    public static void reloadConfig() {
        synchronized (LOCK) {
            InventoryMergeConfig.load();
            for (Entry entry : LOCAL_SOURCES) {
                entry.priority = resolvedForReload(InventoryMergeMode.LOCAL, entry);
            }
            for (Entry entry : REMOTE_SOURCES) {
                entry.priority = resolvedForReload(InventoryMergeMode.REMOTE, entry);
            }
        }
    }

    private static int resolvedForReload(InventoryMergeMode mode, Entry entry) {
        if (isReservedBuiltin(mode, entry.id)) {
            entry.priority = 0;
        }
        Integer configured = InventoryMergeConfig.configured(mode, entry.id);
        return configured != null ? configured : entry.defaultPriority;
    }

    private static List<Entry> ordered(List<Entry> entries) {
        List<Entry> out = new ArrayList<>(entries);
        out.sort(Comparator.comparingInt((Entry entry) -> entry.priority)
                .thenComparingLong(entry -> entry.sequence));
        return out;
    }

    /**
     * Removes a source by identity from either mode's registry. Primarily useful to reload
     * integrations or isolate tests; registration handles are the normal removal mechanism.
     */
    public static boolean unregister(InventoryMergeSource source) {
        Objects.requireNonNull(source, "source");
        synchronized (LOCK) {
            for (int i = 0; i < LOCAL_SOURCES.size(); i++) {
                if (LOCAL_SOURCES.get(i).source == source) {
                    LOCAL_SOURCES.get(i).active = false;
                    LOCAL_SOURCES.remove(i);
                    return true;
                }
            }
            for (int i = 0; i < REMOTE_SOURCES.size(); i++) {
                if (REMOTE_SOURCES.get(i).source == source) {
                    REMOTE_SOURCES.get(i).active = false;
                    REMOTE_SOURCES.remove(i);
                    return true;
                }
            }
            return false;
        }
    }

    /** Immutable snapshot of currently registered local sources, in priority order. */
    public static List<LocalInventorySource> localSources() {
        synchronized (LOCK) {
            List<LocalInventorySource> out = new ArrayList<>(LOCAL_SOURCES.size());
            for (Entry entry : ordered(LOCAL_SOURCES)) {
                out.add((LocalInventorySource) entry.source);
            }
            return List.copyOf(out);
        }
    }

    /** Every registered source with its immutable API default and current player-effective priority. */
    public static List<SourcePriorityInfo> sourcePriorities() {
        synchronized (LOCK) {
            List<SourcePriorityInfo> out = new ArrayList<>(LOCAL_SOURCES.size() + REMOTE_SOURCES.size());
            for (Entry entry : ordered(LOCAL_SOURCES)) {
                out.add(new SourcePriorityInfo(InventoryMergeMode.LOCAL, entry.id, entry.defaultPriority,
                        entry.priority, entry.source));
            }
            for (Entry entry : ordered(REMOTE_SOURCES)) {
                out.add(new SourcePriorityInfo(InventoryMergeMode.REMOTE, entry.id, entry.defaultPriority,
                        entry.priority, entry.source));
            }
            return List.copyOf(out);
        }
    }

    /** Immutable snapshot of currently registered remote sources, in priority order. */
    public static List<RemoteInventorySource> remoteSources() {
        synchronized (LOCK) {
            List<RemoteInventorySource> out = new ArrayList<>(REMOTE_SOURCES.size());
            for (Entry entry : ordered(REMOTE_SOURCES)) {
                out.add((RemoteInventorySource) entry.source);
            }
            return List.copyOf(out);
        }
    }

    /** Snapshot of all registered sources: local sources first, then remote sources. */
    public static List<InventoryMergeSource> sources() {
        synchronized (LOCK) {
            List<InventoryMergeSource> out = new ArrayList<>(LOCAL_SOURCES.size() + REMOTE_SOURCES.size());
            for (String tier : tiersInOrder()) {
                if (InventoryMergeConfig.TIER_LOCAL.equals(tier)) {
                    for (Entry entry : ordered(LOCAL_SOURCES)) {
                        out.add(entry.source);
                    }
                } else if (InventoryMergeConfig.TIER_REMOTE.equals(tier)) {
                    for (Entry entry : ordered(REMOTE_SOURCES)) {
                        out.add(entry.source);
                    }
                }
            }
            return List.copyOf(out);
        }
    }

    /** True when any registered source currently applies to this inventory. */
    public static boolean applies(Inventory inventory) {
        Objects.requireNonNull(inventory, "inventory");
        for (LocalInventorySource source : localSources()) {
            if (source.applies(inventory)) {
                return true;
            }
        }
        for (RemoteInventorySource source : remoteSources()) {
            if (source.applies(inventory)) {
                return true;
            }
        }
        return false;
    }

    /** Stack view of all applicable local sources, in priority order. */
    public static List<ItemStack> localStacks(Inventory inventory) {
        Objects.requireNonNull(inventory, "inventory");
        List<ItemStack> out = null;
        for (LocalInventorySource source : localSources()) {
            if (source.applies(inventory)) {
                if (out == null) {
                    out = new ArrayList<>();
                }
                out.addAll(source.stacks(inventory));
            }
        }
        return out == null ? List.of() : List.copyOf(out);
    }

    /** Stack view of all applicable remote sources, in priority order. */
    public static List<ItemStack> remoteStacks(Inventory inventory) {
        Objects.requireNonNull(inventory, "inventory");
        List<ItemStack> out = null;
        for (RemoteInventorySource source : remoteSources()) {
            if (source.applies(inventory)) {
                if (out == null) {
                    out = new ArrayList<>();
                }
                out.addAll(source.stacks(inventory));
            }
        }
        return out == null ? List.of() : List.copyOf(out);
    }

    /** Merged stock view in the player's current tier order. */
    public static List<ItemStack> stacks(Inventory inventory) {
        Objects.requireNonNull(inventory, "inventory");
        List<ItemStack> out = new ArrayList<>();
        for (String tier : tiersInOrder()) {
            if (InventoryMergeConfig.TIER_LOCAL.equals(tier)) {
                out.addAll(localStacks(inventory));
            } else if (InventoryMergeConfig.TIER_REMOTE.equals(tier)) {
                out.addAll(remoteStacks(inventory));
            }
        }
        return out.isEmpty() ? List.of() : List.copyOf(out);
    }

    /** Tiers ordered by the player's tier priority, then the fixed default vanilla/local/remote tie-break. */
    private static List<String> tiersInOrder() {
        List<String> out = new ArrayList<>(InventoryMergeConfig.TIERS);
        out.sort((a, b) -> {
            int c = Integer.compare(InventoryMergeConfig.tierPriority(a), InventoryMergeConfig.tierPriority(b));
            if (c != 0) {
                return c;
            }
            return Integer.compare(tierDefault(a), tierDefault(b));
        });
        return out;
    }

    private static int tierDefault(String tier) {
        return switch (tier) {
            case InventoryMergeConfig.TIER_VANILLA -> InventoryMergeConfig.DEFAULT_VANILLA_TIER;
            case InventoryMergeConfig.TIER_LOCAL -> InventoryMergeConfig.DEFAULT_LOCAL_TIER;
            case InventoryMergeConfig.TIER_REMOTE -> InventoryMergeConfig.DEFAULT_REMOTE_TIER;
            default -> Integer.MAX_VALUE;
        };
    }

    /**
     * Query source-medium item data without needing a player inventory. Sources are asked in the
     * current merged order; each present result names its source, mode, overall item-side
     * qualification and individual requirement checks. The result is immutable and may contain
     * more than one source for an unusual stack recognised by multiple sources.
     */
    public static List<InventoryMergeItemData> queryItem(ItemStack stack) {
        Objects.requireNonNull(stack, "stack");
        if (stack.isEmpty()) {
            return List.of();
        }
        List<InventoryMergeItemData> out = null;
        for (InventoryMergeSource source : sources()) {
            var data = source.inspectItem(stack);
            if (data.isPresent()) {
                if (out == null) {
                    out = new ArrayList<>();
                }
                out.add(data.get());
            }
        }
        return out == null ? List.of() : List.copyOf(out);
    }

    /** True when any registered source reports a fully item-side-qualified medium for the stack. */
    public static boolean isQualifyingItem(ItemStack stack) {
        for (InventoryMergeItemData data : queryItem(stack)) {
            if (data.qualified()) {
                return true;
            }
        }
        return false;
    }

    /** Live stacks from local sources that may become the main hand directly. */
    public static List<ItemStack> borrowable(Inventory inventory) {
        Objects.requireNonNull(inventory, "inventory");
        List<ItemStack> out = null;
        for (LocalInventorySource source : localSources()) {
            if (source.applies(inventory)) {
                if (out == null) {
                    out = new ArrayList<>();
                }
                out.addAll(source.borrowable(inventory));
            }
        }
        return out == null ? List.of() : List.copyOf(out);
    }

    /** Persists in-place mutations of all applicable local sources. */
    public static void flushLocal(Inventory inventory) {
        Objects.requireNonNull(inventory, "inventory");
        for (LocalInventorySource source : localSources()) {
            if (source.applies(inventory)) {
                source.flush(inventory);
            }
        }
    }

    /** Offers a hand-swap replacement to applicable local sources in priority order. */
    public static boolean swapBorrowed(Inventory inventory, ItemStack borrowed, ItemStack replacement) {
        Objects.requireNonNull(inventory, "inventory");
        for (LocalInventorySource source : localSources()) {
            if (source.applies(inventory) && source.swapBorrowed(inventory, borrowed, replacement)) {
                return true;
            }
        }
        return false;
    }

    /** First non-empty hand token from remote sources, in priority order. */
    public static ItemStack remoteHand(Player player, ItemStack reference) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(reference, "reference");
        for (RemoteInventorySource source : remoteSources()) {
            ItemStack hand = source.remoteHand(player, reference);
            if (!hand.isEmpty()) {
                return hand;
            }
        }
        return ItemStack.EMPTY;
    }

    /** Lets every remote source book consumption of any token it handed out earlier. */
    public static void settleHand(Player player, ItemStack reference) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(reference, "reference");
        for (RemoteInventorySource source : remoteSources()) {
            source.settleHand(player, reference);
        }
    }

    /** Drops per-player state from every registered local and remote source. */
    public static void forgetPlayer(Player player) {
        Objects.requireNonNull(player, "player");
        for (InventoryMergeSource source : sources()) {
            source.forgetPlayer(player);
        }
    }

    // --- target-specific operations -------------------------------------------------------------

    /**
     * Whether the concrete target currently applies to this inventory. Unlike the untargeted
     * {@link #applies(Inventory)}, this never falls back to every target the source offers. An
     * unregistered/stale target matches nothing.
     */
    public static boolean applies(Inventory inventory, InventoryMergeTarget target) {
        Objects.requireNonNull(inventory, "inventory");
        Objects.requireNonNull(target, "target");
        if (!isActiveTarget(target)) {
            return false;
        }
        return target.source().applies(inventory, target);
    }

    /** Stack view of one concrete local target, in its source-defined order. */
    public static List<ItemStack> localStacks(Inventory inventory, InventoryMergeTarget target) {
        Objects.requireNonNull(inventory, "inventory");
        Objects.requireNonNull(target, "target");
        if (target.mode() != InventoryMergeMode.LOCAL || !isActiveTarget(target)) {
            return List.of();
        }
        InventoryMergeSource source = target.source();
        if (!(source instanceof LocalInventorySource) || !source.applies(inventory, target)) {
            return List.of();
        }
        List<ItemStack> stacks = source.stacks(inventory, target);
        return stacks.isEmpty() ? List.of() : List.copyOf(stacks);
    }

    /** Stack view of one concrete remote target (for counts/display), or empty when it is local. */
    public static List<ItemStack> remoteStacks(Inventory inventory, InventoryMergeTarget target) {
        Objects.requireNonNull(inventory, "inventory");
        Objects.requireNonNull(target, "target");
        if (target.mode() != InventoryMergeMode.REMOTE || !isActiveTarget(target)) {
            return List.of();
        }
        InventoryMergeSource source = target.source();
        if (!(source instanceof RemoteInventorySource) || !source.applies(inventory, target)) {
            return List.of();
        }
        List<ItemStack> stacks = source.stacks(inventory, target);
        return stacks.isEmpty() ? List.of() : List.copyOf(stacks);
    }

    /** The stacks of this one target: local when it is local, remote when it is remote. */
    public static List<ItemStack> stacks(Inventory inventory, InventoryMergeTarget target) {
        Objects.requireNonNull(inventory, "inventory");
        Objects.requireNonNull(target, "target");
        return target.mode() == InventoryMergeMode.LOCAL
                ? localStacks(inventory, target)
                : remoteStacks(inventory, target);
    }

    /** Live stacks of one concrete local target that may become the main hand directly. */
    public static List<ItemStack> borrowable(Inventory inventory, InventoryMergeTarget target) {
        Objects.requireNonNull(inventory, "inventory");
        Objects.requireNonNull(target, "target");
        if (target.mode() != InventoryMergeMode.LOCAL || !isActiveTarget(target)) {
            return List.of();
        }
        InventoryMergeSource source = target.source();
        if (!(source instanceof LocalInventorySource local) || !local.applies(inventory, target)) {
            return List.of();
        }
        List<ItemStack> stacks = local.borrowable(inventory, target);
        return stacks.isEmpty() ? List.of() : List.copyOf(stacks);
    }

    /** Persists in-place mutations for one concrete local target only. */
    public static void flushLocal(Inventory inventory, InventoryMergeTarget target) {
        Objects.requireNonNull(inventory, "inventory");
        Objects.requireNonNull(target, "target");
        if (target.mode() != InventoryMergeMode.LOCAL || !isActiveTarget(target)) {
            return;
        }
        InventoryMergeSource source = target.source();
        if (source instanceof LocalInventorySource local && local.applies(inventory, target)) {
            local.flush(inventory, target);
        }
    }

    /**
     * Offers a hand-swap replacement to this one concrete local target. Other targets of the same
     * source are never asked when the exact borrowed stack does not belong to this target.
     */
    public static boolean swapBorrowed(Inventory inventory, InventoryMergeTarget target,
                                       ItemStack borrowed, ItemStack replacement) {
        Objects.requireNonNull(inventory, "inventory");
        Objects.requireNonNull(target, "target");
        if (target.mode() != InventoryMergeMode.LOCAL || !isActiveTarget(target)) {
            return false;
        }
        InventoryMergeSource source = target.source();
        return source instanceof LocalInventorySource local && local.applies(inventory, target)
                && local.swapBorrowed(inventory, target, borrowed, replacement);
    }

    /**
     * First non-empty hand token supplied by this concrete remote target. Tokens issued for
     * different targets are settled independently through the target-aware
     * {@link #settleHand(Player, ItemStack, InventoryMergeTarget)}.
     */
    public static ItemStack remoteHand(Player player, ItemStack reference, InventoryMergeTarget target) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(target, "target");
        if (target.mode() != InventoryMergeMode.REMOTE || !isActiveTarget(target)) {
            return ItemStack.EMPTY;
        }
        InventoryMergeSource source = target.source();
        return source instanceof RemoteInventorySource remote
                ? remote.remoteHand(player, reference, target) : ItemStack.EMPTY;
    }

    /**
     * Lets this one concrete remote target book consumption of any token it handed out. A source
     * that issues targeted tokens is responsible for making its untargeted
     * {@link #settleHand(Player, ItemStack)} book all of its targets too, so a caller that keeps
     * ticking the global path cannot leave a consumed-target debt unbooked (the built-in ME source
     * does this). Other callers should keep using this target-aware overload.
     */
    public static void settleHand(Player player, ItemStack reference, InventoryMergeTarget target) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(target, "target");
        if (target.mode() != InventoryMergeMode.REMOTE || !isActiveTarget(target)) {
            return;
        }
        InventoryMergeSource source = target.source();
        if (source instanceof RemoteInventorySource remote) {
            remote.settleHand(player, reference, target);
        }
    }

    /**
     * A target matches only its exact registered source instance. Re-registering an integration
     * creates a new instance, so handles from the old registration deliberately stop applying.
     */
    private static boolean isActiveTarget(InventoryMergeTarget target) {
        synchronized (LOCK) {
            List<Entry> entries = target.mode() == InventoryMergeMode.LOCAL ? LOCAL_SOURCES : REMOTE_SOURCES;
            for (Entry entry : entries) {
                if (entry.active && entry.source == target.source() && entry.source.mode() == target.mode()) {
                    return true;
                }
            }
            return false;
        }
    }
}
