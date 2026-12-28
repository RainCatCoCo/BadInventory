package dev.raincatcoco.badinventory.core;

/** Implemented by the server player so bindings can live on the entity and be saved with it. */
public interface BindingsHolder {
    PlayerBindings badinventory$bindings();
}
