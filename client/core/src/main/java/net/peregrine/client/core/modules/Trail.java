package net.peregrine.client.core.modules;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.fx.Fx;
import net.peregrine.client.core.fx.Preview;
import net.peregrine.client.core.fx.FxModule;
import net.peregrine.client.core.settings.ChoiceSetting;
import net.peregrine.client.core.settings.ColorSetting;
import net.peregrine.client.core.settings.SliderSetting;

/**
 * A glowing trail behind you as you move: a ribbon that fades out, with sparkles or embers
 * if you like. Kept to the last couple of seconds of points, so it costs a few dozen quads.
 * Other Light Client players' trails are drawn the same way (see SharedFx).
 */
public final class Trail extends FxModule {

    public static final String[] STYLES = {"Ribbon", "Sparkles", "Ribbon and sparkles", "Embers"};
    public final ChoiceSetting style = add(new ChoiceSetting("style", "Style", 0, STYLES));
    public final ColorSetting color = add(new ColorSetting("color", "Color", 0xFF66D9FF, false));
    public final SliderSetting length = add(new SliderSetting("length", "Length", 0.3f, 3f, 0.1f, 1.2f, "%.1f s"));
    public final SliderSetting width = add(new SliderSetting("width", "Width", 0.1f, 1f, 0.05f, 0.35f, "%.2f"));
    public final ChoiceSetting height = add(new ChoiceSetting("height", "Height", 1, "Feet", "Waist", "Chest"));

    private final Track mine = new Track();

    public Trail() {
        super("trail", "Trail", "A glowing trail behind you as you move");
    }

    @Override
    public void draw(Fx.Frame f) {
        if (!f.alive) {
            mine.clear();
            return;
        }
        // moving: walking, or up in the air (standing still, gravity alone keeps a small downward speed)
        boolean moving = f.vx * f.vx + f.vz * f.vz > 0.0009 || (!f.onGround && Math.abs(f.vy) > 0.1);
        mine.update(f, f.x, f.y, f.z, f.height, height.index, style.index, length.value, width.value, color, 0, moving, f.firstPerson);
    }

    @Override
    protected void onDisable() {
        mine.clear();
    }

    /** One trail: the recent points of someone moving, drawn as a fading ribbon (and sparkles). */
    public static final class Track {
        private static final int MAX = 128;
        private final double[] px = new double[MAX], py = new double[MAX], pz = new double[MAX];
        private final double[] at = new double[MAX];
        private int head, size;
        private final double[] bx = new double[MAX], by = new double[MAX], bz = new double[MAX];
        private final float[] bw = new float[MAX];
        private final int[] bc = new int[MAX];
        // the same, smoothed (a point added between each pair, on a curve through its neighbours)
        private final double[] sx = new double[MAX * 2], sy = new double[MAX * 2], sz = new double[MAX * 2];
        private final float[] sw = new float[MAX * 2], gw = new float[MAX * 2];
        private final int[] sc = new int[MAX * 2], gc = new int[MAX * 2];
        private double sparkDue, lastX, lastZ, lastY;
        public double seen;

        public void clear() {
            size = 0;
        }

        /**
         * color: a colour setting (rainbow and all) or null to use rgb. moving: null to work it
         * out from how far the point moved since last frame.
         */
        public void update(Fx.Frame f, double fx, double fy, double fz, float h, int heightIndex, int styleIndex, float keep,
                           float w, ColorSetting color, int rgb, Boolean moving, boolean nearCamera) {
            seen = f.time;
            double lift = heightIndex == 0 ? 0.08 : heightIndex == 1 ? h * 0.5 : h * 0.72;
            double x = fx, y = fy + lift, z = fz;
            boolean move = moving != null ? moving : (x - lastX) * (x - lastX) + (z - lastZ) * (z - lastZ) > 0.0004 || Math.abs(y - lastY) > 0.02;
            lastX = x;
            lastY = y;
            lastZ = z;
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
            int n = 0;
            bx[n] = x;
            by[n] = y;
            bz[n] = z;
            bw[n] = w;
            bc[n] = col(color, rgb, 0);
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
                bw[n] = w * (1 - t * 0.85f);
                float a = (1 - t) * (1 - t);
                if (nearCamera) {   // in first person, fade the bit right under the camera so it never covers your view
                    double d = Math.sqrt(f.distSq(px[i], py[i], pz[i]));
                    a *= (float) Math.max(0, Math.min(1, (d - 0.8) / 1.5));
                }
                bc[n] = Fx.rgba(col(color, rgb, t * 0.5), a * 0.9f);
                n++;
            }
            if (nearCamera) {
                bc[0] = Fx.alpha(bc[0], 0);
            }
            boolean ribbon = styleIndex == 0 || styleIndex == 2;
            if (ribbon && n >= 3) {
                int m = smooth(n);
                Fx.ribbon(Fx.TRAIL, sx, sy, sz, sw, sc, m);
                // a soft, wider glow under the bright core
                for (int i = 0; i < m; i++) {
                    gw[i] = sw[i] * 2.6f;
                    gc[i] = Fx.alpha(sc[i], 0.3f);
                }
                Fx.ribbon(Fx.GLOW, sx, sy, sz, gw, gc, m);
            }
            if (styleIndex >= 1 && move && f.time >= sparkDue) {
                sparkDue = f.time + (styleIndex == 3 ? 0.03 : 0.025);
                float r = w * 0.6f;
                int c = col(color, rgb, Fx.rnd());
                if (styleIndex == 3) {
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

        /** The points, with one more between each pair on a Catmull-Rom curve, so the ribbon bends smoothly. */
        private int smooth(int n) {
            int m = 0;
            for (int i = 0; i < n; i++) {
                sx[m] = bx[i];
                sy[m] = by[i];
                sz[m] = bz[i];
                sw[m] = bw[i];
                sc[m] = bc[i];
                m++;
                if (i + 1 < n) {
                    int a = Math.max(0, i - 1), b = i, c = i + 1, d = Math.min(n - 1, i + 2);
                    sx[m] = cr(bx[a], bx[b], bx[c], bx[d]);
                    sy[m] = cr(by[a], by[b], by[c], by[d]);
                    sz[m] = cr(bz[a], bz[b], bz[c], bz[d]);
                    sw[m] = (bw[b] + bw[c]) * 0.5f;
                    sc[m] = mid(bc[b], bc[c]);
                    m++;
                }
            }
            return m;
        }

        /** Halfway along a Catmull-Rom curve from p1 to p2. */
        private static double cr(double p0, double p1, double p2, double p3) {
            return (-p0 + 9 * p1 + 9 * p2 - p3) / 16.0;
        }

        private static int mid(int a, int b) {
            int aa = ((a >>> 24) + (b >>> 24)) / 2;
            return aa << 24 | Fx.mix(a, b, 0.5f);
        }

        private static int col(ColorSetting color, int rgb, double offset) {
            return color != null ? color.value(offset) : rgb;
        }

        private static double sq(double v) {
            return v * v;
        }
    }

    @Override
    public boolean hasPreview() {
        return true;
    }

    /** You running in a circle, the trail following. */
    @Override
    public void preview(Draw d, Platform p, int bx, int by, int w, int h, float t) {
        int c0 = color.value(0);
        Preview.backdrop(d, bx, by, w, h, c0);
        float gy = Preview.floor(by, h), cx = bx + w / 2f;
        float rx = w * 0.3f, ry = h * 0.12f, ph = h * 0.5f;
        float lift = height.index == 0 ? 0.04f : height.index == 1 ? 0.5f : 0.72f;
        int n = 40;
        float span = length.value * 1.6f;
        float px = 0, py = 0;
        for (int i = n; i >= 0; i--) {
            float a = (t - span * i / n) * 1.6f;
            float x1 = cx + (float) Math.cos(a) * rx, y1 = gy - (float) Math.sin(a) * ry - ph * lift;
            if (i < n) {
                float k = i / (float) n;
                float al = (1 - k) * (1 - k) * 0.9f;
                float wd = Math.max(1.5f, width.value * 14 * (1 - k * 0.85f));
                if (style.index == 0 || style.index == 2) {
                    float dx = x1 - px, dy = y1 - py, len = (float) Math.sqrt(dx * dx + dy * dy);
                    if (len > 0.1f) {
                        Preview.sprite(d, Fx.TRAIL, (px + x1) / 2, (py + y1) / 2, len + 1, wd, (float) Math.atan2(dy, dx),
                                Fx.rgba(color.value(k * 0.5), al));
                        Preview.sprite(d, Fx.GLOW, (px + x1) / 2, (py + y1) / 2, len + wd, wd * 2.6f, (float) Math.atan2(dy, dx),
                                Fx.rgba(color.value(k * 0.5), al * 0.3f));
                    }
                }
                if (style.index >= 1 && i % 5 == 0) {
                    float s = 6 + 4 * Preview.r(i);
                    Preview.sprite(d, style.index == 3 ? Fx.GLOW : Fx.STAR, x1 + (Preview.r(i + 3) - 0.5f) * 6,
                            y1 - (style.index == 3 ? k * 14 : 0), s, s, t + i, Fx.rgba(style.index == 3 ? Fx.mix(color.value(k), 0xFF7A2A, 0.5f) : color.value(k), al));
                }
            }
            px = x1;
            py = y1;
        }
        float a = t * 1.6f;
        float yaw = (float) Math.toDegrees(-a) + 180;
        Preview.figure(d, p, cx + (float) Math.cos(a) * rx, gy - (float) Math.sin(a) * ry, ph, yaw, t * 3);
    }
}
