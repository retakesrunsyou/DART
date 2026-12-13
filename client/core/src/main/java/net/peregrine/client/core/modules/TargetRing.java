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
            Fx.groundRing(x, y + 0.025, z, r * 1.25f, r * 0.12f, 0.038f, c, a * 0.88f);
            Fx.flat(Fx.RING_SEG, x, y + 0.035, z, r * 1.1f, (float) t * 1.4f, Fx.rgba(c, a * 0.65f));
        }
        if (style.index == 1 || style.index == 2) {
            double s = (Math.sin(t * 2.6) + 1) * 0.5;
            Fx.groundRing(x, y + 0.03 + s * f.th, z, r, r * 0.12f, 0.052f, c, a);
        }
        if (style.index == 3) {
            float p = (float) ((t * 1.2) % 1.0);
            float next = (p + 0.5f) % 1;
            Fx.groundRing(x, y + 0.03, z, r * (0.6f + p * 1.2f), r * 0.13f, 0.047f, c, a * (1 - p));
            Fx.groundRing(x, y + 0.03, z, r * (0.6f + next * 1.2f), r * 0.13f, 0.047f, c, a * (1 - next));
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

        if (style.index == 0 || style.index == 2) {
            Preview.raisedRing(d, cx, gy, r * 1.25f, 0.055f, c, 0.88f);
            Preview.ring(d, Fx.RING_SEG, cx, gy, r * 1.1f, 0.3f, Fx.rgba(c, 0.65f));
        }
        if (style.index == 3) {
            float q = (t * 1.2f) % 1f;
            Preview.raisedRing(d, cx, gy, r * (0.6f + q * 1.2f), 0.08f, c, 1 - q);
            float q2 = (q + 0.5f) % 1f;
            Preview.raisedRing(d, cx, gy, r * (0.6f + q2 * 1.2f), 0.08f, c, 1 - q2);
        }
        boolean orbit = style.index == 1 || style.index == 2;
        float orbitY = gy - (float) (Math.sin(t * 2.6) + 1) * 0.5f * ph;
        if (orbit) Preview.orbit(d, cx, orbitY, r, Fx.rgba(c, 0.72f), false);
        Preview.figure(d, p, cx, gy, ph, -20f + 14f * (float) Math.sin(t * 0.5), t);
        if (orbit) Preview.orbit(d, cx, orbitY, r, Fx.rgba(Fx.mix(c, 0xFFFFFF, 0.26f), 1f), true);
    }
}
