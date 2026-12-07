package net.peregrine.client.core.modules;

import net.peregrine.client.core.fx.Fx;
import net.peregrine.client.core.fx.FxModule;
import net.peregrine.client.core.settings.ChoiceSetting;
import net.peregrine.client.core.settings.ColorSetting;

/** Something big when you get a kill: a shockwave, a soul rising, a bolt of light or a burst. */
public final class KillEffects extends FxModule {

    public final ChoiceSetting style = add(new ChoiceSetting("style", "Style", 0, "Shockwave", "Soul", "Lightning", "Firework"));
    public final ColorSetting color = add(new ColorSetting("color", "Color", 0xFF8FD8FF, false));

    private static final int MAX = 8;
    private final double[] x = new double[MAX], y = new double[MAX], z = new double[MAX], born = new double[MAX];
    private final float[] h = new float[MAX];
    private final int[] kind = new int[MAX];
    private int next;

    public KillEffects() {
        super("kill_effects", "Kill effects", "A shockwave, soul, bolt or firework when you get a kill");
    }

    @Override
    public void kill(Fx.Frame f, double px, double py, double pz, float width, float height) {
        int i = next;
        next = (next + 1) % MAX;
        x[i] = px;
        y[i] = py;
        z[i] = pz;
        h[i] = Math.max(0.5f, height);
        born[i] = f.time;
        kind[i] = style.index;
        int c = color.value(0);
        double mid = py + height * 0.5;
        switch (style.index) {
            case 1:
                for (int k = 0; k < 24; k++) {
                    double a = Math.PI * 2 * k / 24;
                    Fx.spawn(Fx.STAR, px + Math.cos(a) * 0.5, py + Fx.rnd() * height, pz + Math.sin(a) * 0.5,
                            -Math.sin(a) * 0.9, 0.8 + Fx.rnd() * 0.8, Math.cos(a) * 0.9, 1.4f + Fx.rnd() * 0.6f, 0.12f + Fx.rnd() * 0.08f,
                            0xFF000000 | Fx.mix(c, 0xFFFFFF, 0.3f), 3);
                }
                break;
            case 3:
                for (int k = 0; k < 60; k++) {
                    double a = Fx.rnd() * Math.PI * 2, e = Math.asin(Fx.rnd() * 2 - 1), sp = 3 + Fx.rnd() * 3;
                    int cc = color.chroma ? color.value(Fx.rnd()) : Fx.mix(c, Fx.rnd() < 0.5f ? 0xFFFFFF : 0xFFD27A, Fx.rnd() * 0.5f);
                    Fx.spawn(Fx.SPARK, px, mid + 0.6, pz, Math.cos(a) * Math.cos(e) * sp, Math.sin(e) * sp + 1.5, Math.sin(a) * Math.cos(e) * sp,
                            0.9f + Fx.rnd() * 0.6f, 0.16f + Fx.rnd() * 0.1f, 0xFF000000 | cc, 1);
                }
                break;
            case 2:
                for (int k = 0; k < 20; k++) {
                    double a = Fx.rnd() * Math.PI * 2, sp = 1.5 + Fx.rnd() * 2;
                    Fx.spawn(Fx.SPARK, px, py + 0.1, pz, Math.cos(a) * sp, 1 + Fx.rnd() * 2, Math.sin(a) * sp, 0.6f + Fx.rnd() * 0.4f,
                            0.12f, 0xFF000000 | Fx.mix(c, 0xFFFFFF, 0.5f), 1);
                }
                break;
            default:
                for (int k = 0; k < 30; k++) {
                    double a = Math.PI * 2 * k / 30, sp = 3.5;
                    Fx.spawn(Fx.GLOW, px, py + 0.15, pz, Math.cos(a) * sp, 0.2, Math.sin(a) * sp, 0.6f, 0.25f, Fx.rgba(c, 0.8f), 0);
                }
                break;
        }
    }

    @Override
    public void draw(Fx.Frame f) {
        for (int i = 0; i < MAX; i++) {
            if (born[i] == 0) {
                continue;
            }
            double age = f.time - born[i];
            int c = color.value(i * 0.2);
            switch (kind[i]) {
                case 1: {   // soul: a glowing figure of light rising and fading
                    float t = (float) (age / 2.2);
                    if (t >= 1) {
                        born[i] = 0;
                        break;
                    }
                    float a = Math.min(1, t * 6) * (1 - t);
                    double rise = y[i] + h[i] * 0.6 + t * t * 4;
                    Fx.sprite(Fx.GLOW, x[i], rise, z[i], 1.4f, 0, Fx.rgba(c, a * 0.8f));
                    Fx.sprite(Fx.GLOW, x[i], rise, z[i], 0.6f, 0, Fx.rgba(0xFFFFFF, a * 0.9f));
                    Fx.band(Fx.BEAM, x[i], y[i], rise, z[i], 0.35f + t * 0.3f, 24, (float) age, Fx.rgba(c, a * 0.5f), Fx.rgba(c, 0));
                    break;
                }
                case 2: {   // lightning: a jagged bolt from the sky, a flash, a scorch ring
                    float t = (float) (age / 0.8);
                    if (t >= 1) {
                        born[i] = 0;
                        break;
                    }
                    float a = t < 0.15f ? 1 : (1 - t) / 0.85f;
                    float flicker = (int) (age * 30) % 3 == 0 ? 0.5f : 1f;
                    bolt(i, x[i], y[i], z[i], Fx.rgba(Fx.mix(c, 0xFFFFFF, 0.5f), a * flicker));
                    Fx.sprite(Fx.GLOW, x[i], y[i] + 0.5, z[i], 3f * a, 0, Fx.rgba(c, a * 0.8f));
                    Fx.flat(Fx.SHOCK, x[i], y[i] + 0.03, z[i], 1.5f + t * 1.5f, 0, Fx.rgba(c, a));
                    break;
                }
                case 3: {   // firework: the burst is all particles; a flash here
                    float t = (float) (age / 0.35);
                    if (t >= 1) {
                        born[i] = 0;
                        break;
                    }
                    Fx.sprite(Fx.GLOW, x[i], y[i] + h[i] * 0.5 + 0.6, z[i], 3f, 0, Fx.rgba(c, (1 - t)));
                    break;
                }
                default: {  // shockwave: a ring racing out over the ground and a column of light
                    float t = (float) (age / 1.0);
                    if (t >= 1) {
                        born[i] = 0;
                        break;
                    }
                    float ease = 1 - (1 - t) * (1 - t);
                    float a = (1 - t);
                    Fx.flat(Fx.SHOCK, x[i], y[i] + 0.03, z[i], 0.5f + ease * 4.5f, (float) age, Fx.rgba(c, a));
                    Fx.flat(Fx.RING, x[i], y[i] + 0.04, z[i], 0.3f + ease * 3f, -(float) age, Fx.rgba(0xFFFFFF, a * 0.6f));
                    float col = t < 0.5f ? 1 : (1 - t) * 2;
                    Fx.band(Fx.BEAM, x[i], y[i], y[i] + 6 * (0.3 + ease), z[i], 0.45f * (1 - t * 0.5f), 24, 0, Fx.rgba(c, col), Fx.rgba(c, 0));
                    break;
                }
            }
        }
    }

    private final double[] bx = new double[16], by = new double[16], bz = new double[16];
    private final float[] bw = new float[16];
    private final int[] bc = new int[16];

    private void bolt(int seed, double px, double py, double pz, int argb) {
        int n = 14;
        double top = py + 18;
        for (int k = 0; k < n; k++) {
            double t = k / (double) (n - 1);
            double j = k == 0 || k == n - 1 ? 0 : 0.9;
            bx[k] = px + (Fx.rand(seed * 97 + k) - 0.5) * j * (1 - t * 0.5);
            by[k] = top + (py - top) * t;
            bz[k] = pz + (Fx.rand(seed * 131 + k) - 0.5) * j * (1 - t * 0.5);
            bw[k] = 0.35f;
            bc[k] = argb;
        }
        Fx.ribbon(Fx.TRAIL, bx, by, bz, bw, bc, n);
        for (int k = 0; k < n; k++) {
            bw[k] = 1.4f;
            bc[k] = Fx.alpha(argb, 0.35f);
        }
        Fx.ribbon(Fx.GLOW, bx, by, bz, bw, bc, n);
    }
}
