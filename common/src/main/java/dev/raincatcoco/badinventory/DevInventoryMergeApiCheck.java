package dev.raincatcoco.badinventory;

import dev.raincatcoco.badinventory.api.InventoryMergeApi;
import dev.raincatcoco.badinventory.api.InventoryMergeConfig;
import dev.raincatcoco.badinventory.api.InventoryMergeItemData;
import dev.raincatcoco.badinventory.api.InventoryMergeMode;
import dev.raincatcoco.badinventory.api.InventoryMergeSource;
import dev.raincatcoco.badinventory.api.InventoryMergeTarget;
import dev.raincatcoco.badinventory.api.LocalInventorySource;
import dev.raincatcoco.badinventory.api.RemoteInventorySource;
import dev.raincatcoco.badinventory.core.BorrowService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Dev-only contract checks for the public modular inventory-merge API and priority configuration
 * ({@code -Dbadinventory.devMergeApi=true}). Runs on the server thread once, with all real
 * integrations and the user's priority file temporarily replaced and restored afterwards.
 */
public final class DevInventoryMergeApiCheck {
    private static boolean ran;

    private DevInventoryMergeApiCheck() {
    }

    public static void tick(ServerPlayer player) {
        if (ran || !Boolean.getBoolean("badinventory.devTest")
                || !Boolean.getBoolean("badinventory.devMergeApi")) {
            return;
        }
        ran = true;
        run(player);
    }

    private static void run(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        List<InventoryMergeSource> previous = InventoryMergeApi.sources();
        Path configPath = InventoryMergeConfig.path();
        String originalConfig = null;
        try {
            originalConfig = Files.exists(configPath) ? Files.readString(configPath, StandardCharsets.UTF_8) : null;
        } catch (IOException failure) {
            BadInventory.LOGGER.warn("[devTest] could not back up merge priority config: {}", failure.toString());
        }
        for (InventoryMergeSource source : previous) {
            InventoryMergeApi.unregister(source);
        }
        check(InventoryMergeApi.sources().isEmpty(), "api: isolation clears all registered sources");

        try {
            baseContractChecks(player, inventory);
            targetContractChecks(player, inventory);
            priorityContractChecks(player, inventory, configPath);
        } finally {
            cleanupAndRestore(previous, configPath, originalConfig);
        }
        BadInventory.LOGGER.info("[devTest] inventory merge API checks finished");
    }

    /**
     * A target returned by item-data query is an addressable handle: target-aware calls must use
     * only that source's target-specific hooks, never the untargeted aggregate or another source.
     */
    private static void targetContractChecks(ServerPlayer player, Inventory inventory) {
        writeConfig("{\n  \"local\": {},\n  \"remote\": {}\n}\n");
        InventoryMergeApi.reloadConfig();

        TargetLocal local = new TargetLocal("test:target_local", "local-a");
        TargetRemote remoteA = new TargetRemote("test:target_remote_a", "network-a");
        TargetRemote remoteB = new TargetRemote("test:target_remote_b", "network-b");
        InventoryMergeApi.Registration localReg = InventoryMergeApi.registerLocal(local);
        InventoryMergeApi.Registration remoteAReg = InventoryMergeApi.registerRemote(remoteA);
        InventoryMergeApi.Registration remoteBReg = InventoryMergeApi.registerRemote(remoteB);

        InventoryMergeTarget localTarget = local.target();
        InventoryMergeTarget remoteATarget = remoteA.target();
        InventoryMergeTarget remoteBTarget = remoteB.target();
        ItemStack queriedFor = new ItemStack(Items.DIRT);
        List<InventoryMergeItemData> queried = InventoryMergeApi.queryItem(queriedFor);
        check(queried.size() == 3
                        && queried.get(0).target().equals(java.util.Optional.of(localTarget))
                        && queried.get(1).target().equals(java.util.Optional.of(remoteATarget))
                        && queried.get(2).target().equals(java.util.Optional.of(remoteBTarget)),
                "target API: queryItem carries each source's concrete target in merged order");
        check(localTarget.source() == local
                        && localTarget.sourceId().equals(local.id())
                        && localTarget.mode() == InventoryMergeMode.LOCAL
                        && "local-a".equals(localTarget.parameter())
                        && localTarget.equals(new InventoryMergeTarget(local, "local-a"))
                        && !localTarget.equals(new InventoryMergeTarget(local, "local-other"))
                        && !localTarget.equals(new InventoryMergeTarget(remoteA, "local-a")),
                "target API: a target exposes source/id/mode/parameter and is tied to the issuing source instance");
        check(new InventoryMergeItemData("test:legacy", InventoryMergeMode.LOCAL, false,
                        Map.of()).target().isEmpty(),
                "target API: the four-argument item-data constructor stays targetless for old sources");

        check(localTarget.mode() == InventoryMergeMode.LOCAL
                        && InventoryMergeApi.applies(inventory, localTarget)
                        && InventoryMergeApi.applies(inventory, remoteATarget)
                        && !InventoryMergeApi.applies(inventory, new InventoryMergeTarget(local, "local-unknown")),
                "target API: applies asks only the selected target and reports an unknown parameter as inactive");
        check(InventoryMergeApi.localStacks(inventory, localTarget).equals(List.of(local.targetStock()))
                        && InventoryMergeApi.remoteStacks(inventory, localTarget).isEmpty()
                        && InventoryMergeApi.stacks(inventory, remoteATarget)
                        .equals(List.of(remoteA.targetStock()))
                        && InventoryMergeApi.stacks(inventory, remoteBTarget)
                        .equals(List.of(remoteB.targetStock())),
                "target API: targeted views contain only the selected target, never another target's stock");
        check(InventoryMergeApi.applies(inventory)
                        && InventoryMergeApi.localStacks(inventory).equals(List.of(local.aggregateStock()))
                        && InventoryMergeApi.remoteStacks(inventory).size() == 2
                        && InventoryMergeApi.localStacks(inventory, remoteATarget).isEmpty()
                        && InventoryMergeApi.remoteStacks(inventory, localTarget).isEmpty(),
                "target API: untargeted aggregate views are unchanged and mode-mismatched targets are empty");

        check(InventoryMergeApi.borrowable(inventory, localTarget).equals(List.of(local.targetBorrowable()))
                        && InventoryMergeApi.borrowable(inventory, remoteATarget).isEmpty(),
                "target API: borrowable exposes the selected local target's lending stacks only");
        int localAggregateFlushes = local.aggregateFlushes;
        InventoryMergeApi.flushLocal(inventory, localTarget);
        check(local.targetFlushes == 1 && local.aggregateFlushes == localAggregateFlushes,
                "target API: flushLocal reaches the target-specific flush without flushing the aggregate source");
        ItemStack replacement = new ItemStack(Items.COBBLESTONE, 1);
        check(InventoryMergeApi.swapBorrowed(inventory, localTarget, local.targetBorrowable(), replacement)
                        && local.targetSwappedTo == replacement && local.targetSwaps == 1,
                "target API: swapBorrowed reaches only the selected target's swap hook");
        check(!InventoryMergeApi.swapBorrowed(inventory, new InventoryMergeTarget(local, "local-unknown"),
                        local.targetBorrowable(), replacement),
                "target API: an unknown parameter cannot borrow or swap another target's live stack");

        ItemStack remoteReference = remoteA.targetToken();
        check(InventoryMergeApi.remoteHand(player, remoteReference, remoteATarget) == remoteA.targetToken()
                        && remoteA.targetHandCalls == 1 && remoteB.targetHandCalls == 0
                        && remoteA.aggregateHandCalls == 0,
                "target API: remoteHand asks only the selected remote target for its own token");
        check(InventoryMergeApi.remoteHand(player, remoteReference, localTarget).isEmpty()
                        && InventoryMergeApi.remoteHand(player, remoteReference,
                        new InventoryMergeTarget(remoteA, "network-missing")).isEmpty(),
                "target API: remoteHand refuses a local, unknown or stale target");
        InventoryMergeApi.settleHand(player, remoteReference, remoteATarget);
        check(remoteA.targetSettleCalls == 1 && remoteB.targetSettleCalls == 0
                        && remoteA.aggregateSettleCalls == 0,
                "target API: targeted settleHand reaches only the selected remote target");
        InventoryMergeApi.settleHand(player, remoteReference);
        check(remoteA.aggregateSettleCalls == 1 && remoteB.aggregateSettleCalls == 1
                        && remoteA.targetSettleCalls == 1,
                "target API: untargeted settleHand still reaches every remote source and leaves targeted counts alone");

        localReg.close();
        check(!InventoryMergeApi.applies(inventory, localTarget)
                        && InventoryMergeApi.stacks(inventory, localTarget).isEmpty()
                        && InventoryMergeApi.borrowable(inventory, localTarget).isEmpty(),
                "target API: a target from an unregistered source becomes empty while the source is gone");
        int staleFlushes = local.targetFlushes;
        InventoryMergeApi.flushLocal(inventory, localTarget);
        check(local.targetFlushes == staleFlushes,
                "target API: a stale target cannot flush state after its source leaves the registry");
        localReg.close();
        remoteAReg.close();
        remoteBReg.close();
        check(InventoryMergeApi.sources().isEmpty(), "target API: target fixtures unregister cleanly");
    }

    private static void baseContractChecks(ServerPlayer player, Inventory inventory) {
        writeConfig("{\n  \"local\": {},\n  \"remote\": {}\n}\n");
        InventoryMergeApi.reloadConfig();
        ItemStack localDirt = new ItemStack(Items.DIRT, 3);
        ItemStack localAmethyst = new ItemStack(Items.BUDDING_AMETHYST, 4);
        ItemStack remoteCopy = new ItemStack(Items.BUDDING_AMETHYST, 10);
        ItemStack remoteEmerald = new ItemStack(Items.EMERALD, 7);
        FakeLocal local = new FakeLocal("test:base_local",
                List.of(localDirt, localAmethyst), List.of(localDirt, localAmethyst));
        FakeRemote first = new FakeRemote("test:base_remote_a",
                List.of(remoteCopy, remoteEmerald), new ItemStack(Items.BUDDING_AMETHYST, 1));
        FakeRemote second = new FakeRemote("test:base_remote_b",
                List.of(new ItemStack(Items.GOLD_INGOT, 5)), new ItemStack(Items.GOLD_INGOT, 1));

        InventoryMergeApi.Registration localReg = InventoryMergeApi.registerLocal(local);
        InventoryMergeApi.Registration firstReg = InventoryMergeApi.registerRemote(first);
        InventoryMergeApi.Registration secondReg = InventoryMergeApi.registerRemote(second);
        check(local.mode() == InventoryMergeMode.LOCAL
                        && first.mode() == InventoryMergeMode.REMOTE
                        && localReg.mode() == InventoryMergeMode.LOCAL
                        && firstReg.mode() == InventoryMergeMode.REMOTE
                        && localReg.priority() == 1 && firstReg.priority() == 1,
                "api: local and remote sources report distinct modes; non-built-ins default to priority 1");
        check(InventoryMergeApi.localSources().equals(List.of(local))
                        && InventoryMergeApi.remoteSources().equals(List.of(first, second))
                        && InventoryMergeApi.sources().equals(List.of(local, first, second)),
                "api: registry keeps local before remote, and registration order for equal priorities");
        local.inspectedItem = Items.DIRT;
        local.inspectedData = new InventoryMergeItemData(local.id(), InventoryMergeMode.LOCAL, true,
                Map.of(InventoryMergeItemData.RESTOCK_UPGRADE, true));
        first.inspectedItem = Items.DIRT;
        first.inspectedData = new InventoryMergeItemData(first.id(), InventoryMergeMode.REMOTE, false,
                Map.of(InventoryMergeItemData.IMPORT_CARD, false));
        List<InventoryMergeItemData> queried = InventoryMergeApi.queryItem(new ItemStack(Items.DIRT));
        check(queried.size() == 2
                        && queried.get(0).sourceId().equals(local.id())
                        && queried.get(0).mode() == InventoryMergeMode.LOCAL
                        && queried.get(0).qualified()
                        && queried.get(0).requirement(InventoryMergeItemData.RESTOCK_UPGRADE)
                        && queried.get(1).sourceId().equals(first.id())
                        && queried.get(1).mode() == InventoryMergeMode.REMOTE
                        && !queried.get(1).qualified()
                        && !queried.get(1).requirement(InventoryMergeItemData.IMPORT_CARD),
                "api: queryItem asks every registered source in merged order and reports item-side data");
        check(InventoryMergeApi.isQualifyingItem(new ItemStack(Items.DIRT))
                        && !InventoryMergeApi.isQualifyingItem(new ItemStack(Items.EMERALD)),
                "api: isQualifyingItem is true only when one source reports a qualified medium");
        check(InventoryMergeApi.queryItem(ItemStack.EMPTY).isEmpty(),
                "api: an empty stack has no source-item data");
        check(InventoryMergeApi.applies(inventory), "api: merged view applies while any source applies");

        List<ItemStack> localView = InventoryMergeApi.localStacks(inventory);
        List<ItemStack> remoteView = InventoryMergeApi.remoteStacks(inventory);
        List<ItemStack> all = InventoryMergeApi.stacks(inventory);
        check(localView.size() == 2 && localView.get(0) == localDirt && localView.get(1) == localAmethyst,
                "api: localStacks exposes the live stacks unchanged");
        check(remoteView.size() == 3 && remoteView.get(0) == remoteCopy && remoteView.get(1) == remoteEmerald,
                "api: remoteStacks appends remote stock views");
        check(all.size() == 5 && all.get(0) == localDirt && all.get(2) == remoteCopy,
                "api: merged stacks are local live stacks followed by remote stock views");

        List<ItemStack> borrowable = InventoryMergeApi.borrowable(inventory);
        check(borrowable.size() == 2 && borrowable.get(0) == localDirt
                        && borrowable.get(1) == localAmethyst,
                "api: only local borrowable stacks may become the main hand");
        ItemStack reference = new ItemStack(Items.BUDDING_AMETHYST);
        check(BorrowService.findBest(inventory, reference) == localAmethyst,
                "api rewrite: BorrowService picks the local live stack and never a remote copy");
        check(BorrowService.count(inventory, reference) >= 14,
                "api rewrite: BorrowService.count includes the merged local + remote stock");

        InventoryMergeApi.flushLocal(inventory);
        check(local.flushCalls == 1, "api: flushLocal reaches the applicable local source");
        ItemStack replacement = new ItemStack(Items.COBBLESTONE, 1);
        local.expectedBorrowed = localAmethyst;
        check(InventoryMergeApi.swapBorrowed(inventory, localAmethyst, replacement)
                        && local.swappedTo == replacement,
                "api: swapBorrowed is offered to local sources and replaces the exact live stack");

        ItemStack token = InventoryMergeApi.remoteHand(player, first.token.copy());
        check(token == first.token && first.handCalls == 1 && second.handCalls == 0,
                "api: remoteHand takes the first non-empty token in priority/registration order");
        InventoryMergeApi.settleHand(player, reference);
        check(first.settleCalls == 1 && second.settleCalls == 1,
                "api: settleHand reaches every remote source so all token debts can be booked");
        InventoryMergeApi.forgetPlayer(player);
        check(local.forgetCalls == 1 && first.forgetCalls == 1 && second.forgetCalls == 1,
                "api: forgetPlayer clears per-player state on every local and remote source");

        check(InventoryMergeApi.unregister(first) && !firstReg.isActive(),
                "api: unregister removes a source and deactivates its registration handle");
        check(InventoryMergeApi.remoteSources().equals(List.of(second)),
                "api: closing one remote source leaves later registrations intact");
        check(InventoryMergeApi.remoteHand(player, second.token.copy()) == second.token,
                "api: the next remote source supplies the hand once the first is removed");

        local.available = false;
        firstReg.close();
        firstReg.close();
        secondReg.close();
        check(!secondReg.isActive() && InventoryMergeApi.remoteSources().isEmpty(),
                "api: closing handles is idempotent and empties the remote registry");
        localReg.close();
        localReg.close();
        check(InventoryMergeApi.sources().isEmpty(),
                "api: closing the local handle empties the local registry too");
    }

    private static void priorityContractChecks(ServerPlayer player, Inventory inventory, Path configPath) {
        boolean rejectedZero = false;
        try {
            InventoryMergeApi.registerLocal(new FakeLocal("test:illegal_zero", List.of(), List.of()), 0);
        } catch (IllegalArgumentException expected) {
            rejectedZero = true;
        }
        check(rejectedZero && InventoryMergeApi.sources().isEmpty(),
                "priority: a non-built-in source cannot register at priority 0");

        boolean rejectedBuiltinMismatch = false;
        try {
            InventoryMergeApi.registerRemote(new FakeRemote("me", List.of(), ItemStack.EMPTY), 2);
        } catch (IllegalArgumentException expected) {
            rejectedBuiltinMismatch = true;
        }
        check(rejectedBuiltinMismatch && InventoryMergeApi.sources().isEmpty(),
                "priority: built-in ids sophisticatedbackpacks / me are fixed at 0");

        writeConfig("{\n"
                + "  \"local\": {\n"
                + "    \"sophisticatedbackpacks\": 0,\n"
                + "    \"test:local_high\": 1,\n"
                + "    \"test:local_low\": 3\n"
                + "  },\n"
                + "  \"remote\": {\n"
                + "    \"me\": 0,\n"
                + "    \"test:remote_high\": 2,\n"
                + "    \"test:remote_low\": 4\n"
                + "  }\n"
                + "}\n");
        InventoryMergeApi.reloadConfig();

        ItemStack heart = new ItemStack(Items.HEART_OF_THE_SEA, 5);
        ItemStack smallerHeart = new ItemStack(Items.HEART_OF_THE_SEA, 1);
        FakeLocal builtinLocal = new FakeLocal(InventoryMergeApi.BUILTIN_SOPHISTICATED_BACKPACKS_ID,
                List.of(), List.of());
        FakeLocal localHigh = new FakeLocal("test:local_high",
                List.of(heart), List.of(heart));
        FakeLocal localLow = new FakeLocal("test:local_low",
                List.of(smallerHeart), List.of(smallerHeart));
        // Registration order deliberately disagrees with configured priority.
        InventoryMergeApi.Registration localLowReg = InventoryMergeApi.registerLocal(localLow, 2);
        InventoryMergeApi.Registration localHighReg = InventoryMergeApi.registerLocal(localHigh, 5);
        InventoryMergeApi.Registration localBuiltinReg = InventoryMergeApi.registerLocal(builtinLocal, 0);
        check(localBuiltinReg.id().equals(InventoryMergeApi.BUILTIN_SOPHISTICATED_BACKPACKS_ID)
                        && localBuiltinReg.priority() == 0 && localBuiltinReg.defaultPriority() == 0
                        && localHighReg.priority() == 1 && localHighReg.defaultPriority() == 5
                        && localLowReg.priority() == 3 && localLowReg.defaultPriority() == 2,
                "priority: player overrides apply on top of immutable API defaults");
        check(InventoryMergeApi.localSources().equals(List.of(builtinLocal, localHigh, localLow)),
                "priority: local sources are ordered by ascending configured priority");

        FakeRemote builtinRemote = new FakeRemote(InventoryMergeApi.BUILTIN_ME_ID,
                List.of(), new ItemStack(Items.DIAMOND));
        ItemStack remoteHighToken = new ItemStack(Items.HEART_OF_THE_SEA, 1);
        ItemStack remoteLowToken = new ItemStack(Items.HEART_OF_THE_SEA, 1);
        FakeRemote remoteHigh = new FakeRemote("test:remote_high", List.of(), remoteHighToken);
        FakeRemote remoteLow = new FakeRemote("test:remote_low", List.of(), remoteLowToken);
        InventoryMergeApi.Registration remoteLowReg = InventoryMergeApi.registerRemote(remoteLow, 4);
        InventoryMergeApi.Registration remoteHighReg = InventoryMergeApi.registerRemote(remoteHigh, 5);
        InventoryMergeApi.Registration remoteBuiltinReg = InventoryMergeApi.registerRemote(builtinRemote, 0);
        check(remoteBuiltinReg.priority() == 0 && remoteBuiltinReg.defaultPriority() == 0
                        && remoteHighReg.priority() == 2 && remoteHighReg.defaultPriority() == 5
                        && remoteLowReg.priority() == 4 && remoteLowReg.defaultPriority() == 4,
                "priority: player overrides apply to remote sources without modifying API defaults");
        check(InventoryMergeApi.remoteSources().equals(List.of(builtinRemote, remoteHigh, remoteLow))
                        && InventoryMergeApi.sources().equals(List.of(
                        builtinLocal, localHigh, localLow, builtinRemote, remoteHigh, remoteLow)),
                "priority: remote sources sort by priority; fixed tier order still puts all local first");

        ItemStack reference = new ItemStack(Items.HEART_OF_THE_SEA);
        ItemStack savedSlot = inventory.getItem(8).copy();
        ItemStack vanillaHeart = new ItemStack(Items.HEART_OF_THE_SEA, 9);
        inventory.setItem(8, vanillaHeart);
        check(BorrowService.findBest(inventory, reference) == vanillaHeart,
                "priority: a vanilla inventory stack beats a higher-priority local source with fewer items");
        inventory.setItem(8, savedSlot);
        check(BorrowService.findBest(inventory, reference) == heart,
                "priority: the higher-priority local source wins even though the lower-priority has a smaller stack");
        check(InventoryMergeApi.remoteHand(player, reference) == remoteHighToken,
                "priority: the higher-priority remote source supplies the hand token first");

        // Hand-edit the player overrides: built-ins may be overridden by the player but their API
        // defaults stay 0; the two third-party priorities cross so the other source wins.
        writeConfig("{\n"
                + "  \"local\": {\n"
                + "    \"sophisticatedbackpacks\": 9,\n"
                + "    \"test:local_high\": 5,\n"
                + "    \"test:local_low\": 2\n"
                + "  },\n"
                + "  \"remote\": {\n"
                + "    \"me\": -1,\n"
                + "    \"test:remote_high\": 4,\n"
                + "    \"test:remote_low\": 1\n"
                + "  }\n"
                + "}\n");
        InventoryMergeApi.reloadConfig();
        check(localBuiltinReg.priority() == 9 && localBuiltinReg.defaultPriority() == 0
                        && localLowReg.priority() == 2 && localLowReg.defaultPriority() == 2
                        && localHighReg.priority() == 5
                        && remoteBuiltinReg.priority() == -1 && remoteBuiltinReg.defaultPriority() == 0
                        && remoteLowReg.priority() == 1
                        && remoteHighReg.priority() == 4,
                "priority: reload applies player overrides including built-ins while API defaults stay unchanged");
        check(InventoryMergeApi.localSources().equals(List.of(localLow, localHigh, builtinLocal))
                        && InventoryMergeApi.remoteSources().equals(List.of(builtinRemote, remoteLow, remoteHigh)),
                "priority: edited player overrides reorder sources inside each mode");
        check(BorrowService.findBest(inventory, reference) == smallerHeart,
                "priority: after reload the newly higher-priority local source wins (smaller number = higher)");
        check(InventoryMergeApi.remoteHand(player, reference) == remoteLowToken,
                "priority: after reload the newly higher-priority remote source supplies the hand token");
        check(localBuiltinReg.defaultPriority() == 0 && remoteBuiltinReg.defaultPriority() == 0,
                "priority: built-in API defaults are still 0 after player overrides");

        localBuiltinReg.close();
        localHighReg.close();
        localLowReg.close();
        remoteBuiltinReg.close();
        remoteHighReg.close();
        remoteLowReg.close();
        check(InventoryMergeApi.sources().isEmpty(), "priority: priority fixtures unregister cleanly");
    }

    private static void cleanupAndRestore(List<InventoryMergeSource> previous, Path configPath,
                                          String originalConfig) {
        try {
            if (originalConfig == null) {
                Files.deleteIfExists(configPath);
            } else {
                Files.writeString(configPath, originalConfig, StandardCharsets.UTF_8);
            }
        } catch (IOException failure) {
            BadInventory.LOGGER.warn("[devTest] could not restore merge priority config: {}", failure.toString());
        }
        for (InventoryMergeSource source : InventoryMergeApi.sources()) {
            InventoryMergeApi.unregister(source);
        }
        InventoryMergeApi.reloadConfig();
        for (InventoryMergeSource source : previous) {
            InventoryMergeApi.register(source);
        }
        check(InventoryMergeApi.sources().equals(previous),
                "api: the real integrations and original priority config are restored");
    }

    private static void writeConfig(String json) {
        try {
            Path path = InventoryMergeConfig.path();
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            Files.writeString(path, json, StandardCharsets.UTF_8);
        } catch (IOException failure) {
            BadInventory.LOGGER.warn("[devTest] could not write merge priority fixture: {}", failure.toString());
        }
    }

    private static final class FakeLocal implements LocalInventorySource {
        private final String id;
        private final List<ItemStack> view;
        private final List<ItemStack> lending;
        private boolean available = true;
        private net.minecraft.world.item.Item inspectedItem;
        private InventoryMergeItemData inspectedData;
        private int flushCalls;
        private int forgetCalls;
        private ItemStack expectedBorrowed = ItemStack.EMPTY;
        private ItemStack swappedTo = ItemStack.EMPTY;

        private FakeLocal(String id, List<ItemStack> view, List<ItemStack> lending) {
            this.id = id;
            this.view = view;
            this.lending = lending;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public boolean applies(Inventory inventory) {
            return available;
        }

        @Override
        public List<ItemStack> stacks(Inventory inventory) {
            return view;
        }

        @Override
        public java.util.Optional<InventoryMergeItemData> inspectItem(ItemStack stack) {
            return inspectedData != null && stack.is(inspectedItem)
                    ? java.util.Optional.of(inspectedData) : java.util.Optional.empty();
        }

        @Override
        public List<ItemStack> borrowable(Inventory inventory) {
            return lending;
        }

        @Override
        public void flush(Inventory inventory) {
            flushCalls++;
        }

        @Override
        public boolean swapBorrowed(Inventory inventory, ItemStack borrowed, ItemStack replacement) {
            if (available && borrowed == expectedBorrowed) {
                swappedTo = replacement;
                return true;
            }
            return false;
        }

        @Override
        public void forgetPlayer(net.minecraft.world.entity.player.Player player) {
            forgetCalls++;
        }
    }

    private static final class FakeRemote implements RemoteInventorySource {
        private final String id;
        private final List<ItemStack> view;
        private final ItemStack token;
        private boolean available = true;
        private net.minecraft.world.item.Item inspectedItem;
        private InventoryMergeItemData inspectedData;
        private int handCalls;
        private int settleCalls;
        private int forgetCalls;

        private FakeRemote(String id, List<ItemStack> view, ItemStack token) {
            this.id = id;
            this.view = view;
            this.token = token;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public boolean applies(Inventory inventory) {
            return available;
        }

        @Override
        public List<ItemStack> stacks(Inventory inventory) {
            return view;
        }

        @Override
        public java.util.Optional<InventoryMergeItemData> inspectItem(ItemStack stack) {
            return inspectedData != null && stack.is(inspectedItem)
                    ? java.util.Optional.of(inspectedData) : java.util.Optional.empty();
        }

        @Override
        public ItemStack remoteHand(net.minecraft.world.entity.player.Player player, ItemStack reference) {
            handCalls++;
            return available && !token.isEmpty() && ItemStack.isSameItemSameComponents(reference, token)
                    ? token : ItemStack.EMPTY;
        }

        @Override
        public void settleHand(net.minecraft.world.entity.player.Player player, ItemStack reference) {
            settleCalls++;
        }

        @Override
        public void forgetPlayer(net.minecraft.world.entity.player.Player player) {
            forgetCalls++;
        }
    }

    /** Local fixture whose aggregate hooks deliberately return different stacks than its target. */
    private static final class TargetLocal implements LocalInventorySource {
        private final String id;
        private final Object parameter;
        private final ItemStack aggregate = new ItemStack(Items.IRON_INGOT, 2);
        private final ItemStack targetStock = new ItemStack(Items.DIRT, 4);
        private final ItemStack targetBorrow = new ItemStack(Items.BUDDING_AMETHYST, 5);
        private int aggregateFlushes;
        private int targetFlushes;
        private int targetSwaps;
        private ItemStack targetSwappedTo = ItemStack.EMPTY;

        private TargetLocal(String id, Object parameter) {
            this.id = id;
            this.parameter = parameter;
        }

        InventoryMergeTarget target() {
            return new InventoryMergeTarget(this, parameter);
        }

        ItemStack aggregateStock() {
            return aggregate;
        }

        ItemStack targetStock() {
            return targetStock;
        }

        ItemStack targetBorrowable() {
            return targetBorrow;
        }

        private boolean accepts(InventoryMergeTarget target) {
            return target != null && target.source() == this && parameter.equals(target.parameter());
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public boolean applies(Inventory inventory) {
            return true;
        }

        @Override
        public boolean applies(Inventory inventory, InventoryMergeTarget target) {
            return accepts(target);
        }

        @Override
        public List<ItemStack> stacks(Inventory inventory) {
            return List.of(aggregate);
        }

        @Override
        public List<ItemStack> stacks(Inventory inventory, InventoryMergeTarget target) {
            return accepts(target) ? List.of(targetStock) : List.of();
        }

        @Override
        public List<ItemStack> borrowable(Inventory inventory, InventoryMergeTarget target) {
            return accepts(target) ? List.of(targetBorrow) : List.of();
        }

        @Override
        public java.util.Optional<InventoryMergeItemData> inspectItem(ItemStack stack) {
            return stack.is(Items.DIRT)
                    ? java.util.Optional.of(new InventoryMergeItemData(id, mode(), true,
                    Map.of("target_test", true), java.util.Optional.of(target())))
                    : java.util.Optional.empty();
        }

        @Override
        public void flush(Inventory inventory) {
            aggregateFlushes++;
        }

        @Override
        public void flush(Inventory inventory, InventoryMergeTarget target) {
            if (accepts(target)) {
                targetFlushes++;
            }
        }

        @Override
        public boolean swapBorrowed(Inventory inventory, InventoryMergeTarget target,
                                    ItemStack borrowed, ItemStack replacement) {
            if (accepts(target) && borrowed == targetBorrow) {
                targetSwaps++;
                targetSwappedTo = replacement;
                return true;
            }
            return false;
        }
    }

    /** Remote fixture with distinct aggregate and per-target tokens/stock/counters. */
    private static final class TargetRemote implements RemoteInventorySource {
        private final String id;
        private final Object parameter;
        private final ItemStack aggregateStock = new ItemStack(Items.EMERALD, 2);
        private final ItemStack targetStock = new ItemStack(Items.GOLD_INGOT, 3);
        private final ItemStack aggregateToken = new ItemStack(Items.EMERALD, 1);
        private final ItemStack targetToken = new ItemStack(Items.GOLD_INGOT, 1);
        private int aggregateHandCalls;
        private int targetHandCalls;
        private int aggregateSettleCalls;
        private int targetSettleCalls;

        private TargetRemote(String id, Object parameter) {
            this.id = id;
            this.parameter = parameter;
        }

        InventoryMergeTarget target() {
            return new InventoryMergeTarget(this, parameter);
        }

        ItemStack targetStock() {
            return targetStock;
        }

        ItemStack targetToken() {
            return targetToken;
        }

        private boolean accepts(InventoryMergeTarget target) {
            return target != null && target.source() == this && parameter.equals(target.parameter());
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public boolean applies(Inventory inventory) {
            return true;
        }

        @Override
        public boolean applies(Inventory inventory, InventoryMergeTarget target) {
            return accepts(target);
        }

        @Override
        public List<ItemStack> stacks(Inventory inventory) {
            return List.of(aggregateStock);
        }

        @Override
        public List<ItemStack> stacks(Inventory inventory, InventoryMergeTarget target) {
            return accepts(target) ? List.of(targetStock) : List.of();
        }

        @Override
        public java.util.Optional<InventoryMergeItemData> inspectItem(ItemStack stack) {
            return stack.is(Items.DIRT)
                    ? java.util.Optional.of(new InventoryMergeItemData(id, mode(), true,
                    Map.of("target_test", true), java.util.Optional.of(target())))
                    : java.util.Optional.empty();
        }

        @Override
        public ItemStack remoteHand(net.minecraft.world.entity.player.Player player, ItemStack reference) {
            aggregateHandCalls++;
            return aggregateToken;
        }

        @Override
        public ItemStack remoteHand(net.minecraft.world.entity.player.Player player, ItemStack reference,
                                    InventoryMergeTarget target) {
            targetHandCalls++;
            return accepts(target) && ItemStack.isSameItemSameComponents(reference, targetToken)
                    ? targetToken : ItemStack.EMPTY;
        }

        @Override
        public void settleHand(net.minecraft.world.entity.player.Player player, ItemStack reference) {
            aggregateSettleCalls++;
        }

        @Override
        public void settleHand(net.minecraft.world.entity.player.Player player, ItemStack reference,
                               InventoryMergeTarget target) {
            if (accepts(target)) {
                targetSettleCalls++;
            }
        }
    }

    private static void check(boolean condition, String message) {
        BadInventory.LOGGER.info("[devTest] {}: {}", condition ? "PASS" : "FAIL", message);
    }
}
