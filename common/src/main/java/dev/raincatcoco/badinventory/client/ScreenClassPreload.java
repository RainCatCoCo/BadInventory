package dev.raincatcoco.badinventory.client;

import java.util.Objects;

/**
 * Loads a screen class's bytecode without initializing it. This is deliberately not a screen
 * factory: {@code Class.forName(..., false, ...)} runs no static initializer, constructor or
 * {@code Screen#init}, so it cannot open a GUI or execute menu/screen setup.
 */
final class ScreenClassPreload {
    private ScreenClassPreload() {
    }

    static Class<?> load(Class<?> screenType) {
        Objects.requireNonNull(screenType, "screenType");
        try {
            return Class.forName(screenType.getName(), false, screenType.getClassLoader());
        } catch (ClassNotFoundException impossible) {
            throw new IllegalStateException("Could not load screen class " + screenType.getName(), impossible);
        }
    }
}
