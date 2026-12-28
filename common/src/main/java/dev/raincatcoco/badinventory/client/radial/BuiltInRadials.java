package dev.raincatcoco.badinventory.client.radial;

import dev.raincatcoco.badinventory.BadInventory;
import dev.raincatcoco.badinventory.api.radial.Radial;
import dev.raincatcoco.badinventory.api.radial.RadialActionContext;
import dev.raincatcoco.badinventory.api.radial.RadialApi;
import dev.raincatcoco.badinventory.api.radial.RadialBindingType;
import dev.raincatcoco.badinventory.api.radial.RadialGroup;
import dev.raincatcoco.badinventory.api.radial.RadialOption;
import dev.raincatcoco.badinventory.api.radial.RadialOptionInteraction;
import dev.raincatcoco.badinventory.api.radial.RadialPresentation;
import dev.raincatcoco.badinventory.api.radial.RadialSelectionType;
import dev.raincatcoco.badinventory.client.radial.binding.ItemBindingType;
import dev.raincatcoco.badinventory.client.radial.binding.KeyMappingBindingType;
import dev.raincatcoco.badinventory.client.radial.selection.ItemSelectionType;
import dev.raincatcoco.badinventory.client.radial.selection.KeyMappingSelectionType;
import dev.raincatcoco.badinventory.client.ClientState;
import dev.raincatcoco.badinventory.client.RadialScreen;
import dev.raincatcoco.badinventory.core.BorrowService;
import dev.raincatcoco.badinventory.core.CountFormat;
import dev.raincatcoco.badinventory.core.PlayerBindings;
import dev.raincatcoco.badinventory.core.SyncedCounts;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Registers the original twelve-slot radial through the public radial API. This is the only
 * built-in group: other mods can add more radials to it or register their own groups.
 */
public final class BuiltInRadials {
    public static final ResourceLocation GROUP_ID = ResourceLocation.fromNamespaceAndPath(
            BadInventory.MOD_ID, "side_hotbar");
    public static final ResourceLocation ITEM_SLOTS_ID = ResourceLocation.fromNamespaceAndPath(
            BadInventory.MOD_ID, "item_slots");
    public static final ResourceLocation KEY_MAPPINGS_ID = ResourceLocation.fromNamespaceAndPath(
            BadInventory.MOD_ID, "key_mappings");

    private static RadialGroup group;
    private static Radial itemSlots;
    private static Radial keyMappings;
    private static RadialBindingType itemBindingType;
    private static RadialBindingType keyMappingBindingType;
    private static RadialSelectionType itemSelectionType;
    private static RadialSelectionType keyMappingSelectionType;

    private BuiltInRadials() {
    }

    /** Register the built-in group and its first (original) radial. Safe to call more than once. */
    public static synchronized void register() {
        if (itemSlots != null) {
            return;
        }
        KeyMappingBindings.load();
        group = RadialApi.registerGroup(GROUP_ID, Component.literal("侧边快捷栏"));
        itemBindingType = RadialApi.registerBindingType(new ItemBindingType());
        keyMappingBindingType = RadialApi.registerBindingType(new KeyMappingBindingType());
        itemSelectionType = RadialApi.registerSelectionType(new ItemSelectionType());
        keyMappingSelectionType = RadialApi.registerSelectionType(new KeyMappingSelectionType());
        List<RadialOption> options = new ArrayList<>();
        for (int slot = 0; slot < PlayerBindings.SLOT_COUNT; slot++) {
            int index = slot;
            options.add(RadialOption.itemSlot(
                    () -> slotIcon(index),
                    () -> slotLabel(index),
                    context -> activate(context)));
        }
        itemSlots = group.registerRadial(ITEM_SLOTS_ID, Component.literal("物品槽位"), options,
                itemBindingType, itemSelectionType);

        List<RadialOption> mappingOptions = new ArrayList<>();
        for (int slot = 0; slot < KeyMappingBindings.SLOT_COUNT; slot++) {
            int index = slot;
            mappingOptions.add(RadialOption.keyMapping(
                    () -> KeyMappingBindings.mappingAt(index),
                    () -> Component.literal("[未绑定]"),
                    context -> activateKeyMapping(context)));
        }
        keyMappings = group.registerRadial(KEY_MAPPINGS_ID, Component.literal("按键映射"),
                mappingOptions, keyMappingBindingType, keyMappingSelectionType,
                RadialPresentation.SECTOR);
    }

    public static synchronized RadialGroup group() {
        register();
        return group;
    }

    public static synchronized Radial itemSlots() {
        register();
        return itemSlots;
    }

    public static synchronized boolean isItemSlots(Radial radial) {
        register();
        return radial == itemSlots;
    }

    public static synchronized Radial keyMappings() {
        register();
        return keyMappings;
    }

    public static synchronized boolean isKeyMappings(Radial radial) {
        register();
        return radial == keyMappings;
    }

    public static synchronized RadialBindingType itemBindingType() {
        register();
        return itemBindingType;
    }

    public static synchronized RadialBindingType keyMappingBindingType() {
        register();
        return keyMappingBindingType;
    }

    public static synchronized RadialSelectionType itemSelectionType() {
        register();
        return itemSelectionType;
    }

    public static synchronized RadialSelectionType keyMappingSelectionType() {
        register();
        return keyMappingSelectionType;
    }

    private static ItemStack slotIcon(int slot) {
        ItemStack reference = ClientState.bindings().get(slot);
        if (reference.isEmpty() || Minecraft.getInstance().player == null) {
            return reference;
        }
        ItemStack display = BorrowService.resolveFor(
                Minecraft.getInstance().player.getInventory(), ClientState.bindings(), slot);
        return display.isEmpty() ? reference : display;
    }

    private static Component slotLabel(int slot) {
        ItemStack reference = ClientState.bindings().get(slot);
        if (reference.isEmpty()) {
            return Component.literal((slot + 1) + " 号槽 · 空");
        }
        int total = 0;
        if (Minecraft.getInstance().player != null) {
            total = SyncedCounts.valid()
                    ? SyncedCounts.get(slot)
                    : BorrowService.countFor(Minecraft.getInstance().player.getInventory(),
                    ClientState.bindings(), slot);
        }
        return Component.literal((slot + 1) + " 号槽 · " + reference.getHoverName().getString()
                + " ×" + CountFormat.compact(total));
    }

    private static void activate(RadialActionContext context) {
        if (context.screen() instanceof RadialScreen screen) {
            screen.activateItemSlot(context);
        }
    }

    private static void activateKeyMapping(RadialActionContext context) {
        int slot = context.optionIndex();
        if (context.interaction() == RadialOptionInteraction.RIGHT_CLICK) {
            KeyMappingBindings.clear(slot);
        }
    }
}
