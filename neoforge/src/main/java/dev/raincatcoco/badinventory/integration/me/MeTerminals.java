package dev.raincatcoco.badinventory.integration.me;

import appeng.api.implementations.items.IAEItemPowerStorage;
import appeng.api.implementations.blockentities.IWirelessAccessPoint;
import appeng.api.features.Locatables;
import appeng.api.ids.AEComponents;
import appeng.api.networking.IGrid;
import appeng.api.upgrades.IUpgradeInventory;
import appeng.api.upgrades.IUpgradeableItem;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionHost;
import appeng.blockentity.networking.WirelessAccessPointBlockEntity;
import appeng.items.tools.powered.WirelessTerminalItem;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Finds wirelessly linked AE2 terminals among everything the player carries.
 *
 * <p>Two things this has to survive:</p>
 *
 * <ul>
 *   <li><b>Other terminal items.</b> AE2 exposes no interface for "linked to a grid" -
 *       {@code getLinkedGrid(stack, level, sink)} is a method on {@link WirelessTerminalItem}.
 *       Other addon terminal shapes are reached by duck typing: one reflective lookup per item
 *       class, cached, looking for the same method shape. AE2WTLib's Quantum Bridge Card is a
 *       separate item-data binding (the paired singularity), resolved below.</li>
 *   <li><b>Terminals that are not in the 41 inventory slots.</b> A terminal can sit inside a
 *       qualifying backpack, which the mod already treats as inventory space. Those contents are
 *       handed to {@link #scan} by the caller.</li>
 * </ul>
 *
 * <p>Every candidate is described with its registry id, its two cards and the link result, so one
 * look at the log answers "why is this terminal not feeding the bar".</p>
 */
final class MeTerminals {
    /** AE2WTLib's Quantum Bridge Card: the terminal then works from anywhere, across dimensions. */
    private static final ResourceLocation QUANTUM_CARD =
            ResourceLocation.fromNamespaceAndPath("ae2wtlib", "quantum_bridge_card");
    /** AE2WTLib stores the paired singularity in this component of the terminal stack. */
    private static final ResourceLocation QUANTUM_SINGULARITY =
            ResourceLocation.fromNamespaceAndPath("ae2wtlib", "singularity");
    /** AEInfinityBooster cards placed in the bound Wireless Access Point's booster slot. */
    private static final ResourceLocation INFINITY_RANGE_BOOSTER =
            ResourceLocation.fromNamespaceAndPath("aeinfinitybooster", "infinity_card");
    private static final ResourceLocation DIMENSION_CARD =
            ResourceLocation.fromNamespaceAndPath("aeinfinitybooster", "dimension_card");

    /**
     * Item-side identity of an AE2WTLib quantum-bridge binding. The frequency is the paired
     * singularity's entanglement id; the live bridge/grid is resolved only at runtime.
     */
    record QuantumTarget(long frequency) {
    }
    /** A terminal that can act on its network right now. */
    record Found(ItemStack stack, IGrid grid, String where, Object target,
                 Consumer<ItemStack> writer) {
        Found(ItemStack stack, IGrid grid, String where, Object target) {
            this(stack, grid, where, target, null);
        }
    }

    /**
     * One non-inventory candidate stack, the location used in the diagnostic line and the exact
     * slot writer that persists a charged copy. A null writer means the caller flushes in place.
     */
    record LocatedStack(ItemStack stack, String where, Consumer<ItemStack> writer) {
        LocatedStack(ItemStack stack, String where) {
            this(stack, where, null);
        }
    }

    /** Everything the last walk saw, for the once-per-change diagnostic. */
    record Scan(List<Found> found, List<String> seen) {
        Found first() {
            return found.isEmpty() ? null : found.get(0);
        }

        String summary() {
            return seen.isEmpty() ? "no wireless terminal" : String.join("; ", seen);
        }
    }

    /** Method cache: item class -> {@code getLinkedGrid(ItemStack, Level, Consumer)}. */
    private static final Map<Class<?>, Optional<Method>> GRID_METHODS = new ConcurrentHashMap<>();
    /** Method cache: item class -> {@code getLinkedPosition(ItemStack)}. */
    private static final Map<Class<?>, Optional<Method>> POSITION_METHODS = new ConcurrentHashMap<>();

    private MeTerminals() {
    }

    /**
     * Walks player slots, local-store contents and Curios once. A non-null {@code target} keeps
     * only terminals whose stored link parameter equals it; the normal runtime reachability checks
     * still run after this filter. A null target is the automatic first-reaching walk and each
     * accepted {@link Found} still carries its concrete target for the caller to pin.
     *
     * @param inventory the player's own slots (armour and offhand included)
     * @param extraStack terminals found in an extra store's contents (a qualifying backpack)
     * @param curioStacks terminals in equipped Curios slots (optional, see {@code CuriosSlotQuery})
     */
    static Scan scan(Inventory inventory, List<ItemStack> extraStack,
                     List<LocatedStack> curioStacks, Player player, Object target) {
        ScanBuilder builder = new ScanBuilder(target);
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            int slot = i;
            builder.offer(inventory.getItem(i), "slot=" + i, player,
                    charged -> inventory.setItem(slot, charged));
        }
        if (extraStack != null) {
            for (int i = 0; i < extraStack.size(); i++) {
                builder.offer(extraStack.get(i), "backpack[" + i + "]", player, null);
            }
        }
        if (curioStacks != null) {
            for (LocatedStack located : curioStacks) {
                if (located != null && located.stack() != null) {
                    builder.offer(located.stack(), located.where(), player, located.writer());
                }
            }
        }
        return builder.build();
    }

    static boolean looksLikeTerminal(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        if (item instanceof WirelessTerminalItem) {
            return true;
        }
        // AE2WTLib's terminals are powered and upgradeable but not an AE2 terminal class.
        return item instanceof IAEItemPowerStorage && item instanceof IUpgradeableItem;
    }

    static boolean hasCard(ItemStack terminal, ResourceLocation id) {
        if (!(terminal.getItem() instanceof IUpgradeableItem upgradeable)) {
            return false;
        }
        IUpgradeInventory upgrades = upgradeable.getUpgrades(terminal);
        if (upgrades == null) {
            return false;
        }
        for (int i = 0; i < upgrades.size(); i++) {
            if (id.equals(BuiltInRegistries.ITEM.getKey(upgrades.getStackInSlot(i).getItem()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * The item-side address of a terminal. AE2WTLib's quantum-bridge binding is identified by the
     * entanglement frequency stored on the singularity inside the terminal, not by the old
     * wireless access point. That also makes a quantum-only terminal (no linked access point at
     * all) addressable. Wireless-only terminals keep the existing {@link GlobalPos} parameter.
     * {@code null} means the terminal carries no address.
     */
    static Object targetParameter(ItemStack terminal) {
        Long frequency = quantumFrequency(terminal);
        return frequency == null ? linkedPosition(terminal) : new QuantumTarget(frequency);
    }

    /**
     * The paired singularity's frequency when the terminal has both AE2WTLib's Quantum Bridge
     * Card and a valid singularity component; null otherwise (normal wireless fallback).
     */
    static Long quantumFrequency(ItemStack terminal) {
        if (!hasCard(terminal, QUANTUM_CARD)) {
            return null;
        }
        DataComponentType<ItemStack> type = singularityComponent();
        if (type == null) {
            return null;
        }
        ItemStack singularity = terminal.get(type);
        if (singularity == null || singularity.isEmpty()) {
            return null;
        }
        return singularity.get(AEComponents.ENTANGLED_SINGULARITY_ID);
    }

    @SuppressWarnings("unchecked")
    private static DataComponentType<ItemStack> singularityComponent() {
        return (DataComponentType<ItemStack>) (DataComponentType<?>)
                BuiltInRegistries.DATA_COMPONENT_TYPE.get(QUANTUM_SINGULARITY);
    }

    /**
     * Distance from the player to the linked block, for AE2's own drain rate. Returns 0 when the
     * terminal does not expose a linked position, which is AE2's cheapest rate.
     */
    static double distance(ItemStack terminal, Player player) {
        GlobalPos linked = linkedPosition(terminal);
        return linked == null ? 0.0 : Math.sqrt(linked.pos().distSqr(player.blockPosition()));
    }

    /** Where the terminal is linked to, whatever terminal class it is. */
    static GlobalPos linkedPosition(ItemStack terminal) {
        if (terminal.getItem() instanceof WirelessTerminalItem wireless) {
            return wireless.getLinkedPosition(terminal);
        }
        Method method = POSITION_METHODS.computeIfAbsent(terminal.getItem().getClass(),
                type -> Optional.ofNullable(findMethod(type, "getLinkedPosition", ItemStack.class))).orElse(null);
        if (method == null) {
            return null;
        }
        try {
            Object value = method.invoke(terminal.getItem(), terminal);
            return value instanceof GlobalPos pos ? pos : null;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    /** {@code null} when the terminal cannot reach a grid; {@code note} then holds AE2's reason. */
    private static IGrid linkedGrid(ItemStack stack, Player player, Consumer<String> note) {
        Level level = player.level();
        Consumer<Component> sink = message -> {
            if (message != null) {
                note.accept(message.getString());
            }
        };
        if (stack.getItem() instanceof WirelessTerminalItem wireless) {
            try {
                return wireless.getLinkedGrid(stack, level, sink);
            } catch (RuntimeException failure) {
                note.accept(failure.toString());
                return null;
            }
        }
        Item item = stack.getItem();
        Method method = GRID_METHODS.computeIfAbsent(item.getClass(),
                type -> Optional.ofNullable(findMethod(type, "getLinkedGrid", ItemStack.class, Level.class, Consumer.class)))
                .orElse(null);
        if (method == null) {
            note.accept("the item exposes no getLinkedGrid");
            return null;
        }
        try {
            Object grid = method.invoke(item, stack, level, sink);
            return grid instanceof IGrid found ? found : null;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            note.accept(failure.toString());
            return null;
        }
    }

    /**
     * AE2's getLinkedGrid only verifies that the linked block is loaded and returns its grid; its
     * own wireless menu normally reads the range from the access point found on that grid. Use the
     * <b>actual linked block</b> here: another access point on the same network must not make this
     * terminal work outside the range of the block it is bound to.
     *
     * <p>The range is the access point's live {@link IWirelessAccessPoint#getRange()} value, not a
     * hard-coded 16-block limit. A positive infinite range is AE2's unlimited-range encoding and
     * also lifts the dimension boundary. Finite ranges remain same-dimension only. An inactive
     * access point never counts, even if another block on its network is active.</p>
     *
     * <p>AEInfinityBooster does not change {@code getRange()}: it puts an Infinity Range Booster
     * (unlimited within the same dimension) or a Dimension Card (also unlimited across dimensions)
     * into the bound access point's booster slot and patches AE2's terminal-menu range check.
     * This source has to apply the same card semantics itself. Both still require an active bound
     * access point. The cards are identified by registry id so AE2WTLib/AEInfinityBooster remain
     * optional compile-time dependencies.</p>
     */
    private static boolean inWirelessRange(GlobalPos linked, Player player) {
        if (linked == null || player.getServer() == null) {
            return false;
        }
        ServerLevel level = player.getServer().getLevel(linked.dimension());
        if (level == null || !(level.getBlockEntity(linked.pos()) instanceof IWirelessAccessPoint accessPoint)
                || !accessPoint.isActive()) {
            return false;
        }
        boolean sameDimension = level == player.level();
        double dx = linked.pos().getX() - player.getX();
        double dy = linked.pos().getY() - player.getY();
        double dz = linked.pos().getZ() - player.getZ();
        return withinAccessPointRange(accessPointBooster(accessPoint), accessPoint.getRange(), sameDimension,
                dx * dx + dy * dy + dz * dz);
    }

    private static ItemStack accessPointBooster(IWirelessAccessPoint accessPoint) {
        if (!(accessPoint instanceof WirelessAccessPointBlockEntity block)) {
            return ItemStack.EMPTY;
        }
        return block.getInternalInventory().getStackInSlot(0);
    }

    /**
     * Combined access-point rules. AEInfinityBooster's Infinity Range Booster lifts the radius
     * only within its dimension; its Dimension Card does the same and also crosses dimensions.
     * Without those cards, apply AE2's actual access-point range rule.
     */
    static boolean withinAccessPointRange(ItemStack booster, double range, boolean sameDimension,
                                          double distanceSquared) {
        if (!booster.isEmpty()) {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(booster.getItem());
            if (DIMENSION_CARD.equals(id)) {
                return true;
            }
            if (INFINITY_RANGE_BOOSTER.equals(id)) {
                return sameDimension;
            }
        }
        return withinAccessPointRange(range, sameDimension, distanceSquared);
    }

    /**
     * Range predicate shared by the real access-point check and the pure dev check. AE2 uses the
     * strict squared-distance test and same-dimension restriction for finite ranges; +infinity is
     * its unlimited-range sentinel and deliberately ignores both distance and dimension.
     */
    static boolean withinAccessPointRange(double range, boolean sameDimension, double distanceSquared) {
        if (Double.isNaN(range) || range <= 0.0) {
            return false;
        }
        if (range == Double.POSITIVE_INFINITY) {
            return true;
        }
        if (!sameDimension) {
            return false;
        }
        double rangeSquared = range * range;
        return distanceSquared < rangeSquared;
    }

    /**
     * Resolves AE2WTLib's quantum-bridge route from the singularity embedded in the terminal.
     * Pairing is by the singularity's entanglement frequency (AE2WTLib checks both signs); the
     * bridge must have a usable actionable grid, be on the terminal's linked network when that
     * network is available, and have network power. Quantum makes the wireless access point and
     * its range irrelevant; it is still the same ME inventory.
     */
    private static IGrid quantumGrid(ItemStack stack, Player player, IGrid directGrid, Consumer<String> note) {
        Long frequency = quantumFrequency(stack);
        if (frequency == null) {
            note.accept("quantum bridge card: no entangled singularity");
            return null;
        }
        IActionHost bridge = Locatables.quantumNetworkBridges().get(player.level(), frequency);
        if (bridge == null) {
            bridge = Locatables.quantumNetworkBridges().get(player.level(), -frequency);
        }
        if (bridge == null) {
            note.accept("quantum bridge not found for singularity " + frequency);
            return null;
        }
        IGridNode node = bridge.getActionableNode();
        IGrid grid = node == null ? null : node.getGrid();
        if (grid == null) {
            note.accept("quantum bridge has no actionable grid");
            return null;
        }
        if (directGrid != null && directGrid != grid) {
            note.accept("quantum bridge is on a different network");
            return null;
        }
        if (!grid.getEnergyService().isNetworkPowered()) {
            note.accept("quantum bridge network is not powered");
            return null;
        }
        return grid;
    }

    private static Method findMethod(Class<?> type, String name, Class<?>... parameters) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                Method method = current.getDeclaredMethod(name, parameters);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException ignored) {
                // Walk up: AE2WTLib's terminals inherit from AE2's powered item base class.
            } catch (RuntimeException ignored) {
                return null;
            }
        }
        return null;
    }

    private static final class ScanBuilder {
        private final List<Found> found = new ArrayList<>();
        private final List<String> seen = new ArrayList<>();
        private final Set<ItemStack> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        /** The item-side link/quantum parameter to select, or null for the automatic selection. */
        private final Object target;

        private ScanBuilder(Object target) {
            this.target = target;
        }

        void offer(ItemStack stack, String where, Player player, Consumer<ItemStack> writer) {
            if (!looksLikeTerminal(stack) || !visited.add(stack)) {
                return;
            }
            StringBuilder line = new StringBuilder(where).append(' ')
                    .append(BuiltInRegistries.ITEM.getKey(stack.getItem()));
            boolean importCard = hasCard(stack, MeStorage.IMPORT_CARD);
            boolean exportCard = hasCard(stack, MeStorage.EXPORT_CARD);
            line.append(" import=").append(importCard).append(" export=").append(exportCard);
            if (!importCard || !exportCard) {
                line.append(" linked=n/a (needs both cards)");
                seen.add(line.toString());
                return;
            }
            Object parameter = targetParameter(stack);
            if (target != null && !target.equals(parameter)) {
                // A target selects this terminal's item-side link/quantum binding. The value is
                // stable before the live grid is resolved.
                return;
            }
            StringBuilder note = new StringBuilder();
            IGrid directGrid = linkedGrid(stack, player, note::append);
            IGrid grid = null;
            if (directGrid != null && inWirelessRange(linkedPosition(stack), player)) {
                grid = directGrid;
            } else if (directGrid != null) {
                note.setLength(0);
                note.append("out of range");
            }
            if (hasCard(stack, QUANTUM_CARD)) {
                StringBuilder quantumNote = new StringBuilder();
                IGrid quantum = quantumGrid(stack, player, directGrid, quantumNote::append);
                if (quantum != null) {
                    grid = quantum;
                    note = new StringBuilder("quantum bridge");
                } else if (grid == null && quantumNote.length() > 0) {
                    note = quantumNote;
                }
            }
            line.append(" linked=").append(grid != null);
            if (grid == null) {
                line.append(" (").append(note.length() == 0 ? "no link" : note).append(')');
            }
            seen.add(line.toString());
            if (grid != null) {
                found.add(new Found(stack, grid, where, parameter, writer));
            }
        }

        Scan build() {
            return new Scan(List.copyOf(found), List.copyOf(seen));
        }
    }
}
