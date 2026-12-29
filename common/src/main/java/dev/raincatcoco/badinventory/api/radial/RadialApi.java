package dev.raincatcoco.badinventory.api.radial;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Client-side registry for modular radials.
 *
 * <p>Call {@link #registerGroup} first, then register one or more radials into the returned
 * group. One group is one layer reachable with the up/down keys; the radials inside it are the
 * pages reachable with the left/right keys. Registration order is navigation order.</p>
 */
public final class RadialApi {
    public static final int MAX_OPTIONS = 12;

    private static final Map<ResourceLocation, RadialGroup> GROUPS = new LinkedHashMap<>();
    private static final Map<ResourceLocation, RadialBindingType> BINDING_TYPES = new LinkedHashMap<>();
    private static final Map<ResourceLocation, RadialSelectionType> SELECTION_TYPES =
            new LinkedHashMap<>();

    private RadialApi() {
    }

    /** Register a radial group before adding radials to it. */
    public static synchronized RadialGroup registerGroup(ResourceLocation id, Component title) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(title, "title");
        if (GROUPS.containsKey(id)) {
            throw new IllegalArgumentException("Radial group already registered: " + id);
        }
        RadialGroup group = new RadialGroup(id, title);
        GROUPS.put(id, group);
        return group;
    }

    /** Register a binding-interface type before a radial references it. */
    public static synchronized <T extends RadialBindingType> T registerBindingType(T type) {
        Objects.requireNonNull(type, "type");
        ResourceLocation id = Objects.requireNonNull(type.id(), "binding type id");
        if (BINDING_TYPES.containsKey(id)) {
            throw new IllegalArgumentException("Radial binding type already registered: " + id);
        }
        BINDING_TYPES.put(id, type);
        return type;
    }

    /** Immutable snapshot of all registered binding types in registration order. */
    public static synchronized List<RadialBindingType> bindingTypes() {
        return List.copyOf(BINDING_TYPES.values());
    }

    public static synchronized Optional<RadialBindingType> bindingType(ResourceLocation id) {
        return Optional.ofNullable(BINDING_TYPES.get(id));
    }

    /** Register a selected-option executor before a radial references it. */
    public static synchronized <T extends RadialSelectionType> T registerSelectionType(T type) {
        Objects.requireNonNull(type, "type");
        ResourceLocation id = Objects.requireNonNull(type.id(), "selection type id");
        if (SELECTION_TYPES.containsKey(id)) {
            throw new IllegalArgumentException("Radial selection type already registered: " + id);
        }
        SELECTION_TYPES.put(id, type);
        return type;
    }

    /** Immutable snapshot of all registered selected-option executors in registration order. */
    public static synchronized List<RadialSelectionType> selectionTypes() {
        return List.copyOf(SELECTION_TYPES.values());
    }

    public static synchronized Optional<RadialSelectionType> selectionType(ResourceLocation id) {
        return Optional.ofNullable(SELECTION_TYPES.get(id));
    }

    /** Convenience form: the group must already have been registered with {@link #registerGroup}. */
    public static Radial registerRadial(ResourceLocation groupId, ResourceLocation id,
                                        Component title, List<RadialOption> options,
                                        RadialBindingType bindingType,
                                        RadialSelectionType selectionType) {
        return registerRadial(groupId, id, title, options, bindingType, selectionType,
                RadialPresentation.SLOT, true);
    }

    /** Convenience form with an explicit selected-option executor and presentation preset. */
    public static Radial registerRadial(ResourceLocation groupId, ResourceLocation id,
                                        Component title, List<RadialOption> options,
                                        RadialBindingType bindingType,
                                        RadialSelectionType selectionType,
                                        RadialPresentation presentation) {
        return registerRadial(groupId, id, title, options, bindingType, selectionType,
                presentation, true);
    }

    /**
     * Convenience form with an explicit player-editability flag and the default {@code SLOT}
     * presentation. A non-editable radial must supply all twelve options.
     */
    public static Radial registerRadial(ResourceLocation groupId, ResourceLocation id,
                                        Component title, List<RadialOption> options,
                                        RadialBindingType bindingType,
                                        RadialSelectionType selectionType,
                                        boolean editable) {
        return registerRadial(groupId, id, title, options, bindingType, selectionType,
                RadialPresentation.SLOT, editable);
    }

    /**
     * Convenience form with an explicit presentation and player-editability flag. A radial is
     * editable by default; when {@code editable} is false the player cannot open its binding
     * interface or change its options, and the registering mod must supply all twelve options.
     */
    public static Radial registerRadial(ResourceLocation groupId, ResourceLocation id,
                                        Component title, List<RadialOption> options,
                                        RadialBindingType bindingType,
                                        RadialSelectionType selectionType,
                                        RadialPresentation presentation, boolean editable) {
        synchronized (RadialApi.class) {
            RadialGroup group = GROUPS.get(groupId);
            if (group == null) {
                throw new IllegalStateException(
                        "Radial group is not registered; call RadialApi.registerGroup first: " + groupId);
            }
            return registerRadial(group, id, title, options, bindingType, selectionType,
                    presentation, editable);
        }
    }

    /** Register a radial in a previously registered group object. */
    public static synchronized Radial registerRadial(RadialGroup group, ResourceLocation id,
                                                     Component title, List<RadialOption> options,
                                                     RadialBindingType bindingType,
                                                     RadialSelectionType selectionType) {
        return registerRadial(group, id, title, options, bindingType, selectionType,
                RadialPresentation.SLOT, true);
    }

    /** Register a radial in a registered group with an explicit visual presentation preset. */
    public static synchronized Radial registerRadial(RadialGroup group, ResourceLocation id,
                                                     Component title, List<RadialOption> options,
                                                     RadialBindingType bindingType,
                                                     RadialSelectionType selectionType,
                                                     RadialPresentation presentation) {
        return registerRadial(group, id, title, options, bindingType, selectionType,
                presentation, true);
    }

    /** Register a radial in a registered group that is (not) editable by the player. */
    public static synchronized Radial registerRadial(RadialGroup group, ResourceLocation id,
                                                     Component title, List<RadialOption> options,
                                                     RadialBindingType bindingType,
                                                     RadialSelectionType selectionType,
                                                     boolean editable) {
        return registerRadial(group, id, title, options, bindingType, selectionType,
                RadialPresentation.SLOT, editable);
    }

    /**
     * Register a radial in a registered group with an explicit presentation and editability.
     * A non-editable radial must define every one of the {@link #MAX_OPTIONS} options.
     */
    public static synchronized Radial registerRadial(RadialGroup group, ResourceLocation id,
                                                     Component title, List<RadialOption> options,
                                                     RadialBindingType bindingType,
                                                     RadialSelectionType selectionType,
                                                     RadialPresentation presentation,
                                                     boolean editable) {
        Objects.requireNonNull(group, "group");
        if (GROUPS.get(group.id()) != group || !group.isRegistered()) {
            throw new IllegalStateException(
                    "Radial group is not registered; call RadialApi.registerGroup first: " + group.id());
        }
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(options, "options");
        Objects.requireNonNull(bindingType, "bindingType");
        Objects.requireNonNull(selectionType, "selectionType");
        Objects.requireNonNull(presentation, "presentation");
        if (BINDING_TYPES.get(bindingType.id()) != bindingType) {
            throw new IllegalStateException(
                    "Radial binding type is not registered; call RadialApi.registerBindingType first: "
                            + bindingType.id());
        }
        if (SELECTION_TYPES.get(selectionType.id()) != selectionType) {
            throw new IllegalStateException(
                    "Radial selection type is not registered; call RadialApi.registerSelectionType first: "
                            + selectionType.id());
        }
        if (group.hasRadial(id)) {
            throw new IllegalArgumentException(
                    "Radial already registered in group " + group.id() + ": " + id);
        }
        if (options.isEmpty() || options.size() > MAX_OPTIONS) {
            throw new IllegalArgumentException(
                    "A radial needs 1.." + MAX_OPTIONS + " options, got " + options.size());
        }
        if (!editable && options.size() != MAX_OPTIONS) {
            throw new IllegalArgumentException(
                    "A non-editable radial must define all " + MAX_OPTIONS
                            + " options, got " + options.size());
        }
        for (RadialOption option : options) {
            Objects.requireNonNull(option, "options must not contain null");
        }
        Radial radial = new Radial(group, id, title, options, bindingType, presentation,
                selectionType, editable);
        group.addRadial(radial);
        return radial;
    }

    /** Immutable snapshot in group-registration order. */
    public static synchronized List<RadialGroup> groups() {
        return List.copyOf(GROUPS.values());
    }

    public static synchronized Optional<RadialGroup> group(ResourceLocation id) {
        return Optional.ofNullable(GROUPS.get(id));
    }

    /** Removes a group (and its radial references) from the registry. */
    public static synchronized boolean unregisterGroup(ResourceLocation id) {
        RadialGroup removed = GROUPS.remove(id);
        if (removed == null) {
            return false;
        }
        removed.markUnregistered();
        return true;
    }
}
