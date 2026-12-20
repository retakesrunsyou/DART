package net.peregrine.client.core.modules;

import net.peregrine.client.core.Platform;

public final class FpsHud extends LineHud {
    private final net.peregrine.client.core.settings.BoolSetting breakdown = add(
            new net.peregrine.client.core.settings.BoolSetting("drawn_fps", "Show drawn FPS alongside generated FPS", true));

    private final net.peregrine.client.core.settings.BoolSetting minimal = add(new net.peregrine.client.core.settings.BoolSetting("plain", "Number only (no drawn count)", false));

    private int lastDrawn, lastShown;
    private boolean lastBreakdown;
    private String text;

    public FpsHud() {
        super("fps", "FPS", "Frames per second", "FPS", true, 0f, 0f);
    }

    @Override
    String value(Platform p) {
        int drawn = p.fps(), shown = p.shownFps();
        boolean both = shown > 0 && breakdown.value && !minimal.value;
        if (text == null || drawn != lastDrawn || shown != lastShown || both != lastBreakdown) {
            lastDrawn = drawn;
            lastShown = shown;
            lastBreakdown = both;
            text = both ? shown + "  (" + drawn + " drawn)" : String.valueOf(shown > 0 ? shown : drawn);
        }
        return text;
    }

    @Override
    boolean rated() {
        return true;
    }

    @Override
    int rate(Platform p) {
        int f = lastDrawn;
        return f >= 60 ? 0 : f >= 30 ? 1 : 2;
    }
}
