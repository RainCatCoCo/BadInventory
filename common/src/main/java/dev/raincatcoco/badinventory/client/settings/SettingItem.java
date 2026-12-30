package dev.raincatcoco.badinventory.client.settings;

import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Supplier;

/** A titled setting item; each item may expose several {@link SettingOption} values. */
public final class SettingItem {
    public final String id;
    private final Supplier<Component> title;
    private final Supplier<List<SettingOption>> options;

    public SettingItem(String id, Supplier<Component> title, Supplier<List<SettingOption>> options) {
        this.id = id;
        this.title = title;
        this.options = options;
    }

    public Component title() {
        return title.get();
    }

    public List<SettingOption> options() {
        return options.get();
    }
}
