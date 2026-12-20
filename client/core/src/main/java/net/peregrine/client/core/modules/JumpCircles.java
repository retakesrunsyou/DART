package net.peregrine.client.core.modules;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.fx.Fx;
import net.peregrine.client.core.fx.FxModule;
import net.peregrine.client.core.fx.Preview;
import net.peregrine.client.core.settings.BoolSetting;
import net.peregrine.client.core.settings.ChoiceSetting;
import net.peregrine.client.core.settings.ColorSetting;
import net.peregrine.client.core.settings.SliderSetting;

/** Rings of light on the ground every time you jump and land, spreading out and fading. */
public final class JumpCircles extends FxModule {

    public final ChoiceSetting style = add(new ChoiceSetting("style", "Style", 4, "Ring", "Double ring", "Runes", "Shockwave", "DART Client"));
    public final ColorSetting color = add(new ColorSetting("color", "Color", 0xFF66D9FF, false));
    public final SliderSetting size = add(new SliderSetting("size", "Size", 0.5f, 3f, 0.1f, 1.2f, "%.1f"));
    public final SliderSetting time = add(new SliderSetting("time", "Fade time", 0.3f, 2f, 0.1f, 0.9f, "%.1f s"));
    public final BoolSetting onJump = add(new BoolSetting("on_jump", "When you jump", true));
    public final BoolSetting onLand = add(new BoolSetting("on_land", "When you land", true));

    private static final int MAX = 24;
    private final double[] x = new double[MAX], y = new double[MAX], z = new double[MAX], born = new double[MAX];
    private final float[] scale = new float[MAX];
    private int next;

    public JumpCircles() {
        super("jump_circles", "Jump circles", "Rings of light every time you jump and land");
    }

    private void add(Fx.Frame f, double px, double py, double pz, float k) {
        x[next] = px;
        y[next] = py + 0.02;
        z[next] = pz;
        born[next] = f.time;
        scale[next] = k;
        next = (next + 1) % MAX;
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
    public void jump(Fx.Frame f, double px, double py, double pz) {
        if (onJump.value) {
            add(f, px, py, pz, 1f);
        }
    }

    @Override
    public void land(Fx.Frame f, double px, double py, double pz, float fall) {
        if (onLand.value) {
            // every landing; a bigger one after a big fall
            add(f, px, py, pz, Math.min(2f, 0.85f + fall * 0.12f));
        }
    }

    /** How far through its life (0..1) a ring is: out quickly, settling (a small overshoot), then fading. */
    private static float opacity(float t) {
        return Fx.smooth(t / 0.08f) * (1 - Fx.smooth((t - 0.08f) / 0.92f));
    }

    private static float ease(float t) {
        float u = 1 - t;
        return 1 - u * u * u + 0.12f * (float) Math.sin(Math.min(1, t * 1.6f) * Math.PI) * u;
    }

    @Override
    public void draw(Fx.Frame f) {
        float life = time.value;
        for (int i = 0; i < MAX; i++) {
            if (born[i] == 0) {
                continue;
            }
            float t = (float) ((f.time - born[i]) / life);
            if (t < 0 || t >= 1) {
                born[i] = 0;
                continue;
            }
            float r = size.value * scale[i] * (0.25f + 0.75f * ease(t));
            float a = opacity(t);
            a = Math.min(1, a);
            int c = color.value(i * 0.13);
            float turn = (float) (f.time * 0.8 + i);
            switch (style.index) {
                case 1:
                    ring(i, r, 0.09f, 0.042f, c, a);
                    ring(i, r * 0.64f, 0.07f, 0.026f, c, a * 0.7f);
                    break;
                case 2:
                    Fx.flat(Fx.RUNE, x[i], y[i], z[i], r, turn * 0.6f, Fx.rgba(c, a));
                    Fx.flat(Fx.GLOW, x[i], y[i] - 0.005, z[i], r * 0.9f, 0, Fx.rgba(c, a * 0.35f));
                    break;
                case 3:
                    ring(i, r * 1.23f, 0.14f + 0.09f * t, 0.19f * (1 - t) + 0.025f, c, a);
                    break;
                case 4: {
                    // the ring turns as it opens; the mark in the middle stays square to it, fading first
                    float ring = -(float) (t * 1.2 + i);
                    ring(i, r, 0.085f, 0.042f, c, a * 0.8f);
                    Fx.flat(Fx.LOGO_RING, x[i], y[i] + 0.005, z[i], r * 0.91f, ring, Fx.rgba(c, a * 0.64f));
                    float la = a * Math.max(0, 1 - t * 1.4f);
                    Fx.flat(Fx.LOGO, x[i], y[i] + 0.004, z[i], r * 0.7f, (float) Math.PI, Fx.rgba(Fx.mix(c, 0xFFFFFF, 0.55f), la));
                    break;
                }
                default:
                    ring(i, r, 0.09f, 0.042f, c, a);
                    break;
            }
        }
    }

    private void ring(int i, float radius, float width, float height, int color, float alpha) {
        Fx.groundRing(x[i], y[i], z[i], radius, radius * width, radius * height, color, alpha);
    }

    @Override
    public boolean hasPreview() {
        return true;
    }

    @Override
    public void preview(Draw d, Platform p, int bx, int by, int w, int h, float t) {
        int c = color.value(t * 0.1);
        Preview.backdrop(d, bx, by, w, h, c);
        float gy = Preview.floor(by, h);
        float cx = bx + w / 2f;
        // a jump every 1.6 seconds: up, down, a ring at each end
        float cyc = 1.6f, k = (t % cyc) / cyc;
        float air = k < 0.5f ? 8 * k * (1 - 2 * k) : 0;
        float ph = h * 0.53f;
        // Ease the camera out for large sizes, leaving room for the full shockwave.
        float limit = Math.min(w * 0.48f, (by + h - gy - 1) / 0.3f) / (style.index == 3 ? 1.23f : 1);
        float rmax = limit * size.value * 1.45f / (size.value + 1.35f);
        // Include the previous cycle when a long fade overlaps the next takeoff.
        for (int e = 0; e < 4; e++) {
            boolean jump = e % 2 == 0;
            if (jump ? !onJump.value : !onLand.value) continue;
            float since = ((k - (jump ? 0f : 0.5f) + 1) % 1 + e / 2) * cyc / time.value;
            if (since >= 1) {
                continue;
            }
            float r = rmax * (0.25f + 0.75f * ease(since));
            float a = opacity(since);
            if (style.index == 2) {
                Preview.ring(d, Fx.RUNE, cx, gy, r, 0.3f, Fx.rgba(c, a));
            } else if (style.index == 3) {
                Preview.raisedRing(d, cx, gy, r * 1.23f, 0.19f * (1 - since) + 0.025f, c, a);
            } else {
                Preview.raisedRing(d, cx, gy, r, 0.042f, c, a);
            }
            if (style.index == 1) {
                Preview.raisedRing(d, cx, gy, r * 0.64f, 0.026f, c, a * 0.7f);
            }
            if (style.index == 4) {
                Preview.ring(d, Fx.LOGO_RING, cx, gy, r * 0.91f, 0.3f, Fx.rgba(c, a * 0.64f));
                float la = a * Math.max(0, 1 - since * 1.4f);
                Preview.ring(d, Fx.LOGO, cx, gy, r * 0.7f, 0.3f, Fx.rgba(Fx.mix(c, 0xFFFFFF, 0.55f), la));
            }
        }
        Preview.figure(d, p, cx, gy - air * h * 0.20f, ph, 20f * (float) Math.sin(t * 0.7), t);
    }
}
