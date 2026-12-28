package dev.raincatcoco.badinventory.integration.me;

import appeng.api.config.Actionable;
import appeng.api.implementations.items.IAEItemPowerStorage;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import appeng.core.AEConfig;
import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.api.InventoryMergeApi;
import dev.raincatcoco.badinventory.api.InventoryMergeItemData;
import dev.raincatcoco.badinventory.api.InventoryMergeTarget;
import dev.raincatcoco.badinventory.api.RemoteInventorySource;
import dev.raincatcoco.badinventory.core.BindingAccess;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import dev.raincatcoco.badinventory.core.RemoteHand;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The ME network of a carried wireless terminal as an extra inventory.
 *
 * <p>Two rules shape this class:</p>
 *
 * <ul>
 *   <li><b>The network is a remote store.</b> {@link #stacks} reports counts only - the entries are
 *       freshly built copies, so handing one out as the main hand would make items free. A stack
 *       that may be used comes from {@link #remoteHand} instead, and the network pays for it in
 *       {@link #settleHand}.</li>
 *   <li><b>Nothing is pulled into the inventory.</b> When the vanilla slots and the backpack cannot
 *       supply the item, the hand receives a token straight from the network. Vanilla consumes the
 *       token in place; the tick then books exactly what disappeared (one extract, one wireless
 *       drain) and refills the token for the next use. That mirrors the backpack path, where the
 *       hand borrows the live stack and nothing moves around.</li>
 * </ul>
 *
 * <p>Which terminal is accepted is {@link MeTerminals}' business - including AE2WTLib's terminals
 * and their Quantum Bridge Card. Every view and hand state belongs to a concrete
 * {@link InventoryMergeTarget}: the untargeted API resolves its first reachable terminal to that
 * terminal's wireless-link or quantum-singularity target before consulting any state, so an
 * issued automatic token stays tied to the network it came from and every explicit target shares
 * the same implementation.</p>
 */
public final class MeStorage implements RemoteInventorySource {
    static final ResourceLocation IMPORT_CARD =
            ResourceLocation.fromNamespaceAndPath("ae2importexportcard", "import_card");
    static final ResourceLocation EXPORT_CARD =
            ResourceLocation.fromNamespaceAndPath("ae2importexportcard", "export_card");
    /** One pull per second may print a line; a stack of bread must not flood the log. */
    private static final long PULL_LOG_INTERVAL_MS = 1000L;
    /** The network listing is rebuilt at most four times a second; the hand path asks often. */
    private static final long VIEW_TTL_MS = 250L;

    private final Map<HandKey, RemoteHand> hands = new ConcurrentHashMap<>();
    /** One MeStorage serves the whole server, so view caches are partitioned by player and target. */
    private final Map<HandKey, View> views = new HashMap<>();
    /** 250 ms cache for the automatic path's first-reachable choice; state itself is never targetless. */
    private final Map<UUID, AutoTarget> autoTargets = new HashMap<>();
    private final Map<UUID, String> lastRefusal = new ConcurrentHashMap<>();
    private String lastDiagnostic = "";
    private long lastPullLogMs;

    private static final class View {
        private List<ItemStack> items = List.of();
        private long builtAt;
        private boolean affordable;
    }

    /**
     * All token and view state is keyed by a concrete target (wireless GlobalPos or quantum
     * singularity frequency). The untargeted API resolves its first reachable terminal to such a
     * target before it reads or changes any state.
     */
    private record HandKey(UUID playerId, Object target) {
    }

    private record AutoTarget(Object target, long builtAt) {
    }

    @Override
    public String id() {
        return InventoryMergeApi.BUILTIN_ME_ID;
    }

    @Override
    public boolean applies(Inventory inventory) {
        if (inventory.player.level().isClientSide()) {
            return false;
        }
        MeTerminals.Scan scan = scan(inventory.player);
        // The line that answers "why is my terminal not feeding the bar": every candidate with its
        // item id, both cards and AE2's own link verdict. Not behind a dev flag, because it is the
        // only diagnostic a normal player log will ever contain.
        String state = scan.summary() + " -> " + (scan.first() != null ? "active" : "inactive");
        if (!state.equals(lastDiagnostic)) {
            lastDiagnostic = state;
            BadInventory.LOGGER.info("ME source: {}", state);
        }
        return scan.first() != null;
    }

    @Override
    public boolean applies(Inventory inventory, InventoryMergeTarget target) {
        if (inventory.player.level().isClientSide()) {
            return false;
        }
        Object selection = targetSelection(target);
        return selection != null && scan(inventory.player, selection).first() != null;
    }

    @Override
    public List<ItemStack> stacks(Inventory inventory) {
        if (inventory.player.level().isClientSide()) {
            return List.of();
        }
        Object target = autoTarget(inventory.player);
        return target == null ? List.of() : view(inventory.player, target);
    }

    @Override
    public List<ItemStack> stacks(Inventory inventory, InventoryMergeTarget target) {
        if (inventory.player.level().isClientSide()) {
            return List.of();
        }
        Object selection = targetSelection(target);
        return selection == null ? List.of() : view(inventory.player, selection);
    }

    @Override
    public Optional<InventoryMergeItemData> inspectItem(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !MeTerminals.looksLikeTerminal(stack)) {
            return Optional.empty();
        }
        boolean importCard = MeTerminals.hasCard(stack, IMPORT_CARD);
        boolean exportCard = MeTerminals.hasCard(stack, EXPORT_CARD);
        Map<String, Boolean> requirements = new LinkedHashMap<>();
        requirements.put(InventoryMergeItemData.IMPORT_CARD, importCard);
        requirements.put(InventoryMergeItemData.EXPORT_CARD, exportCard);
        Object parameter = MeTerminals.targetParameter(stack);
        Optional<InventoryMergeTarget> target = parameter == null ? Optional.empty()
                : Optional.of(new InventoryMergeTarget(this, parameter));
        return Optional.of(new InventoryMergeItemData(id(), mode(),
                importCard && exportCard, requirements, target));
    }

    // --- straight-to-hand ------------------------------------------------------------------

    @Override
    public ItemStack remoteHand(Player player, ItemStack reference) {
        if (reference.isEmpty() || player.level().isClientSide() || player.isCreative()) {
            return ItemStack.EMPTY;
        }
        Object target = autoTarget(player);
        return target == null ? ItemStack.EMPTY : remoteHandFor(player, reference, target);
    }

    @Override
    public ItemStack remoteHand(Player player, ItemStack reference, InventoryMergeTarget target) {
        Object selection = targetSelection(target);
        return selection == null ? ItemStack.EMPTY : remoteHandFor(player, reference, selection);
    }

    private ItemStack remoteHandFor(Player player, ItemStack reference, Object target) {
        view(player, target);
        View cached = views.get(new HandKey(player.getUUID(), target));
        RemoteHand hand = hands.computeIfAbsent(new HandKey(player.getUUID(), target),
                id -> new RemoteHand());
        return hand.hand(reference, cached != null && cached.affordable
                && networkHolds(cached.items, reference));
    }

    @Override
    public void settleHand(Player player, ItemStack reference) {
        if (player.level().isClientSide()) {
            return;
        }
        UUID id = player.getUUID();
        // The untargeted tick path must also book debts of explicitly targeted tokens.
        for (HandKey key : List.copyOf(hands.keySet())) {
            if (key.playerId().equals(id)) {
                settleHandAt(player, key, reference);
            }
        }
    }

    @Override
    public void settleHand(Player player, ItemStack reference, InventoryMergeTarget target) {
        if (player.level().isClientSide()) {
            return;
        }
        Object selection = targetSelection(target);
        if (selection != null) {
            settleHandAt(player, new HandKey(player.getUUID(), selection), reference);
        }
    }

    /** Settles exactly one automatic or targeted token state. */
    private void settleHandAt(Player player, HandKey key, ItemStack reference) {
        RemoteHand hand = hands.get(key);
        if (hand == null) {
            return;
        }
        if (player.isCreative()) {
            // Switching to creative must not erase the debt of an item consumed just before it.
            hand.discardToken();
        } else {
            hand.settle((owner, used) -> pullFor(owner, used, key.target()), player, reference);
        }
        if (hand.isIdle()) {
            hands.remove(key, hand);
        }
    }

    @Override
    public void forgetPlayer(Player player) {
        UUID id = player.getUUID();
        views.keySet().removeIf(key -> key.playerId().equals(id));
        autoTargets.remove(id);
        lastRefusal.remove(id);
        ItemStack selected = ItemStack.EMPTY;
        PlayerBindings bindings = BindingAccess.of(player);
        if (bindings != null && bindings.selected() >= 0) {
            selected = bindings.get(bindings.selected());
        }
        // Book any already-consumed item while the terminal/inventory still exist. If settlement
        // fails, discard only the unused token and keep the debt in memory: on rejoin the hand will
        // stay empty until the debt has been paid, so relogging cannot duplicate the item.
        for (HandKey key : List.copyOf(hands.keySet())) {
            if (!key.playerId().equals(id)) {
                continue;
            }
            RemoteHand hand = hands.get(key);
            if (hand == null) {
                continue;
            }
            hand.settle((owner, used) -> pullFor(owner, used, key.target()), player, selected);
            hand.discardToken();
            if (hand.isIdle()) {
                hands.remove(key, hand);
            }
        }
    }

    /**
     * Extracts from exactly the target network, or from the automatically first reachable network
     * when {@code target} is null. The token state chooses which overload to call at settlement.
     */
    private ItemStack pullFor(Player player, ItemStack reference, Object target) {
        MeTerminals.Found found = scan(player, target).first();
        if (found == null) {
            refuse(player, "no reachable terminal", reference);
            return ItemStack.EMPTY;
        }
        MEStorage me = storageOf(found.grid());
        if (me == null) {
            refuse(player, "the linked grid has no storage service", reference);
            return ItemStack.EMPTY;
        }
        ItemStack terminalStack = found.stack();
        if (!(terminalStack.getItem() instanceof IAEItemPowerStorage power)) {
            refuse(player, "the terminal cannot hold power", reference);
            return ItemStack.EMPTY;
        }
        double cost = powerCost(player, terminalStack);
        double available = power.getAECurrentPower(terminalStack);
        if (available < cost) {
            refuse(player, "terminal out of power (" + (long) available + " < " + (long) cost + ")", reference);
            return ItemStack.EMPTY;
        }
        AEItemKey key = AEItemKey.of(reference);
        if (key == null) {
            return ItemStack.EMPTY;
        }
        IActionSource source = IActionSource.ofPlayer(player);
        long extracted = me.extract(key, 1, Actionable.MODULATE, source);
        if (extracted <= 0) {
            refuse(player, "the network does not hold it (or the player may not extract)", reference);
            return ItemStack.EMPTY;
        }
        ItemStack chargedTerminal;
        if (found.writer() != null) {
            // Never charge the live stack by aliasing it. Build the new components on a copy and
            // commit through the real inventory/Curios slot setter so that container sees a normal
            // replacement and syncs/saves it. Direct mutation here is how an equipped terminal
            // could vanish from its slot in the hands of another container implementation.
            chargedTerminal = terminalStack.copy();
            power.extractAEPower(chargedTerminal, cost, Actionable.MODULATE);
            found.writer().accept(chargedTerminal);
        } else {
            // Backpack contents have no public slot setter here. Mutate the live stack, then let
            // flushLocal hand its changed components back to the owning backpack slot.
            chargedTerminal = terminalStack;
            power.extractAEPower(chargedTerminal, cost, Actionable.MODULATE);
        }
        InventoryMergeApi.flushLocal(player.getInventory());
        invalidateView(player);
        lastRefusal.remove(player.getUUID());
        long now = System.currentTimeMillis();
        if (now - lastPullLogMs >= PULL_LOG_INTERVAL_MS) {
            lastPullLogMs = now;
            BadInventory.LOGGER.info("ME pull: {} x1 cost={} left={} from {}",
                    reference.getHoverName().getString(), (long) cost,
                    (long) power.getAECurrentPower(chargedTerminal), found.where());
        }
        return key.toStack((int) extracted);
    }

    // --- internals ---------------------------------------------------------------------------

    /** Prints a pull refusal once per distinct reason, so a retry loop cannot flood the log. */
    private void refuse(Player player, String reason, ItemStack reference) {
        // Power/range can change between pulls; let the next hand-out re-check instead of trusting
        // the cached "affordable" answer.
        invalidateView(player);
        String line = reason + " <" + reference.getHoverName().getString() + ">";
        UUID id = player.getUUID();
        if (line.equals(lastRefusal.get(id))) {
            return;
        }
        lastRefusal.put(id, line);
        BadInventory.LOGGER.info("ME pull refused: {}", line);
    }

    private void invalidateView(Player player) {
        UUID id = player.getUUID();
        for (Map.Entry<HandKey, View> entry : views.entrySet()) {
            if (entry.getKey().playerId().equals(id)) {
                entry.getValue().builtAt = 0L;
            }
        }
        autoTargets.remove(id);
    }

    /**
     * The item-side parameter of a target this source issued. A wireless binding is a
     * {@link GlobalPos}; an AE2WTLib quantum binding is its singularity frequency. Null means an
     * unowned/malformed target.
     */
    private Object targetSelection(InventoryMergeTarget target) {
        if (target == null || target.source() != this) {
            return null;
        }
        Object parameter = target.parameter();
        return parameter instanceof GlobalPos || parameter instanceof MeTerminals.QuantumTarget
                ? parameter : null;
    }

    private static MEStorage storageOf(IGrid grid) {
        IStorageService storage = grid.getService(IStorageService.class);
        return storage == null ? null : storage.getInventory();
    }

    /** AE2's own wireless drain for the current distance; the per-operation cost. */
    private static double powerCost(Player player, ItemStack terminal) {
        double distance = MeTerminals.distance(terminal, player);
        return Math.max(1.0, AEConfig.instance().wireless_getDrainRate(distance));
    }

    private static boolean networkHolds(List<ItemStack> items, ItemStack reference) {
        for (ItemStack stack : items) {
            if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, reference)) {
                return true;
            }
        }
        return false;
    }

    private List<ItemStack> view(Player player, Object target) {
        View cached = views.computeIfAbsent(new HandKey(player.getUUID(), target), ignored -> new View());
        long now = System.currentTimeMillis();
        if (cached.builtAt != 0L && now - cached.builtAt < VIEW_TTL_MS) {
            return cached.items;
        }
        cached.builtAt = now;
        MeTerminals.Found found = scan(player, target).first();
        if (found == null) {
            cached.affordable = false;
            cached.items = List.of();
            return cached.items;
        }
        MEStorage me = storageOf(found.grid());
        if (me == null) {
            cached.affordable = false;
            cached.items = List.of();
            return cached.items;
        }
        ItemStack terminal = found.stack();
        cached.affordable = terminal.getItem() instanceof IAEItemPowerStorage power
                && power.getAECurrentPower(terminal) >= powerCost(player, terminal);
        List<ItemStack> out = new ArrayList<>();
        for (var entry : me.getAvailableStacks()) {
            AEKey key = entry.getKey();
            long amount = entry.getLongValue();
            if (amount <= 0 || !(key instanceof AEItemKey itemKey)) {
                continue;
            }
            ItemStack stack = itemKey.toStack((int) Math.min(Integer.MAX_VALUE, amount));
            if (!stack.isEmpty()) {
                out.add(stack);
            }
        }
        cached.items = List.copyOf(out);
        return cached.items;
    }

    /** The first terminal accepted by the existing scan, resolved to the target that selected it. */
    private Object autoTarget(Player player) {
        UUID id = player.getUUID();
        long now = System.currentTimeMillis();
        AutoTarget cached = autoTargets.get(id);
        if (cached != null && now - cached.builtAt() < VIEW_TTL_MS) {
            return cached.target();
        }
        MeTerminals.Found first = scan(player).first();
        Object target = first == null ? null : first.target();
        autoTargets.put(id, new AutoTarget(target, now));
        return target;
    }

    MeTerminals.Scan scan(Player player) {
        return scan(player, null);
    }

    /**
     * Scans with an optional stored-link filter. A null target keeps the original first-reachable
     * selection used by the untargeted API.
     */
    MeTerminals.Scan scan(Player player, Object target) {
        Inventory inventory = player.getInventory();
        // Only local providers are consulted here: the ME source must not call back into its own
        // merged view while scanning carried items (a terminal may live inside a backpack).
        List<ItemStack> extra = InventoryMergeApi.localStacks(inventory);
        List<MeTerminals.LocatedStack> curios = MeIntegration.curioStacks(player);
        return MeTerminals.scan(inventory, extra, curios, player, target);
    }
}
