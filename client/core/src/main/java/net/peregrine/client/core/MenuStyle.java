package net.peregrine.client.core;

/** The surfaces and controls shared by the in-game menu and its pages. */
final class MenuStyle {
    static final int WINDOW = 0xFC191A1D;
    static final int SIDE = 0xFF111215;
    static final int FIELD = 0xFF101114;
    static final int BORDER = 0xFF383A40;
    static final int ROW = 0xFF222327;
    static final int ROW_HOVER = 0xFF303136;
    static final int SECONDARY = 0xFFAEB0B8;
    static final int SUBTLE = 0xFF93969F;
    static final int DIVIDER = 0x16FFFFFF;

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

    /** Pause and home use the same hit geometry, text weight and icon alignment. */
    static void navigation(Draw d, TitleMenu.Button b, int color, boolean arrow) {
        int x = b.x, y = b.y, w = b.w, h = b.h;
        int iy = y + (h - 9) / 2;
        if (w < 24) {
            MenuIcons.draw(d, b.icon, x + (w - 9) / 2, iy, color);
            return;
        }
        Icons icon = switch (b.icon) {
            case "grid" -> Icons.GRID;
            case "sliders" -> Icons.SLIDERS;
            case "shirt" -> Icons.SHIRT;
            case "layers" -> Icons.NEWS;
            default -> null;
        };
        if (icon == null) MenuIcons.draw(d, b.icon, x + 7, iy, color);
        else icon.draw(d, x + 6, y + (h - 11) / 2, 11, color);
        boolean chevron = arrow && h >= 19 && w > 90;
        int room = w - (chevron ? 38 : 26);
        if (h >= 19 && d.labelWidth(b.label) <= room) {
            d.label(b.label, x + 21, y + (h - 9) / 2 + 1, color);
        } else {
            d.text(d.trim(b.label, room), x + 21, y + (h - d.lineHeight()) / 2 + 1, color, false);
        }
        if (chevron) {
            MenuIcons.draw(d, "chevron", x + w - 13, iy, Theme.withAlpha(color, Math.round(0x85 + 0x7A * b.glow)));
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

    /** Exponential response gives the same travel at high and low frame rates. */
    static float follow(float current, float target, float rate, float dt) {
        float delta = target - current;
        if (Math.abs(delta) < 0.003f) {
            return target;
        }
        return target - delta * (float) Math.exp(-rate * dt);
    }

    static void toggle(Draw d, int x, int y, int w, int h, float on, int accent, boolean hover) {
        int off = hover ? 0xFF595B62 : 0xFF404148;
        int track = Theme.mix(off, accent, on);
        int radius = h / 2;
        int left = x + 2 + Math.round(on * (w - h));
        int thumb = Theme.mix(hover ? Theme.TEXT : 0xFFD2D3DA, Theme.onColor(accent), on);
        if (d.hasTextures()) {
            String circle = Art.round(radius);
            d.texture(circle, x, y, radius, h, 0, 0, 0.5f, 1, track);
            d.rect(x + radius, y, w - radius * 2, h, track);
            d.texture(circle, x + w - radius, y, radius, h, 0.5f, 0, 1, 1, track);
            d.texture(Art.round(radius - 2), left, y + 2, h - 4, h - 4, 0, 0, 1, 1, thumb);
        } else {
            d.roundRect(x, y, w, h, radius, track);
            d.roundRect(left, y + 2, h - 4, h - 4, radius - 2, thumb);
        }
    }

    static void slider(Draw d, int x, int y, int w, float fraction, int accent, boolean focused) {
        int fill = Math.round(Math.max(0f, Math.min(1f, fraction)) * w);
        d.rect(x, y - 1, w, 2, 0xFF44464E);
        if (fill > 0) {
            d.rect(x, y - 1, fill, 2, accent);
        }
        int cx = x + fill;
        if (focused) {
            d.roundRect(cx - 7, y - 7, 14, 14, 7, Theme.withAlpha(accent, 0x2C));
        }
        d.roundRect(cx - 5, y - 5, 10, 10, 5, FIELD);
        d.roundRect(cx - 4, y - 4, 8, 8, 4, focused ? accent : Theme.TEXT);
    }
}
