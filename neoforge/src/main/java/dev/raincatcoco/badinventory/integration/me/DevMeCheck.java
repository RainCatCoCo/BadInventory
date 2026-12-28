package dev.raincatcoco.badinventory.integration.me;

import appeng.api.features.Locatables;
import appeng.api.ids.AEComponents;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.security.IActionHost;
import com.mojang.datafixers.util.Unit;
import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.api.InventoryMergeApi;
import dev.raincatcoco.badinventory.api.InventoryMergeItemData;
import dev.raincatcoco.badinventory.api.InventoryMergeMode;
import dev.raincatcoco.badinventory.api.InventoryMergeSource;
import dev.raincatcoco.badinventory.api.InventoryMergeTarget;
import dev.raincatcoco.badinventory.api.LocalInventorySource;
import dev.raincatcoco.badinventory.api.RemoteInventorySource;
import dev.raincatcoco.badinventory.core.BindingAccess;
import dev.raincatcoco.badinventory.core.BorrowService;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import dev.raincatcoco.badinventory.core.RemoteHand;
import dev.raincatcoco.badinventory.net.ServerHandlers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.lang.reflect.Proxy;
import java.util.List;

/**
 * Dev harness for the remote-store path ({@code -Dbadinventory.devMe=true}).
 *
 * <p>Two properties are asserted:</p>
 *
 * <ul>
 *   <li><b>Order</b>: vanilla inventory, then the backpack, then the network. An item the player
 *       carries must always win over the network.</li>
 *   <li><b>Straight to the hand</b>: the network hands out a token the main hand uses in place;
 *       nothing is pulled into the inventory, and the token is only paid for when vanilla consumes
 *       it.</li>
 * </ul>
 *
 * <p>A real terminal needs a live grid, an access point and a security permission, so the harness
 * substitutes a store with the same contract and asserts the side-bar behaviour around it.</p>
 */
public final class DevMeCheck {
    private static final int SIDE_SLOT = 11;
    private static final int START_MS = 25000;
    private static long start = -1;
    private static int step;
    private static List<InventoryMergeSource> previousSources = List.of();
    private static InventoryMergeApi.Registration fakeRegistration;
    private static FakeNetwork network;
    private static ItemStack token = ItemStack.EMPTY;

    private DevMeCheck() {
    }

    public static void tick(ServerPlayer player) {
        if (!Boolean.getBoolean("badinventory.devTest") || !Boolean.getBoolean("badinventory.devMe")) {
            return;
        }
        PlayerBindings bindings = BindingAccess.of(player);
        if (bindings == null) {
            return;
        }
        if (start < 0) {
            start = System.currentTimeMillis();
        }
        long elapsed = System.currentTimeMillis() - start;
        if (step == 0 && elapsed > START_MS) {
            step = 1;
            if (player.isCreative()) {
                BadInventory.LOGGER.warn("[devTest] devMe needs survival, skipping");
                step = 9;
                return;
            }
            checkTerminalCandidates(player);
            checkTokenMachine(player);
            network = new FakeNetwork(5);
            // Isolate the harness from whatever integrations registered: snapshot every source,
            // unregister them, and restore the same instances at the end.
            previousSources = InventoryMergeApi.sources();
            for (InventoryMergeSource source : previousSources) {
                InventoryMergeApi.unregister(source);
            }
            fakeRegistration = InventoryMergeApi.registerRemote(network);
            removeDirt(player);
            bindings.set(SIDE_SLOT, new ItemStack(Items.DIRT));
            ServerHandlers.onSelect(player, SIDE_SLOT);
        }
        if (step == 1 && elapsed > START_MS + 1500) {
            step = 2;
            check(network.stock() == 5, "selecting alone extracts nothing");
            check(carriedDirt(player).isEmpty(), "nothing is pulled into the inventory");
            token = BorrowService.resolve(player, bindings);
            check(!token.isEmpty(), "the main hand gets the network stack directly");
            check(carriedDirt(player).isEmpty(), "the hand stack did not touch the inventory");
        }
        if (step == 2 && elapsed > START_MS + 3000) {
            step = 3;
            token.shrink(1);
            ServerHandlers.tick(player);
            check(network.stock() == 4, "using the hand books exactly one extract");
            ItemStack next = BorrowService.resolve(player, bindings);
            check(!next.isEmpty(), "the hand is refilled from the network");
            check(carriedDirt(player).isEmpty(), "the refill stayed out of the inventory too");

            // Order: an item the player carries wins over the network.
            player.getInventory().setItem(5, new ItemStack(Items.DIRT, 2));
            ItemStack carried = BorrowService.resolve(player, bindings);
            check(carried == player.getInventory().getItem(5),
                    "a carried stack wins over the network (vanilla inventory first)");
        }
        if (step == 3 && elapsed > START_MS + 4500) {
            step = 9;
            removeDirt(player);
            bindings.clear(SIDE_SLOT);
            if (fakeRegistration != null) {
                fakeRegistration.close();
                fakeRegistration = null;
            }
            for (InventoryMergeSource source : previousSources) {
                if (source instanceof LocalInventorySource local) {
                    InventoryMergeApi.registerLocal(local);
                } else if (source instanceof RemoteInventorySource remote) {
                    InventoryMergeApi.registerRemote(remote);
                }
            }
            BadInventory.LOGGER.info("[devTest] devMe done");
        }
    }

    /**
     * AE2WTLib supplies both its own universal terminal and an upgraded AE2 crafting terminal.
     * Discovery accepts the powered+upgradeable shape, which covers both without naming the addon
     * classes.
     */
    private static void checkTerminalCandidates(ServerPlayer player) {
        ItemStack ae2Terminal = byId("ae2", "wireless_terminal");
        if (!ae2Terminal.isEmpty()) {
            check(MeTerminals.looksLikeTerminal(ae2Terminal), "an AE2 wireless terminal is a candidate");
        }
        for (String[] id : new String[][]{{"ae2wtlib", "wireless_universal_terminal"},
                {"ae2", "wireless_crafting_terminal"}}) {
            ItemStack wtlib = byId(id[0], id[1]);
            if (!wtlib.isEmpty()) {
                check(MeTerminals.looksLikeTerminal(wtlib), id[0] + ":" + id[1] + " is a candidate");
            }
        }
        check(!MeTerminals.looksLikeTerminal(new ItemStack(Items.DIAMOND)),
                "an ordinary item is not a terminal candidate");
        checkAccessPointRangeRules();
        checkAccessPointBoosterCards();
        checkCuriosTerminalScan(player);
        checkQuantumBridgeTerminal(player);
    }

    /**
     * Pure range rules of the block actually linked by the terminal. The real block lookup is a
     * thin use of {@code IWirelessAccessPoint.getRange()}; these cases pin finite vs unlimited
     * and the dimension boundary without needing a second grid fixture.
     */
    private static void checkAccessPointRangeRules() {
        check(MeTerminals.withinAccessPointRange(16.0, true, 8.0 * 8.0)
                        && !MeTerminals.withinAccessPointRange(16.0, true, 16.0 * 16.0)
                        && !MeTerminals.withinAccessPointRange(16.0, false, 0.0)
                        && MeTerminals.withinAccessPointRange(32.0, true, 31.0 * 31.0),
                "range API: finite access-point range uses its live radius and stays same-dimension");
        check(MeTerminals.withinAccessPointRange(Double.POSITIVE_INFINITY, false, Double.MAX_VALUE)
                        && MeTerminals.withinAccessPointRange(Double.POSITIVE_INFINITY, true,
                        Double.POSITIVE_INFINITY)
                        && !MeTerminals.withinAccessPointRange(0.0, true, 0.0)
                        && !MeTerminals.withinAccessPointRange(Double.NaN, true, 0.0)
                        && !MeTerminals.withinAccessPointRange(Double.NEGATIVE_INFINITY, true, 0.0),
                "range API: positive infinity is unlimited across distance/dimension; zero, NaN and -infinity never pass");
    }

    /** Actual AEInfinityBooster items; no compile/runtime linking to its classes is needed. */
    private static void checkAccessPointBoosterCards() {
        ItemStack infinityCard = byId("aeinfinitybooster", "infinity_card");
        ItemStack dimensionCard = byId("aeinfinitybooster", "dimension_card");
        check(!infinityCard.isEmpty() && !dimensionCard.isEmpty(),
                "booster API: AEInfinityBooster Infinity Range Booster and Dimension Card are registered");
        check(MeTerminals.withinAccessPointRange(infinityCard, 1.0, true, 1_000_000.0 * 1_000_000.0)
                        && !MeTerminals.withinAccessPointRange(infinityCard, 1.0, false, 0.0)
                        && !MeTerminals.withinAccessPointRange(ItemStack.EMPTY, 1.0, true, 1_000_000.0),
                "booster API: Infinity Range Booster lifts the radius in its own dimension only; no card keeps finite range");
        check(MeTerminals.withinAccessPointRange(dimensionCard, 1.0, false, 1_000_000.0 * 1_000_000.0)
                        && MeTerminals.withinAccessPointRange(dimensionCard, 0.0, false,
                        Double.POSITIVE_INFINITY),
                "booster API: Dimension Card allows any distance across dimensions");
    }

    /**
     * AE2WTLib binds its Quantum Bridge Card through the singularity item component, not through
     * a wireless access point. Use the real AE2WTLib component/item and a stub quantum locatable
     * so the runtime resolution finds an actionable, powered grid even with no access point.
     */
    @SuppressWarnings("unchecked")
    private static void checkQuantumBridgeTerminal(ServerPlayer player) {
        DataComponentType<ItemStack> singularityComponent = (DataComponentType<ItemStack>)
                (DataComponentType<?>) BuiltInRegistries.DATA_COMPONENT_TYPE.get(
                        ResourceLocation.fromNamespaceAndPath("ae2wtlib", "singularity"));
        check(singularityComponent != null,
                "quantum API: AE2WTLib's terminal singularity component is registered");
        if (singularityComponent == null) {
            return;
        }

        // The quantum card is registered on AE2WTLib's own terminals, not the native AE2 one.
        // The universal terminal gets two upgrade slots per installed terminal. Add two real
        // marker components so it has room for import, export and the quantum bridge card.
        ItemStack terminal = byId("ae2wtlib", "wireless_universal_terminal");
        installUniversalSubterminal(terminal, "has_crafting_terminal");
        installUniversalSubterminal(terminal, "has_pattern_encoding_terminal");
        ItemStack quantumCard = byId("ae2wtlib", "quantum_bridge_card");
        if (terminal.getItem() instanceof appeng.api.upgrades.IUpgradeableItem upgradeable) {
            upgradeable.getUpgrades(terminal).addItems(byId("ae2importexportcard", "import_card"));
            upgradeable.getUpgrades(terminal).addItems(byId("ae2importexportcard", "export_card"));
            upgradeable.getUpgrades(terminal).addItems(quantumCard.copy());
        }
        long frequency = 0x51A7_0000_0000L ^ (System.nanoTime() & 0x0000_FFFF_FFFFL);
        if (frequency == 0L || frequency == Long.MIN_VALUE) {
            frequency = 0x51A7_1234_5678L;
        }
        ItemStack singularity = byId("ae2", "quantum_entangled_singularity");
        singularity.set(AEComponents.ENTANGLED_SINGULARITY_ID, frequency);
        terminal.set(singularityComponent, singularity);
        Long readFrequency = MeTerminals.quantumFrequency(terminal);
        Object parameter = MeTerminals.targetParameter(terminal);
        check(readFrequency != null && readFrequency == frequency
                        && parameter instanceof MeTerminals.QuantumTarget quantum
                        && quantum.frequency() == frequency,
                "quantum API: card + embedded singularity frequency is the terminal's item-side target, without any wireless link");

        var inventory = player.getInventory();
        ItemStack original = inventory.getItem(0).copy();
        inventory.setItem(0, terminal);
        IEnergyService energy = (IEnergyService) Proxy.newProxyInstance(
                IEnergyService.class.getClassLoader(), new Class<?>[]{IEnergyService.class},
                (proxy, method, args) -> method.getName().equals("isNetworkPowered") ? Boolean.TRUE : null);
        IGrid grid = (IGrid) Proxy.newProxyInstance(IGrid.class.getClassLoader(), new Class<?>[]{IGrid.class},
                (proxy, method, args) -> method.getName().equals("getEnergyService") ? energy : null);
        IGridNode node = (IGridNode) Proxy.newProxyInstance(IGridNode.class.getClassLoader(),
                new Class<?>[]{IGridNode.class},
                (proxy, method, args) -> method.getName().equals("getGrid") ? grid : null);
        IActionHost bridge = () -> node;
        InventoryMergeTarget target = InventoryMergeApi.queryItem(terminal).stream()
                .filter(data -> data.sourceId().equals(InventoryMergeApi.BUILTIN_ME_ID))
                .flatMap(data -> data.target().stream())
                .findFirst().orElse(null);
        check(target != null && target.parameter() instanceof MeTerminals.QuantumTarget
                        && !InventoryMergeApi.applies(inventory, target),
                "quantum API: a frequency-only target exists but no bridge means the network is not active");
        Locatables.quantumNetworkBridges().register(player.level(), frequency, bridge);
        try {
            check(target != null && InventoryMergeApi.applies(inventory, target),
                    "quantum API: the singularity frequency resolves the powered quantum bridge grid without a wireless access point");
            MeTerminals.Found found = target == null ? null
                    : new MeStorage().scan(player, target.parameter()).first();
            check(found != null && found.grid() == grid && found.target().equals(target.parameter()),
                    "quantum API: the quantum-resolved terminal joins the inventory through the same Found/grid target path");
        } finally {
            Locatables.quantumNetworkBridges().unregister(player.level(), frequency);
            inventory.setItem(0, original);
        }
        check(target == null || !InventoryMergeApi.applies(inventory, target),
                "quantum API: removing the bridge makes the quantum-only target inactive again");
    }

    @SuppressWarnings("unchecked")
    private static void installUniversalSubterminal(ItemStack terminal, String componentName) {
        DataComponentType<Unit> type = (DataComponentType<Unit>) (DataComponentType<?>)
                BuiltInRegistries.DATA_COMPONENT_TYPE.get(
                        ResourceLocation.fromNamespaceAndPath("ae2wtlib", componentName));
        if (type != null) {
            terminal.set(type, Unit.INSTANCE);
        }
    }

    /**
     * Puts a real AE2 wireless terminal (with both import/export cards) into an equipped Curios
     * slot, verifies the optional Curios query and the ME scanner's location diagnostic, then
     * restores the slot. Curios is an optional NeoForge dependency; the dev run loads its local jar.
     */
    private static void checkCuriosTerminalScan(ServerPlayer player) {
        java.util.Optional<top.theillusivec4.curios.api.type.capability.ICuriosItemHandler> optional =
                top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player);
        check(optional.isPresent(), "Curios exposes the dev player's accessory inventory");
        if (optional.isEmpty()) {
            return;
        }
        var handler = optional.get();
        var curios = handler.getCurios();
        StringBuilder summary = new StringBuilder();
        for (var entry : curios.entrySet()) {
            summary.append(entry.getKey()).append('=').append(entry.getValue().getStacks().getSlots())
                    .append(' ');
        }
        BadInventory.LOGGER.info("[devTest] Curios equipped slot counts: {}", summary.toString().trim());

        String chosenType = null;
        int chosenIndex = -1;
        top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler chosen = null;
        for (var entry : curios.entrySet()) {
            var stacks = entry.getValue().getStacks();
            for (int i = 0; i < stacks.getSlots(); i++) {
                if (stacks.getStackInSlot(i).isEmpty()) {
                    chosenType = entry.getKey();
                    chosenIndex = i;
                    chosen = entry.getValue();
                    break;
                }
            }
            if (chosen != null) {
                break;
            }
        }
        if (chosen == null) {
            handler.growSlotType("charm", 1);
            var charm = handler.getStacksHandler("charm").orElse(null);
            if (charm != null && charm.getStacks().getSlots() > 0
                    && charm.getStacks().getStackInSlot(0).isEmpty()) {
                chosenType = "charm";
                chosenIndex = 0;
                chosen = charm;
            }
        }
        check(chosen != null, "an equipped Curios slot is available for the terminal fixture");
        if (chosen == null) {
            return;
        }

        var stacks = chosen.getStacks();
        ItemStack original = stacks.getStackInSlot(chosenIndex).copy();
        ItemStack terminal = byId("ae2", "wireless_terminal");
        if (terminal.getItem() instanceof appeng.api.upgrades.IUpgradeableItem upgradeable) {
            var upgrades = upgradeable.getUpgrades(terminal);
            upgrades.addItems(byId("ae2importexportcard", "import_card"));
            upgrades.addItems(byId("ae2importexportcard", "export_card"));
        }
        boolean hasCards = MeTerminals.hasCard(terminal, MeStorage.IMPORT_CARD)
                && MeTerminals.hasCard(terminal, MeStorage.EXPORT_CARD);
        check(hasCards, "the Curios fixture terminal carries both import and export cards");
        GlobalPos linked = new GlobalPos(player.level().dimension(),
                new BlockPos(player.blockPosition().getX() + 1_000_000,
                        player.blockPosition().getY(),
                        player.blockPosition().getZ() + 1_000_000));
        if (terminal.getItem() instanceof appeng.items.tools.powered.WirelessTerminalItem) {
            appeng.items.tools.powered.WirelessTerminalItem.LINKABLE_HANDLER.link(terminal, linked);
        }
        check(linked.equals(MeTerminals.linkedPosition(terminal)),
                "target API: the fixture wireless terminal stores the chosen link parameter");
        var terminalData = InventoryMergeApi.queryItem(terminal);
        check(terminalData.size() == 1
                        && terminalData.get(0).sourceId().equals(InventoryMergeApi.BUILTIN_ME_ID)
                        && terminalData.get(0).mode() == InventoryMergeMode.REMOTE
                        && terminalData.get(0).qualified()
                        && terminalData.get(0).requirement(InventoryMergeItemData.IMPORT_CARD)
                            && terminalData.get(0).requirement(InventoryMergeItemData.EXPORT_CARD),
                "item data API: terminal with import + export cards reports a qualified remote medium");
        InventoryMergeTarget linkTarget = terminalData.get(0).target().orElse(null);
        check(linkTarget != null
                        && linkTarget.sourceId().equals(InventoryMergeApi.BUILTIN_ME_ID)
                        && linkTarget.mode() == InventoryMergeMode.REMOTE
                        && linked.equals(linkTarget.parameter()),
                "target API: a linked terminal's item data carries its linked GlobalPos as the concrete target");
        ItemStack bareTerminal = byId("ae2", "wireless_terminal");
        var bareData = InventoryMergeApi.queryItem(bareTerminal);
        check(bareData.size() == 1 && !bareData.get(0).qualified()
                        && !bareData.get(0).requirement(InventoryMergeItemData.IMPORT_CARD)
                        && !bareData.get(0).requirement(InventoryMergeItemData.EXPORT_CARD),
                "item data API: a bare wireless terminal reports both card requirements missing");
        check(bareData.get(0).target().isEmpty(),
                "target API: an unlinked terminal has item data but no concrete target to select");
        check(!InventoryMergeApi.isQualifyingItem(new ItemStack(Items.DIAMOND)),
                "item data API: an ordinary item is not a qualifying medium");
        stacks.setStackInSlot(chosenIndex, terminal);
        String where = "curios[" + chosenType + "/" + chosenIndex + "]";
        try {
            check(linkTarget != null
                            && !InventoryMergeApi.applies(player.getInventory(), linkTarget)
                            && InventoryMergeApi.stacks(player.getInventory(), linkTarget).isEmpty()
                            && InventoryMergeApi.remoteHand(player, new ItemStack(Items.DIRT), linkTarget).isEmpty(),
                    "target API: selecting a linked ME target never bypasses the runtime grid/range/power checks");
            List<MeTerminals.LocatedStack> queried = MeIntegration.curioStacks(player);
            MeTerminals.LocatedStack located = null;
            for (MeTerminals.LocatedStack candidate : queried) {
                if (where.equals(candidate.where())) {
                    located = candidate;
                    break;
                }
            }
            check(located != null && located.stack() == stacks.getStackInSlot(chosenIndex),
                    "Curios query returns the live equipped terminal stack with its accessory location ("
                            + where + ")");
            boolean wroteThroughSlot = false;
            if (located != null && located.writer() != null) {
                located.writer().accept(located.stack().copy());
                wroteThroughSlot = stacks.getStackInSlot(chosenIndex) != located.stack();
                stacks.setStackInSlot(chosenIndex, located.stack());
            }
            check(wroteThroughSlot,
                    "Curios terminal query carries an exact-slot writer for committing charged components");

            MeStorage probe = new MeStorage();
            MeTerminals.Scan scan = probe.scan(player);
            MeTerminals.Scan matching = probe.scan(player, linked);
            String matchingLine = null;
            for (String candidate : matching.seen()) {
                if (candidate.startsWith(where + " ")) {
                    matchingLine = candidate;
                    break;
                }
            }
            MeTerminals.Scan other = probe.scan(player, new GlobalPos(linked.dimension(),
                    linked.pos().offset(1, 0, 0)));
            boolean otherHasFixture = other.seen().stream().anyMatch(candidate -> candidate.startsWith(where + " "));
            check(linkTarget != null && matchingLine != null && !otherHasFixture,
                    "target API: ME terminal discovery keeps only the candidate whose stored link equals the target parameter");
            String line = null;
            for (String seen : scan.seen()) {
                if (seen.startsWith(where + " ")) {
                    line = seen;
                    break;
                }
            }
            check(line != null && line.contains("ae2:wireless_terminal")
                            && line.contains("import=true") && line.contains("export=true"),
                    "the ME terminal scan includes the equipped Curios slot in its diagnostic walk ("
                            + line + ")");
        } finally {
            stacks.setStackInSlot(chosenIndex, original);
        }
        boolean stillThere = false;
        for (MeTerminals.LocatedStack candidate : MeIntegration.curioStacks(player)) {
            if (where.equals(candidate.where())) {
                stillThere = true;
                break;
            }
        }
        check(!stillThere, "the Curios terminal fixture is removed after the scan check");
    }

    private static ItemStack byId(String namespace, String path) {
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(namespace, path));
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }

    /**
     * Drives the token state machine directly with a counting puller. The regression this pins:
     * deselecting a slot used to keep pulling the item every other tick until the network was
     * empty, because the dropped token kept its reference.
     */
    private static void checkTokenMachine(ServerPlayer player) {
        ItemStack dirt = new ItemStack(Items.DIRT);
        java.util.concurrent.atomic.AtomicInteger pulls = new java.util.concurrent.atomic.AtomicInteger();
        dev.raincatcoco.badinventory.core.RemoteHand.Puller puller = (who, ref) -> {
            pulls.incrementAndGet();
            return new ItemStack(Items.DIRT);
        };

        dev.raincatcoco.badinventory.core.RemoteHand hand =
                new dev.raincatcoco.badinventory.core.RemoteHand();
        ItemStack token = hand.hand(dirt, true);
        check(token.getCount() == 1, "token: the hand receives one item");
        hand.settle(puller, player, dirt);
        hand.settle(puller, player, dirt);
        check(pulls.get() == 0, "token: an unused token is not paid for");
        token.shrink(1);
        hand.settle(puller, player, dirt);
        check(pulls.get() == 1, "token: using it books exactly one pull");
        check(hand.hand(dirt, true).getCount() == 1, "token: the hand is refilled after use");

        ItemStack second = hand.hand(dirt, true);
        second.shrink(1);
        hand.settle(puller, player, ItemStack.EMPTY);
        check(pulls.get() == 2, "token: a use is booked even if the slot was deselected");
        for (int i = 0; i < 10; i++) {
            hand.settle(puller, player, ItemStack.EMPTY);
        }
        check(pulls.get() == 2, "token: deselecting never keeps pulling");

        dev.raincatcoco.badinventory.core.RemoteHand unused =
                new dev.raincatcoco.badinventory.core.RemoteHand();
        unused.hand(dirt, true);
        java.util.concurrent.atomic.AtomicInteger unusedPulls = new java.util.concurrent.atomic.AtomicInteger();
        dev.raincatcoco.badinventory.core.RemoteHand.Puller counting = (who, ref) -> {
            unusedPulls.incrementAndGet();
            return new ItemStack(Items.DIRT);
        };
        unused.settle(counting, player, ItemStack.EMPTY);
        for (int i = 0; i < 10; i++) {
            unused.settle(counting, player, ItemStack.EMPTY);
        }
        check(unusedPulls.get() == 0, "token: an unused token dropped on deselect costs nothing");

        RemoteHand failed = new RemoteHand();
        ItemStack failedToken = failed.hand(dirt, true);
        failedToken.shrink(1);
        failed.settle((who, ref) -> ItemStack.EMPTY, player, dirt);
        check(failed.hasDebt() && failed.hand(dirt, true).isEmpty(),
                "token: a failed settlement keeps the debt and blocks a new token");
        failed.settle((who, ref) -> new ItemStack(Items.DIRT), player, dirt);
        check(!failed.hasDebt() && !failed.hand(dirt, true).isEmpty(),
                "token: the kept debt is paid once the store becomes reachable again");

        RemoteHand withdrawn = new RemoteHand();
        withdrawn.hand(dirt, true);
        check(withdrawn.hand(dirt, false).isEmpty(),
                "token: an unused token is withdrawn when backing power/range disappears");
        check(!withdrawn.hasDebt(), "token: withdrawing an unused token does not create debt");
    }

    private static void itemCheck(boolean condition, String message) {
        check(condition, message);
    }

    private static ItemStack carriedDirt(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(Items.DIRT)) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    private static void removeDirt(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < 36; i++) {
            if (inventory.getItem(i).is(Items.DIRT)) {
                inventory.setItem(i, ItemStack.EMPTY);
            }
        }
    }

    private static void check(boolean condition, String message) {
        BadInventory.LOGGER.info("[devTest] {}: {}", condition ? "PASS" : "FAIL", message);
    }

    /**
     * Stand-in for an ME network: it reports stock as copies (what {@code AEItemKey#toStack} does),
     * cannot be borrowed in place, and hands the hand a token that costs one item once consumed.
     */
    private static final class FakeNetwork implements RemoteInventorySource {
        private int stock;
        private ItemStack token = ItemStack.EMPTY;

        private FakeNetwork(int stock) {
            this.stock = stock;
        }

        int stock() {
            return stock;
        }

        @Override
        public boolean applies(Inventory inventory) {
            return stock > 0;
        }

        @Override
        public List<ItemStack> stacks(Inventory inventory) {
            return stock > 0 ? List.of(new ItemStack(Items.DIRT, stock)) : List.of();
        }

        @Override
        public ItemStack remoteHand(Player player, ItemStack reference) {
            if (stock <= 0 || !reference.is(Items.DIRT)) {
                return ItemStack.EMPTY;
            }
            if (!token.isEmpty() && ItemStack.isSameItemSameComponents(token, reference)) {
                return token;
            }
            token = new ItemStack(Items.DIRT);
            return token;
        }

        @Override
        public void settleHand(Player player, ItemStack reference) {
            if (!token.isEmpty()) {
                if (reference.isEmpty() || !ItemStack.isSameItemSameComponents(reference, token)) {
                    token = ItemStack.EMPTY;
                }
                return;
            }
            if (stock <= 0) {
                return;
            }
            stock--;
            token = new ItemStack(Items.DIRT);
        }
    }
}
