package net.peregrine.client.core;

/** Wraps a Draw and fades everything drawn through it (0 = invisible, 1 = solid). */
final class FadeDraw implements Draw {

    private final Draw d;
    private final float alpha;

    FadeDraw(Draw d, float alpha) {
        this.d = d;
        this.alpha = alpha;
    }

    private int fade(int argb) {
        int a = (argb >>> 24) & 0xFF;
        return ((Math.round(a * alpha) & 0xFF) << 24) | (argb & 0x00FFFFFF);
    }

    /** Text with almost no alpha can render oddly, so skip it until it's visible. */
    private boolean visible() {
        return alpha > 0.06f;
    }

    @Override
    public void rect(int x, int y, int w, int h, int argb) {
        d.rect(x, y, w, h, fade(argb));
    }

    @Override
    public void text(String s, int x, int y, int argb, boolean shadow) {
        if (visible()) {
            d.text(s, x, y, fade(argb), shadow && alpha > 0.6f);
        }
    }

    @Override
    public void label(String text, int x, int y, int color) {
        if (visible()) {
            d.label(text, x, y, fade(color));
        }
    }

    @Override
    public int labelWidth(String text) {
        return d.labelWidth(text);
    }

    @Override
    public int width(String s) {
        return d.width(s);
    }

    @Override
    public int lineHeight() {
        return d.lineHeight();
    }

    @Override
    public void item(Object stack, int x, int y) {
        if (alpha > 0.6f) {
            d.item(stack, x, y);
        }
    }

    @Override
    public void clip(int x, int y, int w, int h) {
        d.clip(x, y, w, h);
    }

    @Override
    public void unclip() {
        d.unclip();
    }

    @Override
    public void textScaled(String s, int x, int y, int argb, float scale, boolean shadow) {
        if (visible()) {
            d.textScaled(s, x, y, fade(argb), scale, shadow && alpha > 0.6f);
        }
    }

    @Override
    public void texture(String id, int x, int y, int w, int h, float u0, float v0, float u1, float v1, int argb) {
        if (visible() && (argb >>> 24) != 0) {  // a texture tinted clear is just clear
            d.texture(id, x, y, w, h, u0, v0, u1, v1, fade(argb));
        }
    }

    @Override
    public void textureQuad(String id, float x, float y, float ax, float ay, float bx, float by,
                            float u0, float v0, float u1, float v1, int argb) {
        if (visible() && (argb >>> 24) != 0) {
            d.textureQuad(id, x, y, ax, ay, bx, by, u0, v0, u1, v1, fade(argb));
        }
    }

    @Override
    public boolean supportsQuads() {
        return d.supportsQuads();
    }

    @Override
    public void pushScale(int x, int y, float s) {
        d.pushScale(x, y, s);
    }

    @Override
    public void popScale() {
        d.popScale();
    }

    /** Smooth 0→1 over durationMs since startMs (ease-out). */
    static float progress(long startMs, long durationMs) {
        float t = Math.max(0f, Math.min(1f, (System.currentTimeMillis() - startMs) / (float) durationMs));
        return 1f - (1f - t) * (1f - t) * (1f - t);
    }

    @Override
    public boolean hasTextures() {
        return d.hasTextures();
    }
}
