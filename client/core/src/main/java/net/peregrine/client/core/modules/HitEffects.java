package net.peregrine.client.core.modules;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.fx.Fx;
import net.peregrine.client.core.fx.Preview;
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
    public final SliderSetting amount = add(new SliderSetting("amount", "Amount", 2f, 30f, 1f, 7f, "%.0f"));
    public final SliderSetting size = add(new SliderSetting("size", "Size", 0.5f, 2f, 0.1f, 0.8f, "%.1fx"));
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
    public void onDisconnect() {
        onDisable();
    }

    @Override
    protected void onDisable() {
        java.util.Arrays.fill(rBorn, 0);
        java.util.Arrays.fill(nText, null);
        ring = next = 0;
    }

    @Override
    public void hit(Fx.Frame f, double x, double y, double z, boolean crit) {
        int n = Math.round(amount.value * (crit ? 1.4f : 1f));
        float k = size.value * (crit ? 1.15f : 1f);
        int base = crit ? critColor.value(0) : color.value(0);
        if (style.index == 4) {
            // a quick slash of light across the target (each at its own angle), and a few sparks
            Fx.spawn(Fx.SLASH, x, y, z, 0, 0, 0, 0.16f, 1.25f * k, Fx.rgba(base, 0.88f), 0);
            n = Math.max(2, n / 3);
        }
        String tex = style.index == 1 ? Fx.STAR : style.index == 2 ? Fx.HEART : style.index == 3 ? Fx.PIXEL : Fx.SPARK;
        for (int i = 0; i < n; i++) {
            double a = Fx.rnd() * Math.PI * 2, up = Fx.rnd() * 0.9 + 0.2;
            double sp = (style.index == 2 ? 1.0 : 2.4) * (0.5 + Fx.rnd()) * k;
            int c = 0xFF000000 | (color.chroma && !crit ? color.value(Fx.rnd()) : Fx.mix(base, 0xFFFFFF, Fx.rnd() * 0.35f));
            Fx.spawn(tex, x, y, z, Math.cos(a) * sp, up * sp * (style.index == 2 ? 0.8 : 1), Math.sin(a) * sp,
                    0.28f + Fx.rnd() * 0.30f, (style.index == 2 ? 0.27f : style.index == 3 ? 0.14f : 0.21f) * k * (0.7f + Fx.rnd() * 0.6f), c,
                    style.index == 2 ? 2 : 1);
        }
        if (crit && style.index != 4) {
            rx[ring] = x;
            ry[ring] = y;
            rz[ring] = z;
            rBorn[ring] = f.time;
            rCol[ring] = base;
            rBig[ring] = k;
            ring = (ring + 1) % RINGS;
        }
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

    private static float numberScale(float t) {
        return 0.6f + 0.52f * Fx.smooth(t / 0.13f) - 0.12f * Fx.smooth((t - 0.13f) / 0.23f);
    }

    private static float numberRise(float t) {
        return 0.6f * t * (2 - t);
    }

    private static float numberOpacity(float t) {
        return 1 - Fx.smooth((t - 0.57f) / 0.43f);
    }

    @Override
    public void draw(Fx.Frame f) {
        for (int i = 0; i < RINGS; i++) {
            if (rBorn[i] == 0) {
                continue;
            }
            float t = (float) ((f.time - rBorn[i]) / 0.22);
            if (t < 0 || t >= 1) {
                rBorn[i] = 0;
                continue;
            }
            float ease = 1 - (1 - t) * (1 - t);
            Fx.sprite(Fx.RING, rx[i], ry[i], rz[i], (0.32f + 0.85f * ease) * rBig[i], 0, Fx.rgba(rCol[i], (1 - t) * 0.7f));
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
            float pop = numberScale(t);
            float a = numberOpacity(t);
            double d = Math.sqrt(f.distSq(nx[i], ny[i], nz[i]));
            float s = (float) (0.32 * pop * size.value * Math.max(1, d / 8));   // stay readable from afar
            int c = nCrit[i] ? critColor.value(0) : color.value(0);
            Fx.number(nText[i], nx[i], ny[i] + numberRise(t), nz[i], s, Fx.rgba(c, a));
        }
    }

    @Override
    public boolean hasPreview() {
        return true;
    }

    /** A target taking a hit every second: sparks, the impact ring, the number. */
    @Override
    public void preview(Draw d, Platform p, int bx, int by, int w, int h, float t) {
        int c = color.value(0), cc = critColor.value(0);
        Preview.backdrop(d, bx, by, w, h, c);
        float gy = Preview.floor(by, h), cx = bx + w / 2f, ph = h * 0.53f;
        int hit = (int) Math.floor(t);
        float k = t - hit;
        boolean crit = hit % 3 == 2;
        int base = crit ? cc : c;
        float jolt = Fx.smooth(k / 0.055f) * (1 - Fx.smooth((k - 0.055f) / 0.18f)) * ph * 0.05f;
        Preview.figure(d, p, cx + jolt, gy, ph, -20f, t);
        float hx = cx, hy = gy - ph * 0.6f, u = ph / 1.8f;
        // impact ring
        if (style.index == 4 && k < 0.16f) {
            float s = u * size.value * 1.25f;
            Preview.sprite(d, Fx.SLASH, hx, hy, s, s, -0.6f, Fx.rgba(base, (1 - k / 0.16f) * 0.88f));
        } else if (crit && k < 0.22f) {
            float q = k / 0.22f, e = 1 - (1 - q) * (1 - q);
            float s = (0.32f + 0.85f * e) * u * size.value * 1.15f;
            Preview.sprite(d, Fx.RING, hx, hy, s, s, 0, Fx.rgba(base, (1 - q) * 0.7f));
        }
        // sparks
        int n = Math.round(amount.value * (crit ? 1.4f : 1f));
        if (style.index == 4) {
            n = Math.max(2, n / 3);
        }
        String tex = style.index == 1 ? Fx.STAR : style.index == 2 ? Fx.HEART : style.index == 3 ? Fx.PIXEL : Fx.SPARK;
        if (k < 0.58f) {
            boolean hearts = style.index == 2;
            float scale = size.value * (crit ? 1.15f : 1f);
            float drag = (float) Math.exp(-(hearts ? 1.2f : 1.1f) * k);
            float travel = (1 - drag) / (hearts ? 1.2f : 1.1f);
            for (int i = 0; i < n; i++) {
                int seed = hit * 131 + i * 7;
                float age = k / (0.28f + 0.30f * Preview.r(seed));
                if (age >= 1) continue;
                float angle = Preview.r(seed + 1) * 6.283f;
                float speed = (hearts ? 1f : 2.4f) * (0.5f + Preview.r(seed + 2)) * scale;
                float vx = (float) Math.cos(angle) * speed;
                float vy = (0.2f + Preview.r(seed + 3) * 0.9f) * speed * (hearts ? 0.8f : 1f);
                float gravity = hearts ? -0.6f : 9f;
                float px = hx + vx * travel * u;
                float py = Math.min(gy, hy - k * (vy - 0.5f * gravity * k) * u);
                float diameter = hearts ? 0.27f : style.index == 3 ? 0.14f : 0.21f;
                float s = diameter * scale * u * (0.7f + 0.6f * Preview.r(seed + 4)) * (1 - 0.4f * Fx.smooth(age));
                float rot = hearts ? 0.18f * (float) Math.sin(k * 6 + angle) : angle + Math.copySign(2.4f * age, vx);
                float length = s;
                int tint = Fx.mix(base, 0xFFFFFF, Preview.r(seed + 5) * 0.35f);
                if (tex.equals(Fx.SPARK)) {
                    rot = (float) Math.atan2(gravity * k - vy, vx * drag);
                    length *= 1 + Math.min(2f, 0.6f * speed * drag);
                    tint = Fx.mix(0xFFFFFF, tint, Math.min(1, age * 3.5f));
                }
                Preview.sprite(d, tex, px, py, length, s, rot, Fx.rgba(tint, Fx.particleOpacity(age)));
            }
        }
        // the number
        if (numbers.value && k < 0.9f) {
            String s = crit ? "3.5!" : "2.5";
            float age = k / 0.9f;
            float a = numberOpacity(age);
            float sz = u * Math.min(0.58f, 0.42f * size.value) * numberScale(age);
            float y = Math.max(by + sz * 0.55f, gy - ph - u * (0.22f + numberRise(age) * 0.75f));
            float step = sz * 0.56f, total = 0;
            for (int i = 0; i < s.length(); i++) {
                total += s.charAt(i) == '.' || s.charAt(i) == '!' ? step * 0.5f : step;
            }
            float off = cx - total / 2;
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                int cell = ch >= '0' && ch <= '9' ? ch - '0' : ch == '.' ? 10 : 11;
                float st = ch == '.' || ch == '!' ? step * 0.5f : step;
                Preview.cell(d, Fx.DIGITS_SHADE, off + st / 2, y, sz * 1.08f, sz * 1.08f, cell / 12f, (cell + 1) / 12f, Fx.rgba(0x000000, a * 0.7f));
                Preview.cell(d, Fx.DIGITS, off + st / 2, y, sz, sz, cell / 12f, (cell + 1) / 12f, Fx.rgba(base, a));
                off += st;
            }
        }
    }
}
