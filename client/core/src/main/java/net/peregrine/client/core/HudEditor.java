package net.peregrine.client.core;

import java.util.List;

/**
 * The HUD editor (Edit HUD in the Right Shift menu):
 *
 *  - drag any HUD item anywhere; it snaps to the screen's centre lines and edges
 *  - drag the corner handle, or scroll over an item, to make it bigger or smaller
 *  - right-click an item for its style: size, text and label colours, RGB text,
 *    background on/off and how see-through it is, text shadow, reset or hide
 *  - right-click empty space for Reset all and Done; Esc or Enter saves and leaves
 *
 * HUD items live in screen (GUI) pixels. The editor's own buttons and panel are
 * drawn at the menu's finer scale (k), so they stay small and tidy.
 */
final class HudEditor {

    private enum Drag { NONE, MOVE, RESIZE, SIZE_SLIDER, ALPHA_SLIDER, SPEED_SLIDER, RADIUS_SLIDER, PICK_SV, PICK_HUE }

    /** Colour choices; 0 means "default" (white text, accent labels). */
    static final int[] COLORS = {
        0, 0xFFFFFFFF, 0xFFAAB0BD, 0xFFFF5C5C, 0xFFFFA54F, 0xFFFFE066,
        0xFF6BE38B, 0xFF5CE1E6, 0xFF6FA8FF, 0xFFFF7AD9,
    };

    private static final int SNAP = 4;
    private static final int TOOL_W = 49, TOOL_H = 18, TOOL_GAP = 4;
    private static final int HANDLE = 6;
    private static final int PANEL_W = 136;
    private static final int SW = 9;       // colour swatch size (the last one opens the colour picker)
    private static final int SW_GAP = 2;

    private final Peregrine pc;
    private HudModule selected;
    private boolean styleOpen;
    private Drag drag = Drag.NONE;
    private int dragDX, dragDY;
    private float baseW, baseH;   // the selected item's size at 100%, while resizing
    private int anchorX, anchorY; // its top-left, kept still while resizing
    private int guideX = -1, guideY = -1;
    private int snapGuide;
    private boolean grid = true;
    private boolean exit;
    private float k = 1f;

    // Layout from the last frame (UI units = screen / k), for clicks.
    private int doneX, doneY, doneW, doneH;   // the Back button when not in a world
    private boolean menuOpen;                 // right-click on empty space
    private int menuX, menuY;
    private static final int MENU_W = 92, MENU_ROW = 15;
    private static final String[] MENU_ITEMS = {"Done", "Reset all items"};
    private int panelX, panelY, panelH;
    private int panelY0, panelSw;
    private float panelScale;
    private HudModule panelFor;
    private int closeX, closeY;
    private int sizeY, textY, labelY, chromaY, speedY, bgY, alphaY, shadowY, outlineY, borderY, radiusY, valuesY, buttonsY;
    private int sliderX, sliderW;

    HudEditor(Peregrine pc) {
        this.pc = pc;
    }

    void open() {
        panelFor = null;
        selected = null;
        styleOpen = false;
        menuOpen = false;
        picking = null;
        drag = Drag.NONE;
        exit = false;
        guideX = guideY = -1;
        openedAt = System.currentTimeMillis();
    }

    private long openedAt;
    // The colour picker: which colour it edits ("text" / "label", null when closed) and the colour as HSV.
    private String picking;
    private float pickH, pickS = 1f, pickV = 1f;
    private int pickX, pickY;
    private static final int PICK_W = 112, PICK_H = 92, SV_W = 80, SV_H = 60;
    private int toolsX, toolsY;
    private boolean toolsVisible;

    /** Opens with one item picked and its style panel showing (from its settings page). */
    void openFor(HudModule h) {
        open();
        if (h.enabled()) {
            selected = h;
            styleOpen = true;
        }
    }

    boolean wantsExit() {
        boolean e = exit;
        exit = false;
        return e;
    }

    boolean styleOpen() {
        return styleOpen && selected != null;
    }

    HudModule selected() {
        return selected;
    }

    private static boolean in(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private int ui(int screen) {
        return Math.round(screen / k);
    }

    private int screen(int ui) {
        return Math.round(ui * k);
    }

    // ------------------------------------------------------------ drawing

    void render(Draw d, int mx, int my, float k) {
        this.k = k;
        Platform p = pc.platform();
        int a = pc.accent();
        int sw = p.screenWidth();
        int sh = p.screenHeight();
        if (!p.inWorld()) {
            renderNoWorld(d, mx, my, a);
            return;
        }
        if (selected != null && !selected.enabled()) {
            selected = null;
            styleOpen = false;
        }

        if (grid) {
            int step = Math.max(12, Math.round(16 * k));
            int cx = sw / 2, cy = sh / 2;
            for (int x = cx % step; x < sw; x += step) {
                d.rect(x, 0, 1, sh, x == cx ? 0x46FFFFFF : (x - cx) % (step * 4) == 0 ? 0x23FFFFFF : 0x11FFFFFF);
            }
            for (int y = cy % step; y < sh; y += step) {
                d.rect(0, y, sw, 1, y == cy ? 0x46FFFFFF : (y - cy) % (step * 4) == 0 ? 0x23FFFFFF : 0x11FFFFFF);
            }
        }
        if (guideX >= 0) {
            d.rect(Math.min(guideX, sw - 1), 0, 1, sh, Theme.withAlpha(a, 0xDC));
        }
        if (guideY >= 0) {
            d.rect(0, Math.min(guideY, sh - 1), sw, 1, Theme.withAlpha(a, 0xDC));
        }

        HudModule hover = itemAt(mx, my);
        for (Module m : pc.modules()) {
            if (!(m instanceof HudModule) || !m.enabled()) {
                continue;
            }
            HudModule h = (HudModule) m;
            if (h.lastX < 0) {
                continue;
            }
            boolean sel = h == selected;
            boolean hot = h == hover && drag == Drag.NONE;
            if (!h.hasContent(p)) {
                // Nothing to show yet (like ping in singleplayer): label the box so it isn't blank.
                d.roundRect(h.lastX, h.lastY, h.lastW, h.lastH, Theme.withAlpha(Theme.PANEL, 0x90));
                String label = d.trim(h.name, Math.max(0, h.lastW - 4));
                d.text(label, h.lastX + (h.lastW - d.width(label)) / 2,
                        h.lastY + (h.lastH - d.lineHeight()) / 2 + 1, Theme.MUTED, false);
            }
            if (sel || hot) {
                d.roundRect(h.lastX, h.lastY, h.lastW, h.lastH, Theme.withAlpha(a, sel ? 0x22 : 0x16));
            }
            d.roundOutline(h.lastX, h.lastY, h.lastW, h.lastH,
                    sel ? a : hot ? Theme.withAlpha(a, 0xB0) : Theme.withAlpha(a, 0x48));
            if (sel) {
                int hx = h.lastX + h.lastW - HANDLE / 2 - 1;
                int hy = h.lastY + h.lastH - HANDLE / 2 - 1;
                d.rect(hx - 1, hy - 1, HANDLE + 2, HANDLE + 2, 0xFFFFFFFF);
                d.rect(hx, hy, HANDLE, HANDLE, a);
            }
        }

        // Names and sizes are UI chrome: drawn at the finer menu scale.
        d.pushScale(0, 0, k);
        HudModule tag = selected != null ? selected : hover;
        if (tag != null && tag.lastX >= 0) {
            String text = tag.name + (tag.scale != 1f ? "  " + Math.round(tag.scale * 100) + "%" : "");
            int tw = d.width(text) + 8;
            int tx = Math.max(2, Math.min(ui(tag.lastX), ui(sw) - tw - 2));
            int ty = ui(tag.lastY) - 13;
            if (ty < 2) {
                ty = ui(tag.lastY + tag.lastH) + 2;
            }
            ty = Math.max(2, Math.min(ty, ui(sh) - 13));
            d.roundRect(tx, ty, tw, 11, a);
            d.text(text, tx + 4, ty + 2, Theme.onColor(a), false);
        }
        toolsVisible = drag == Drag.NONE && !menuOpen && !styleOpen();
        if (toolsVisible) {
            int usw = ui(sw), ush = ui(sh);
            toolsX = (usw - 2 * TOOL_W - TOOL_GAP) / 2;
            toolsY = ush - TOOL_H - 8;
            tool(d, grid ? "Grid on" : "Grid off", toolsX, mx, my, false, a);
            tool(d, "Done", toolsX + TOOL_W + TOOL_GAP, mx, my, true, a);
            long age = System.currentTimeMillis() - openedAt;
            if (age < 7000) {
                float t = age < 5500 ? 1f : 1f - (age - 5500) / 1500f;
                String tip = d.trim("Drag to move  ·  Scroll to resize  ·  Right-click for style", usw - 24);
                int tw = d.width(tip) + 14;
                int ty = toolsY - 17;
                d.roundRect((usw - tw) / 2, ty, tw, 13, 6, Theme.withAlpha(0xFF0B0D11, Math.round(0xB0 * t)));
                d.text(tip, (usw - tw) / 2 + 7, ty + 3, Theme.withAlpha(Theme.MUTED, Math.max(4, Math.round(0xFF * t))), false);
            }
        }
        if (styleOpen()) {
            renderPanel(d, mx, my, a, sw, sh);
            if (picking != null) {
                renderPicker(d, ui(mx), ui(my), a);
            }
        } else {
            picking = null;
        }
        if (menuOpen) {
            renderMenu(d, mx, my, a);
        }
        d.popScale();
    }

    private void tool(Draw d, String label, int x, int mx, int my, boolean primary, int accent) {
        boolean hover = in(ui(mx), ui(my), x, toolsY, TOOL_W, TOOL_H);
        MenuStyle.button(d, x, toolsY, TOOL_W, TOOL_H, primary, hover ? 1f : 0f, accent);
        d.text(label, x + (TOOL_W - d.width(label)) / 2, toolsY + (TOOL_H - d.lineHeight()) / 2,
                primary ? Theme.onColor(accent) : Theme.TEXT, false);
    }

    private void renderNoWorld(Draw d, int mx, int my, int a) {
        Platform p = pc.platform();
        d.pushScale(0, 0, k);
        int sw = ui(p.screenWidth());
        int sh = ui(p.screenHeight());
        String line1 = "Join a world to arrange your HUD";
        String line2 = "HUD items show up in game";
        int w = Math.max(d.width(line1), d.width(line2)) + 36;
        int h = 72;
        int x = (sw - w) / 2;
        int y = (sh - h) / 2;
        MenuStyle.panel(d, x, y, w, h, MenuStyle.WINDOW);
        d.rect(x + 2, y, w - 4, 1, a);
        d.text(line1, x + (w - d.width(line1)) / 2, y + 14, Theme.TEXT, false);
        d.text(line2, x + (w - d.width(line2)) / 2, y + 27, Theme.MUTED, false);
        String back = "Back";
        doneW = d.width(back) + 22;
        doneH = 15;
        doneX = x + (w - doneW) / 2;
        doneY = y + h - doneH - 10;
        boolean hover = in(ui(mx), ui(my), doneX, doneY, doneW, doneH);
        d.roundRect(doneX, doneY, doneW, doneH, Theme.withAlpha(a, hover ? 0xFF : 0xDD));
        d.text(back, doneX + 11, doneY + 4, 0xFF15171C, false);
        d.popScale();
    }

    /** The small menu from right-clicking empty space. */
    private void renderMenu(Draw d, int mx, int my, int a) {
        int umx = ui(mx), umy = ui(my);
        int h = MENU_ITEMS.length * MENU_ROW + 4;
        menuX = Math.min(menuX, ui(pc.platform().screenWidth()) - MENU_W - 2);
        menuY = Math.min(menuY, ui(pc.platform().screenHeight()) - h - 2);
        MenuStyle.panel(d, menuX, menuY, MENU_W, h, MenuStyle.WINDOW);
        for (int i = 0; i < MENU_ITEMS.length; i++) {
            int y = menuY + 2 + i * MENU_ROW;
            boolean hv = in(umx, umy, menuX + 2, y, MENU_W - 4, MENU_ROW);
            if (hv) {
                d.roundRect(menuX + 2, y, MENU_W - 4, MENU_ROW, Theme.withAlpha(a, 0x30));
            }
            d.text(MENU_ITEMS[i], menuX + 8, y + 4, hv ? Theme.TEXT : Theme.MUTED, false);
        }
        String esc = "Esc";
        d.text(esc, menuX + MENU_W - 8 - d.width(esc), menuY + 6, Theme.FAINT, false);
    }

    private void layoutPanel(int screenW, int screenH) {
        HudModule s = selected;
        panelH = 166 + (s.chroma ? 18 : 0) + (s.background ? 18 : 0) + 16 + 16 + 20 + (s.hasValueColors() ? 16 : 0);
        int sw = ui(screenW), sh = ui(screenH);
        // The panel stays put while the item's text changes width (like FPS going
        // from 99 to 100); it only follows when the item is moved or resized.
        if (s != panelFor || drag == Drag.MOVE || drag == Drag.RESIZE || (s.scale != panelScale && drag != Drag.SIZE_SLIDER) || panelSw != sw) {
            int right = ui(s.lastX + s.lastW) + 8;
            int left = ui(s.lastX) - 8 - PANEL_W;
            panelX = right + PANEL_W <= sw - 4 ? right : Math.max(4, left);
            panelY0 = ui(s.lastY);
            panelFor = s;
            panelScale = s.scale;
            panelSw = sw;
        }
        panelY = Math.max(32, Math.min(panelY0, sh - panelH - 4));
        int y = panelY + 24;
        sizeY = y;
        y += 24;
        textY = y;
        y += 24;
        labelY = y;
        y += 24;
        chromaY = y;
        y += 16;
        if (s.chroma) {
            speedY = y;
            y += 18;
        } else {
            speedY = -1000;
        }
        bgY = y;
        y += 16;
        if (s.background) {
            alphaY = y;
            y += 18;
        } else {
            alphaY = -1000;
        }
        shadowY = y;
        y += 16;
        outlineY = y;
        y += 16;
        borderY = y;
        y += 16;
        radiusY = y;
        y += 20;
        if (s.hasValueColors()) {
            valuesY = y;
            y += 16;
        } else {
            valuesY = -1000;
        }
        y += 2;
        buttonsY = y;
        sliderX = panelX + 8;
        sliderW = PANEL_W - 16;
        closeX = panelX + PANEL_W - 14;
        closeY = panelY + 8;
    }

    private void renderPanel(Draw d, int mx, int my, int a, int screenW, int screenH) {
        layoutPanel(screenW, screenH);
        int umx = ui(mx), umy = ui(my);
        HudModule s = selected;
        int x = panelX, w = PANEL_W;
        MenuStyle.panel(d, x, panelY, w, panelH, MenuStyle.WINDOW);
        d.rect(x + 2, panelY, w - 4, 1, a);
        d.text(d.trim(s.name, w - 30), x + 8, panelY + 8, Theme.TEXT, false);
        boolean ch = in(umx, umy, closeX - 3, closeY - 3, 12, 12);
        int xc = ch ? Theme.TEXT : Theme.MUTED;
        for (int i = 0; i < 6; i++) {
            d.rect(closeX + i, closeY + i, 1, 1, xc);
            d.rect(closeX + 5 - i, closeY + i, 1, 1, xc);
        }
        d.rect(x + 1, panelY + 20, w - 2, 1, Theme.HAIRLINE);

        // Size
        float t = (s.scale - HudModule.MIN_SCALE) / (HudModule.MAX_SCALE - HudModule.MIN_SCALE);
        String pct = Math.round(s.scale * 100) + "%";
        d.text("Size", x + 8, sizeY, Theme.MUTED, false);
        d.text(pct, x + w - 8 - d.width(pct), sizeY, Theme.TEXT, false);
        slider(d, sizeY + 11, t, a);

        swatchRow(d, "Text", textY, s.textColor, Theme.TEXT, umx, umy, a);
        swatchRow(d, "Labels", labelY, s.labelColor, a, umx, umy, a);

        toggleRow(d, "RGB text", chromaY, s.chroma, a);
        if (s.chroma) {
            d.text("Speed", x + 8, speedY, Theme.MUTED, false);
            String sp = String.format("%.1fx", s.chromaSpeed);
            d.text(sp, x + w - 8 - d.width(sp), speedY, Theme.TEXT, false);
            slider(d, speedY + 10, (s.chromaSpeed - HudModule.MIN_CHROMA_SPEED)
                    / (HudModule.MAX_CHROMA_SPEED - HudModule.MIN_CHROMA_SPEED), a);
        }
        toggleRow(d, "Background", bgY, s.background, a);
        if (s.background) {
            d.text("Opacity", x + 8, alphaY, Theme.MUTED, false);
            String op = Math.round(s.backgroundAlpha * 100 / 255f) + "%";
            d.text(op, x + w - 8 - d.width(op), alphaY, Theme.TEXT, false);
            slider(d, alphaY + 10, s.backgroundAlpha / 255f, a);
        }
        toggleRow(d, "Text shadow", shadowY, s.shadow, a);
        toggleRow(d, "Text outline", outlineY, s.outline, a);
        toggleRow(d, "Border", borderY, s.border, a);
        d.text("Corners", x + 8, radiusY, Theme.MUTED, false);
        String rr = s.radius == 0 ? "Square" : s.radius + " px";
        d.text(rr, x + w - 8 - d.width(rr), radiusY, Theme.TEXT, false);
        slider(d, radiusY + 10, s.radius / (float) HudModule.MAX_RADIUS, a);
        if (s.hasValueColors()) {
            toggleRow(d, "Color-coded values", valuesY, s.valueColors, a);
        }

        int bw = (w - 20) / 2;
        boolean rh = in(umx, umy, x + 8, buttonsY, bw, 14);
        d.roundRect(x + 8, buttonsY, bw, 14, rh ? Theme.ROW_HOVER : 0x00000000);
        d.roundOutline(x + 8, buttonsY, bw, 14, rh ? Theme.MUTED : Theme.HAIRLINE);
        d.text("Reset", x + 8 + (bw - d.width("Reset")) / 2, buttonsY + 3, Theme.TEXT, false);
        int hx = x + 12 + bw;
        boolean hh = in(umx, umy, hx, buttonsY, bw, 14);
        d.roundRect(hx, buttonsY, bw, 14, Theme.withAlpha(Theme.BAD, hh ? 0x40 : 0x18));
        d.roundOutline(hx, buttonsY, bw, 14, Theme.withAlpha(Theme.BAD, hh ? 0xFF : 0x90));
        d.text("Hide", hx + (bw - d.width("Hide")) / 2, buttonsY + 3, Theme.BAD, false);
    }

    private void slider(Draw d, int y, float t, int a) {
        MenuStyle.slider(d, sliderX, y + 1, sliderW, t, a, false);
    }

    private void swatchRow(Draw d, String label, int y, int current, int def, int umx, int umy, int a) {
        d.text(label, panelX + 8, y, Theme.MUTED, false);
        int sy = y + 10;
        for (int i = 0; i < COLORS.length; i++) {
            int sx = sliderX + i * (SW + SW_GAP);
            int c = COLORS[i] == 0 ? def : COLORS[i];
            boolean chosen = COLORS[i] == current;
            boolean hover = in(umx, umy, sx, sy, SW, SW);
            if (chosen || hover) {
                d.roundOutline(sx - 1, sy - 1, SW + 2, SW + 2, chosen ? 0xFFFFFFFF : 0x80FFFFFF);
            }
            d.rect(sx + 1, sy + 1, SW - 2, SW - 2, c);
            if (COLORS[i] == 0) {  // "default": marked with a small dot
                d.rect(sx + SW / 2 - 1, sy + SW / 2 - 1, 2, 2, 0xFF15171C);
            }
        }
        // the last swatch: any colour you like (a rainbow; your own colour once picked)
        int sx = sliderX + COLORS.length * (SW + SW_GAP);
        boolean custom = current != 0 && !isPreset(current);
        boolean hover = in(umx, umy, sx, sy, SW, SW);
        if (custom || hover) {
            d.roundOutline(sx - 1, sy - 1, SW + 2, SW + 2, custom ? 0xFFFFFFFF : 0x80FFFFFF);
        }
        if (custom) {
            d.rect(sx + 1, sy + 1, SW - 2, SW - 2, current);
        } else {
            for (int i = 0; i < SW - 2; i++) {
                d.rect(sx + 1 + i, sy + 1, 1, SW - 2, hsv(i / (float) (SW - 2), 0.85f, 1f));
            }
        }
    }

    private static boolean isPreset(int c) {
        for (int p : COLORS) {
            if (p == c) {
                return true;
            }
        }
        return false;
    }

    static int hsv(float h, float s, float v) {
        return 0xFF000000 | (java.awt.Color.HSBtoRGB(h, s, v) & 0xFFFFFF);
    }

    // ------------------------------------------------------------ colour picker

    private void openPicker(String which) {
        int c = which.equals("text") ? selected.textColor : selected.labelColor;
        if (c == 0) {
            c = which.equals("text") ? 0xFFFFFFFF : pc.accent();
        }
        float[] hsb = java.awt.Color.RGBtoHSB((c >> 16) & 0xFF, (c >> 8) & 0xFF, c & 0xFF, null);
        pickH = hsb[0];
        pickS = hsb[1];
        pickV = hsb[2];
        picking = which;
        pickY = Math.max(4, (which.equals("text") ? textY : labelY) - 10);
        pickX = panelX + PANEL_W + 6;
        if (pickX + PICK_W > ui(pc.platform().screenWidth()) - 4) {
            pickX = panelX - PICK_W - 6;
        }
    }

    private void applyPick() {
        int c = hsv(pickH, pickS, pickV);
        if (isPreset(c)) {
            c ^= 0x000001;   // a picked colour is never mistaken for one of the swatches
        }
        if ("text".equals(picking)) {
            selected.textColor = c;
        } else if ("label".equals(picking)) {
            selected.labelColor = c;
        }
        pc.markDirty();
    }

    private void renderPicker(Draw d, int umx, int umy, int a) {
        int x = pickX, y = pickY;
        MenuStyle.panel(d, x, y, PICK_W, PICK_H, MenuStyle.WINDOW);
        int sx = x + 6, sy = y + 6;
        // saturation across, brightness down, in small cells
        int cell = 2;
        for (int cx = 0; cx < SV_W; cx += cell) {
            for (int cy = 0; cy < SV_H; cy += cell) {
                d.rect(sx + cx, sy + cy, cell, cell, hsv(pickH, cx / (float) SV_W, 1f - cy / (float) SV_H));
            }
        }
        int kx = sx + Math.round(pickS * (SV_W - 1)), ky = sy + Math.round((1f - pickV) * (SV_H - 1));
        d.outline(kx - 2, ky - 2, 5, 5, 0xFFFFFFFF);
        d.outline(kx - 3, ky - 3, 7, 7, 0x90000000);
        // hue, top to bottom
        int hx = sx + SV_W + 6;
        for (int cy = 0; cy < SV_H; cy += cell) {
            d.rect(hx, sy + cy, 12, cell, hsv(cy / (float) SV_H, 1f, 1f));
        }
        int hy = sy + Math.round(pickH * (SV_H - 1));
        d.rect(hx - 1, hy - 1, 14, 3, 0xFFFFFFFF);
        d.rect(hx, hy, 12, 1, 0xFF000000);
        // the colour and its code, and Done
        int c = hsv(pickH, pickS, pickV);
        int by = sy + SV_H + 6;
        d.roundRect(sx, by, 14, 14, 3, c);
        d.roundOutline(sx, by, 14, 14, 3, 0x40FFFFFF);
        d.text(String.format("#%06X", c & 0xFFFFFF), sx + 19, by + 3, Theme.TEXT, false);
        int dw = 30, dx = x + PICK_W - 6 - dw;
        boolean dh = in(umx, umy, dx, by, dw, 14);
        d.roundRect(dx, by, dw, 14, 4, dh ? Theme.withAlpha(a, 0xF0) : Theme.withAlpha(a, 0xB0));
        d.text("Done", dx + (dw - d.width("Done")) / 2, by + 3, Theme.onColor(a), false);
    }

    /** A click while the picker is open: true if the picker used it. */
    private boolean clickPicker(int umx, int umy) {
        if (!in(umx, umy, pickX, pickY, PICK_W, PICK_H)) {
            picking = null;   // a click elsewhere closes it (and is used for nothing else)
            return true;
        }
        int sx = pickX + 6, sy = pickY + 6;
        if (in(umx, umy, sx - 2, sy - 2, SV_W + 4, SV_H + 4)) {
            drag = Drag.PICK_SV;
            pickTo(umx, umy);
        } else if (in(umx, umy, sx + SV_W + 4, sy - 2, 16, SV_H + 4)) {
            drag = Drag.PICK_HUE;
            pickTo(umx, umy);
        } else if (in(umx, umy, pickX + PICK_W - 36, sy + SV_H + 6, 30, 14)) {
            picking = null;
        }
        return true;
    }

    private void pickTo(int umx, int umy) {
        int sx = pickX + 6, sy = pickY + 6;
        if (drag == Drag.PICK_SV) {
            pickS = Math.max(0f, Math.min(1f, (umx - sx) / (float) (SV_W - 1)));
            pickV = 1f - Math.max(0f, Math.min(1f, (umy - sy) / (float) (SV_H - 1)));
        } else {
            pickH = Math.max(0f, Math.min(0.999f, (umy - sy) / (float) (SV_H - 1)));
        }
        applyPick();
    }

    private void toggleRow(Draw d, String label, int y, boolean on, int a) {
        d.text(label, panelX + 8, y, Theme.MUTED, false);
        int tx = panelX + PANEL_W - 8 - 18;
        MenuStyle.toggle(d, tx, y - 2, 18, 10, on ? 1f : 0f, a, false);
    }

    // ------------------------------------------------------------ input (screen coordinates)

    private HudModule itemAt(int mx, int my) {
        List<Module> mods = pc.modules();
        for (int i = mods.size() - 1; i >= 0; i--) {  // topmost first
            Module m = mods.get(i);
            if (m instanceof HudModule && m.enabled() && ((HudModule) m).contains(mx, my)) {
                return (HudModule) m;
            }
        }
        return null;
    }

    private boolean onHandle(int mx, int my) {
        if (selected == null || selected.lastX < 0) {
            return false;
        }
        int hx = selected.lastX + selected.lastW - HANDLE / 2 - 2;
        int hy = selected.lastY + selected.lastH - HANDLE / 2 - 2;
        return in(mx, my, hx, hy, HANDLE + 4, HANDLE + 4);
    }

    boolean mouseClicked(int mx, int my, int button) {
        Platform p = pc.platform();
        int umx = ui(mx), umy = ui(my);
        if (!p.inWorld()) {
            if (button == 0 && in(umx, umy, doneX, doneY, doneW, doneH)) {
                exit = true;
            }
            return true;
        }
        if (menuOpen) {
            menuOpen = false;
            int h = MENU_ITEMS.length * MENU_ROW + 4;
            if (button == 0 && in(umx, umy, menuX, menuY, MENU_W, h)) {
                int i = (umy - menuY - 2) / MENU_ROW;
                if (i == 0) {
                    exit = true;
                } else if (i == 1) {
                    for (Module m : pc.modules()) {
                        if (m instanceof HudModule) {
                            ((HudModule) m).resetStyle();
                        }
                    }
                    pc.markDirty();
                }
            }
            return true;
        }
        if (styleOpen() && picking != null && button == 0) {
            clickPicker(umx, umy);
            return true;
        }
        if (styleOpen() && in(umx, umy, panelX, panelY, PANEL_W, panelH)) {
            if (button == 0) {
                clickPanel(umx, umy);
            }
            return true;
        }
        if (button == 0 && onHandle(mx, my)) {
            drag = Drag.RESIZE;
            baseW = selected.lastW / selected.scale;
            baseH = selected.lastH / selected.scale;
            anchorX = selected.lastX;
            anchorY = selected.lastY;
            return true;
        }
        HudModule h = itemAt(mx, my);
        if (h == null && button == 0 && toolsVisible) {
            if (in(umx, umy, toolsX, toolsY, TOOL_W, TOOL_H)) {
                grid = !grid;
                return true;
            }
            if (in(umx, umy, toolsX + TOOL_W + TOOL_GAP, toolsY, TOOL_W, TOOL_H)) {
                exit = true;
                return true;
            }
        }
        if (h != null) {
            if (h != selected) {
                styleOpen = false;
            }
            selected = h;
            if (button == 1) {
                styleOpen = true;
                panelFor = null;  // place it next to the item afresh
                return true;
            }
            if (button == 0) {
                drag = Drag.MOVE;
                dragDX = mx - h.lastX;
                dragDY = my - h.lastY;
            }
            return true;
        }
        if (button == 0) {  // empty space: let go of the selection
            selected = null;
            styleOpen = false;
        } else if (button == 1) {  // empty space, right-click: Done and Reset all
            menuOpen = true;
            menuX = umx;
            menuY = umy;
        }
        return true;
    }

    private void clickPanel(int umx, int umy) {
        HudModule s = selected;
        if (in(umx, umy, closeX - 3, closeY - 3, 12, 12)) {
            styleOpen = false;
            return;
        }
        if (in(umx, umy, sliderX - 3, sizeY + 6, sliderW + 6, 12)) {
            drag = Drag.SIZE_SLIDER;
            sliderTo(umx);
            return;
        }
        if (s.chroma && in(umx, umy, sliderX - 3, speedY + 5, sliderW + 6, 12)) {
            drag = Drag.SPEED_SLIDER;
            sliderTo(umx);
            return;
        }
        if (in(umx, umy, panelX, chromaY - 3, PANEL_W, 14)) {
            s.chroma = !s.chroma;
            pc.markDirty();
            return;
        }
        if (s.background && in(umx, umy, sliderX - 3, alphaY + 5, sliderW + 6, 12)) {
            drag = Drag.ALPHA_SLIDER;
            sliderTo(umx);
            return;
        }
        int swatch = swatchAt(umx, umy, textY);
        if (swatch == COLORS.length) {
            openPicker("text");
            return;
        }
        if (swatch >= 0) {
            s.textColor = COLORS[swatch];
            pc.markDirty();
            return;
        }
        swatch = swatchAt(umx, umy, labelY);
        if (swatch == COLORS.length) {
            openPicker("label");
            return;
        }
        if (swatch >= 0) {
            s.labelColor = COLORS[swatch];
            pc.markDirty();
            return;
        }
        if (in(umx, umy, panelX, bgY - 3, PANEL_W, 14)) {
            s.background = !s.background;
            pc.markDirty();
            return;
        }
        if (in(umx, umy, panelX, shadowY - 3, PANEL_W, 14)) {
            s.shadow = !s.shadow;
            pc.markDirty();
            return;
        }
        if (in(umx, umy, panelX, outlineY - 3, PANEL_W, 14)) {
            s.outline = !s.outline;
            pc.markDirty();
            return;
        }
        if (in(umx, umy, panelX, borderY - 3, PANEL_W, 14)) {
            s.border = !s.border;
            pc.markDirty();
            return;
        }
        if (in(umx, umy, sliderX - 3, radiusY + 5, sliderW + 6, 12)) {
            drag = Drag.RADIUS_SLIDER;
            sliderTo(umx);
            return;
        }
        if (s.hasValueColors() && in(umx, umy, panelX, valuesY - 3, PANEL_W, 14)) {
            s.valueColors = !s.valueColors;
            pc.markDirty();
            return;
        }
        int bw = (PANEL_W - 20) / 2;
        if (in(umx, umy, panelX + 8, buttonsY, bw, 14)) {
            s.resetStyle();
            pc.markDirty();
            return;
        }
        if (in(umx, umy, panelX + 12 + bw, buttonsY, bw, 14)) {
            s.setEnabled(false);
            selected = null;
            styleOpen = false;
            pc.markDirty();
        }
    }

    private int swatchAt(int umx, int umy, int rowY) {
        int sy = rowY + 10;
        for (int i = 0; i <= COLORS.length; i++) {   // the extra one is the colour picker
            if (in(umx, umy, sliderX + i * (SW + SW_GAP) - 1, sy - 1, SW + 2, SW + 2)) {
                return i;
            }
        }
        return -1;
    }

    private void sliderTo(int umx) {
        float t = Math.max(0f, Math.min(1f, (umx - sliderX) / (float) sliderW));
        if (drag == Drag.SIZE_SLIDER) {
            resize(selected, HudModule.MIN_SCALE + t * (HudModule.MAX_SCALE - HudModule.MIN_SCALE));
        } else if (drag == Drag.ALPHA_SLIDER) {
            selected.backgroundAlpha = Math.round(t * 255);
        } else if (drag == Drag.RADIUS_SLIDER) {
            selected.radius = Math.round(t * HudModule.MAX_RADIUS);
        } else if (drag == Drag.SPEED_SLIDER) {
            float v = HudModule.MIN_CHROMA_SPEED + t * (HudModule.MAX_CHROMA_SPEED - HudModule.MIN_CHROMA_SPEED);
            selected.chromaSpeed = Math.round(v * 10) / 10f;
        }
        pc.markDirty();
    }

    /**
     * Changes an item's size without it jumping: the side nearest a screen edge stays
     * where it is (an item in the bottom-right corner grows up and to the left), and it
     * can't grow past the screen, so nothing gets pushed back from the border.
     */
    private void resize(HudModule h, float scale) {
        Platform p = pc.platform();
        float w100 = h.lastW / h.scale, h100 = h.lastH / h.scale;
        boolean right = h.fx > 0.5f, bottom = h.fy > 0.5f;
        int edgeX = right ? h.lastX + h.lastW : h.lastX;
        int edgeY = bottom ? h.lastY + h.lastH : h.lastY;
        float fit = Math.min(p.screenWidth() / w100, p.screenHeight() / h100);
        h.setScaleKeepingCorner(Math.min(scale, fit));
        if (h.scale * w100 > p.screenWidth() || h.scale * h100 > p.screenHeight()) {
            h.scale = Math.max(HudModule.MIN_SCALE, (float) Math.floor(fit * 20) / 20f);
        }
        h.lastW = (int) Math.ceil(w100 * h.scale);
        h.lastH = (int) Math.ceil(h100 * h.scale);
        int x = right ? edgeX - h.lastW : edgeX;
        int y = bottom ? edgeY - h.lastH : edgeY;
        x = Math.max(0, Math.min(p.screenWidth() - h.lastW, x));
        y = Math.max(0, Math.min(p.screenHeight() - h.lastH, y));
        h.lastX = x;
        h.lastY = y;
        h.moveTo(x, y, p);
    }

    boolean mouseDragged(int mx, int my) {
        Platform p = pc.platform();
        if (drag == Drag.MOVE && selected != null) {
            int w = selected.lastW, h = selected.lastH;
            int sw = p.screenWidth(), sh = p.screenHeight();
            int x = mx - dragDX, y = my - dragDY;
            guideX = guideY = -1;
            if (!p.keyDown(341) && !p.keyDown(345)) {   // Ctrl temporarily disables snapping.
                x = snapTo(x, w, sw, true);
                guideX = snapGuide;
                y = snapTo(y, h, sh, false);
                guideY = snapGuide;
            }
            moveSelected(x, y);
            return true;
        }
        if (drag == Drag.RESIZE && selected != null) {
            float wanted = Math.max(8, mx - anchorX);
            int x = anchorX, y = anchorY;
            // Never past the screen edge: it stops growing there instead of being pushed back.
            float fit = Math.min((p.screenWidth() - anchorX) / baseW, (p.screenHeight() - anchorY) / baseH);
            selected.setScaleKeepingCorner(Math.min(wanted / baseW, fit));
            if (selected.scale > fit) {
                selected.scale = Math.max(HudModule.MIN_SCALE, (float) Math.floor(fit * 20) / 20f);
            }
            selected.lastW = (int) Math.ceil(baseW * selected.scale);
            selected.lastH = (int) Math.ceil(baseH * selected.scale);
            selected.lastX = x;
            selected.lastY = y;
            selected.moveTo(x, y, p);
            pc.markDirty();
            return true;
        }
        if (drag == Drag.SIZE_SLIDER || drag == Drag.ALPHA_SLIDER || drag == Drag.SPEED_SLIDER || drag == Drag.RADIUS_SLIDER) {
            sliderTo(ui(mx));
            return true;
        }
        if ((drag == Drag.PICK_SV || drag == Drag.PICK_HUE) && picking != null) {
            pickTo(ui(mx), ui(my));
            return true;
        }
        return false;
    }

    /** Aligns the nearest matching edge or centre, preferring screen guides on ties. */
    private int snapTo(int pos, int size, int span, boolean horizontal) {
        snapGuide = -1;
        int bestDelta = SNAP + 1;
        for (int i = 0; i < 3; i++) {
            int line = span * i / 2;
            int delta = line - (pos + size * i / 2);
            if (Math.abs(delta) < Math.abs(bestDelta)) {
                bestDelta = delta;
                snapGuide = line;
            }
        }
        for (Module m : pc.modules()) {
            if (!(m instanceof HudModule) || m == selected || !m.enabled()) {
                continue;
            }
            HudModule o = (HudModule) m;
            if (o.lastX < 0) {
                continue;
            }
            int start = horizontal ? o.lastX : o.lastY;
            int len = horizontal ? o.lastW : o.lastH;
            for (int i = 0; i < 3; i++) {
                int line = start + len * i / 2;
                for (int k = 0; k < 3; k++) {
                    int delta = line - (pos + size * k / 2);
                    if (Math.abs(delta) < Math.abs(bestDelta) && pos + delta >= 0 && pos + delta + size <= span) {
                        bestDelta = delta;
                        snapGuide = line;
                    }
                }
            }
        }
        return snapGuide >= 0 ? pos + bestDelta : pos;
    }

    private void moveSelected(int x, int y) {
        Platform p = pc.platform();
        int nextX = Math.max(0, Math.min(p.screenWidth() - selected.lastW, x));
        int nextY = Math.max(0, Math.min(p.screenHeight() - selected.lastH, y));
        if (nextX == selected.lastX && nextY == selected.lastY) {
            return;
        }
        selected.lastX = nextX;
        selected.lastY = nextY;
        selected.moveTo(nextX, nextY, p);
        pc.markDirty();
    }

    boolean keyPressed(int key) {
        if (!pc.platform().inWorld() || drag != Drag.NONE) {
            return false;
        }
        if (key == 'G') {
            grid = !grid;
            return true;
        }
        if (selected == null || key < 262 || key > 265) {
            return false;
        }
        int dx = key == 262 ? 1 : key == 263 ? -1 : 0;
        int dy = key == 264 ? 1 : key == 265 ? -1 : 0;
        moveSelected(selected.lastX + dx, selected.lastY + dy);
        return true;
    }

    boolean mouseReleased() {
        boolean was = drag != Drag.NONE;
        drag = Drag.NONE;
        guideX = guideY = -1;
        return was;
    }

    /** Scrolling over an item (or with one selected) changes its size in 5% steps. */
    boolean mouseScrolled(double amount, int mx, int my) {
        if (amount == 0 || drag != Drag.NONE || menuOpen || picking != null
                || styleOpen() && in(ui(mx), ui(my), panelX, panelY, PANEL_W, panelH)) {
            return false;
        }
        HudModule h = itemAt(mx, my);
        if (h == null) {
            h = selected;
        }
        if (h == null) {
            return false;
        }
        resize(h, h.scale + (amount > 0 ? 0.05f : -0.05f));
        pc.markDirty();
        return true;
    }

    // ------------------------------------------------------------ for the self-test (screen pixels)

    int[] centerOf(String what) {
        if (what.equals("done")) {
            return doneW > 0 && !pc.platform().inWorld()
                    ? new int[] {screen(doneX + doneW / 2), screen(doneY + doneH / 2)} : null;
        }
        if (what.equals("handle") && selected != null) {
            return new int[] {selected.lastX + selected.lastW - 1, selected.lastY + selected.lastH - 1};
        }
        if (what.startsWith("item:")) {
            Module m = pc.module(what.substring(5));
            if (m instanceof HudModule && ((HudModule) m).lastX >= 0) {
                HudModule h = (HudModule) m;
                return new int[] {h.lastX + h.lastW / 2, h.lastY + h.lastH / 2};
            }
            return null;
        }
        if (what.startsWith("text-swatch-") && styleOpen()) {
            int i = Integer.parseInt(what.substring("text-swatch-".length()));
            return new int[] {screen(sliderX + i * (SW + SW_GAP) + SW / 2), screen(textY + 10 + SW / 2)};
        }
        return null;
    }
}
