package dev.raincatcoco.badinventory.api.radial;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * A registered group of pages. Register the group with {@link RadialApi#registerGroup} before
 * registering any radial in it.
 */
public final class RadialGroup {
    private final ResourceLocation id;
    private final Component title;
    private final List<Radial> radials = new ArrayList<>();
    private boolean registered = true;

    RadialGroup(ResourceLocation id, Component title) {
        this.id = id;
        this.title = title;
    }

    public ResourceLocation id() {
        return this.id;
    }

    public Component title() {
        return this.title;
    }

    public boolean isRegistered() {
        return this.registered;
    }

    /** Immutable snapshot in registration order. */
    public List<Radial> radials() {
        return List.copyOf(this.radials);
    }

    /**
     * Register another radial page in this already-registered group. IDs are unique inside the
     * group; a radial holds between one and twelve options in clockwise order. The radial also
     * needs a registered selection type and keeps the default {@code SLOT} presentation.
     */
    public Radial registerRadial(ResourceLocation id, Component title, List<RadialOption> options,
                                 RadialBindingType bindingType, RadialSelectionType selectionType) {
        return registerRadial(id, title, options, bindingType, selectionType,
                RadialPresentation.SLOT);
    }

    /** Register a radial that explicitly selects its selected-option executor and presentation. */
    public Radial registerRadial(ResourceLocation id, Component title, List<RadialOption> options,
                                 RadialBindingType bindingType, RadialSelectionType selectionType,
                                 RadialPresentation presentation) {
        return RadialApi.registerRadial(this, id, title, options, bindingType, selectionType,
                presentation);
    }

    void addRadial(Radial radial) {
        this.radials.add(radial);
    }

    void markUnregistered() {
        this.registered = false;
    }

    boolean hasRadial(ResourceLocation id) {
        return this.radials.stream().anyMatch(radial -> radial.id().equals(id));
    }
}
