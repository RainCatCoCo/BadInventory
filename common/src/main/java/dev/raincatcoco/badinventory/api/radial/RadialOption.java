package dev.raincatcoco.badinventory.api.radial;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * One selectable option on a radial. Use the static factories for the built-in kinds:
 * {@link #itemSlot}, {@link #keyMapping}, {@link #text}, {@link #textLines}, {@link #graphic}
 * and {@link #custom}.
 */
public final class RadialOption {
    private final RadialOptionType type;
    private final Supplier<Component> label;
    private final Supplier<List<Component>> labelLines;
    private final RadialOptionRenderer renderer;
    private final Consumer<RadialActionContext> action;
    private final Supplier<KeyMapping> keyMapping;
    private final Supplier<ItemStack> itemStack;
    private final Supplier<ResourceLocation> texture;

    private RadialOption(RadialOptionType type, Supplier<Component> label,
                         Supplier<List<Component>> labelLines,
                         RadialOptionRenderer renderer, Consumer<RadialActionContext> action,
                         Supplier<KeyMapping> keyMapping, Supplier<ItemStack> itemStack,
                         Supplier<ResourceLocation> texture) {
        this.type = Objects.requireNonNull(type, "type");
        this.label = Objects.requireNonNull(label, "label");
        this.labelLines = Objects.requireNonNull(labelLines, "labelLines");
        this.renderer = Objects.requireNonNull(renderer, "renderer");
        this.action = Objects.requireNonNull(action, "action");
        this.keyMapping = keyMapping;
        this.itemStack = itemStack;
        this.texture = texture;
    }

    private static Supplier<List<Component>> singleLine(Supplier<Component> label) {
        return () -> {
            Component text = label.get();
            return List.of(text == null ? Component.empty() : text);
        };
    }

    private static Component joinLines(List<Component> lines) {
        if (lines == null || lines.isEmpty()) {
            return Component.empty();
        }
        Component joined = null;
        for (Component line : lines) {
            Component part = line == null ? Component.empty() : line;
            joined = joined == null ? part
                    : joined.copy().append(Component.literal(" / ")).append(part);
        }
        return joined == null ? Component.empty() : joined;
    }

    /** Draw a single-line label shrunk only as much as needed to fit {@code slotSize}. */
    private static void renderFittedLabel(GuiGraphics graphics, Component text, int slotSize) {
        String name = text == null ? "" : text.getString();
        var font = Minecraft.getInstance().font;
        int textWidth = font.width(name);
        float scale = Math.min(1.0f, Math.max(1, slotSize - 2) / (float) Math.max(1, textWidth));
        graphics.pose().pushPose();
        graphics.pose().scale(scale, scale, 1.0f);
        graphics.drawString(font, text == null ? Component.empty() : text,
                Math.round(-textWidth / 2.0f), Math.round(-font.lineHeight / 2.0f),
                0xFFFFFFFF, true);
        graphics.pose().popPose();
    }

    /**
     * An item-slot option displayed through the GRAPHIC display: draws the supplied
     * {@link ItemStack} icon (in a slot, or in the info block of a text-like presentation) and
     * invokes the action with the input. {@link #type()} is {@link RadialOptionType#GRAPHIC},
     * {@link #itemStack()} returns the current icon stack, and {@link #texture()} is null.
     */
    public static RadialOption itemSlot(Supplier<ItemStack> icon, Supplier<Component> label,
                                        Consumer<RadialActionContext> action) {
        Objects.requireNonNull(icon, "icon");
        return new RadialOption(RadialOptionType.GRAPHIC, label, singleLine(label),
                (graphics, slotSize, highlighted, partialTick) -> {
                    ItemStack stack = icon.get();
                    if (stack != null && !stack.isEmpty()) {
                        graphics.renderItem(stack, -8, -8);
                    }
        }, action, null, icon, null);
    }

    /** A key-mapping option bound to an existing mapping object. */
    public static RadialOption keyMapping(KeyMapping mapping) {
        Objects.requireNonNull(mapping, "mapping");
        return keyMapping(() -> mapping, () -> Component.literal("[未绑定]"));
    }

    /**
     * A key-mapping option whose bound mapping can change. It is displayed through the TEXT
     * display: the full function name in a slot, or the category/function {@link #labelLines()}
     * block in a text-like presentation, or {@code unboundLabel} when no mapping is attached.
     * {@link #type()} is {@link RadialOptionType#TEXT} while {@link #keyMapping()} returns the
     * mapping. Selection is executed by the radial's registered {@link RadialSelectionType}; the
     * built-in {@code KeyMappingSelectionType} activates this option's {@link #keyMapping()}.
     * This factory itself only prepares what is drawn and leaves the default action empty.
     */
    public static RadialOption keyMapping(Supplier<KeyMapping> mapping, Supplier<Component> unboundLabel) {
        Objects.requireNonNull(mapping, "mapping");
        Objects.requireNonNull(unboundLabel, "unboundLabel");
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
        RadialOptionRenderer renderer = (graphics, slotSize, highlighted, partialTick) ->
                renderFittedLabel(graphics, label.get(), slotSize);
        return new RadialOption(RadialOptionType.TEXT, label, labelLines, renderer, action,
                mapping, null, null);
    }

    /**
     * A text option: caller-supplied text displayed through the TEXT display. This is the same
     * display used by key-mapping options. In the {@code SLOT} presentation the text is shrunk to
     * fit the slot; in the text-like {@code SECTOR}/{@code GRAPHIC} presentations it uses the
     * wrapped, centered, 110%-scaled text block. Selection is performed by the radial's registered
     * {@link RadialSelectionType}; this factory's default action is empty.
     */
    public static RadialOption text(Supplier<Component> text) {
        return text(text, context -> {
        });
    }

    /** A text option with a caller-provided action for right/middle clicks. */
    public static RadialOption text(Supplier<Component> text, Consumer<RadialActionContext> action) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(action, "action");
        Supplier<Component> label = () -> {
            Component value = text.get();
            return value == null ? Component.empty() : value;
        };
        RadialOptionRenderer renderer = (graphics, slotSize, highlighted, partialTick) ->
                renderFittedLabel(graphics, label.get(), slotSize);
        return new RadialOption(RadialOptionType.TEXT, label, singleLine(label), renderer, action,
                null, null, null);
    }

    /**
     * A multi-line text option. {@link #labelLines()} returns the supplied lines (used by the
     * text-like presentations); {@link #label()} joins them with {@code " / "} for the single
     * centre label of the slot presentation.
     */
    public static RadialOption textLines(Supplier<List<Component>> lines) {
        return textLines(lines, context -> {
        });
    }

    /** A multi-line text option with a caller-provided action for right/middle clicks. */
    public static RadialOption textLines(Supplier<List<Component>> lines,
                                         Consumer<RadialActionContext> action) {
        Objects.requireNonNull(lines, "lines");
        Objects.requireNonNull(action, "action");
        Supplier<List<Component>> safeLines = () -> {
            List<Component> value = lines.get();
            if (value == null) {
                return List.of();
            }
            List<Component> copy = new ArrayList<>(value.size());
            for (Component line : value) {
                copy.add(line == null ? Component.empty() : line);
            }
            return List.copyOf(copy);
        };
        Supplier<Component> label = () -> joinLines(safeLines.get());
        RadialOptionRenderer renderer = (graphics, slotSize, highlighted, partialTick) ->
                renderFittedLabel(graphics, label.get(), slotSize);
        return new RadialOption(RadialOptionType.TEXT, label, safeLines, renderer, action,
                null, null, null);
    }

    /**
     * A graphic option that displays a PNG texture in place of text. Its effect matches a text
     * option: in the text-like presentations the image is centered in the option's text block
     * (and follows the same 110% selection scale) and the centre dead zone shows the same image;
     * in {@code SLOT} presentation the image is centered in the slot. This is the same GRAPHIC
     * display used by {@link #itemSlot} options (which use an {@link ItemStack} icon instead of a
     * texture). Selection is performed by the radial's registered {@link RadialSelectionType};
     * this factory's default action is empty.
     *
     * @param texture the full texture location, for example
     *                {@code ResourceLocation.fromNamespaceAndPath("mymod", "textures/gui/icon.png")}
     */
    public static RadialOption graphic(ResourceLocation texture, Supplier<Component> label) {
        return graphic(() -> texture, label, context -> {
        });
    }

    /** A graphic option with a caller-provided action for right/middle clicks. */
    public static RadialOption graphic(ResourceLocation texture, Supplier<Component> label,
                                       Consumer<RadialActionContext> action) {
        return graphic(() -> texture, label, action);
    }

    /** A graphic option whose texture can change between frames. */
    public static RadialOption graphic(Supplier<ResourceLocation> texture, Supplier<Component> label) {
        return graphic(texture, label, context -> {
        });
    }

    /** A graphic option with a dynamic texture and a caller-provided action. */
    public static RadialOption graphic(Supplier<ResourceLocation> texture, Supplier<Component> label,
                                       Consumer<RadialActionContext> action) {
        Objects.requireNonNull(texture, "texture");
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(action, "action");
        Supplier<Component> safeLabel = () -> {
            Component value = label.get();
            return value == null ? Component.empty() : value;
        };
        RadialOptionRenderer renderer = (graphics, slotSize, highlighted, partialTick) -> {
            ResourceLocation image = texture.get();
            if (image == null) {
                renderFittedLabel(graphics, safeLabel.get(), slotSize);
                return;
            }
            int size = Math.max(4, slotSize - 2);
            graphics.blit(image, -size / 2, -size / 2, 0.0f, 0.0f, size, size, size, size);
        };
        return new RadialOption(RadialOptionType.GRAPHIC, safeLabel, singleLine(safeLabel), renderer,
                action, null, null, texture);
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
                null, null, null);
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
     * Semantic lines for the text-like radial presentations. Key-mapping options return
     * {@code [category, function]} (an empty first line when unbound); other options return their
     * single label or supplied lines. Implementations may read live state on every call.
     */
    public List<Component> labelLines() {
        List<Component> lines = this.labelLines.get();
        if (lines == null) {
            return List.of();
        }
        List<Component> copy = new ArrayList<>(lines.size());
        for (Component line : lines) {
            copy.add(line == null ? Component.empty() : line);
        }
        return List.copyOf(copy);
    }

    /** The mapping behind a key-mapping option, or null for other option kinds. */
    public KeyMapping keyMapping() {
        return this.keyMapping == null ? null : this.keyMapping.get();
    }

    /**
     * The current icon stack of an item-slot ({@link RadialOptionType#GRAPHIC}) option, or
     * {@code null} for other option kinds. This is the live value of the supplier passed to
     * {@link #itemSlot}.
     */
    public ItemStack itemStack() {
        return this.itemStack == null ? null : this.itemStack.get();
    }

    /**
     * The current PNG texture location of a GRAPHIC option, or {@code null} when the graphic is
     * an item icon ({@link #itemStack()}) or this is not a GRAPHIC option.
     */
    public ResourceLocation texture() {
        return this.texture == null ? null : this.texture.get();
    }

    /**
     * Draw this option's image into the supplied rectangle (full texture, 0..1 mapped onto the
     * rectangle). Returns false when this is not a GRAPHIC option or its supplier is null.
     */
    public boolean renderTexture(GuiGraphics graphics, int x, int y, int width, int height) {
        if (this.texture == null) {
            return false;
        }
        ResourceLocation image = this.texture.get();
        if (image == null) {
            return false;
        }
        graphics.blit(image, x, y, 0.0f, 0.0f, width, height, width, height);
        return true;
    }

    public void render(GuiGraphics graphics, int slotSize, boolean highlighted, float partialTick) {
        this.renderer.render(graphics, slotSize, highlighted, partialTick);
    }

    public void activate(RadialActionContext context) {
        this.action.accept(context);
    }
}
