package dev.raincatcoco.badinventory.platform;

/** Set once by the loader entry point during initialization. */
public final class PlatformHolder {
    private static Platform platform;

    private PlatformHolder() {
    }

    public static void install(Platform value) {
        platform = value;
    }

    public static Platform get() {
        if (platform == null) {
            throw new IllegalStateException("Bad Inventory platform not initialized");
        }
        return platform;
    }
}
