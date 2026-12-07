package net.peregrine.client.core.modules;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.fx.Fx;
import net.peregrine.client.core.fx.Preview;
import net.peregrine.client.core.fx.FxModule;
import net.peregrine.client.core.settings.ChoiceSetting;
import net.peregrine.client.core.settings.ColorSetting;
import net.peregrine.client.core.settings.SliderSetting;

/** A ring of light floating over your head (third person and the front camera). */
public final class Halo extends FxModule {

    public static final String[] STYLES = {"Halo", "Hat", "Crown", "Orbit"};
    public final ChoiceSetting style = add(new ChoiceSetting("style", "Style", 0, STYLES));
    public final ColorSetting color = add(new ColorSetting("color", "Color", 0xFFFFE08A, false));
    public final SliderSetting size = add(new SliderSetting("size", "Size", 0.5f, 1.5f, 0.05f, 1f, "%.2fx"));

    public Halo() {
        super("halo", "Halo", "A halo, hat or crown of light over your head");
    }

    @Override
    public void draw(Fx.Frame f) {
        if (f.firstPerson || !f.alive) {
            return;
        }
        drawOn(style.index, color.value(0), size.value, f.x, f.y, f.z, f.height, f.time);
    }

    /** A halo of this style on someone whose feet are at x, y, z (also other players', see SharedFx). */
    public static void drawOn(int style, int c, float k, double x, double feetY, double z, float height, double t) {
        double top = feetY + height;
        switch (style) {
            case 1: {   // a cone hat: a band that narrows to a point, with a bright rim
                double y0 = top - 0.05, y1 = top + 0.32 * k;
                for (int i = 0; i < 6; i++) {
                    double a = y0 + (y1 - y0) * i / 6.0, b = y0 + (y1 - y0) * (i + 1) / 6.0;
                    float r0 = 0.62f * k * (1 - i / 6f), r1 = 0.62f * k * (1 - (i + 1) / 6f);
                    Fx.band(Fx.BEAM, x, a, b, z, (r0 + r1) * 0.5f, 28, (float) t * 0.5f, Fx.rgba(c, 0.55f - i * 0.05f), Fx.rgba(c, 0.5f - i * 0.05f));
                }
                Fx.flat(Fx.RING, x, y0, z, 0.66f * k, (float) t, Fx.rgba(c, 0.9f));
                break;
            }
            case 2: {   // crown: upright spikes of light round the head
                double y0 = top + 0.02;
                for (int i = 0; i < 8; i++) {
                    double a = t * 0.6 + Math.PI * 2 * i / 8;
                    double px = x + Math.cos(a) * 0.32 * k, pz = z + Math.sin(a) * 0.32 * k;
                    Fx.sprite(Fx.SPARK, px, y0 + 0.14 * k, pz, 0.12f * k, 0.36f * k, 0, Fx.rgba(c, 0.9f), 0, 0, 1, 1);
                }
                Fx.band(Fx.BEAM, x, y0, y0 + 0.12 * k, z, 0.32f * k, 28, 0, Fx.rgba(c, 0.8f), Fx.rgba(c, 0.15f));
                break;
            }
            case 3: {   // orbit: little lights circling the head
                for (int pass = 0; pass < 2; pass++) {   // all the glows, then all the sparkles (two batches)
                    for (int i = 0; i < 5; i++) {
                        double a = t * 2.2 + Math.PI * 2 * i / 5;
                        double py = top + 0.15 + Math.sin(t * 3 + i) * 0.08;
                        double px = x + Math.cos(a) * 0.55 * k, pz = z + Math.sin(a) * 0.55 * k;
                        if (pass == 0) {
                            Fx.sprite(Fx.GLOW, px, py, pz, 0.28f * k, 0, Fx.rgba(c, 0.9f));
                        } else {
                            Fx.sprite(Fx.STAR, px, py, pz, 0.16f * k, (float) t, Fx.rgba(0xFFFFFF, 0.9f));
                        }
                    }
                }
                break;
            }
            default: {  // halo: a ring tipped a touch toward the camera, bobbing gently, with two glints running round
                double y = top + 0.32 + Math.sin(t * 2) * 0.03;
                Fx.tipped(Fx.HALO, x, y, z, 0.38f * k, (float) t * 0.4f, 0.35f, Fx.rgba(c, 1f));
                Fx.tipped(Fx.GLOW, x, y, z, 0.6f * k, 0, 0.35f, Fx.rgba(c, 0.25f));
                for (int g = 0; g < 2; g++) {
                    double a = t * 1.6 + g * Math.PI;
                    Fx.sprite(Fx.STAR, x + Math.cos(a) * 0.36 * k, y + 0.01, z + Math.sin(a) * 0.36 * k, 0.16f * k, (float) t,
                            Fx.rgba(0xFFFFFF, 0.8f));
                }
                break;
            }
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
        float gy = Preview.floor(by, h), cx = bx + w / 2f, ph = h * 0.6f;
        Preview.figure(d, p, cx, gy, ph, 25f * (float) Math.sin(t * 0.6), t);
        float top = gy - ph, k = size.value, u = ph / 1.8f;   // pixels per block
        switch (style.index) {
            case 1:
                for (int i = 0; i < 5; i++) {
                    float f = i / 5f;
                    Preview.ring(d, Fx.RING, cx, top + 2 - f * 0.3f * k * u, 0.62f * k * u * (1 - f), 0.3f, Fx.rgba(c, 0.8f - f * 0.5f));
                }
                break;
            case 2:
                for (int i = 0; i < 8; i++) {
                    double a = t * 0.6 + Math.PI * 2 * i / 8;
                    float sx = (float) Math.cos(a) * 0.32f * k * u, sz = (float) Math.sin(a);
                    Preview.sprite(d, Fx.SPARK, cx + sx, top - 0.14f * k * u + sz * 2, 0.12f * k * u, 0.36f * k * u, 0,
                            Fx.rgba(c, sz < 0 ? 0.5f : 0.95f));
                }
                break;
            case 3:
                for (int i = 0; i < 5; i++) {
                    double a = t * 2.2 + Math.PI * 2 * i / 5;
                    float ox = (float) Math.cos(a) * 0.55f * k * u, oz = (float) Math.sin(a);
                    float oy = top - 0.15f * u + (float) Math.sin(t * 3 + i) * 0.08f * u + oz * 3;
                    Preview.sprite(d, Fx.GLOW, cx + ox, oy, 0.3f * k * u, 0.3f * k * u, 0, Fx.rgba(c, 0.9f));
                    Preview.sprite(d, Fx.STAR, cx + ox, oy, 0.18f * k * u, 0.18f * k * u, t, Fx.rgba(0xFFFFFF, 0.9f));
                }
                break;
            default: {
                float y = top - 0.32f * u + (float) Math.sin(t * 2) * 0.03f * u;
                Preview.ring(d, Fx.HALO, cx, y, 0.38f * k * u, 0.42f, Fx.rgba(c, 1f));
                Preview.ring(d, Fx.GLOW, cx, y, 0.62f * k * u, 0.42f, Fx.rgba(c, 0.25f));
                for (int g = 0; g < 2; g++) {
                    double a = t * 1.6 + g * Math.PI;
                    Preview.sprite(d, Fx.STAR, cx + (float) Math.cos(a) * 0.36f * k * u, y + (float) Math.sin(a) * 0.36f * k * u * 0.42f,
                            0.18f * k * u, 0.18f * k * u, t, Fx.rgba(0xFFFFFF, 0.85f));
                }
                break;
            }
        }
    }
}
