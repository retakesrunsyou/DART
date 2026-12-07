package net.peregrine.client.core.modules;

import net.peregrine.client.core.fx.Fx;
import net.peregrine.client.core.fx.FxModule;
import net.peregrine.client.core.settings.ChoiceSetting;
import net.peregrine.client.core.settings.ColorSetting;
import net.peregrine.client.core.settings.SliderSetting;

/**
 * A glowing trail behind you as you move: a ribbon that fades out, with sparkles or embers
 * if you like. Kept to the last couple of seconds of points, so it costs a few dozen quads.
 */
public final class Trail extends FxModule {

    public final ChoiceSetting style = add(new ChoiceSetting("style", "Style", 0, "Ribbon", "Sparkles", "Ribbon and sparkles", "Embers"));
    public final ColorSetting color = add(new ColorSetting("color", "Color", 0xFF66D9FF, false));
    public final SliderSetting length = add(new SliderSetting("length", "Length", 0.3f, 3f, 0.1f, 1.2f, "%.1f s"));
    public final SliderSetting width = add(new SliderSetting("width", "Width", 0.1f, 1f, 0.05f, 0.35f, "%.2f"));
    public final ChoiceSetting height = add(new ChoiceSetting("height", "Height", 1, "Feet", "Waist", "Chest"));

    private static final int MAX = 128;
    private final double[] px = new double[MAX], py = new double[MAX], pz = new double[MAX];
    private final double[] at = new double[MAX];
    private int head, size;
    private final double[] bx = new double[MAX], by = new double[MAX], bz = new double[MAX];
    private final float[] bw = new float[MAX];
    private final int[] bc = new int[MAX];
    private final float[] gw = new float[MAX];
    private final int[] gc = new int[MAX];
    private double sparkDue;

    public Trail() {
        super("trail", "Trail", "A glowing trail behind you as you move");
    }

    @Override
    public void draw(Fx.Frame f) {
        if (!f.alive) {
            size = 0;
            return;
        }
        double lift = height.index == 0 ? 0.08 : height.index == 1 ? f.height * 0.5 : f.height * 0.72;
        double x = f.x, y = f.y + lift, z = f.z;
        // a new point when you've moved a little (and at least every 50 ms while moving)
        int last = (head - 1 + MAX) % MAX;
        double moved = size == 0 ? 1 : sq(x - px[last]) + sq(y - py[last]) + sq(z - pz[last]);
        if (moved > 0.0025) {
            px[head] = x;
            py[head] = y;
            pz[head] = z;
            at[head] = f.time;
            head = (head + 1) % MAX;
            size = Math.min(MAX, size + 1);
        }
        float keep = length.value;
        // newest first: the ribbon starts at you
        int n = 0;
        bx[n] = x;
        by[n] = y;
        bz[n] = z;
        bw[n] = width.value;
        bc[n] = color.value(0);
        n++;
        for (int k = 1; k <= size && n < MAX; k++) {
            int i = (head - k + MAX) % MAX;
            double age = f.time - at[i];
            if (age > keep || age < 0) {
                size = k - 1;
                break;
            }
            float t = (float) (age / keep);
            bx[n] = px[i];
            by[n] = py[i];
            bz[n] = pz[i];
            bw[n] = width.value * (1 - t * 0.85f);
            float a = (1 - t) * (1 - t);
            // in first person, fade the bit right under the camera so it never covers your view
            if (f.firstPerson) {
                double d = Math.sqrt(f.distSq(px[i], py[i], pz[i]));
                a *= (float) Math.max(0, Math.min(1, (d - 0.8) / 1.5));
            }
            bc[n] = Fx.rgba(color.value(t * 0.5), a * 0.9f);
            n++;
        }
        if (f.firstPerson) {
            bc[0] = Fx.alpha(bc[0], 0);
        }
        boolean ribbon = style.index == 0 || style.index == 2;
        if (ribbon && n >= 3) {
            Fx.ribbon(Fx.TRAIL, bx, by, bz, bw, bc, n);
            // a soft, wider glow under the bright core
            for (int i = 0; i < n; i++) {
                gw[i] = bw[i] * 2.6f;
                gc[i] = Fx.alpha(bc[i], 0.3f);
            }
            Fx.ribbon(Fx.GLOW, bx, by, bz, gw, gc, n);
        }
        // moving: walking, or up in the air (standing still, gravity alone keeps a small downward speed)
        boolean moving = sq(f.vx) + sq(f.vz) > 0.0009 || (!f.onGround && Math.abs(f.vy) > 0.1);
        if ((style.index >= 1) && moving && f.time >= sparkDue) {
            sparkDue = f.time + (style.index == 3 ? 0.03 : 0.025);
            float r = width.value * 0.6f;
            int c = color.value(Fx.rnd());
            if (style.index == 3) {
                Fx.spawn(Fx.GLOW, x + (Fx.rnd() - 0.5) * r, y + (Fx.rnd() - 0.5) * r, z + (Fx.rnd() - 0.5) * r,
                        (Fx.rnd() - 0.5) * 0.3, 0.4 + Fx.rnd() * 0.4, (Fx.rnd() - 0.5) * 0.3, keep * 0.9f, 0.16f + Fx.rnd() * 0.12f,
                        0xFF000000 | Fx.mix(c, 0xFF7A2A, 0.5f), 2);
            } else {
                Fx.spawn(Fx.STAR, x + (Fx.rnd() - 0.5) * r, y + (Fx.rnd() - 0.5) * r, z + (Fx.rnd() - 0.5) * r,
                        (Fx.rnd() - 0.5) * 0.2, (Fx.rnd() - 0.2) * 0.2, (Fx.rnd() - 0.5) * 0.2, keep * 0.8f, 0.2f + Fx.rnd() * 0.18f,
                        0xFF000000 | c, 0);
            }
        }
    }

    @Override
    protected void onDisable() {
        size = 0;
    }

    private static double sq(double v) {
        return v * v;
    }
}
