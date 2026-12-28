package dev.raincatcoco.badinventory.client.radial;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Resource-pack-editable wheel presentation. A layer keeps its base colour and opacity separate
 * from its optional outline so the JSON stays self-describing.
 */
public record RadialStyle(Layer wheel, Layer selection, Pattern pattern) {
    public static final RadialStyle DEFAULT = new RadialStyle(
            new Layer(0x000000, 0.4f, false, 1.0f, 0xFFFFFFFF),
            new Layer(0xFFFFFF, 85.0f / 255.0f, false, 1.0f, 0xFFFFFFFF),
            new Pattern(false, RadialStyleLoader.DEFAULT_PATTERN, 1.0f));

    /** Base fill: 24-bit RGB is combined with {@code opacity}; outline colour keeps its ARGB alpha. */
    public record Layer(int rgb, float opacity, boolean outline, float outlineWidth, int outlineColor) {
        public Layer {
            rgb &= 0xFFFFFF;
            opacity = Mth.clamp(opacity, 0.0f, 1.0f);
            outlineWidth = Mth.clamp(outlineWidth, 0.0f, 16.0f);
        }

        /** Fill colour with its opacity applied as alpha. */
        public int fillArgb() {
            return (Math.round(this.opacity * 255.0f) << 24) | this.rgb;
        }

        /** Outline colour faded by an animation, keeping the configured outline alpha too. */
        public int outlineArgb(float fade) {
            float alpha = ((this.outlineColor >>> 24) / 255.0f) * Mth.clamp(fade, 0.0f, 1.0f);
            return (Math.round(alpha * 255.0f) << 24) | (this.outlineColor & 0xFFFFFF);
        }
    }

    /** Decorative texture is sampled as one full image mapped onto the wheel's outer square. */
    public record Pattern(boolean enabled, ResourceLocation texture, float opacity) {
        public Pattern {
            opacity = Mth.clamp(opacity, 0.0f, 1.0f);
        }
    }
}
