package dev.raincatcoco.badinventory.api.radial;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.Objects;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** One selectable option on a radial. Use the static factories for the three built-in kinds. */
public final class RadialOption {
    private final RadialOptionType type;
    private final Supplier<Component> label;
    private final Supplier<List<Component>> labelLines;
    private final RadialOptionRenderer renderer;
    private final Consumer<RadialActionContext> action;
    private final Supplier<KeyMapping> keyMapping;

    private RadialOption(RadialOptionType type, Supplier<Component> label,
                         Supplier<List<Component>> labelLines,
                         RadialOptionRenderer renderer, Consumer<RadialActionContext> action,
                         Supplier<KeyMapping> keyMapping) {
        this.type = Objects.requireNonNull(type, "type");
        this.label = Objects.requireNonNull(label, "label");
        this.labelLines = Objects.requireNonNull(labelLines, "labelLines");
        this.renderer = Objects.requireNonNull(renderer, "renderer");
        this.action = Objects.requireNonNull(action, "action");
        this.keyMapping = keyMapping;
    }

    private static Supplier<List<Component>> singleLine(Supplier<Component> label) {
        return () -> {
            Component text = label.get();
            return List.of(text == null ? Component.empty() : text);
        };
    }

    /** An item-slot option: draws the supplied stack and invokes the action with the input. */
    public static RadialOption itemSlot(Supplier<ItemStack> icon, Supplier<Component> label,
                                        Consumer<RadialActionContext> action) {
        Objects.requireNonNull(icon, "icon");
        return new RadialOption(RadialOptionType.ITEM_SLOT, label, singleLine(label),
                (graphics, slotSize, highlighted, partialTick) -> {
                    ItemStack stack = icon.get();
                    if (stack != null && !stack.isEmpty()) {
                        graphics.renderItem(stack, -8, -8);
                    }
        }, action, null);
    }

    /** A key-mapping option bound to an existing mapping object. */
    public static RadialOption keyMapping(KeyMapping mapping) {
        Objects.requireNonNull(mapping, "mapping");
        return keyMapping(() -> mapping, () -> Component.literal("[未绑定]"));
    }

    /**
     * A key-mapping option whose bound mapping can change. It displays the full function name
     * (not an item stack or key glyph), or {@code unboundLabel} when no mapping is attached.
     * Selection is executed by the radial's registered {@link RadialSelectionType}; the built-in
     * {@code KeyMappingSelectionType} activates this option's {@link #keyMapping()}. This factory
     * itself only prepares what is drawn and leaves the default action empty.
     */
    public static RadialOption keyMapping(Supplier<KeyMapping> mapping, Supplier<Component> unboundLabel) {
        Objects.requireNonNull(mapping, "mapping");
        Objects.requireNonNull(unboundLabel, "unboundLabel");
        Supplier<Component> label = () -> keyMappingLabel(mapping.get(), unboundLabel);
        RadialOptionRenderer renderer = (graphics, slotSize, highlighted, partialTick) -> {
            Component text = label.get();
            String name = text.getString();
            var font = Minecraft.getInstance().font;
            int textWidth = font.width(name);
            float scale = Math.min(1.0f, Math.max(1, slotSize - 2) / (float) Math.max(1, textWidth));
            graphics.pose().pushPose();
            graphics.pose().scale(scale, scale, 1.0f);
            graphics.drawString(font, text, Math.round(-textWidth / 2.0f),
                    Math.round(-font.lineHeight / 2.0f), 0xFFFFFFFF, true);
            graphics.pose().popPose();
        };
        return keyMapping(mapping, unboundLabel, context -> {
        });
    }

    /**
     * A key-mapping option with a caller-provided action. LEFT_CLICK is reserved by the radial
     * framework for opening the radial's binding interface; other interactions arrive here.
     */
    public static RadialOption keyMapping(Supplier<KeyMapping> mapping, Supplier<Component> unboundLabel,
                                          Consumer<RadialActionContext> action) {
        Objects.requireNonNull(mapping, "mapping");
        Objects.requireNonNull(unboundLabel, "unboundLabel");
        Objects.requireNonNull(action, "action");
        Supplier<Component> label = () -> keyMappingLabel(mapping.get(), unboundLabel);
        Supplier<List<Component>> labelLines = keyMappingLines(mapping, unboundLabel);
        RadialOptionRenderer renderer = (graphics, slotSize, highlighted, partialTick) -> {
            Component text = label.get();
            String name = text.getString();
            var font = Minecraft.getInstance().font;
            int textWidth = font.width(name);
            float scale = Math.min(1.0f, Math.max(1, slotSize - 2) / (float) Math.max(1, textWidth));
            graphics.pose().pushPose();
            graphics.pose().scale(scale, scale, 1.0f);
            graphics.drawString(font, text, Math.round(-textWidth / 2.0f),
                    Math.round(-font.lineHeight / 2.0f), 0xFFFFFFFF, true);
            graphics.pose().popPose();
        };
        return new RadialOption(RadialOptionType.KEY_MAPPING, label, labelLines, renderer, action,
                mapping);
    }

    private static Component keyMappingLabel(KeyMapping mapping, Supplier<Component> unboundLabel) {
        if (mapping == null) {
            Component fallback = unboundLabel.get();
            return fallback == null ? Component.literal("[未绑定]") : fallback;
        }
        return Component.translatable(mapping.getName());
    }

    private static Supplier<List<Component>> keyMappingLines(Supplier<KeyMapping> mapping,
                                                               Supplier<Component> unboundLabel) {
        return () -> {
            KeyMapping active = mapping.get();
            if (active == null) {
                Component fallback = unboundLabel.get();
                return List.of(Component.empty(),
                        fallback == null ? Component.literal("[未绑定]") : fallback);
            }
            return List.of(Component.translatable(active.getCategory()),
                    Component.translatable(active.getName()));
        };
    }

    /** Any other function: caller-provided label, icon renderer and action. */
    public static RadialOption custom(Supplier<Component> label, RadialOptionRenderer renderer,
                                      Consumer<RadialActionContext> action) {
        return new RadialOption(RadialOptionType.OTHER, label, singleLine(label), renderer, action,
                null);
    }

    public RadialOptionType type() {
        return this.type;
    }

    /** The current description shown in the radial's centre when this option is highlighted. */
    public Component label() {
        Component text = this.label.get();
        return text == null ? Component.empty() : text;
    }

    /**
     * Semantic lines for the text-only SECTOR radial presentation. Key-mapping options return
     * {@code [category, function]} (an empty first line when unbound); other options return their
     * single label. Implementations may read live state on every call.
     */
    public List<Component> labelLines() {
        List<Component> lines = this.labelLines.get();
        return lines == null ? List.of() : List.copyOf(lines);
    }

    /** The mapping behind a key-mapping option, or null for other option kinds. */
    public KeyMapping keyMapping() {
        return this.keyMapping == null ? null : this.keyMapping.get();
    }

    public void render(GuiGraphics graphics, int slotSize, boolean highlighted, float partialTick) {
        this.renderer.render(graphics, slotSize, highlighted, partialTick);
    }

    public void activate(RadialActionContext context) {
        this.action.accept(context);
    }
}
