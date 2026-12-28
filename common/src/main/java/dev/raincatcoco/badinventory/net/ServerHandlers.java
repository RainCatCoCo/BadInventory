package dev.raincatcoco.badinventory.net;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.api.InventoryMergeApi;
import dev.raincatcoco.badinventory.core.BindingAccess;
import dev.raincatcoco.badinventory.core.CreativeGhosts;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import dev.raincatcoco.badinventory.platform.PlatformHolder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side payload handling shared by both loaders. Loader glue only registers the
 * receiver and forwards to these methods on the server thread.
 */
public final class ServerHandlers {
    private static final Map<UUID, int[]> LAST_COUNTS = new ConcurrentHashMap<>();

    private ServerHandlers() {
    }

    public static void onHello(ServerPlayer player) {
        PlatformHolder.get().sendToPlayer(player, new BarAvailablePayload(true));
    }

    public static void onSelect(ServerPlayer player, int index) {
        PlayerBindings bindings = BindingAccess.of(player);
        if (bindings == null) {
            return;
        }
        if (Boolean.getBoolean("badinventory.devTest")) {
            BadInventory.LOGGER.info("[devTest] select -> {}", index);
        }
        CreativeGhosts.leave(player);
        bindings.select(index);
        CreativeGhosts.enter(player, bindings);
        sync(player, bindings);
    }


    public static void onBind(ServerPlayer player, int sideIndex, int inventorySlot) {
        PlayerBindings bindings = BindingAccess.of(player);
        if (bindings == null || sideIndex < 0 || sideIndex >= PlayerBindings.SLOT_COUNT) {
            return;
        }
        if (inventorySlot < 0 || inventorySlot >= 36) {
            return;
        }
        ItemStack stack = player.getInventory().getItem(inventorySlot);
        if (stack.isEmpty() || !dev.raincatcoco.badinventory.core.Bindable.canBind(stack)) {
            return;
        }
        CreativeGhosts.leave(player);
        bindings.bindWithSwap(sideIndex, stack);
        CreativeGhosts.enter(player, bindings);
        if (Boolean.getBoolean("badinventory.devTest")) {
            BadInventory.LOGGER.info("[devTest] bind side={} from inventorySlot={} item={}",
                    sideIndex, inventorySlot, stack.getHoverName().getString());
        }
        sync(player, bindings);
    }

    public static void onClearSlot(ServerPlayer player, int sideIndex) {
        PlayerBindings bindings = BindingAccess.of(player);
        if (bindings == null) {
            return;
        }
        if (sideIndex < 0 || sideIndex >= PlayerBindings.SLOT_COUNT) {
            return;
        }
        CreativeGhosts.leave(player);
        bindings.clear(sideIndex);
        CreativeGhosts.enter(player, bindings);
        if (Boolean.getBoolean("badinventory.devTest")) {
            BadInventory.LOGGER.info("[devTest] clear side={}", sideIndex);
        }
        sync(player, bindings);
    }

    public static void onClearAll(ServerPlayer player) {
        PlayerBindings bindings = BindingAccess.of(player);
        if (bindings == null) {
            return;
        }
        CreativeGhosts.leave(player);
        bindings.clearAll();
        if (Boolean.getBoolean("badinventory.devTest")) {
            BadInventory.LOGGER.info("[devTest] clear all");
        }
        sync(player, bindings);
    }

    /** Drops bindings whose item the side bar no longer accepts (tools, equipment, durability). */
    public static void sanitize(ServerPlayer player, PlayerBindings bindings) {
        CreativeGhosts.leave(player);
        boolean changed = false;
        for (int i = 0; i < PlayerBindings.SLOT_COUNT; i++) {
            ItemStack stack = bindings.get(i);
            if (!stack.isEmpty() && !dev.raincatcoco.badinventory.core.Bindable.canBind(stack)) {
                bindings.clear(i);
                changed = true;
                if (Boolean.getBoolean("badinventory.devTest")) {
                    BadInventory.LOGGER.info("[devTest] dropped unbindable binding {} ({})", i,
                            stack.getHoverName().getString());
                }
            }
        }
        if (changed) {
            sync(player, bindings);
        }
        CreativeGhosts.enter(player, bindings);
    }


    public static void onBindItem(ServerPlayer player, int sideIndex, ItemStack stack) {
        PlayerBindings bindings = BindingAccess.of(player);
        if (bindings == null || sideIndex < 0 || sideIndex >= PlayerBindings.SLOT_COUNT) {
            return;
        }
        if (stack.isEmpty() || !dev.raincatcoco.badinventory.core.Bindable.canBind(stack)) {
            if (Boolean.getBoolean("badinventory.devTest")) {
                BadInventory.LOGGER.info("[devTest] bind item refused: side={} item={} reason={}",
                        sideIndex, stack.getHoverName().getString(),
                        dev.raincatcoco.badinventory.core.Bindable.refusal(stack));
            }
            return;
        }
        CreativeGhosts.leave(player);
        bindings.bindWithSwap(sideIndex, stack);
        CreativeGhosts.enter(player, bindings);
        if (Boolean.getBoolean("badinventory.devTest")) {
            BadInventory.LOGGER.info("[devTest] bind item side={} item={}",
                    sideIndex, stack.getHoverName().getString());
        }
        sync(player, bindings);
    }

    public static void onClearSelection(ServerPlayer player) {
        PlayerBindings bindings = BindingAccess.of(player);
        if (bindings == null) {
            return;
        }
        CreativeGhosts.leave(player);
        bindings.select(-1);
        if (Boolean.getBoolean("badinventory.devTest")) {
            BadInventory.LOGGER.info("[devTest] deselect (main hand back to vanilla)");
        }
        sync(player, bindings);
    }

    /**
     * Server tick: keep the client's side-bar counters in sync, and keep the selected slot backed.
     *
     * <p>The client cannot compute the counters itself - a carried backpack's contents are not
     * synced to it until the backpack GUI is opened - so the server pushes them whenever they
     * change.</p>
     *
     * <p>Keeping the selection backed matters for a remote store: the hand holds a token that
     * vanilla consumes in place, so each tick books what disappeared and refills the token. Doing
     * it here (rather than on selection only) also covers a rejoin with the slot already selected.</p>
     */
    public static void tick(ServerPlayer player) {
        PlayerBindings bindings = BindingAccess.of(player);
        if (bindings == null) {
            return;
        }
        UUID id = player.getUUID();

        int selected = bindings.selected();
        // The order the hand resolves in is inventory -> backpack -> remote store; the remote store
        // only learns about consumption here, so it can extract (and charge) exactly one item.
        InventoryMergeApi.settleHand(player, selected >= 0 ? bindings.get(selected) : ItemStack.EMPTY);

        // Counts: the 12 side slots, resolved against the unified view.
        var inventory = player.getInventory();
        int[] counts = dev.raincatcoco.badinventory.core.BorrowService.countAll(inventory, bindings);
        int[] last = LAST_COUNTS.get(id);
        if (last == null || !Arrays.equals(last, counts)) {
            LAST_COUNTS.put(id, counts);
            PlatformHolder.get().sendToPlayer(player, new SideBarCountsPayload(counts));
        }
    }

    /**
     * A player (re)joined: forget what was last pushed so the first tick sends the counts again.
     * Without this a rejoin could leave the client without counts until something changed them.
     */
    public static void resetCache(ServerPlayer player) {
        LAST_COUNTS.remove(player.getUUID());
    }

    /** A player disconnected: settle/forget per-player state before the ServerPlayer disappears. */
    public static void onLogout(ServerPlayer player) {
        CreativeGhosts.leave(player);
        InventoryMergeApi.forgetPlayer(player);
        LAST_COUNTS.remove(player.getUUID());
    }

    /** The inventory menu closed: drop cached state so a reopened one starts clean. */
    public static void onInventoryClosed(ServerPlayer player) {
        LAST_COUNTS.remove(player.getUUID());
    }

    public static void sync(ServerPlayer player, PlayerBindings bindings) {
        if (bindings == null) {
            return;
        }
        PlatformHolder.get().sendToPlayer(player, new BindingsSyncPayload(
                bindings.revision(), bindings.selected(), bindings.save(player.registryAccess())));
    }
}
