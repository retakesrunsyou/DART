package net.peregrine.client.core.modules;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.fx.Fx;
import net.peregrine.client.core.fx.Preview;
import net.peregrine.client.core.fx.FxModule;
import net.peregrine.client.core.settings.ChoiceSetting;
import net.peregrine.client.core.settings.ColorSetting;
import net.peregrine.client.core.settings.SliderSetting;

/** Little lights drifting in the air around you: fireflies, embers, snow or stardust. */
public final class Ambience extends FxModule {

    public final ChoiceSetting style = add(new ChoiceSetting("style", "Style", 0, "Fireflies", "Embers", "Snow", "Stardust"));
    public final ColorSetting color = add(new ColorSetting("color", "Color", 0xFFC8FF6A, false));
    public final SliderSetting amount = add(new SliderSetting("amount", "Amount", 10f, 150f, 5f, 25f, "%.0f"));
    public final SliderSetting radius = add(new SliderSetting("radius", "Spread", 4f, 16f, 1f, 8f, "%.0f blocks"));

    private static final int MAX = 150;
    private final double[] x = new double[MAX], y = new double[MAX], z = new double[MAX];
    private final float[] phase = new float[MAX];
    private int placed;
    private int lastStyle = -1;

    public Ambience() {
        super("ambience", "Ambient particles", "Fireflies, embers, snow or stardust around you");
    }

    private void place(Fx.Frame f, int i, boolean anywhere) {
        float r = radius.value;
        double a = Fx.rnd() * Math.PI * 2, d = Math.sqrt(Fx.rnd()) * r;
        x[i] = f.x + Math.cos(a) * d;
        z[i] = f.z + Math.sin(a) * d;
        if (style.index == 2) {
            y[i] = f.y + (anywhere ? Fx.rnd() * 8 - 2 : 6);
        } else if (style.index == 1) {
            y[i] = f.y + (anywhere ? Fx.rnd() * 6 - 1 : -1);
        } else {
            y[i] = f.y + Fx.rnd() * 4 - 0.5;
        }
        phase[i] = Fx.rnd() * 100;
    }

    @Override
    public void draw(Fx.Frame f) {
        int n = Math.min(MAX, Math.round(amount.value));
        if (lastStyle != style.index) {
            placed = 0;
            lastStyle = style.index;
        }
        for (int i = placed; i < n; i++) {
            place(f, i, true);
        }
        placed = n;
        float r = radius.value;
        double t = f.time;
        float dt = f.dt;
        int tint = tint(color.color);
        for (int i = 0; i < n; i++) {
            float p = phase[i];
            switch (style.index) {
                case 1:   // embers rise and sway
                    y[i] += dt * (0.5 + 0.3 * Fx.rand(i));
                    x[i] += Math.sin(t * 1.3 + p) * dt * 0.3;
                    break;
                case 2:   // snow drifts down
                    y[i] -= dt * (0.6 + 0.4 * Fx.rand(i));
                    x[i] += Math.sin(t * 0.7 + p) * dt * 0.25;
                    z[i] += Math.cos(t * 0.6 + p) * dt * 0.25;
                    break;
                default:  // fireflies and stardust wander
                    x[i] += Math.sin(t * 0.5 + p) * dt * 0.35;
                    y[i] += Math.sin(t * 0.8 + p * 1.3) * dt * 0.2;
                    z[i] += Math.cos(t * 0.45 + p * 0.7) * dt * 0.35;
                    break;
            }
            double dx = x[i] - f.x, dz = z[i] - f.z, dy = y[i] - f.y;
            double radialSq = dx * dx + dz * dz;
            if (radialSq > r * r * 1.1 || dy > 9 || dy < -4) {
                place(f, i, false);
                continue;
            }
            // Keep simulation and reseeding independent of visibility so turning around stays smooth.
            if (radialSq >= r * r || !f.visible(f.rx(x[i]), f.ry(y[i]), f.rz(z[i]), 0.11f)) continue;
            float edge = (float) (1 - Math.sqrt(radialSq) / r);
            float pulse;
            float s;
            String tex;
            switch (style.index) {
                case 1:
                    pulse = 0.6f + 0.4f * (float) Math.sin(t * 6 + p);
                    s = 0.09f;
                    tex = Fx.GLOW;
                    break;
                case 2:
                    pulse = 0.8f;
                    s = 0.1f + 0.05f * Fx.rand(i);
                    tex = Fx.FLAKE;
                    break;
                case 3:
                    pulse = (float) Math.max(0, Math.sin(t * 2.5 + p)) ;
                    s = 0.12f;
                    tex = Fx.STAR;
                    break;
                default:
                    pulse = (float) Math.max(0, Math.sin(t * 1.6 + p)) * 0.9f + 0.1f;
                    s = 0.11f;
                    tex = Fx.GLOW;
                    break;
            }
            if (pulse <= 0) continue;
            int c = color.chroma ? tint(color.value(Fx.rand(i))) : tint;
            Fx.sprite(tex, x[i], y[i], z[i], s, (float) (t * 0.5 + p), Fx.rgba(c, pulse * Math.min(1, edge * 3)));
        }
    }

    private int tint(int argb) {
        return switch (style.index) {
            case 1 -> Fx.mix(argb, 0xFF8A3A, 0.5f);
            case 2 -> Fx.mix(argb, 0xFFFFFF, 0.7f);
            default -> argb;
        };
    }

    @Override
    public void onDisconnect() {
        placed = 0;
    }

    @Override
    protected void onEnable() {
        placed = 0;
    }

    @Override
    public boolean hasPreview() {
        return true;
    }

    @Override
    public void preview(Draw d, Platform p, int bx, int by, int w, int h, float t) {
        Preview.backdrop(d, bx, by, w, h, color.value(0));
        int n = Math.max(6, Math.round(amount.value * 0.4f));
        for (int i = 0; i < n; i++) {
            float sx = Preview.r(i), sy = Preview.r(i + 50), ph = Preview.r(i + 99) * 100;
            float x0, y0, a, s;
            String tex;
            int c;
            switch (style.index) {
                case 1:
                    y0 = by + h - ((sy * h + t * 14 * (0.6f + Preview.r(i + 7))) % h);
                    x0 = bx + sx * w + (float) Math.sin(t * 1.3 + ph) * 4;
                    a = 0.6f + 0.4f * (float) Math.sin(t * 6 + ph);
                    s = 5;
                    tex = Fx.GLOW;
                    c = Fx.mix(color.value(sx), 0xFF8A3A, 0.5f);
                    break;
                case 2:
                    y0 = by + ((sy * h + t * 12 * (0.6f + Preview.r(i + 7))) % h);
                    x0 = bx + sx * w + (float) Math.sin(t * 0.7 + ph) * 5;
                    a = 0.85f;
                    s = 7;
                    tex = Fx.FLAKE;
                    c = Fx.mix(color.value(sx), 0xFFFFFF, 0.7f);
                    break;
                case 3:
                    x0 = bx + sx * w;
                    y0 = by + sy * h;
                    a = Math.max(0, (float) Math.sin(t * 2.5 + ph));
                    s = 8;
                    tex = Fx.STAR;
                    c = color.value(sx);
                    break;
                default:
                    x0 = bx + sx * w + (float) Math.sin(t * 0.5 + ph) * 8;
                    y0 = by + sy * h + (float) Math.sin(t * 0.8 + ph * 1.3) * 5;
                    a = Math.max(0, (float) Math.sin(t * 1.6 + ph)) * 0.9f + 0.1f;
                    s = 6;
                    tex = Fx.GLOW;
                    c = color.value(sx);
                    break;
            }
            if (x0 > bx + 3 && x0 < bx + w - 3 && y0 > by + 3 && y0 < by + h - 3) {
                Preview.sprite(d, tex, x0, y0, s, s, t * 0.5f + ph, Fx.rgba(c, a));
            }
        }
    }
}
