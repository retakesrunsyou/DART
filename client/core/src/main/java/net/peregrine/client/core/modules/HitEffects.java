package net.peregrine.client.core.modules;

import net.peregrine.client.core.fx.Fx;
import net.peregrine.client.core.fx.FxModule;
import net.peregrine.client.core.settings.BoolSetting;
import net.peregrine.client.core.settings.ChoiceSetting;
import net.peregrine.client.core.settings.ColorSetting;
import net.peregrine.client.core.settings.SliderSetting;

/** A burst of light where your hits land, bigger on critical hits, and the damage floating up. */
public final class HitEffects extends FxModule {

    public final ChoiceSetting style = add(new ChoiceSetting("style", "Style", 0, "Sparks", "Stars", "Hearts", "Pixels", "Slash"));
    public final ColorSetting color = add(new ColorSetting("color", "Color", 0xFFFFD27A, false));
    public final ColorSetting critColor = add(new ColorSetting("crit_color", "Critical hit color", 0xFFFF5A5A, false));
    public final SliderSetting amount = add(new SliderSetting("amount", "Amount", 2f, 30f, 1f, 10f, "%.0f"));
    public final SliderSetting size = add(new SliderSetting("size", "Size", 0.5f, 2f, 0.1f, 1f, "%.1fx"));
    public final BoolSetting numbers = add(new BoolSetting("numbers", "Damage numbers", true));

    private static final int MAX = 16;
    private final double[] nx = new double[MAX], ny = new double[MAX], nz = new double[MAX], nBorn = new double[MAX];
    private final String[] nText = new String[MAX];
    private final boolean[] nCrit = new boolean[MAX];
    private int next;
    private static final int RINGS = 8;
    private final double[] rx = new double[RINGS], ry = new double[RINGS], rz = new double[RINGS], rBorn = new double[RINGS];
    private final int[] rCol = new int[RINGS];
    private final float[] rBig = new float[RINGS];
    private int ring;

    public HitEffects() {
        super("hit_effects", "Hit effects", "Sparks where your hits land, plus damage numbers");
    }

    @Override
    public void hit(Fx.Frame f, double x, double y, double z, boolean crit) {
        int n = Math.round(amount.value * (crit ? 1.8f : 1f));
        float k = size.value * (crit ? 1.3f : 1f);
        int base = crit ? critColor.value(0) : color.value(0);
        if (style.index == 4) {
            // a quick slash of light across the target (each at its own angle), and a few sparks
            Fx.spawn(Fx.SLASH, x, y, z, 0, 0, 0, 0.22f, 1.6f * k, 0xFF000000 | base, 0);
            Fx.spawn(Fx.GLOW, x, y, z, 0, 0, 0, 0.18f, 0.9f * k, 0xFF000000 | base, 0);
            n = Math.max(2, n / 3);
        }
        String tex = style.index == 1 ? Fx.STAR : style.index == 2 ? Fx.HEART : style.index == 3 ? Fx.PIXEL : Fx.SPARK;
        for (int i = 0; i < n; i++) {
            double a = Fx.rnd() * Math.PI * 2, up = Fx.rnd() * 0.9 + 0.2;
            double sp = (style.index == 2 ? 1.0 : 2.4) * (0.5 + Fx.rnd()) * k;
            int c = 0xFF000000 | (color.chroma && !crit ? color.value(Fx.rnd()) : Fx.mix(base, 0xFFFFFF, Fx.rnd() * 0.35f));
            Fx.spawn(tex, x, y, z, Math.cos(a) * sp, up * sp * (style.index == 2 ? 0.8 : 1), Math.sin(a) * sp,
                    0.4f + Fx.rnd() * 0.35f, (style.index == 2 ? 0.3f : style.index == 3 ? 0.16f : 0.26f) * k * (0.7f + Fx.rnd() * 0.6f), c,
                    style.index == 2 ? 2 : 1);
        }
        // an impact ring bursting out from the hit, facing you
        rx[ring] = x;
        ry[ring] = y;
        rz[ring] = z;
        rBorn[ring] = f.time;
        rCol[ring] = base;
        rBig[ring] = k;
        ring = (ring + 1) % RINGS;
        // a soft flash at the centre
        Fx.spawn(Fx.GLOW, x, y, z, 0, 0, 0, 0.2f, 1.1f * k, Fx.rgba(base, 0.9f), 0);
    }

    @Override
    public void damage(Fx.Frame f, double x, double y, double z, float amt, boolean crit) {
        if (!numbers.value || amt <= 0) {
            return;
        }
        // in hearts, like the health bar: 1 heart = 2 health
        float hearts = amt / 2f;
        String s = hearts >= 10 || Math.abs(hearts - Math.round(hearts)) < 0.05f ? Integer.toString(Math.round(hearts))
                : String.format(java.util.Locale.ROOT, "%.1f", hearts);
        nx[next] = x + (Fx.rnd() - 0.5) * 0.4;
        ny[next] = y;
        nz[next] = z + (Fx.rnd() - 0.5) * 0.4;
        nBorn[next] = f.time;
        nText[next] = crit ? s + "!" : s;
        nCrit[next] = crit;
        next = (next + 1) % MAX;
    }

    @Override
    public void draw(Fx.Frame f) {
        for (int i = 0; i < RINGS; i++) {
            if (rBorn[i] == 0) {
                continue;
            }
            float t = (float) ((f.time - rBorn[i]) / 0.28);
            if (t < 0 || t >= 1) {
                rBorn[i] = 0;
                continue;
            }
            float ease = 1 - (1 - t) * (1 - t);
            Fx.sprite(Fx.RING, rx[i], ry[i], rz[i], (0.35f + 1.3f * ease) * rBig[i], 0, Fx.rgba(rCol[i], (1 - t) * 0.9f));
        }
        if (!numbers.value) {
            return;
        }
        for (int i = 0; i < MAX; i++) {
            if (nText[i] == null) {
                continue;
            }
            float t = (float) ((f.time - nBorn[i]) / 0.9);
            if (t < 0 || t >= 1) {
                nText[i] = null;
                continue;
            }
            // pop in, drift up, fade out
            float pop = t < 0.12f ? 0.6f + t / 0.12f * 0.55f : 1.15f - Math.min(0.15f, (t - 0.12f) * 0.6f);
            float a = t < 0.6f ? 1 : 1 - (t - 0.6f) / 0.4f;
            double d = Math.sqrt(f.distSq(nx[i], ny[i], nz[i]));
            float s = (float) (0.32 * pop * size.value * Math.max(1, d / 8));   // stay readable from afar
            int c = nCrit[i] ? critColor.value(0) : color.value(0);
            Fx.number(nText[i], nx[i], ny[i] + t * 0.6, nz[i], s, Fx.rgba(c, a));
        }
    }
}
