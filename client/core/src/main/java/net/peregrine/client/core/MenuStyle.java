package net.peregrine.client.core;

/** The surfaces and controls shared by the in-game menu and its pages. */
final class MenuStyle {
    static final int WINDOW = 0xFC191919;
    static final int FIELD = 0xFF131313;
    static final int BORDER = 0xFF393939;
    static final int ROW = 0xFF232323;
    static final int ROW_HOVER = 0xFF303030;

    private MenuStyle() {
    }

    static void panel(Draw d, int x, int y, int w, int h, int fill) {
        d.roundRect(x, y, w, h, 3, fill);
        d.roundOutline(x, y, w, h, 3, BORDER);
    }

    static void button(Draw d, int x, int y, int w, int h, boolean primary, float hover, int accent) {
        button(d, x, y, w, h, primary, hover, accent, false);
    }

    static void button(Draw d, int x, int y, int w, int h, boolean primary, float hover, int accent, boolean pressed) {
        if (primary) {
            flat(d, x, y, w, h, accent, Theme.mix(accent, 0xFFABAAA7, 0.24f), accent, hover, pressed);
        } else {
            flat(d, x, y, w, h, ROW, ROW_HOVER, BORDER, hover, pressed);
        }
    }

    /** A flat rounded button: a face that lightens on hover, a hairline edge, nothing else. */
    static void flat(Draw d, int x, int y, int w, int h, int face, int faceHover, int edge, float hover, boolean pressed) {
        if (w < 6 || h < 6) {
            d.rect(x, y, w, h, face);
            return;
        }
        int fill = Theme.mix(face, faceHover, hover);
        if (pressed) {
            fill = Theme.mix(fill, 0xFF000000, 0.16f);
        }
        d.roundRect(x, y, w, h, 3, fill);
        d.roundOutline(x, y, w, h, 3, Theme.mix(edge, Theme.withAlpha(0xFFFFFF, 0x4A), hover * ((edge >>> 24) < 0xF0 ? 1f : 0f)));
    }

    /** The old name, kept for callers that pass their own face colour (the pause menu's Leave). */
    static void block(Draw d, int x, int y, int w, int h, int face, float hover, boolean pressed) {
        flat(d, x, y, w, h, face, Theme.mix(face, 0xFFFFFFFF, 0.12f), Theme.withAlpha(0xFFFFFF, 0x26), hover, pressed);
    }

    static void toggle(Draw d, int x, int y, int w, int h, float on, int accent, boolean hover) {
        int track = Theme.mix(hover ? 0xFF535353 : 0xFF3A3A3A, accent, on);
        d.roundRect(x, y, w, h, h / 2, track);
        int knob = h - 4;
        int kx = x + 2 + Math.round(on * (w - h));
        d.roundRect(kx, y + 2, knob, knob, knob / 2, Theme.mix(0xFFD2D0CD, Theme.onColor(accent), on));
    }

    static void slider(Draw d, int x, int y, int w, float fraction, int accent, boolean focused) {
        int fill = Math.round(Math.max(0f, Math.min(1f, fraction)) * w);
        d.roundRect(x, y - 1, w, 3, 1, BORDER);
        if (fill > 0) {
            d.roundRect(x, y - 1, fill, 3, 1, accent);
        }
        int cx = x + fill;
        if (focused) {
            d.roundOutline(cx - 6, y - 6, 13, 13, 6, Theme.withAlpha(accent, 0x80));
        }
        d.roundRect(cx - 4, y - 4, 9, 9, 4, 0xFF131313);
        d.roundRect(cx - 3, y - 3, 7, 7, 3, Theme.TEXT);
    }
}
