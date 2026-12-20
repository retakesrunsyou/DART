package net.peregrine.client.core;

/**
 * A module that draws something on screen. Its position is stored as a
 * fraction of the free space (0 = left/top edge, 1 = right/bottom edge), so it
 * stays in the same spot at any window size.
 */
public abstract class HudModule extends Module {

    public float fx;
    public float fy;

    // Style, set in the HUD editor (right-click an item). 0 colors mean "default".
    public float scale = DEFAULT_SCALE;
    public int textColor;
    public int labelColor;
    public boolean background = true;
    public int backgroundAlpha = DEFAULT_BG_ALPHA;
    public boolean shadow = true;
    /** RGB text: colors flow letter by letter across the item. Speed 1 = one lap every 4 s. */
    public boolean chroma;
    public float chromaSpeed = 1f;
    /** A thin dark outline around the text (reads well on any background). */
    public boolean outline;
    /** A 1 px border around the background, in the label color. */
    public boolean border;
    /** Corner rounding of the background, in pixels (2 = the classic look). */
    public int radius = DEFAULT_RADIUS;
    /** Values turn green, yellow or red (FPS, ping, memory...), where the item supports it. */
    public boolean valueColors;
    /** The background's colour (0: the usual dark grey); its opacity is backgroundAlpha. */
    public int backgroundColor;
    /** The border's colour (0: the label colour) and how thick it is (1 - 3 px). */
    public int borderColor;
    public int borderWidth = 1;
    /** [Square brackets] around the item, in the label colour. */
    public boolean brackets;
    /** Your own text for the item's main label ("" keeps the usual one, like "FPS"). */
    public String customLabel = "";
    String mainLabel;   // the label customLabel replaces (noticed when it's first drawn)
    public static final int DEFAULT_RADIUS = 2;
    public static final int MAX_RADIUS = 8;
    static final float MIN_CHROMA_SPEED = 0.1f;
    static final float MAX_CHROMA_SPEED = 4f;
    static final int DEFAULT_BG_ALPHA = (Theme.HUD_BG >>> 24) & 0xFF;
    /** New HUD items start at half size: small and tidy, bigger is a scroll away. */
    public static final float DEFAULT_SCALE = 0.5f;
    static final float MIN_SCALE = 0.4f;
    static final float MAX_SCALE = 3f;
    private final float defaultFx;
    private final float defaultFy;

    // Where it was last drawn, for dragging in the HUD editor.
    int lastX = -1;
    int lastY = -1;
    int lastW;
    int lastH;

    protected HudModule(String id, String name, String description, boolean defaultOn, float fx, float fy) {
        super(id, name, description, Category.HUD, defaultOn);
        this.fx = fx;
        this.fy = fy;
        this.defaultFx = fx;
        this.defaultFy = fy;
    }

    /** Back to how it came: default place, size and colors. */
    public void resetStyle() {
        fx = defaultFx;
        fy = defaultFy;
        scale = DEFAULT_SCALE;
        textColor = 0;
        labelColor = 0;
        background = true;
        backgroundAlpha = DEFAULT_BG_ALPHA;
        shadow = true;
        chroma = false;
        chromaSpeed = 1f;
        outline = false;
        border = false;
        radius = DEFAULT_RADIUS;
        valueColors = false;
        backgroundColor = 0;
        borderColor = 0;
        borderWidth = 1;
        brackets = false;
        customLabel = "";
    }

    boolean styled() {
        return scale != DEFAULT_SCALE || textColor != 0 || labelColor != 0 || !background
                || backgroundAlpha != DEFAULT_BG_ALPHA || !shadow || chroma || outline || border
                || radius != DEFAULT_RADIUS || valueColors || backgroundColor != 0 || borderColor != 0
                || borderWidth != 1 || brackets || !customLabel.isEmpty();
    }

    void setScaleKeepingCorner(float s) {
        scale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, Math.round(s * 20) / 20f));  // 5% steps
    }

    public abstract int width(Draw d, Platform p);

    public abstract int height(Draw d, Platform p);

    public abstract void render(Draw d, Platform p, int x, int y);

    /** Whether this item has values that can be color-coded (good / okay / bad). */
    public boolean hasValueColors() {
        return false;
    }

    /** False when there's nothing to show right now (no effects, singleplayer ping...). */
    public boolean hasContent(Platform p) {
        return true;
    }

    /** Share a snapshot between visibility, layout and drawing, never across frames. */
    protected void prepare(Platform p) {
    }

    protected void finish() {
    }

    void renderAt(Draw d, Platform p, boolean editing) {
        try {
            prepare(p);
            boolean visible = hasContent(p);
            if (!visible && !editing) {
                lastX = lastY = -1;
                return;
            }
            layout(d, p, visible);
        } finally {
            finish();
        }
    }

    private void layout(Draw d, Platform p, boolean visible) {
        StyleDraw sd = new StyleDraw(d, this);
        int bw = brackets ? d.width("[") + 2 : 0;   // room for the brackets on each side
        int w = width(sd, p) + bw * 2;
        int h = height(sd, p);
        int sw = (int) Math.ceil(w * scale);
        int sh = (int) Math.ceil(h * scale);
        int x = Math.round(fx * Math.max(0, p.screenWidth() - sw));
        int y = Math.round(fy * Math.max(0, p.screenHeight() - sh));
        if (visible) {
            if (scale == 1f) {
                render(sd, p, x + bw, y);
                if (brackets) sd.brackets(x, y, w, h);
            } else {
                d.pushScale(x, y, scale);
                try {
                    render(sd, p, bw, 0);
                    if (brackets) sd.brackets(0, 0, w, h);
                } finally {
                    d.popScale();
                }
            }
        }
        lastX = x;
        lastY = y;
        lastW = sw;
        lastH = sh;
    }

    @Override
    public boolean hasPreview() {
        return true;
    }

    /** The item itself, as it looks with its current settings, centred in the box. */
    @Override
    public void preview(Draw d, Platform p, int x, int y, int w, int h, float t) {
        try {
            prepare(p);
            drawPreview(d, p, x, y, w, h);
        } finally {
            finish();
        }
    }

    private void drawPreview(Draw d, Platform p, int x, int y, int w, int h) {
        StyleDraw sd = new StyleDraw(d, this);
        int bw = brackets ? d.width("[") + 2 : 0;
        int iw = Math.max(1, width(sd, p) + bw * 2), ih = Math.max(1, height(sd, p));
        float s = Math.min(Math.max(1f, scale), Math.min((w - 16) / (float) iw, (h - 12) / (float) ih));
        s = Math.max(0.3f, Math.min(2.5f, s));
        int px = x + Math.round((w - iw * s) / 2), py = y + Math.round((h - ih * s) / 2);
        d.pushScale(px, py, s);
        try {
            render(sd, p, bw, 0);
            if (brackets) sd.brackets(0, 0, iw, ih);
        } finally {
            d.popScale();
        }
    }

    /** Where it was last drawn: x, y, width, height (GUI pixels). */
    public int[] drawnBox() {
        return new int[] {lastX, lastY, lastW, lastH};
    }

    boolean contains(int mx, int my) {
        return lastX >= 0 && mx >= lastX && mx < lastX + lastW && my >= lastY && my < lastY + lastH;
    }

    void moveTo(int x, int y, Platform p) {
        int freeW = Math.max(1, p.screenWidth() - lastW);
        int freeH = Math.max(1, p.screenHeight() - lastH);
        fx = Math.max(0f, Math.min(1f, x / (float) freeW));
        fy = Math.max(0f, Math.min(1f, y / (float) freeH));
    }

    // ---- shared look for HUD panels

    protected static void panel(Draw d, int x, int y, int w, int h) {
        d.roundRect(x, y, w, h, Theme.HUD_BG);  // StyleDraw applies the item's background setting
    }

    /** Draws "label value" with the label in the accent color. Returns the width. */
    protected static int labelled(Draw d, int x, int y, String label, String value) {
        d.text(label, x, y, Peregrine.get().accent(), true);  // StyleDraw recolors per item
        int lw = d.width(label + " ");
        d.text(value, x + lw, y, Theme.TEXT, true);
        return lw + d.width(value);
    }
}
