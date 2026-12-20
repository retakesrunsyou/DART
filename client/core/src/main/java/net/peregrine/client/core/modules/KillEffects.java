package net.peregrine.client.core.modules;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.fx.Fx;
import net.peregrine.client.core.fx.Preview;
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
    public void onDisconnect() {
        onDisable();
    }

    @Override
    protected void onDisable() {
        java.util.Arrays.fill(born, 0);
        next = 0;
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
                for (int k = 0; k < 12; k++) {
                    double a = Math.PI * 2 * k / 12;
                    Fx.spawn(Fx.STAR, px + Math.cos(a) * 0.5, py + Fx.rnd() * height, pz + Math.sin(a) * 0.5,
                            -Math.sin(a) * 0.9, 0.8 + Fx.rnd() * 0.8, Math.cos(a) * 0.9, 1.4f + Fx.rnd() * 0.6f, 0.12f + Fx.rnd() * 0.08f,
                            0xFF000000 | Fx.mix(c, 0xFFFFFF, 0.3f), 3);
                }
                break;
            case 3:
                for (int k = 0; k < 34; k++) {
                    double a = Fx.rnd() * Math.PI * 2, e = Math.asin(Fx.rnd() * 2 - 1), sp = 3 + Fx.rnd() * 3;
                    int cc = color.chroma ? color.value(Fx.rnd()) : Fx.mix(c, Fx.rnd() < 0.5f ? 0xFFFFFF : 0xFFD27A, Fx.rnd() * 0.5f);
                    Fx.spawn(Fx.SPARK, px, mid + 0.6, pz, Math.cos(a) * Math.cos(e) * sp, Math.sin(e) * sp + 1.5, Math.sin(a) * Math.cos(e) * sp,
                            0.9f + Fx.rnd() * 0.6f, 0.16f + Fx.rnd() * 0.1f, 0xFF000000 | cc, 1);
                }
                break;
            case 2:
                for (int k = 0; k < 12; k++) {
                    double a = Fx.rnd() * Math.PI * 2, sp = 1.5 + Fx.rnd() * 2;
                    Fx.spawn(Fx.SPARK, px, py + 0.1, pz, Math.cos(a) * sp, 1 + Fx.rnd() * 2, Math.sin(a) * sp, 0.6f + Fx.rnd() * 0.4f,
                            0.12f, 0xFF000000 | Fx.mix(c, 0xFFFFFF, 0.5f), 1);
                }
                break;
            default:
                for (int k = 0; k < 12; k++) {
                    double a = Math.PI * 2 * k / 12 + Fx.rnd() * 0.16, sp = 1.8 + Fx.rnd() * 1.2;
                    Fx.spawn(Fx.SPARK, px, py + 0.15, pz, Math.cos(a) * sp, 0.5 + Fx.rnd() * 0.4,
                            Math.sin(a) * sp, 0.3f + Fx.rnd() * 0.25f, 0.13f, Fx.rgba(c, 0.75f), 1);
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
            if (age < 0 || age >= 2.2) {
                born[i] = 0;
                continue;
            }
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
                    Fx.sprite(Fx.GLOW, x[i], rise, z[i], 0.9f, 0, Fx.rgba(c, a * 0.7f));
                    Fx.band(Fx.BEAM, x[i], y[i], rise, z[i], 0.32f + t * 0.25f, 14, (float) age, Fx.rgba(c, a * 0.3f), Fx.rgba(c, 0));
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
                    Fx.groundRing(x[i], y[i] + 0.03, z[i], 0.85f + t * 1.4f, 0.14f + 0.16f * t,
                            0.11f * a + 0.028f, c, a * 0.72f);
                    break;
                }
                case 3: {   // firework: the burst is all particles; a flash here
                    float t = (float) (age / 0.35);
                    if (t >= 1) {
                        born[i] = 0;
                        break;
                    }
                    Fx.sprite(Fx.GLOW, x[i], y[i] + h[i] * 0.5 + 0.6, z[i], 1.5f, 0, Fx.rgba(c, (1 - t) * 0.55f));
                    break;
                }
                default: {  // shockwave: a tight ring racing out over the ground
                    float t = (float) (age / 0.68);
                    if (t >= 1) {
                        born[i] = 0;
                        break;
                    }
                    float ease = 1 - (1 - t) * (1 - t);
                    float a = (1 - t);
                    Fx.groundRing(x[i], y[i] + 0.03, z[i], 0.4f + ease * 2.9f, 0.12f + 0.30f * ease,
                            0.27f * a + 0.04f, c, a * a * 0.92f);
                    break;
                }
            }
        }
    }

    private final double[] bx = new double[16], by = new double[16], bz = new double[16];
    private final float[] bw = new float[16];
    private final int[] bc = new int[16];

    private void bolt(int seed, double px, double py, double pz, int argb) {
        int n = 11;
        double top = py + 13;
        for (int k = 0; k < n; k++) {
            double t = k / (double) (n - 1);
            double j = k == 0 || k == n - 1 ? 0 : 0.9;
            bx[k] = px + (Fx.rand(seed * 97 + k) - 0.5) * j * (1 - t * 0.5);
            by[k] = top + (py - top) * t;
            bz[k] = pz + (Fx.rand(seed * 131 + k) - 0.5) * j * (1 - t * 0.5);
            bw[k] = (float) (0.14 + 0.10 * t);
            bc[k] = argb;
        }
        Fx.ribbon(Fx.TRAIL, bx, by, bz, bw, bc, n);
    }

    @Override
    public boolean hasPreview() {
        return true;
    }

    /** A kill every two and a half seconds. */
    @Override
    public void preview(Draw d, Platform p, int bx, int by, int w, int h, float t) {
        int c = color.value(0);
        Preview.backdrop(d, bx, by, w, h, c);
        float gy = Preview.floor(by, h), cx = bx + w / 2f, ph = h * 0.6f, u = ph / 1.8f;
        float cyc = 2.5f, k = t % cyc;
        int round = (int) (t / cyc);
        if (k < 0.5f) {   // the target, then gone
            Preview.figure(d, p, cx, gy, ph, 200f, t);
        }
        float e = k - 0.5f;
        if (e < 0) {
            return;
        }
        switch (style.index) {
            case 1: {
                float q = e / 1.8f;
                if (q < 1) {
                    float a = Math.min(1, q * 6) * (1 - q);
                    float ry = gy - ph * 0.6f - q * q * h * 0.6f;
                    Preview.sprite(d, Fx.GLOW, cx, ry, 0.9f * u, 0.9f * u, 0, Fx.rgba(c, a * 0.7f));
                    for (int i = 0; i < 6; i++) {
                        double an = Math.PI * 2 * i / 6 + e * 4;
                        Preview.sprite(d, Fx.STAR, cx + (float) Math.cos(an) * 0.5f * u, gy - Preview.r(i + round) * ph - e * u * 1.2f,
                                0.2f * u, 0.2f * u, e, Fx.rgba(Fx.mix(c, 0xFFFFFF, 0.3f), a));
                    }
                }
                break;
            }
            case 2: {
                float q = e / 0.8f;
                if (q < 1) {
                    float a = q < 0.15f ? 1 : (1 - q) / 0.85f;
                    float fl = (int) (e * 30) % 3 == 0 ? 0.5f : 1f;
                    float lx = cx, ly = by;
                    for (int s = 1; s <= 8; s++) {
                        float nx = cx + (s == 8 ? 0 : (Preview.r(round * 13 + s) - 0.5f) * u * 0.9f), ny = by + (gy - by) * s / 8f;
                        float dx = nx - lx, dy = ny - ly;
                        Preview.sprite(d, Fx.TRAIL, (lx + nx) / 2, (ly + ny) / 2, (float) Math.sqrt(dx * dx + dy * dy) + 1, (0.14f + s * 0.0125f) * u,
                                (float) Math.atan2(dy, dx), Fx.rgba(Fx.mix(c, 0xFFFFFF, 0.5f), a * fl));
                        lx = nx;
                        ly = ny;
                    }
                    float radius = 0.85f + q * 1.4f;
                    Preview.raisedRing(d, cx, gy, Math.min(w * 0.46f, radius * u), (0.11f * a + 0.028f) / radius, c, a * 0.72f);
                }
                break;
            }
            case 3: {
                float q = e / 1.2f;
                if (q < 1) {
                    for (int i = 0; i < 24; i++) {
                        double an = Preview.r(round * 7 + i) * Math.PI * 2;
                        float sp = (3 + Preview.r(i) * 3) * u * 0.5f;
                        float px = cx + (float) Math.cos(an) * sp * e, py = gy - ph * 0.5f - u * 0.6f - (float) Math.sin(an) * sp * e + 4.5f * e * e * u;
                        int col = color.chroma ? color.value(Preview.r(i)) : Fx.mix(c, Preview.r(i + 9) < 0.5f ? 0xFFFFFF : 0xFFD27A, Preview.r(i + 4) * 0.5f);
                        Preview.sprite(d, Fx.SPARK, px, py, 0.32f * u, 0.16f * u, (float) an, Fx.rgba(col, 1 - q));
                    }
                    if (e < 0.35f) {
                        Preview.sprite(d, Fx.GLOW, cx, gy - ph * 0.5f - u * 0.6f, 1.5f * u, 1.5f * u, 0, Fx.rgba(c, (1 - e / 0.35f) * 0.55f));
                    }
                }
                break;
            }
            default: {
                float q = e / 0.68f;
                if (q < 1) {
                    float a = 1 - q, ease = 1 - a * a;
                    float radius = 0.4f + ease * 2.9f;
                    Preview.raisedRing(d, cx, gy, Math.min(w * 0.46f, radius * u), (0.27f * a + 0.04f) / radius, c, a * a * 0.92f);
                    for (int i = 0; i < 8; i++) {
                        double angle = Math.PI * i / 4;
                        float r = ease * 1.45f * u;
                        Preview.sprite(d, Fx.SPARK, cx + (float) Math.cos(angle) * r,
                                gy + (float) Math.sin(angle) * r * 0.3f - (float) Math.sin(q * Math.PI) * 0.35f * u,
                                0.20f * u, 0.08f * u, (float) angle, Fx.rgba(c, a * 0.7f));
                    }
                }
                break;
            }
        }
    }
}
