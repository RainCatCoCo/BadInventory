package dev.raincatcoco.badinventory.client.settings;

import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * One configurable value inside a {@link SettingItem}. The four user-facing kinds are slider
 * (调节型), toggle (开关型), preset choice (值型) and free text (指定值型); key capture is the
 * concrete “press a key” variant of the free-value input, and ACTION is the per-group reset button.
 *
 * <p>This is an internal client-only framework; it is deliberately not part of the public API.</p>
 */
public final class SettingOption {
    public enum Kind { SLIDER, TOGGLE, CHOICE, TEXT, OVERLAY, KEY, ACTION }

    public record Preset(String value, String label) {
    }

    public final String id;
    private final Supplier<Component> label;
    private final Kind kind;
    private final BooleanSupplier enabled;
    private final DoubleSupplier numberGetter;
    private final DoubleConsumer numberSetter;
    private final double min;
    private final double max;
    private final double step;
    private final Function<Double, String> numberFormat;
    private final BooleanSupplier toggleGetter;
    private final Consumer<Boolean> toggleSetter;
    private final Supplier<String> textGetter;
    private final Consumer<String> textSetter;
    private final Function<String, String> textParser;
    private final Supplier<List<Preset>> presets;
    private final Consumer<String> choiceSetter;
    private final IntSupplier keyGetter;
    private final IntConsumer keySetter;
    private final Function<Integer, String> keyFormat;
    private final Runnable action;

    private SettingOption(String id, Supplier<Component> label, Kind kind,
                          BooleanSupplier enabled,
                          DoubleSupplier numberGetter, DoubleConsumer numberSetter,
                          double min, double max, double step, Function<Double, String> numberFormat,
                          BooleanSupplier toggleGetter, Consumer<Boolean> toggleSetter,
                          Supplier<String> textGetter, Consumer<String> textSetter,
                          Function<String, String> textParser,
                          Supplier<List<Preset>> presets, Consumer<String> choiceSetter,
                          IntSupplier keyGetter, IntConsumer keySetter,
                          Function<Integer, String> keyFormat, Runnable action) {
        this.id = id;
        this.label = label;
        this.kind = kind;
        this.enabled = enabled == null ? () -> true : enabled;
        this.numberGetter = numberGetter;
        this.numberSetter = numberSetter;
        this.min = min;
        this.max = max;
        this.step = step;
        this.numberFormat = numberFormat;
        this.toggleGetter = toggleGetter;
        this.toggleSetter = toggleSetter;
        this.textGetter = textGetter;
        this.textSetter = textSetter;
        this.textParser = textParser;
        this.presets = presets;
        this.choiceSetter = choiceSetter;
        this.keyGetter = keyGetter;
        this.keySetter = keySetter;
        this.keyFormat = keyFormat == null ? ClientKeyNames::name : keyFormat;
        this.action = action;
    }

    public static SettingOption slider(String id, Supplier<Component> label,
                                       DoubleSupplier getter, DoubleConsumer setter,
                                       double min, double max, double step,
                                       Function<Double, String> format) {
        return new SettingOption(id, label, Kind.SLIDER, null, getter, setter, min, max, step,
                format, null, null, null, null, null, null, null, null, null, null, null);
    }

    public static SettingOption toggle(String id, Supplier<Component> label,
                                       BooleanSupplier getter, Consumer<Boolean> setter) {
        return new SettingOption(id, label, Kind.TOGGLE, null, null, null, 0, 0, 0, null,
                getter, setter, null, null, null, null, null, null, null, null, null);
    }

    public static SettingOption choice(String id, Supplier<Component> label,
                                       Supplier<String> getter, Consumer<String> setter,
                                       Supplier<List<Preset>> presets) {
        return new SettingOption(id, label, Kind.CHOICE, null, null, null, 0, 0, 0, null,
                null, null, getter, null, null, presets, setter, null, null, null, null);
    }

    public static SettingOption text(String id, Supplier<Component> label,
                                     Supplier<String> getter, Consumer<String> setter,
                                     Function<String, String> parser) {
        return new SettingOption(id, label, Kind.TEXT, null, null, null, 0, 0, 0, null,
                null, null, getter, setter, parser, null, null, null, null, null, null);
    }

    /** Calls an overlay picker (currently the RGB color palette) from the settings row. */
    public static SettingOption overlay(String id, Supplier<Component> label,
                                        Supplier<String> getter, Consumer<String> setter) {
        return new SettingOption(id, label, Kind.OVERLAY, null, null, null, 0, 0, 0, null,
                null, null, getter, setter, null, null, null, null, null, null, null);
    }

    public static SettingOption key(String id, Supplier<Component> label,
                                    IntSupplier getter, IntConsumer setter,
                                    Function<Integer, String> format) {
        return new SettingOption(id, label, Kind.KEY, null, null, null, 0, 0, 0, null,
                null, null, null, null, null, null, null, getter, setter, format, null);
    }

    public static SettingOption action(String id, Supplier<Component> label, Runnable action) {
        return new SettingOption(id, label, Kind.ACTION, null, null, null, 0, 0, 0, null,
                null, null, null, null, null, null, null, null, null, null, action);
    }

    /** Marks this option read-only, e.g. while a resource pack determines its value. */
    public SettingOption enabled(BooleanSupplier condition) {
        return new SettingOption(id, label, kind, condition, numberGetter, numberSetter, min, max, step,
                numberFormat, toggleGetter, toggleSetter, textGetter, textSetter, textParser, presets,
                choiceSetter, keyGetter, keySetter, keyFormat, action);
    }

    public Kind kind() {
        return kind;
    }

    public Component label() {
        return label.get();
    }

    public boolean enabled() {
        return enabled.getAsBoolean();
    }

    public double number() {
        return numberGetter.getAsDouble();
    }

    public void setNumber(double value) {
        double clamped = Math.max(min, Math.min(max, value));
        if (step > 0) {
            clamped = Math.round(clamped / step) * step;
        }
        numberSetter.accept(clamped);
    }

    public double min() {
        return min;
    }

    public double max() {
        return max;
    }

    public String numberText() {
        return numberFormat == null ? String.valueOf(numberGetter.getAsDouble())
                : numberFormat.apply(numberGetter.getAsDouble());
    }

    public boolean toggleValue() {
        return toggleGetter.getAsBoolean();
    }

    public void toggle() {
        toggleSetter.accept(!toggleGetter.getAsBoolean());
    }

    public String text() {
        return textGetter.get();
    }

    /** Returns the canonical value, or null when the entered text is not acceptable. */
    public String parseText(String raw) {
        return textParser == null ? raw : textParser.apply(raw);
    }

    public void setText(String value) {
        textSetter.accept(value);
    }

    public List<Preset> presets() {
        return presets.get();
    }

    public String choice() {
        return textGetter.get();
    }

    public void choose(String value) {
        choiceSetter.accept(value);
    }

    public int key() {
        return keyGetter.getAsInt();
    }

    public String keyText() {
        return keyFormat.apply(keyGetter.getAsInt());
    }

    public void setKey(int keyCode) {
        keySetter.accept(keyCode);
    }

    public void runAction() {
        action.run();
    }

    /** Late-bound names only needed by the internal key option formatter. */
    private static final class ClientKeyNames {
        private ClientKeyNames() {
        }

        static String name(int keyCode) {
            return dev.raincatcoco.badinventory.client.ClientInputSettings.keyName(keyCode);
        }
    }
}
