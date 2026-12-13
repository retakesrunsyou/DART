package net.peregrine.client.core.fx;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.Platform;

/**
 * Drawing for the little previews on effect settings pages: a night floor, you standing on it
 * (your own skin, turning slowly), and the effect's own pictures drawn flat on the menu.
 */
public final class Preview {

    private Preview() {
    }

    private static final net.peregrine.client.core.PlayerPreview YOU = new net.peregrine.client.core.PlayerPreview();

    /** The floor line of the box: the figure stands on it. */
    public static int floor(int y, int h) {
        return y + h - Math.max(14, Math.round(h * 0.17f));
    }

    /** A soft horizon and a pool of reflected light on the floor. */
    public static void backdrop(Draw d, int x, int y, int w, int h, int tint) {
        d.roundRect(x, y, w, h, 5, 0xFF101115);
        int gy = floor(y, h), cx = x + w / 2;
        int width = Math.min(w - 4, h * 2);
        int horizon = gy - h / 9;
        d.texture(Fx.GLOW, cx - width / 2, y + 2, width, h - 4, 0, 0, 1, 1, Fx.rgba(tint, 0.14f));
        d.rect(x + 1, horizon, w - 2, h + y - horizon - 4, 0x08FFFFFF);
        d.texture(Fx.GLOW, cx - width / 2, gy - h / 7, width, h * 2 / 7, 0, 0, 1, 1, Fx.rgba(tint, 0.28f));
        d.roundOutline(x, y, w, h, 5, 0xFF32343A);
    }

    /** You, standing with your feet at (cx, feetY), height in pixels, turned by yaw degrees. */
    public static void figure(Draw d, Platform p, float cx, float feetY, float height, float yaw, float t) {
        float scale = height / 32f;
        // a shadow under the feet
        d.texture(Fx.GLOW, Math.round(cx - height * 0.3f), Math.round(feetY - height * 0.06f), Math.round(height * 0.6f),
                Math.round(height * 0.12f), 0, 0, 1, 1, 0xB0000000);
        if (!YOU.drawFigure(d, p, cx, feetY, scale, yaw, t)) {
            // no skin yet: a simple shape
            int w = Math.round(height * 0.25f);
            d.roundRect(Math.round(cx - w / 2f), Math.round(feetY - height), w, Math.round(height * 0.25f), 2, 0xFF3A3F4B);
            d.roundRect(Math.round(cx - w / 2f), Math.round(feetY - height * 0.73f), w, Math.round(height * 0.73f), 2, 0xFF2C3039);
        }
    }

    /** A flat ring on the floor (an ellipse), radius in pixels. */
    public static void ring(Draw d, String tex, float cx, float cy, float r, float flat, int argb) {
        if (r <= 0.5f || (argb >>> 24) == 0) {
            return;
        }
        if (d.supportsQuads()) {
            d.textureQuad(tex, cx - r, cy - r * flat, 2 * r, 0, 0, 2 * r * flat, 0, 0, 1, 1, argb);
        } else {
            d.texture(tex, Math.round(cx - r), Math.round(cy - r * flat), Math.round(2 * r), Math.max(1, Math.round(2 * r * flat)), 0, 0, 1, 1, argb);
        }
    }

    /** Draw the far half before the model, then the near half in front of it. */
    public static void orbit(Draw d, float x, float y, float radius, int tint, boolean front) {
        float h = radius * 0.32f;
        float v = front ? 0.5f : 0f, top = front ? y : y - h;
        if (d.supportsQuads()) {
            d.textureQuad(Fx.RING, x - radius, top, radius * 2, 0, 0, h, 0, v, 1, v + 0.5f, tint);
        } else {
            d.texture(Fx.RING, Math.round(x - radius), Math.round(top), Math.round(radius * 2),
                    Math.round(h), 0, v, 1, v + 0.5f, tint);
        }
    }

    /** Project the foot and crest of a raised ring onto the preview floor. */
    public static void raisedRing(Draw d, float cx, float cy, float radius, float height, int color, float alpha) {
        ring(d, Fx.RING, cx, cy, radius, 0.3f, Fx.rgba(color, alpha * 0.35f));
        ring(d, Fx.RING, cx, cy - radius * height, radius * 0.96f, 0.3f,
                Fx.rgba(Fx.mix(color, 0xFFFFFF, 0.34f), alpha));
    }

    /** A picture centred on (cx, cy), size in pixels, turned by rot radians. */
    public static void sprite(Draw d, String tex, float cx, float cy, float w, float h, float rot, int argb) {
        if ((argb >>> 24) == 0 || w < 0.5f) {
            return;
        }
        if (d.supportsQuads()) {
            float c = (float) Math.cos(rot), s = (float) Math.sin(rot);
            float ax = c * w, ay = s * w, bx = -s * h, by = c * h;
            d.textureQuad(tex, cx - ax / 2 - bx / 2, cy - ay / 2 - by / 2, ax, ay, bx, by, 0, 0, 1, 1, argb);
        } else {
            d.texture(tex, Math.round(cx - w / 2), Math.round(cy - h / 2), Math.round(w), Math.round(h), 0, 0, 1, 1, argb);
        }
    }

    /** Part of a picture (u0..u1 across) centred on (cx, cy). */
    public static void cell(Draw d, String tex, float cx, float cy, float w, float h, float u0, float u1, int argb) {
        d.texture(tex, Math.round(cx - w / 2), Math.round(cy - h / 2), Math.round(w), Math.round(h), u0, 0, u1, 1, argb);
    }

    /** A repeatable random 0..1. */
    public static float r(int i) {
        return Fx.rand(i * 7919 + 13);
    }
}
