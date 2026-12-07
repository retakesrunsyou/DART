package net.peregrine.client.core.modules;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.fx.Fx;
import net.peregrine.client.core.fx.Preview;
import net.peregrine.client.core.fx.FxModule;
import net.peregrine.client.core.settings.ChoiceSetting;
import net.peregrine.client.core.settings.ColorSetting;

/**
 * Marks the player you're fighting (the one you hit last, for a few seconds) with a ring at
 * their feet or a circle sliding up and down round them. Hidden by walls like the player is.
 */
public final class TargetRing extends FxModule {

    public final ChoiceSetting style = add(new ChoiceSetting("style", "Style", 1, "Ring", "Orbit", "Ring and orbit", "Pulse"));
    public final ColorSetting color = add(new ColorSetting("color", "Color", 0xFFFF5A6E, false));

    private float shown;

    public TargetRing() {
        super("target_ring", "Target ring", "Marks the player you're fighting");
    }

    @Override
    public void draw(Fx.Frame f) {
        // fade in and out instead of popping
        shown += (f.hasTarget ? 1 : -1) * f.dt * 6;
        shown = Math.max(0, Math.min(1, shown));
        if (shown <= 0 || f.tw <= 0) {
            return;
        }
        double t = f.time;
        double x = f.tx, y = f.ty, z = f.tz;
        float r = Math.max(0.4f, f.tw * 0.85f);
        int c = color.value(0);
        float a = shown;
        if (style.index == 0 || style.index == 2) {
            Fx.flat(Fx.RING_SEG, x, y + 0.03, z, r * 1.25f, (float) t * 1.4f, Fx.rgba(c, a));
            Fx.flat(Fx.GLOW, x, y + 0.02, z, r * 1.3f, 0, Fx.rgba(c, a * 0.25f));
        }
        if (style.index == 1 || style.index == 2) {
            // a ring of light sliding up and down the body, trailing a soft glow behind it
            double s = (Math.sin(t * 2.6) + 1) * 0.5;
            double ry = y + s * f.th;
            double dir = Math.cos(t * 2.6) >= 0 ? -1 : 1;   // the trail follows behind the way it moves
            double tail = 0.3;
            Fx.band(Fx.BEAM, x, Math.min(ry, ry + dir * tail), Math.max(ry, ry + dir * tail), z, r, 40, 0,
                    Fx.rgba(c, dir > 0 ? a * 0.32f : 0), Fx.rgba(c, dir > 0 ? 0 : a * 0.32f));
            Fx.band(Fx.BEAM, x, ry - 0.012, ry + 0.012, z, r, 40, 0, Fx.rgba(c, a * 0.95f), Fx.rgba(c, a * 0.95f));
        }
        if (style.index == 3) {
            float p = (float) ((t * 1.2) % 1.0);
            Fx.flat(Fx.RING, x, y + 0.03, z, r * (0.6f + p * 1.2f), 0, Fx.rgba(c, a * (1 - p)));
            Fx.flat(Fx.RING, x, y + 0.03, z, r * (0.6f + ((p + 0.5f) % 1) * 1.2f), 0, Fx.rgba(c, a * (1 - (p + 0.5f) % 1)));
        }
    }

    @Override
    public boolean hasPreview() {
        return true;
    }

    @Override
    public void preview(Draw d, Platform p, int bx, int by, int w, int h, float t) {
        int c = color.value(0);
        Preview.backdrop(d, bx, by, w, h, c);
        float gy = Preview.floor(by, h), cx = bx + w / 2f, ph = h * 0.6f, u = ph / 1.8f, r = 0.55f * u;
        Preview.figure(d, p, cx, gy, ph, 160f + 20f * (float) Math.sin(t * 0.5), t);
        if (style.index == 0 || style.index == 2) {
            Preview.ring(d, Fx.RING_SEG, cx, gy, r * 1.25f, 0.3f, Fx.rgba(c, 1f));
        }
        if (style.index == 1 || style.index == 2) {
            float s = (float) (Math.sin(t * 2.6) + 1) * 0.5f;
            Preview.ring(d, Fx.RING, cx, gy - s * ph, r * 1.15f, 0.3f, Fx.rgba(c, 0.95f));
        }
        if (style.index == 3) {
            float q = (t * 1.2f) % 1f;
            Preview.ring(d, Fx.RING, cx, gy, r * (0.6f + q * 1.2f), 0.3f, Fx.rgba(c, 1 - q));
            float q2 = (q + 0.5f) % 1f;
            Preview.ring(d, Fx.RING, cx, gy, r * (0.6f + q2 * 1.2f), 0.3f, Fx.rgba(c, 1 - q2));
        }
    }
}
