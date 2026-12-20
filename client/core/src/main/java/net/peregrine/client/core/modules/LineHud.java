package net.peregrine.client.core.modules;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.settings.ChoiceSetting;
import net.peregrine.client.core.settings.SliderSetting;

/** A one-line HUD item: "Label value". Hidden when value() returns null. */
abstract class LineHud extends SampledHud<String> {

    private final String label;
    /** How the line reads: "FPS 120", "120", "FPS: 120" or "[FPS: 120]". */
    private final ChoiceSetting style = add(new ChoiceSetting("style", "Style", 0,
            "Label value", "Value only", "Label: value", "[Label: value]"));

    private final ChoiceSetting textCase = add(new ChoiceSetting("case", "Text case", 0, "Normal", "UPPERCASE", "lowercase"));
    private final SliderSetting refresh = add(new SliderSetting("refresh", "Refresh every", 0f, 1000f, 50f, 0f, "%.0f ms")
            .withText(v -> v <= 0f ? "Every frame" : String.format("%.0f ms", v)));
    private String cached;
    private long cachedAt;
    private int renderedStyle = -1, renderedCase;
    private String renderedValue, renderedHead, renderedPrefix, renderedTail, renderedLine;

    LineHud(String id, String name, String description, String label, float fx, float fy) {
        this(id, name, description, label, false, fx, fy);
    }

    LineHud(String id, String name, String description, String label, boolean defaultOn, float fx, float fy) {
        super(id, name, description, defaultOn, fx, fy);
        this.label = label;
    }

    /** The label part as shown in the chosen style ("" for value only). */
    private String head() {
        switch (style.index) {
            case 1: return "";
            case 2: return label + ":";
            case 3: return "[" + label + ":";
            default: return label;
        }
    }

    private String line(String v) {
        if (renderedStyle != style.index || renderedCase != textCase.index || !v.equals(renderedValue)) {
            renderedStyle = style.index;
            renderedCase = textCase.index;
            renderedValue = v;
            renderedHead = cased(head());
            renderedPrefix = renderedHead.isEmpty() ? "" : renderedHead + " ";
            renderedTail = cased(style.index == 3 ? v + "]" : v);
            renderedLine = renderedPrefix + renderedTail;
        }
        return renderedLine;
    }

    private String cased(String t) {
        return textCase.index == 1 ? t.toUpperCase(java.util.Locale.ROOT)
                : textCase.index == 2 ? t.toLowerCase(java.util.Locale.ROOT) : t;
    }

    /** The value, held for the chosen refresh time so fast-changing numbers stay readable. */
    @Override
    protected String sample(Platform p) {
        if (refresh.value <= 0f) {
            cachedAt = 0;
            return value(p);
        }
        long now = System.nanoTime();
        if (cachedAt == 0 || now - cachedAt >= (long) refresh.value * 1_000_000L) {
            cached = value(p);
            cachedAt = now;
        }
        return cached;
    }

    @Override
    protected void onDisable() {
        cached = null;
        cachedAt = 0;
    }

    @Override
    public void onDisconnect() {
        onDisable();
    }

    /** The text after the label, or null for nothing to show right now. */
    abstract String value(Platform p);

    /** How good the value is: 0 good, 1 okay, 2 bad, -1 not rated (for color-coded values). */
    int rate(Platform p) {
        return -1;
    }

    /** Items that rate their value say so here, so the HUD editor offers color-coded values. */
    boolean rated() {
        return false;
    }

    @Override
    public boolean hasValueColors() {
        return rated();
    }

    private int valueColor(Platform p) {
        if (!valueColors) {
            return net.peregrine.client.core.Theme.TEXT;
        }
        switch (rate(p)) {
            case 0: return net.peregrine.client.core.Theme.GOOD;
            case 1: return net.peregrine.client.core.Theme.OK;
            case 2: return net.peregrine.client.core.Theme.BAD;
            default: return net.peregrine.client.core.Theme.TEXT;
        }
    }

    /** Color for the label; 0 = the accent (and the item's own label color). */
    int labelColor(Platform p) {
        return 0;
    }

    private String shown(Platform p) {
        String v = current(p);
        return v == null ? "-" : v;
    }

    @Override
    public boolean hasContent(Platform p) {
        return current(p) != null;
    }

    @Override
    public int width(Draw d, Platform p) {
        return d.width(line(shown(p))) + 8;
    }

    @Override
    public int height(Draw d, Platform p) {
        return d.lineHeight() + 6;
    }

    @Override
    public void render(Draw d, Platform p, int x, int y) {
        String v = current(p);
        if (v == null) {
            return;
        }
        panel(d, x, y, d.width(line(v)) + 8, height(d, p));
        int c = labelColor(p);
        int tx = x + 4;
        int vc = valueColor(p);
        if (!renderedHead.isEmpty()) {
            d.text(renderedHead, tx, y + 4, c == 0 ? net.peregrine.client.core.Peregrine.get().accent() : c, true);
            tx += d.width(renderedPrefix);
        }
        d.text(renderedTail, tx, y + 4, vc, true);
    }
}
