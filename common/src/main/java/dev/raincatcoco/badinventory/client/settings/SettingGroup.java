package dev.raincatcoco.badinventory.client.settings;

import net.minecraft.network.chat.Component;

import java.util.List;

/** One directory entry in the settings screen and its scrollable list of setting items. */
public final class SettingGroup {
    public final String id;
    private final Component title;
    private final List<SettingItem> items;

    public SettingGroup(String id, Component title, List<SettingItem> items) {
        this.id = id;
        this.title = title;
        this.items = List.copyOf(items);
    }

    public Component title() {
        return title;
    }

    public List<SettingItem> items() {
        return items;
    }
}
