package net.peregrine.client.core.modules;

import net.peregrine.client.core.Hooks;
import net.peregrine.client.core.Module;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.settings.BoolSetting;
import net.peregrine.client.core.settings.SliderSetting;

public final class Fullbright extends Module {

    private final SliderSetting bright = add(
            new SliderSetting("brightness", "Brightness", 0f, 100f, 5f, 100f, "%.0f%%"));
    private final BoolSetting dark = add(
            new BoolSetting("dark", "Light up pitch-black places too", true));
    private final SliderSetting fade = add(
            new SliderSetting("fade", "Fade in speed", 5f, 100f, 5f, 100f, "%.0f%%")
                    .withText(v -> v >= 100f ? "Instant" : String.format("%.0f%%", v)));
    private float strength;

    // The render thread reads one snapshot. Negative values request the softer gamma-only mode.
    private static volatile float light;

    public Fullbright() {
        super("fullbright", "Fullbright", "Full brightness everywhere", Category.UTILITY, false);
    }

    @Override
    public String warning() {
        return "Some servers don't allow this";
    }

    @Override
    public void tick(Platform p) {
        float target = bright.value * 0.01f;
        float step = fade.value * 0.0025f;
        strength = target <= strength || fade.value >= 100f ? target : Math.min(target, strength + step);
        light = dark.value ? strength : -strength;
    }

    /** Only used by the lightmap, never written to options.txt. */
    public static float gamma(float original) {
        float level = light;
        return level >= 0f ? original : original + (1f - original) * -level;
    }

    public static float amount() {
        float level = light;
        if (level <= 0f) return 0f;
        if (Hooks.fullbrightHits < 1000) Hooks.fullbrightHits++;
        return level;
    }

    /** The 1.21 CPU lightmap stores packed pixels. Preserve alpha and lift all channels equally. */
    public static int pixel(int rgba) {
        float level = amount();
        if (level == 0f) return rgba;
        if (level == 1f) return rgba | 0x00ffffff;
        int rgb = rgba & 0xff000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int c = rgba >>> shift & 255;
            rgb |= Math.round(c + (255 - c) * level) << shift;
        }
        return rgb;
    }

    @Override
    protected void onDisable() {
        light = strength = 0f;
    }

    @Override
    public void onDisconnect() {
        onDisable();
    }

    @Override
    public void shutdown(Platform p) {
        onDisable();
    }
}
