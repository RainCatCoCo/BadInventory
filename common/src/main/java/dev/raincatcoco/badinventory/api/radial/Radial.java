package dev.raincatcoco.badinventory.api.radial;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** One registered page inside a {@link RadialGroup}. */
public final class Radial {
    private final RadialGroup group;
    private final ResourceLocation id;
    private final Component title;
    private final List<RadialOption> options;
    private final RadialBindingType bindingType;
    private final RadialPresentation presentation;
    private final RadialSelectionType selectionType;
    private final boolean editable;

    Radial(RadialGroup group, ResourceLocation id, Component title, List<RadialOption> options,
           RadialBindingType bindingType, RadialPresentation presentation,
           RadialSelectionType selectionType, boolean editable) {
        this.group = group;
        this.id = id;
        this.title = title;
        this.options = List.copyOf(options);
        this.bindingType = bindingType;
        this.presentation = presentation;
        this.selectionType = selectionType;
        this.editable = editable;
    }

    public RadialGroup group() {
        return this.group;
    }

    public ResourceLocation id() {
        return this.id;
    }

    public Component title() {
        return this.title;
    }

    /** Immutable options in clockwise slot order (index 0 is 1 o'clock / slot 1). */
    public List<RadialOption> options() {
        return this.options;
    }

    /** The binding-interface type registered with this radial. */
    public RadialBindingType bindingType() {
        return this.bindingType;
    }

    public RadialPresentation presentation() {
        return this.presentation;
    }

    /**
     * Whether the player may edit this radial's options (open its binding interface, bind, clear).
     * A non-editable radial must define every one of the twelve options; its contents and
     * selected-option executor belong to the registering mod.
     */
    public boolean editable() {
        return this.editable;
    }

    /** The registered method that executes this radial when an option is selected. */
    public RadialSelectionType selectionType() {
        return this.selectionType;
    }

    public int optionCount() {
        return this.options.size();
    }

    /** The option at {@code index}, or {@code null} for an empty sector. */
    public RadialOption option(int index) {
        return index >= 0 && index < this.options.size() ? this.options.get(index) : null;
    }
}
