package net.peregrine.client.core.modules;

import net.peregrine.client.core.fx.Fx;
import net.peregrine.client.core.fx.FxModule;
import net.peregrine.client.core.settings.BoolSetting;
import net.peregrine.client.core.settings.ChoiceSetting;
import net.peregrine.client.core.settings.ColorSetting;
import net.peregrine.client.core.settings.SliderSetting;

/** Rings of light on the ground where you jump and land, spreading out and fading. */
public final class JumpCircles extends FxModule {

    public final ChoiceSetting style = add(new ChoiceSetting("style", "Style", 0, "Ring", "Double ring", "Runes", "Shockwave"));
    public final ColorSetting color = add(new ColorSetting("color", "Color", 0xFF66D9FF, false));
    public final SliderSetting size = add(new SliderSetting("size", "Size", 0.5f, 3f, 0.1f, 1.2f, "%.1f"));
    public final SliderSetting time = add(new SliderSetting("time", "Fade time", 0.3f, 2f, 0.1f, 0.8f, "%.1f s"));
    public final BoolSetting onJump = add(new BoolSetting("on_jump", "When you jump", true));
    public final BoolSetting onLand = add(new BoolSetting("on_land", "When you land", true));

    private static final int MAX = 24;
    private final double[] x = new double[MAX], y = new double[MAX], z = new double[MAX], born = new double[MAX];
    private final float[] scale = new float[MAX];
    private int next;

    public JumpCircles() {
        super("jump_circles", "Jump circles", "Rings of light where you jump and land");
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
    public void jump(Fx.Frame f, double px, double py, double pz) {
        if (onJump.value) {
            add(f, px, py, pz, 1f);
        }
    }

    @Override
    public void land(Fx.Frame f, double px, double py, double pz, float fall) {
        if (onLand.value && fall > 0.4f) {
            add(f, px, py, pz, Math.min(2f, 0.8f + fall * 0.15f));
        }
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
            float ease = 1 - (1 - t) * (1 - t) * (1 - t);
            float r = size.value * scale[i] * (0.25f + 0.75f * ease);
            float a = (1 - t) * (1 - t);
            int c = color.value(i * 0.13);
            float turn = (float) (f.time * 0.8 + i);
            switch (style.index) {
                case 1:
                    Fx.flat(Fx.RING, x[i], y[i], z[i], r, turn, Fx.rgba(c, a));
                    Fx.flat(Fx.RING, x[i], y[i] + 0.005, z[i], r * 0.6f, -turn, Fx.rgba(c, a * 0.8f));
                    break;
                case 2:
                    Fx.flat(Fx.RUNE, x[i], y[i], z[i], r, turn * 0.6f, Fx.rgba(c, a));
                    Fx.flat(Fx.GLOW, x[i], y[i] - 0.005, z[i], r * 0.9f, 0, Fx.rgba(c, a * 0.35f));
                    break;
                case 3:
                    Fx.flat(Fx.SHOCK, x[i], y[i], z[i], r * 1.3f, turn, Fx.rgba(c, a));
                    Fx.band(Fx.BEAM, x[i], y[i], y[i] + 0.35 * (1 - t), z[i], r * 1.1f, 32, 0, Fx.rgba(c, a * 0.7f), Fx.rgba(c, 0));
                    break;
                default:
                    Fx.flat(Fx.RING, x[i], y[i], z[i], r, turn, Fx.rgba(c, a));
                    break;
            }
        }
    }
}
