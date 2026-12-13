package net.peregrine.client.core;

/** The in-game title page, its layout editor and the Locker. */
public final class TitleMenu {

    public static final String CLIENT_VERSION = "6.3.0";

    static final String BRAND = "DART Client";
    static final int H = 20, SMALL_H = 15;
    private static final float BRAND_SCALE = 1.45f;
    private static final int BRAND_MARK = 24, BRAND_GAP = 7;

    /** A menu button: label, icon, what it opens. Shared with the pause menu. */
    static final class Button {
        String label;
        final String icon;
        final Platform.Screen action;
        final boolean primary;
        String id;           // what the layout editor remembers it by
        int x, y, w, h;
        float glow;  // hover highlight, eased in and out

        Button(String label, String icon, Platform.Screen action, boolean primary) {
            this.label = label;
            this.icon = icon;
            this.action = action;
            this.primary = primary;
        }

        Button named(String id) {
            this.id = id;
            return this;
        }

        boolean contains(int mx, int my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }

        void place(int x, int y, int w, int h) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }

        /** Just the icon in a small square; its name shows above it while hovered. */
        void drawIcon(Draw d, int mx, int my, float dt, int accent) {
            boolean hover = contains(mx, my);
            glow = hover ? Math.min(1f, glow + dt * 9f) : Math.max(0f, glow - dt * 6f);
            d.shadow(x, y, w, h);
            d.roundRect(x, y, w, h, 3, Theme.mix(0xD81C1C1C, 0xE82B2B2B, glow));
            MenuIcons.draw(d, icon, x + (w - 9) / 2, y + (h - 9) / 2, Theme.mix(0xFFD3D6DE, Theme.TEXT, glow));
            if (glow > 0.5f) {
                d.text(label, x, y - 11, Theme.withAlpha(Theme.TEXT, Math.round(0xFF * glow)), true);
            }
        }

        /** Eases the hover glow, then draws the button. */
        void draw(Draw d, int mx, int my, float dt, int accent, boolean small) {
            boolean hover = contains(mx, my);
            glow = hover ? Math.min(1f, glow + dt * 9f) : Math.max(0f, glow - dt * 6f);
            float g = glow;
            int bg = primary ? Theme.mix(accent, Theme.mix(accent, 0xFFFFFFFF, 0.18f), g)
                    : Theme.mix(0xD81C1C1C, 0xE82B2B2B, g);
            d.shadow(x, y, w, h);
            d.roundRect(x, y, w, h, 3, bg);
            // a darker lip along the bottom, like a key you can press
            d.rect(x + 2, y + h - 2, w - 4, 1, primary ? Theme.mix(accent, 0xFF000000, 0.35f) : 0x50000000);
            if (!primary && g > 0) {  // accent bar on the left while hovered
                int bh = Math.round((h - 8) * g);
                d.rect(x + 1, y + (h - bh) / 2, 2, bh, Theme.withAlpha(accent, Math.round(0xFF * g)));
            }
            int fg = primary ? Theme.onColor(accent) : Theme.mix(0xFFD3D6DE, Theme.TEXT, g);
            int tx = x + 8;
            if (icon != null) {
                int iy = y + (h - 9) / 2;
                MenuIcons.draw(d, icon, x + 8, iy, fg);
                tx = x + 23;
            }
            String text = d.trim(label, x + w - 6 - tx);
            if (small) {
                d.text(text, tx, y + (h - d.lineHeight()) / 2 + 1, fg, false);
            } else {
                d.text(text, tx, y + (h - d.lineHeight()) / 2 + 1, fg, !primary);
            }
        }
    }

    private final Peregrine pc;
    private long shownAt = -1;
    private long lastFrame;
    private final Button[] buttons = {
        new Button("Singleplayer", "controller", Platform.Screen.SINGLEPLAYER, true).named("singleplayer"),
        new Button("Multiplayer", "globe", Platform.Screen.MULTIPLAYER, false).named("multiplayer"),
        new Button("Modules", "grid", Platform.Screen.PEREGRINE_MENU, false).named("menu"),
        new Button("Settings", "sliders", Platform.Screen.OPTIONS, false).named("settings"),
        new Button("Quit game", "power", Platform.Screen.QUIT, false).named("quit"),
    };
    private final Button[] small = {
        new Button("Realms", "castle", Platform.Screen.REALMS, false).named("realms"),
        new Button("Language", "language", Platform.Screen.LANGUAGE, false).named("language"),
        new Button("Accessibility", "person", Platform.Screen.ACCESSIBILITY, false).named("accessibility"),
    };
    private final TitleLayout layout = new TitleLayout();
    private final TitleGrid grid = new TitleGrid(layout);
    private final int[] card = grid.get("recent").box;
    private float cardGlow;
    private final Button newsButton = new Button("News", "layers", null, false).named("news");

    static final String COPYRIGHT = "Copyright Mojang AB. Do not distribute!";
    private final int[] header = grid.get("header").box;
    private int greetingWidth;
    private int headerWidth = 152, headerHeight = 26, clientVersionWidth = 118, creditsWidth = 174, updateWidth = 210;

    // ---- the right-hand panel and the Locker
    private final Button lockerButton = new Button("Locker", "shirt", null, false).named("locker");
    private final Button backButton = new Button("Back", "back", null, false);
    private final int[] panel = grid.get("player").box;
    private boolean lockerOpen;
    private float lockerT;                       // 0 = menu, 1 = Locker, eased
    private int lockerTab;                       // 0 = capes, 1 = skins, 2 = backgrounds
    static final String[] TABS = {"Capes", "Skins", "Backgrounds"};
    private final LockerSkins skins = new LockerSkins();
    private int trying = -1;                     // the skin card being tried on
    private final Button wearButton = new Button("Wear it", "check", null, true);
    private final float[] skinGlow = new float[64];
    private float tabT = 1f;
    private final float[] capeGlow = new float[net.peregrine.client.core.modules.Cosmetics.CAPES.length];
    private final float[] bgGlow = new float[8];
    private final float[] tabGlow = new float[3];
    /** Locker cards laid out this frame: {kind (0 cape, 1 background, 2 tab), index, x, y, w, h}. */
    private final java.util.List<int[]> cards = new java.util.ArrayList<int[]>();
    private int[] lockerPlayer = new int[4];
    private final PlayerPreview preview = new PlayerPreview();
    private boolean pressedPlayer;
    private int pressX;

    // ---- the layout editor
    private boolean editing, resizing, dragMoved;
    private String selectedId, dragId;
    private int dragDX, dragDY, initialX, initialY, initialW, initialH;
    private boolean snapX, snapY;
    private Button armed;
    private boolean recentArmed;
    private final Button editChip = new Button("Edit", "wrench", null, false).named("edit");
    private final Button[] actions = {buttons[0], buttons[1], buttons[2], buttons[3], buttons[4],
            lockerButton, newsButton, small[0], small[1], small[2], editChip};
    private final Button doneButton = new Button("Done", "check", null, true);
    private final Button resetButton = new Button("Reset", "reset", null, false);
    private final Button hideButton = new Button("Hide", "eye", null, false);
    private final java.util.List<Object[]> trayHits = new java.util.ArrayList<Object[]>();   // {id, x, y, w, h}

    // ---- backgrounds
    final BackgroundEditor editor = new BackgroundEditor(this);
    private final Holidays.Scene holidayScene = new Holidays.Scene(46);
    private float adjustGlow;
    private String customId;
    private long customStamp = -1;
    private int customW = 16, customH = 9;
    private long customCheckedAt;

    private static String versionLine() {
        return BRAND + " " + CLIENT_VERSION;
    }

    private static String updateLine() {
        String available = UpdateNotice.available();
        return available == null ? "" : "Update " + available + " ready";
    }

    TitleMenu(Peregrine pc) {
        this.pc = pc;
    }

    private void layout(Platform p) {
        layout(p, 0f);
    }

    private void layout(Platform p, float dt) {
        int sw = p.screenWidth(), sh = p.screenHeight();
        if (grid.resized(sw, sh)) {
            if (dragId != null) layout.save();
            cancelInput();
        }
        layout.load(p.configFile(), sw, sh);
        var mm = mainMenu();
        grid.arrange(sw, sh, headerWidth, headerHeight, clientVersionWidth, creditsWidth,
                UpdateNotice.available() == null ? 0 : updateWidth, greetingWidth, mm == null || mm.player.value,
                pc.lastServerName() != null && p.supportsJoin(), pc.animations() && !editing, dt);
        for (Button b : actions) {
            int[] r = grid.get(b.id).box;
            b.place(r[0], r[1], r[2], r[3]);
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(Math.max(lo, hi), v));
    }

    private static String labelOf(String id) {
        switch (id) {
            case "singleplayer": return "Singleplayer";
            case "multiplayer": return "Multiplayer";
            case "menu": return "Modules";
            case "edit": return "Edit layout";
            case "settings": return "Settings";
            case "quit": return "Quit game";
            case "realms": return "Realms";
            case "language": return "Language";
            case "accessibility": return "Accessibility";
            case "locker": return "Locker";
            case "news": return "What's new";
            case "header": return "DART Client header";
            case "player": return "Player preview";
            case "client-version": return "Client version";
            case "greeting": return "Holiday greeting";
            case "credits": return "Credits";
            case "update": return "Update label";
            default: return "Jump back in";
        }
    }

    private int[] rectOf(String id) { return grid.get(id).box; }

    private static final int TRAY_H = 14;
    private static final String[] EDIT_HINTS = {"Drag", "to move", "Scroll", "to resize", "Right-click", "to reset"};

    private void layoutEditBar(int sw) {
        int bw = clamp((sw - buttons[0].w) / 2 - 10, 42, 58);
        doneButton.place(5, 5, bw, 18);
        resetButton.place(5, 26, bw, 18);
        hideButton.place(5, 47, bw, 18);
    }

    private boolean onHandle(String id, int mx, int my) {
        if (id == null) return false;
        int[] r = rectOf(id);
        int dx = mx - r[0] - r[2], dy = my - r[1] - r[3];
        return r[2] > 0 && dx >= -6 && dx <= 2 && dy >= -6 && dy <= 2;
    }

    private String editableAt(int mx, int my) {
        java.util.List<String> ids = grid.ids;
        for (int i = ids.size() - 1; i >= 0; i--) {
            String id = ids.get(i);
            int[] r = rectOf(id);
            if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) {
                return id;
            }
        }
        return null;
    }

    private boolean canHideSelection() {
        return selectedId != null && !selectedId.equals("credits") && !selectedId.equals("edit");
    }

    /** Arrangement controls, selection outline, and chips that restore hidden items. */
    private void drawEditLayer(Draw d, Platform p, int mx, int my, float dt, int a) {
        int sw = p.screenWidth();
        trayHits.clear();
        if (!editing || lockerOpen) return;
        layoutEditBar(sw);
        String hover = dragId == null ? editableAt(mx, my) : null;
        if (onHandle(selectedId, mx, my)) hover = selectedId;
        if (snapX) d.rect(sw / 2, 0, 1, p.screenHeight(), 0xACFFFFFF);
        if (snapY) d.rect(0, p.screenHeight() / 2, sw, 1, 0xACFFFFFF);
        for (String id : grid.ids) {
            int[] r = rectOf(id);
            if (r[2] <= 0) continue;
            boolean selected = id.equals(selectedId), over = id.equals(hover);
            d.outline(r[0] - 1, r[1] - 1, r[2] + 2, r[3] + 2,
                    selected ? a : over ? 0xCAFFFFFF : 0x48FFFFFF);
            if (selected || over) {
                int hx = r[0] + r[2], hy = r[1] + r[3];
                d.rect(hx - 5, hy - 5, 6, 6, 0xFF151515);
                d.rect(hx - 4, hy - 4, 4, 4, selected ? a : 0xFFFFFFFF);
            }
        }
        p.setCursor(resizing || onHandle(hover, mx, my) ? 3 : 0);
        drawAction(d, resetButton, mx, my, dt, a);
        drawAction(d, doneButton, mx, my, dt, a);
        if (canHideSelection()) drawAction(d, hideButton, mx, my, dt, a);
        if (dragId != null) {
            int[] r = rectOf(dragId);
            String size = r[2] + " × " + r[3];
            int w = d.width(size) + 10;
            int x = clamp(mx - w / 2, 2, sw - w - 2);
            int y = my < 21 ? my + 9 : my - 19;
            d.rect(x, y, w, 14, 0xED141416);
            d.text(size, x + 5, y + 3, Theme.TEXT, true);
        } else {
            int room = (sw - buttons[0].w) / 2 - 12;
            if (room >= d.width("Right-click") + 6 && p.screenHeight() >= 175) {
                int y = 74;
                for (int i = 0; i < EDIT_HINTS.length; i += 2) {
                    d.text(EDIT_HINTS[i], 8, y, Theme.TEXT, true);
                    d.text(EDIT_HINTS[i + 1], 8, y + 10, Theme.MUTED, true);
                    y += 26;
                }
            }
        }
        java.util.List<String> hidden = new java.util.ArrayList<String>();
        for (String id : grid.ids) {
            if (layout.hidden(id)) hidden.add(id);
        }
        if (!hidden.isEmpty()) {
            int x = sw - 5, y = 21;
            for (String id : hidden) {
                String label = labelOf(id);
                int w = Math.min(sw - 16, d.width(label) + 22);
                if (x - w < resetButton.x + resetButton.w + 5) {
                    x = sw - 8;
                    y += TRAY_H + 4;
                }
                x -= w;
                boolean over = mx >= x && mx < x + w && my >= y && my < y + TRAY_H;
                d.roundRect(x, y, w, TRAY_H, 3, over ? 0xF02B2B2B : 0xD81C1C1C);
                d.roundOutline(x, y, w, TRAY_H, 3, Theme.withAlpha(a, over ? 0xE0 : 0x60));
                d.text(d.trim("+ " + label, w - 12), x + 6, y + 3, over ? Theme.TEXT : Theme.MUTED, false);
                trayHits.add(new Object[] {id, x, y, w, TRAY_H});
                x -= 4;
            }
        }
    }

    private boolean editClick(int mx, int my) {
        Platform p = pc.platform();
        layoutEditBar(p.screenWidth());
        if (doneButton.contains(mx, my)) armed = doneButton;
        else if (resetButton.contains(mx, my)) armed = resetButton;
        else if (canHideSelection() && hideButton.contains(mx, my)) armed = hideButton;
        if (armed != null) return true;
        for (Object[] t : trayHits) {
            int x = (Integer) t[1], y = (Integer) t[2], w = (Integer) t[3], h = (Integer) t[4];
            if (mx >= x && mx < x + w && my >= y && my < y + h) {
                selectedId = (String) t[0];
                layout.get(selectedId).hidden = false;
                layout.save();
                return true;
            }
        }
        if (!onHandle(selectedId, mx, my)) selectedId = editableAt(mx, my);
        if (selectedId != null) {
            int[] r = rectOf(selectedId);
            dragId = selectedId;
            resizing = onHandle(selectedId, mx, my);
            dragDX = mx;
            dragDY = my;
            initialX = r[0];
            initialY = r[1];
            initialW = r[2];
            initialH = r[3];
            dragMoved = false;
        }
        return true;
    }

    private void stopEditing() {
        editing = false;
        selectedId = null;
        cancelInput();
        pc.platform().setCursor(0);
        layout.save();
    }

    private void cancelInput() {
        armed = null;
        recentArmed = pressedPlayer = false;
        dragId = null;
        resizing = snapX = snapY = false;
        preview.release();
    }

    private boolean editDrag(int mx, int my) {
        if (dragId == null) return editing;
        Platform p = pc.platform();
        int sw = p.screenWidth(), sh = p.screenHeight();
        int dx = mx - dragDX, dy = my - dragDY;
        if (!dragMoved && Math.abs(dx) < 2 && Math.abs(dy) < 2) return true;
        dragMoved = true;
        TitleGrid.Slot slot = grid.get(dragId);
        TitleLayout.Entry e = layout.get(dragId);
        int x = initialX, y = initialY;
        if (resizing) {
            e.anchor(x, y, sw - initialW, sh - initialH);
            slot.resize(e, initialW + dx, initialH + dy, initialW, initialH);
            layout(p);
        } else {
            x += dx;
            y += dy;
        }
        int roomX = sw - slot.box[2], roomY = sh - slot.box[3];
        snapX = !resizing && Math.abs(x - roomX / 2) <= 3;
        snapY = !resizing && Math.abs(y - roomY / 2) <= 3;
        e.anchor(snapX ? roomX / 2 : x, snapY ? roomY / 2 : y, roomX, roomY);
        if (snapX) e.fx = 0.5f;
        if (snapY) e.fy = 0.5f;
        return true;
    }

    private static int lockerLeft(int sw) {
        return Math.max(14, Math.round(sw * 0.06f));
    }

    /** The game window's title: "DART Client 1.2.0 - Minecraft 1.21.1 - Singleplayer". */
    public static String windowTitle(String vanilla) {
        String rest = vanilla == null ? "Minecraft" : vanilla.replaceFirst("^Minecraft\\*", "Minecraft");
        return BRAND + " " + CLIENT_VERSION + " - " + rest;
    }

    /** Call when the main menu screen is created, so it fades in. */
    public void shown() {
        cancelInput();
        shownAt = System.currentTimeMillis();
        UpdateNotice.atTitle();
    }

    public void render(Draw raw, int mx, int my) {
        SelfTest.count("title");
        float t = !pc.animations() || shownAt < 0 ? 1f : FadeDraw.progress(shownAt, 200);
        Draw base = t < 1f ? new FadeDraw(raw, t) : raw;
        Platform p = pc.platform();
        int sw = p.screenWidth();
        int sh = p.screenHeight();
        int a = pc.accent();
        headerWidth = BRAND_MARK + BRAND_GAP
                + Math.max((int) Math.ceil(raw.width(BRAND) * BRAND_SCALE), raw.width(minecraftVersion(p))) + 2;
        headerHeight = Math.max(BRAND_MARK, brandLineHeight(raw) + 2 + raw.lineHeight());
        clientVersionWidth = raw.width(versionLine()) + 2;
        creditsWidth = raw.width(COPYRIGHT) + 2;
        updateWidth = raw.width(updateLine()) + 2;
        long now = System.currentTimeMillis();
        float dt = lastFrame == 0 ? 0f : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        float target = lockerOpen ? 1f : 0f;
        lockerT = pc.animations() ? MenuStyle.follow(lockerT, target, 20, dt) : target;
        if (Math.abs(target - lockerT) < 0.002f) {
            lockerT = target;
        }
        tabT = pc.animations() ? Math.min(1f, tabT + dt * 5f) : 1f;
        float e = lockerT * lockerT * (3 - 2 * lockerT);  // smoothstep
        net.peregrine.client.core.modules.MainMenu mm = mainMenu();
        editor.update(mm, dt);
        float ed = editor.openness();  // the picture editor hides the menu while it's open

        drawBackground(base, sw, sh, now);
        int holiday = mm == null ? Holidays.NONE : mm.holidayTheme();
        greetingWidth = holiday == Holidays.NONE ? 0 : raw.width(Holidays.greeting(holiday)) + 24;

        // A vignette: the world darkens towards the edges and the bottom, so the middle glows
        float shade = 1f - ed;
        if (shade > 0.001f) {
            base.rect(0, 0, sw, sh, Theme.withAlpha(0, Math.round((0x28 + 0x40 * e) * shade)));
            for (int y = 0; y < sh; y += 2) {
                float v = y / (float) sh;
                float k = v > 0.55f ? (v - 0.55f) / 0.45f : v < 0.18f ? (0.18f - v) / 0.18f * 0.6f : 0f;
                int alpha = Math.round(0x80 * k * k * (1f - e) * shade);
                if (alpha > 0) {
                    base.rect(0, y, sw, 2, Theme.withAlpha(0, alpha));
                }
            }
            Glass.vignette(base, sw, sh, Math.round(0x86 * (1f - e) * shade));
        }
        if (holiday != Holidays.NONE && ed < 0.999f) {
            holidayScene.render(ed > 0.001f ? new FadeDraw(base, 1f - ed) : base, holiday, 0, 0, sw, sh, dt);
        }
        Draw editorLayer = base;
        if (ed > 0.999f) {
            editor.render(editorLayer, p, mm, mx, my, dt, a);
            UpdateNotice.render(raw, p, mx, my, a);
            return;
        }
        if (ed > 0.001f) {
            base = new FadeDraw(base, 1f - ed);
        }

        if (!p.windowActive() && (armed != null || recentArmed || dragId != null || pressedPlayer)) {
            if (dragId != null) layout.save();
            cancelInput();
        }
        layout(p, dt);
        if (lockerOpen || lockerT > 0f) layoutLocker(p, base, sw, sh);

        // the menu slides left and fades as the Locker comes in
        if (e < 0.999f) {
            int off = Math.round(-e * sw * 0.25f);
            Draw d = e > 0.001f ? new FadeDraw(base, 1f - e) : base;
            d.pushScale(off, 0, 1f);
            drawHome(d, p, mx - off, my, dt, a);
            d.popScale();
        }
        if (e > 0.001f) {
            int off = Math.round((1f - e) * sw * 0.2f);
            Draw d = e < 0.999f ? new FadeDraw(base, e) : base;
            d.pushScale(off, 0, 1f);
            drawLocker(d, p, mx - off, my, dt, a, sw, sh);
            drawLockerExtras(d, p, mx - off, my, dt, a);
            d.popScale();
        }

        int[] box = playerBox();
        if (box != null) {
            preview.draw(base, p, box[0], box[1], box[2], box[3], net.peregrine.client.core.modules.Cosmetics.capeIndex());
        }

        if (e < 0.98f) {
            Draw vd = e > 0.01f ? new FadeDraw(base, 1f - e) : base;
            TitleGrid.Slot greeting = grid.get("greeting");
            if (greeting.box[2] > 0) {
                vd.pushScale(greeting.box[0], greeting.box[1], greeting.textScale());
                Holidays.greetingChip(vd, holiday, greetingWidth / 2, 0);
                vd.popScale();
            }
            drawLabel(vd, "client-version", versionLine(), Theme.MUTED);
            drawLabel(vd, "credits", COPYRIGHT, Theme.MUTED);
            drawLabel(vd, "update", updateLine(), a);
            drawEditLayer(vd, p, mx, my, dt, a);
        }
        editor.render(editorLayer, p, mm, mx, my, dt, a);
        if (!editing) UpdateNotice.render(raw, p, mx, my, a);
    }

    private void drawHome(Draw d, Platform p, int mx, int my, float dt, int a) {
        if (header[2] > 0) {
            d.pushScale(header[0], header[1], grid.get("header").textScale());
            drawBrand(d, 0, 0, headerWidth, minecraftVersion(p));
            d.popScale();
        }
        if (card[2] >= 8 && card[3] >= 8) drawCard(d, p, mx, my, dt, a);
        for (Button b : actions) if (b.w > 0) drawAction(d, b, mx, my, dt, a);

        if (panel[2] > 0) {
            float scale = grid.get("player").textScale();
            int w = grid.get("player").baseW, h = grid.get("player").baseH;
            d.pushScale(panel[0], panel[1], scale);
            String name = d.trim(p.playerName(), w - 8);
            int tw = d.width(name);
            d.rect((w - tw) / 2 - 4, h - 13, tw + 8, 13, 0xA0000000);
            d.text(name, (w - tw) / 2, h - 10, Theme.TEXT, true);
            d.popScale();
        }
        if (!editing && !lockerOpen) {
            for (Button b : actions) {
                if (!b.contains(mx, my) || (b.w > 30 && b != editChip && b != newsButton)) continue;
                String label = labelOf(b.id);
                int tw = d.width(label);
                int tx = clamp(b.x + (b.w - tw) / 2, 5, p.screenWidth() - tw - 5);
                int ty = b.y < 18 ? b.y + b.h + 3 : b.y - 16;
                d.rect(tx - 4, ty, tw + 8, 14, 0xF0101114);
                d.text(label, tx, ty + 3, Theme.TEXT, true);
            }
        }
    }

    private void drawLabel(Draw d, String id, String text, int color) {
        TitleGrid.Slot slot = grid.get(id);
        int[] r = slot.box;
        if (r[2] > 0 && !text.isEmpty()) {
            d.textScaled(text, r[0], r[1], color, slot.textScale(), true);
        }
    }

    static String minecraftVersion(Platform p) {
        return "Minecraft " + p.minecraftVersion();
    }

    private static int brandLineHeight(Draw d) {
        return Math.round(d.lineHeight() * BRAND_SCALE);
    }

    static void drawBrand(Draw d, int x, int y, int w, String subtitle) {
        int textHeight = brandLineHeight(d) + 2 + d.lineHeight();
        int textY = y + Math.max(0, (BRAND_MARK - textHeight) / 2);
        int markY = y + Math.max(0, (textHeight - BRAND_MARK) / 2);
        if (d.hasTextures()) {
            d.texture("peregrine-client:icon.png", x, markY, BRAND_MARK, BRAND_MARK, 0, 0, 1, 1, 0xFFFFFFFF);
        } else {
            Glass.logo(d, x, markY, BRAND_MARK / 9f, Theme.TEXT);
        }
        int tx = x + BRAND_MARK + BRAND_GAP;
        int tw = Math.max(0, w - BRAND_MARK - BRAND_GAP);
        d.textScaled(d.trim(BRAND, (int) (tw / BRAND_SCALE)), tx, textY, Theme.TEXT, BRAND_SCALE, true);
        d.text(d.trim(subtitle, tw), tx, textY + brandLineHeight(d) + 2, Theme.MUTED, true);
    }

    /** Draw the front and its contents at the same depth. The outside hit box stays fixed. */
    private static int keyFace(Draw d, int x, int y, int w, int h, float hover, boolean down) {
        int travel = down ? Math.min(2, (h - 5) / 2) : 0;
        int top = y + travel;
        int faceH = Math.max(1, h - 4);
        int fill = Theme.mix(0xFF505156, 0xFF717379, hover);
        if (down) fill = 0xFF38393D;
        d.rect(x, top, w, h - travel, 0xFF0A0A0B);
        if (!down) d.rect(x + 1, y + h - 3, w - 2, 2, 0xFF242529);
        d.rect(x + 1, top + 1, w - 2, faceH, fill);
        if (d.hasTextures() && w > 6 && faceH > 2) {
            d.texture(Draw.GUI + "button-grain.png", x + 2, top + 2, w - 4, faceH - 2,
                    0f, 0f, Math.min(1f, w / 192f), Math.min(1f, faceH / 48f), 0x19FFFFFF);
        }
        int lit = down ? 0x60000000 : 0x54FFFFFF;
        int dark = down ? 0x38FFFFFF : 0x66000000;
        d.rect(x + 1, top + 1, w - 2, 1, lit);
        d.rect(x + 1, top + 2, 1, faceH - 1, lit);
        d.rect(x + 2, top + faceH, w - 3, 1, dark);
        d.rect(x + w - 2, top + 2, 1, faceH - 2, dark);
        if (hover > 0.01f) d.outline(x, top, w, h - travel, Theme.withAlpha(0xFFFFFF, Math.round(255 * hover)));
        return top + 1 + faceH / 2;
    }

    private void drawAction(Draw d, Button b, int mx, int my, float dt, int accent) {
        if (b.w < 8 || b.h < 8) return;
        boolean hover = (!editing || b.id == null) && b.contains(mx, my) && (armed == null || armed == b);
        float target = hover ? 1f : 0f;
        b.glow = pc.animations() ? MenuStyle.follow(b.glow, target, 32, dt) : target;
        int cy = keyFace(d, b.x, b.y, b.w, b.h, b.glow, hover && armed == b);
        int cx = b.x + b.w / 2;
        int color = Theme.mix(0xFFF5F5F5, Theme.mix(0xFFFFFFFF, accent, 0.2f), b.glow);
        int tw = d.width(b.label);
        if (b.w <= 30 || b.w - 6 < tw * 0.65f) {
            int side = clamp(Math.round((b.h - 3) * 0.60f), 6, Math.max(6, Math.min(b.w, b.h) - 5));
            MenuIcons.draw(d, b.icon, cx - side / 2, cy - side / 2, side, color);
        } else {
            float scale = b.id == null ? 1f : Math.min(2f, grid.get(b.id).textScale());
            scale = Math.min(scale, Math.min((b.w - 6f) / Math.max(1, tw), (b.h - 5f) / d.lineHeight()));
            int tx = cx - Math.round(tw * scale / 2f);
            int ty = cy - Math.round((d.lineHeight() - 1) * scale / 2f);
            if (scale == 1f) d.text(b.label, tx, ty, color, true);
            else d.textScaled(b.label, tx, ty, color, scale, true);
        }
    }

    // ------------------------------------------------------------------ the Locker

    private void layoutLocker(Platform p, Draw d, int sw, int sh) {
        cards.clear();
        int lx = lockerLeft(sw);
        backButton.place(lx, 12, 60, 18);
        int pw = Math.max(90, Math.min(130, sw / 5));
        int ph = Math.min(sh - 96, pw * 2);
        lockerPlayer = new int[] {lx, 58, pw, ph};
        int gx = lx + pw + 24;
        int gw = sw - gx - 14;
        // tabs
        int tx = gx;
        String[] tabs = TABS;
        for (int i = 0; i < tabs.length; i++) {
            int tw = 16 + (d == null ? tabs[i].length() * 6 : d.width(tabs[i]));
            cards.add(new int[] {2, i, tx, 36, tw, 16});
            tx += tw + 6;
        }
        int y0 = 62;
        int gh = sh - y0 - 8;
        if (lockerTab == 0) {
            grid(0, net.peregrine.client.core.modules.Cosmetics.shown(), 58, 82, 0, gx, y0, gw, gh);
            for (int[] c : cards) {   // places in the list -> the capes there
                if (c[0] == 0) {
                    c[1] = net.peregrine.client.core.modules.Cosmetics.atPosition(c[1]);
                }
            }
        } else if (lockerTab == 1) {
            grid(3, Math.min(skins.list(p).size(), skinGlow.length), 58, 92, 0, gx, y0, gw, gh);
        } else {
            grid(1, net.peregrine.client.core.modules.MainMenu.BACKGROUNDS.length, 150, 0, 14, gx, y0, gw, gh);
            if (customBackground() != null) {  // an "Adjust" button on your picture's card
                for (int[] c : new java.util.ArrayList<int[]>(cards)) {
                    if (c[0] == 1 && c[1] == net.peregrine.client.core.modules.MainMenu.CUSTOM) {
                        int bw = (d == null ? 36 : d.width("Adjust")) + 22;
                        cards.add(new int[] {4, c[1], c[2] + c[4] - bw - 7, c[3] + 7, bw, 14});
                    }
                }
            }
        }
    }

    /**
     * Lays n cards out in the space given, as big as fits (up to w0 x h0; h0 0 = a 16:9 picture
     * plus extra for the label).
     */
    private void grid(int kind, int n, int w0, int h0, int extra, int gx, int gy, int gw, int gh) {
        int gap = 8;
        if (n == 0) {
            return;
        }
        float best = 0;
        int bestCols = 1;
        for (int cols = 1; cols <= n; cols++) {
            int rows = (n + cols - 1) / cols;
            float fw = (gw - gap * (cols - 1)) / (float) cols / w0;
            int hh = h0 > 0 ? h0 : w0 * 9 / 16 + extra;
            float fh = (gh - gap * (rows - 1)) / (float) rows / hh;
            float f = Math.min(1f, Math.min(fw, fh));
            if (f > best + 0.001f) {
                best = f;
                bestCols = cols;
            }
        }
        int cw = Math.max(30, Math.round(w0 * best));
        int ch = h0 > 0 ? Math.max(40, Math.round(h0 * best)) : cw * 9 / 16 + extra;
        for (int i = 0; i < n; i++) {
            cards.add(new int[] {kind, i, gx + (i % bestCols) * (cw + gap), gy + (i / bestCols) * (ch + gap), cw, ch});
        }
    }

    private void drawLocker(Draw d, Platform p, int mx, int my, float dt, int a, int sw, int sh) {
        int[] lpw = lockerPlayer;
        wearButton.place(lpw[0], lpw[1] + lpw[3] + 18, lpw[2], H - 2);
        backButton.draw(d, mx, my, dt, a, true);
        d.textScaled("Locker", lockerLeft(p.screenWidth()) + 70, 13, Theme.TEXT, 1.6f, true);
        int[] lp = lockerPlayer;
        d.shadow(lp[0], lp[1], lp[2], lp[3]);
        d.roundRect(lp[0], lp[1], lp[2], lp[3], 4, 0x9C15171D);
        d.roundOutline(lp[0], lp[1], lp[2], lp[3], 4, 0x22FFFFFF);
        String hint = "Drag to turn";
        d.text(hint, lp[0] + (lp[2] - d.width(hint)) / 2, lp[1] + lp[3] + 6, Theme.FAINT, false);

        net.peregrine.client.core.modules.MainMenu menuMod = mainMenu();
        int worn = net.peregrine.client.core.modules.Cosmetics.capeIndex();
        int bg = menuMod == null ? 0 : menuMod.background.index;
        int order = 0;
        float pulse = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 380.0);
        for (int[] c : cards) {
            int kind = c[0], i = c[1], x = c[2], y = c[3], w = c[4], h = c[5];
            // cards arrive one after another, each rising into place
            float fade = kind == 2 ? 1f : Math.max(0f, Math.min(1f, (tabT * 1.8f - order++ * 0.09f) / 0.55f));
            fade = 1f - (1f - fade) * (1f - fade) * (1f - fade);
            boolean hover = mx >= x && mx < x + w && my >= y && my < y + h;
            if (kind == 2) {
                tabGlow[i] = ease(tabGlow[i], hover || lockerTab == i, dt);
                boolean on = lockerTab == i;
                d.roundRect(x, y, w, h, 3, on ? Theme.mix(a, 0xFFFFFFFF, 0.1f * tabGlow[i]) : Theme.mix(0xC01C1C1C, 0xE02B2B2B, tabGlow[i]));
                String label = TABS[i];
                d.text(label, x + 8, y + 4, on ? Theme.onColor(a) : Theme.mix(Theme.MUTED, Theme.TEXT, tabGlow[i]), false);
                continue;
            }
            if (fade <= 0.01f) {
                continue;
            }
            Draw cd = fade < 1f ? new FadeDraw(d, fade) : d;
            int dy = Math.round((1f - fade) * 14);
            if (kind == 4) {
                adjustGlow = ease(adjustGlow, hover, dt);
                int by = y + dy - Math.round(bgGlow[i] * 2);
                cd.roundRect(x, by, w, h, 3, Theme.mix(0xD0101217, a, adjustGlow));
                cd.roundOutline(x, by, w, h, 3, Theme.withAlpha(a, 0x90 + Math.round(0x6F * adjustGlow)));
                int fg = Theme.mix(Theme.TEXT, Theme.onColor(a), adjustGlow);
                MenuIcons.draw(cd, "resize", x + 4, by + 3, fg);
                cd.text("Adjust", x + 16, by + 3, fg, false);
                continue;
            }
            if (kind == 3) {
                java.util.List<LockerSkins.Skin> list = skins.list(p);
                if (i >= list.size()) {
                    continue;
                }
                LockerSkins.Skin sk = list.get(i);
                skinGlow[i] = ease(skinGlow[i], hover, dt);
                float g = skinGlow[i];
                int cy = y + dy - Math.round(g * 2);
                cd.shadow(x, cy, w, h);
                cd.roundRect(x, cy, w, h, 4, Theme.mix(0xC01C1C1C, 0xE02B2B2B, g));
                if (trying == i) {
                    cd.roundOutline(x, cy, w, h, 4, a);
                } else if (g > 0) {
                    cd.roundOutline(x, cy, w, h, 4, Theme.withAlpha(a, Math.round(0x90 * g)));
                }
                String tex = skins.texture(p, sk);
                if (tex != null) {
                    PlayerPreview.drawFront(cd, tex, sk.slim, sk.legacy, x + 4, cy + 5, w - 8, h - 32);
                }
                String n = cd.trim(sk.name, w - 6);
                cd.text(n, x + (w - cd.width(n)) / 2, cy + h - 22, Theme.TEXT, false);
                String sub = sk.slim ? "Slim" : "Classic";
                cd.text(sub, x + (w - cd.width(sub)) / 2, cy + h - 11, Theme.FAINT, false);
                continue;
            }
            float[] glow = kind == 0 ? capeGlow : bgGlow;
            boolean picked = kind == 0 ? i == worn : i == bg;
            glow[i] = ease(glow[i], hover, dt);
            float g = glow[i];
            int lift = Math.round(g * 2);
            int cy = y + dy - lift;
            cd.shadow(x, cy, w, h);
            cd.roundRect(x, cy, w, h, 4, Theme.mix(0xC01C1C1C, 0xE02B2B2B, g));
            if (picked) {  // what you wear: a ring that breathes
                cd.roundOutline(x - 1, cy - 1, w + 2, h + 2, 5, Theme.withAlpha(a, Math.round(0x30 + 0x50 * pulse)));
                cd.roundOutline(x, cy, w, h, 4, a);
                cd.roundOutline(x + 1, cy + 1, w - 2, h - 2, 3, Theme.withAlpha(a, 0x70));
            } else if (g > 0) {
                cd.roundOutline(x, cy, w, h, 4, Theme.withAlpha(a, Math.round(0x90 * g)));
            }
            if (kind == 0) {
                String file = net.peregrine.client.core.modules.Cosmetics.FILES[i];
                int ph = Math.max(16, h - 44), pw = ph * 10 / 16;
                int px = x + (w - pw) / 2, py = cy + 8;
                String capeTex = net.peregrine.client.core.modules.Cosmetics.textureId(file);
                if (capeTex != null) {
                    // the outside of the cape: 10x16 pixels at (1, 1) of its 64x32 layout
                    cd.texture(capeTex, px, py, pw, ph,
                            1f / 64, 1f / 32, 11f / 64, 17f / 32, 0xFFFFFFFF);
                } else {
                    cd.roundOutline(px, py, pw, ph, 2, 0x40FFFFFF);
                    cd.text("-", px + pw / 2 - 2, py + ph / 2 - 4, Theme.FAINT, false);
                }
                String name = net.peregrine.client.core.modules.Cosmetics.CAPES[i];
                String n = cd.trim(name, w - 6);
                cd.text(n, x + (w - cd.width(n)) / 2, cy + h - 22, Theme.TEXT, false);
                String sub = picked ? "Wearing" : net.peregrine.client.core.modules.Cosmetics.locked(i) ? "Locked" : i == net.peregrine.client.core.modules.Cosmetics.CUSTOM ? "Only you" : "Owned";
                cd.text(sub, x + (w - cd.width(sub)) / 2, cy + h - 11, picked ? a : Theme.FAINT, false);
            } else {
                int iw = w - 8, ih = iw * 9 / 16;
                int ix = x + 4, iy = cy + 4;
                String id = backgroundTexture(i);
                if (id != null) {
                    float[] uv = cover(i == net.peregrine.client.core.modules.MainMenu.CUSTOM ? customW : 16,
                            i == net.peregrine.client.core.modules.MainMenu.CUSTOM ? customH : 9, iw, ih);
                    cd.texture(id, ix, iy, iw, ih, uv[0], uv[1], uv[2], uv[3], 0xFFFFFFFF);
                } else if (i == 0) {
                    cd.rect(ix, iy, iw, ih, 0xFF2B3A55);
                    cd.rect(ix, iy + ih * 2 / 3, iw, ih / 3, 0xFF3D5A3A);
                    MenuIcons.draw(cd, "globe", ix + iw / 2 - 4, iy + ih / 2 - 6, Theme.TEXT);
                } else {
                    cd.roundOutline(ix, iy, iw, ih, 2, 0x40FFFFFF);
                    MenuIcons.draw(cd, "image", ix + iw / 2 - 4, iy + ih / 2 - 8, Theme.MUTED);
                    String tip = "Pick one in the launcher";
                    cd.text(cd.trim(tip, iw - 4), ix + (iw - Math.min(iw - 4, cd.width(tip))) / 2, iy + ih / 2 + 4, Theme.FAINT, false);
                }
                String name = net.peregrine.client.core.modules.MainMenu.BACKGROUNDS[i];
                cd.text(cd.trim(name, w - 20), x + 5, cy + h - 11, Theme.TEXT, false);
                if (picked) {
                    MenuIcons.draw(cd, "check", x + w - 13, cy + h - 12, a);
                }
            }
        }
    }

    private void drawLockerExtras(Draw d, Platform p, int mx, int my, float dt, int a) {
        if (lockerTab == 1 && skins.list(p).isEmpty()) {
            int gx = lockerPlayer[0] + lockerPlayer[2] + 24;
            d.text("No skins yet.", gx, 66, Theme.TEXT, true);
            d.text("Add some in the launcher's Locker (Skins tab),", gx, 80, Theme.MUTED, false);
            d.text("then wear them right here.", gx, 91, Theme.MUTED, false);
        }
        if (trying >= 0) {
            wearButton.draw(d, mx, my, dt, a, false);
        }
        String st = skins.status;
        if (st != null && !st.isEmpty()) {
            int[] lp = lockerPlayer;
            String t = d.trim(st, Math.max(lp[2] + 120, 200));
            d.text(t, lp[0], lp[1] + lp[3] + 42, skins.busy ? Theme.MUTED : Theme.TEXT, false);
        }
    }

    private static float ease(float v, boolean on, float dt) {
        return on ? Math.min(1f, v + dt * 9f) : Math.max(0f, v - dt * 6f);
    }

    private net.peregrine.client.core.modules.MainMenu mainMenu() {
        Module m = pc.module("main_menu");
        return m instanceof net.peregrine.client.core.modules.MainMenu ? (net.peregrine.client.core.modules.MainMenu) m : null;
    }

    /** Where the adapter should draw your player this frame (screen GUI pixels), or null. It glides
     *  from the menu's panel to the Locker as that opens. */
    public int[] playerBox() {
        float e = lockerT * lockerT * (3 - 2 * lockerT);
        float scale = grid.get("player").textScale();
        int pad = Math.round(4 * scale);
        int[] from = panel[2] > 0 ? new int[] {panel[0] + pad, panel[1] + pad,
                panel[2] - 2 * pad, panel[3] - Math.round(24 * scale)} : null;
        if (e == 0f) return from;
        int[] to = new int[] {lockerPlayer[0] + 6, lockerPlayer[1] + 6, lockerPlayer[2] - 12, lockerPlayer[3] - 12};
        if (from == null) {
            return e > 0.5f ? to : null;
        }
        int[] r = new int[4];
        for (int i = 0; i < 4; i++) {
            r[i] = Math.round(from[i] + (to[i] - from[i]) * e);
        }
        return r;
    }

    /** For the self-test: which skin card is being tried on (-1 none). */
    public int tryingSkin() {
        return trying;
    }

    public boolean lockerOpen() {
        return lockerOpen;
    }

    /** Turning your player by dragging it. */
    public boolean mouseDragged(int mx, int my) {
        if (editor.isOpen()) {
            return editor.mouseDragged(pc, mainMenu(), mx, my);
        }
        if (editing) {
            layout(pc.platform());
            return editDrag(mx, my);
        }
        if (armed != null || recentArmed) return true;
        if (pressedPlayer) {
            preview.drag(mx);
            return true;
        }
        return false;
    }

    public boolean mouseReleased(int mx, int my) {
        if (editor.isOpen()) {
            return editor.mouseReleased(pc);
        }
        if (grid.resized(pc.platform().screenWidth(), pc.platform().screenHeight())) {
            layout(pc.platform());
            return true;
        }
        if (editing && dragId != null) {
            editDrag(mx, my);
            dragId = null;
            resizing = snapX = snapY = false;
            layout.save();
            return true;
        }
        if (armed != null) {
            Button hit = armed;
            armed = null;
            if (hit.contains(mx, my)) activate(hit);
            return true;
        }
        if (recentArmed) {
            recentArmed = false;
            if (!editing && grid.get("recent").contains(mx, my) && pc.lastServerName() != null) {
                pc.platform().playUiSound("minecraft:ui.button.click", 0.45f, 1f);
                pc.platform().joinServer(pc.lastServerAddress(), pc.lastServerName());
            }
            return true;
        }
        if (editing) return true;
        if (!pressedPlayer) {
            return false;
        }
        pressedPlayer = false;
        preview.release();
        if (Math.abs(mx - pressX) < 3) {
            preview.spin();  // a click: spin round
        }
        return true;
    }

    public boolean mouseScrolled(int mx, int my, double amount) {
        if (editor.isOpen()) return editor.mouseScrolled(pc, mainMenu(), mx, my, amount);
        if (!editing || dragId != null || !Double.isFinite(amount) || amount == 0) return false;
        layout(pc.platform());
        String id = editableAt(mx, my);
        if (id == null) return false;
        selectedId = id;
        TitleLayout.Entry e = layout.get(id);
        float factor = (float) Math.pow(1.1, Math.max(-4, Math.min(4, amount)));
        e.size(e.sx * factor, e.sy * factor);
        layout(pc.platform());
        return true;
    }

    /** For the self-test: the picture editor. */
    public boolean editingBackground() {
        return editor.isOpen();
    }

    public int[] editorButton(int i) {
        return editor.barButton(i);
    }

    public int[] editorCorner(int i) {
        return editor.corner(i);
    }

    public boolean keyPressed(int key) {
        if (key == Menu.KEY_ESCAPE && editing) {
            stopEditing();
            return true;
        }
        if (key == Menu.KEY_ESCAPE && editor.isOpen()) {
            editor.close(pc);
            return true;
        }
        if (key == Menu.KEY_ESCAPE && lockerOpen) {
            lockerOpen = false;
            trying = -1;
            preview.stopTrying();
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ backgrounds

    /** True when a picture replaces Minecraft's panorama (so the adapter doesn't draw it). */
    public boolean drawsBackground() {
        net.peregrine.client.core.modules.MainMenu m = mainMenu();
        return m != null && m.background.index != 0 && backgroundTexture(m.background.index) != null;
    }

    private String backgroundTexture(int index) {
        if (index > 0 && index < net.peregrine.client.core.modules.MainMenu.FILES.length
                && net.peregrine.client.core.modules.MainMenu.FILES[index] != null) {
            return "peregrine-client:textures/background/" + net.peregrine.client.core.modules.MainMenu.FILES[index] + ".png";
        }
        if (index == net.peregrine.client.core.modules.MainMenu.CUSTOM) {
            return customBackground();
        }
        return null;
    }

    /** Your own picture: client/backgrounds/custom.png in DART Client's data folder (the launcher puts it there). */
    public static java.nio.file.Path customBackgroundFile() {
        String data = System.getProperty("peregrine.data");
        java.nio.file.Path base = data != null && !data.isEmpty() ? java.nio.file.Paths.get(data, "client")
                : Peregrine.get().platform().configFile().getParent();
        return base.resolve("backgrounds").resolve("custom.png");
    }

    private String customBackground() {
        long now = System.currentTimeMillis();
        if (now - customCheckedAt < 2000 && customStamp != -1) {
            return customId;
        }
        customCheckedAt = now;
        java.nio.file.Path f = customBackgroundFile();
        long stamp;
        try {
            stamp = java.nio.file.Files.isRegularFile(f) ? java.nio.file.Files.getLastModifiedTime(f).toMillis() : 0;
        } catch (java.io.IOException e) {
            stamp = 0;
        }
        if (stamp != customStamp) {
            customStamp = stamp;
            customId = null;
            if (stamp != 0) {
                int[] size = pngSize(f);
                if (size != null) {
                    customW = size[0];
                    customH = size[1];
                    customId = pc.platform().loadImage(f);
                }
            }
        }
        return customId;
    }

    static int[] pngSize(java.nio.file.Path f) {
        try (java.io.InputStream in = java.nio.file.Files.newInputStream(f)) {
            byte[] b = new byte[24];
            int n = 0;
            while (n < 24) {
                int r = in.read(b, n, 24 - n);
                if (r < 0) {
                    return null;
                }
                n += r;
            }
            if ((b[0] & 0xFF) != 0x89 || b[1] != 'P' || b[2] != 'N' || b[3] != 'G') {
                return null;
            }
            int w = ((b[16] & 0xFF) << 24) | ((b[17] & 0xFF) << 16) | ((b[18] & 0xFF) << 8) | (b[19] & 0xFF);
            int h = ((b[20] & 0xFF) << 24) | ((b[21] & 0xFF) << 16) | ((b[22] & 0xFF) << 8) | (b[23] & 0xFF);
            return w > 0 && h > 0 ? new int[] {w, h} : null;
        } catch (java.io.IOException e) {
            return null;
        }
    }

    /** The part of a tw x th picture that fills a w x h box without stretching: {u0, v0, u1, v1}. */
    static float[] cover(int tw, int th, int w, int h) {
        float ta = tw / (float) th, ba = w / (float) Math.max(1, h);
        if (ba > ta) {
            float vh = ta / ba;
            return new float[] {0f, (1f - vh) / 2, 1f, (1f + vh) / 2};
        }
        float uw = ba / ta;
        return new float[] {(1f - uw) / 2, 0f, (1f + uw) / 2, 1f};
    }

    /**
     * Where a tw x th picture goes: zoom 1 just covers the screen; cx, cy is where its middle
     * sits, as a fraction of the screen. Returns {x, y, w, h}.
     */
    public static float[] placement(int tw, int th, int sw, int sh, float zoom, float cx, float cy) {
        float s = Math.max(sw / (float) Math.max(1, tw), sh / (float) Math.max(1, th)) * zoom;
        float w = tw * s, h = th * s;
        return new float[] {cx * sw - w / 2, cy * sh - h / 2, w, h};
    }

    /** Draws the part of a picture placed at r that's on screen (nothing outside it). */
    static void drawPlaced(Draw d, String id, float[] r, int sw, int sh, int tint) {
        float x0 = Math.max(0, r[0]), y0 = Math.max(0, r[1]);
        float x1 = Math.min(sw, r[0] + r[2]), y1 = Math.min(sh, r[1] + r[3]);
        if (x1 - x0 < 0.5f || y1 - y0 < 0.5f) {
            return;
        }
        int ix0 = Math.round(x0), iy0 = Math.round(y0), ix1 = Math.round(x1), iy1 = Math.round(y1);
        d.texture(id, ix0, iy0, ix1 - ix0, iy1 - iy0, (ix0 - r[0]) / r[2], (iy0 - r[1]) / r[3],
                (ix1 - r[0]) / r[2], (iy1 - r[1]) / r[3], tint);
    }

    /** Your picture's size in pixels (16 x 9 until it's loaded). */
    int[] customSize() {
        return new int[] {customW, customH};
    }

    String customTexture() {
        return customBackground();
    }

    private void drawBackground(Draw d, int sw, int sh, long now) {
        net.peregrine.client.core.modules.MainMenu m = mainMenu();
        if (m == null || m.background.index == 0) {
            return;
        }
        String id = backgroundTexture(m.background.index);
        if (id == null) {
            return;
        }
        boolean custom = m.background.index == net.peregrine.client.core.modules.MainMenu.CUSTOM;
        int tw = custom ? customW : 16, th = custom ? customH : 9;
        float zoom = custom ? editor.zoom(m) : 1f, cx = custom ? editor.cx(m) : 0.5f, cy = custom ? editor.cy(m) : 0.5f;
        float[] r = placement(tw, th, sw, sh, zoom, cx, cy);
        boolean editing = editor.active();
        if (m.drift.value && !editing) {
            // a slow drift so the picture feels alive (like the panorama turning)
            float t = (now % 120000L) / 120000f * (float) (Math.PI * 2);
            float grow = 1.04f;
            float gw = r[2] * (grow - 1f), gh = r[3] * (grow - 1f);
            r = new float[] {r[0] - gw / 2 + (float) Math.sin(t) * gw / 2, r[1] - gh / 2 + (float) Math.cos(t * 0.7f) * gh / 2,
                    r[2] + gw, r[3] + gh};
        }
        if (r[0] > 0.5f || r[1] > 0.5f || r[0] + r[2] < sw - 0.5f || r[1] + r[3] < sh - 0.5f) {
            // the picture doesn't reach the edges: a dark, softened copy fills in behind it
            d.rect(0, 0, sw, sh, 0xFF0B0D11);
            float[] behind = placement(tw, th, sw, sh, 1.15f, 0.5f, 0.5f);
            drawPlaced(d, id, behind, sw, sh, 0xFF3A3A3A);
            d.rect(0, 0, sw, sh, 0x50000000);
            d.shadow(Math.round(r[0]), Math.round(r[1]), Math.round(r[2]), Math.round(r[3]));
        }
        drawPlaced(d, id, r, sw, sh, 0xFFFFFFFF);
        if (m.dim.value > 0) {
            d.rect(0, 0, sw, sh, Theme.withAlpha(0, Math.round(m.dim.value / 100f * 255)));
        }
        editor.lastPlacement = r;
    }

    private void drawCard(Draw d, Platform p, int mx, int my, float dt, int a) {
        boolean hover = !editing && grid.get("recent").contains(mx, my);
        cardGlow = pc.animations() ? MenuStyle.follow(cardGlow, hover ? 1 : 0, 32, dt) : (hover ? 1 : 0);
        boolean down = hover && recentArmed;
        keyFace(d, card[0], card[1], card[2], card[3], cardGlow, down);
        float scale = grid.get("recent").textScale();
        int x = 0, y = 0, w = Math.round(card[2] / scale), h = Math.round(card[3] / scale);
        d.pushScale(card[0], card[1] + (down ? 2 : 0) - 1, scale);
        int[] icon = ServerIcons.get(pc.lastServerAddress(), null);
        int is = Math.min(26, h - 8), ix = x + 5, iy = y + (h - is) / 2;
        if (icon != null) {
            d.pushScale(ix, iy, is / (float) ServerIcons.CELLS);
            for (int i = 0; i < icon.length; i++) {
                if ((icon[i] >>> 24) != 0) {
                    d.rect(i % ServerIcons.CELLS, i / ServerIcons.CELLS, 1, 1, icon[i]);
                }
            }
            d.popScale();
        } else {
            d.roundRect(ix, iy, is, is, 3, Theme.withAlpha(a, 0x60));
            MenuIcons.draw(d, "globe", ix + 7, iy + 7, Theme.TEXT);
        }
        int tx = ix + is + 7;
        boolean roomy = h >= 38 && pc.lastServerAddress() != null && !pc.lastServerAddress().equals(pc.lastServerName());
        int textTop = y + (h - (roomy ? 30 : 21)) / 2;
        d.text("Jump back in", tx, textTop, 0xFFE5E5E5, true);
        d.text(d.trim(pc.lastServerName(), x + w - 22 - tx), tx, textTop + 10, Theme.TEXT, true);
        String addr = pc.lastServerAddress();
        if (roomy && addr != null && !addr.equals(pc.lastServerName())) {
            d.text(d.trim(addr, x + w - 22 - tx), tx, textTop + 20, Theme.MUTED, false);
        }
        // a play mark on the right
        int px = x + w - 15 + Math.round(cardGlow * 2), py = y + h / 2;
        for (int r = 0; r < 7; r++) {
            int half = r < 4 ? r : 6 - r;
            d.rect(px, py - 3 + r, half + 1, 1, Theme.mix(a, 0xFFFFFFFF, cardGlow * 0.4f));
        }
        d.popScale();
    }

    private void activate(Button hit) {
        Platform p = pc.platform();
        p.playUiSound("minecraft:ui.button.click", 0.45f, 1f);
        if (hit == editChip) {
            editing = true;
        } else if (hit == doneButton) {
            stopEditing();
        } else if (hit == resetButton) {
            selectedId = null;
            layout.reset();
        } else if (hit == hideButton && canHideSelection()) {
            layout.get(selectedId).hidden = true;
            selectedId = null;
            layout.save();
        } else if (hit == lockerButton) {
            lockerOpen = true;
            tabT = 0f;
        } else if (hit == newsButton) {
            pc.menu().choose("news");
            p.openScreen(Platform.Screen.PEREGRINE_MENU);
        } else if (hit.action != null) {
            p.openScreen(hit.action);
        }
    }

    public boolean mouseClicked(int mx, int my, int button) {
        SelfTest.count("titleclick@" + mx + "," + my + "/" + button);
        if (button == 1 && editing && dragId == null) {
            layout(pc.platform());
            String id = editableAt(mx, my);
            if (id != null) layout.reset(id);
            selectedId = null;
            return true;
        }
        if (button != 0) return false;
        armed = null;
        recentArmed = false;
        if (!editing && UpdateNotice.click(mx, my)) {
            return true;
        }
        if (editor.isOpen()) {
            return editor.mouseClicked(pc, mainMenu(), mx, my);
        }
        Platform p = pc.platform();
        layout(p);
        if (editing) {
            return editClick(mx, my);
        }
        if (!lockerOpen && editChip.contains(mx, my)) {
            armed = editChip;
            return true;
        }
        int[] box = playerBox();
        if (box != null && mx >= box[0] && mx < box[0] + box[2] && my >= box[1] && my < box[1] + box[3]) {
            preview.press(mx);
            pressedPlayer = true;
            pressX = mx;
            return true;
        }
        if (lockerOpen) {
            layoutLocker(p, null, p.screenWidth(), p.screenHeight());
            if (backButton.contains(mx, my)) {
                lockerOpen = false;
                trying = -1;
                preview.stopTrying();
                return true;
            }
            if (trying >= 0 && wearButton.contains(mx, my)) {
                java.util.List<LockerSkins.Skin> list = skins.list(p);
                if (trying < list.size()) {
                    skins.wear(p, list.get(trying), new Runnable() {
                        public void run() {
                            trying = -1;
                            preview.stopTrying();
                            preview.reload();
                        }
                    });
                }
                return true;
            }
            for (int[] c : cards) {
                if (c[0] == 4 && mx >= c[2] && mx < c[2] + c[4] && my >= c[3] && my < c[3] + c[5]) {
                    net.peregrine.client.core.modules.MainMenu m = mainMenu();
                    if (m != null) {
                        m.background.index = net.peregrine.client.core.modules.MainMenu.CUSTOM;
                        pc.markDirty();
                        editor.open();
                    }
                    return true;
                }
            }
            for (int[] c : cards) {
                if (mx >= c[2] && mx < c[2] + c[4] && my >= c[3] && my < c[3] + c[5]) {
                    if (c[0] == 2) {
                        if (lockerTab != c[1]) {
                            lockerTab = c[1];
                            tabT = 0f;
                        }
                    } else if (c[0] == 3) {
                        java.util.List<LockerSkins.Skin> list = skins.list(p);
                        if (trying == c[1] || c[1] >= list.size()) {
                            trying = -1;
                            preview.stopTrying();
                        } else {
                            LockerSkins.Skin sk = list.get(c[1]);
                            String tex = skins.texture(p, sk);
                            if (tex != null) {
                                trying = c[1];
                                preview.tryOn(tex, sk.slim, sk.legacy);
                                skins.status = "Trying on " + sk.name;
                            }
                        }
                    } else if (c[0] == 0) {
                        net.peregrine.client.core.modules.Cosmetics.setCape(c[1]);
                        if (c[1] > 0) {
                            preview.showBack();
                        }
                    } else {
                        net.peregrine.client.core.modules.MainMenu m = mainMenu();
                        if (m != null) {
                            m.background.index = c[1];
                            pc.markDirty();
                        }
                    }
                    return true;
                }
            }
            return false;
        }
        for (Button b : actions) {
            if (b.contains(mx, my)) {
                armed = b;
                return true;
            }
        }
        recentArmed = grid.get("recent").contains(mx, my);
        return recentArmed;
    }

    /** For the self-test: centre of the Locker button (or the back button while the Locker is open). */
    public int[] lockerButtonCenter() {
        layout(pc.platform());
        Button b = lockerOpen ? backButton : lockerButton;
        return new int[] {b.x + b.w / 2, b.y + b.h / 2};
    }

    /** For the self-test: centre of a Locker card (kind 0 cape, 1 background, 2 tab). */
    public int[] lockerCardCenter(int kind, int index) {
        Platform p = pc.platform();
        layout(p);
        layoutLocker(p, null, p.screenWidth(), p.screenHeight());
        for (int[] c : cards) {
            if (c[0] == kind && c[1] == index) {
                return new int[] {c[2] + c[4] / 2, c[3] + c[5] / 2};
            }
        }
        return null;
    }

    /** For the self-test: centre of the button that opens that screen, in GUI pixels. */
    public int[] centerOf(Platform.Screen action) {
        layout(pc.platform());
        for (Button[] row : new Button[][] {buttons, small}) {
            for (Button b : row) {
                if (b.action == action) {
                    return new int[] {b.x + b.w / 2, b.y + b.h / 2};
                }
            }
        }
        return null;
    }

    /** Whether to replace Minecraft's title screen (the "DART Client main menu" toggle). */
    public boolean enabled() {
        Module m = pc.module("main_menu");
        return m == null || m.enabled();
    }
}
