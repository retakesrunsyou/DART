package net.peregrine.client.core;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.peregrine.client.core.settings.ActionSetting;
import net.peregrine.client.core.settings.BoolSetting;
import net.peregrine.client.core.settings.ChoiceSetting;
import net.peregrine.client.core.settings.ColorSetting;
import net.peregrine.client.core.settings.KeySetting;
import net.peregrine.client.core.settings.PixelGridSetting;
import net.peregrine.client.core.settings.PlayerListSetting;
import net.peregrine.client.core.settings.Setting;
import net.peregrine.client.core.settings.SliderSetting;
import net.peregrine.client.core.settings.TextSetting;

/**
 * The in-game menu (Right Shift): a compact window in the middle of the screen
 * with categories down the side, a search box, and a list of features with
 * switches. Also the HUD editor, where HUD items are dragged around.
 *
 * Version adapters just forward render/mouse/key events here.
 */
public final class Menu {

    // GLFW key codes. Adapters for other input systems translate to these.
    public static final int KEY_ESCAPE = 256;
    public static final int KEY_ENTER = 257;
    public static final int KEY_BACKSPACE = 259;

    private static final int TITLE_H = 36;
    private static final int TABBAR_H = 20;
    private static final int TILE_GAP = 6;
    private static final int SIDE_ROW = 21;
    private static final int TABS_H = 22;

    private final Peregrine pc;
    private String search = "";
    private boolean searchFocused;
    private int windowX = -1, windowY = -1;
    private int windowW, windowH;
    private int dragX, dragY;
    private boolean movingWindow, resizingWindow;
    private int resizeEdges, startX, startY, startW, startH;   // edge bits: 1 left, 2 right, 4 top, 8 bottom
    private String group;         // the tab along the top of the modules list (null: all)
    private int chipScroll, chipMax;
    private final List<Hit> chipHits = new ArrayList<Hit>();
    private int onlyX, onlyW, filterY, favoriteX, tabsY, tabLeft, tabRight;
    private int returnScroll;
    private boolean favoritesOnly;
    private float lineX, lineW;
    private int selX, selW;
    private int scroll;
    private float smoothScroll;
    private int maxScroll;
    private boolean editingHud;
    private final HudEditor editor;
    private float k = 1f;        // the menu is drawn at this fraction of the GUI scale, for finer detail
    private int lastMx;  // mouse position from the last frame (screen pixels)
    private long openedAt;
    private long lastFrame;
    private final Map<Module, Float> knob = new IdentityHashMap<Module, Float>();
    private final Map<Module, Float> rowGlow = new IdentityHashMap<Module, Float>();
    private Module page;          // the feature whose settings page is open, or null for the list
    private long pageOpenedAt;
    private SliderSetting draggingSlider;
    private int dragClickedAt, dragEventAt, dragSeenAt;   // for the log line when a slider is let go
    private TextSetting typing;        // the text box being typed into
    private KeySetting bindingKey;     // a key setting waiting for a key
    private final Map<Setting, Float> settingKnob = new IdentityHashMap<Setting, Float>();
    private Module binding;       // waiting for a key for this feature's keybind
    private long boundAt;         // when a key was just bound (its typed character is swallowed)
    private int cols = 2;
    private int tileW = 80, tileH = 76;
    private long listShownAt;
    private int view;             // 0 modules, 1 settings, 2 keybinds, 3 a panel (mods, shaders, packs, locker, friends)
    private String section = "cat:all";  // what's chosen in the sidebar
    private String expanded = "modules"; // the sidebar group that's open (one at a time)
    private final Map<String, Float> expand = new java.util.HashMap<String, Float>();
    private final Map<String, Float> sideGlow = new java.util.HashMap<String, Float>();
    private final Map<String, MenuPanel> panels = new java.util.HashMap<String, MenuPanel>();
    private final List<Hit> sideHits = new ArrayList<Hit>();
    private float sideSlide = -1;
    private int sideX, sideY, sideW, sideH;
    private String sideHint;
    private int sideHintY;
    private int sideScroll, maxSideScroll;
    private boolean onlyOn;       // the ≡ button: show only what's switched on
    private final ColorPicker picker = new ColorPicker();
    private String listSearch = "";
    private final Map<HudModule, List<Setting>> styleRows = new IdentityHashMap<HudModule, List<Setting>>();
    /** "All HUD items": a page whose look applies to every HUD item at once. */
    private final HudModule allHud = new HudModule("all_hud", "All HUD items",
            "Applies to every HUD item", false, 0f, 0f) {
        @Override
        public int width(Draw d, Platform p) {
            return 0;
        }

        @Override
        public int height(Draw d, Platform p) {
            return 0;
        }

        @Override
        public void render(Draw d, Platform p, int x, int y) {
        }
    };
    private int menuBtnX;

    /** Something clickable on a settings page, from the last frame (menu pixels). */
    private static final class Hit {
        final String id;
        final int x, y, w, h;
        final Setting setting;

        Hit(String id, int x, int y, int w, int h, Setting setting) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.setting = setting;
        }
    }

    private final List<Hit> hits = new ArrayList<Hit>();

    // Layout from the last render, used for clicks.
    private int px, py, pw, ph, listX, listY, listW, listH;
    private int editX, editY, editW, editH;
    private int doneX, doneY, doneW, doneH;
    private int closeX, closeY;
    private int searchX, searchY, searchW;

    Menu(Peregrine pc) {
        this.pc = pc;
        this.editor = new HudEditor(pc);
    }

    /**
     * How much smaller than Minecraft's GUI the menu is drawn. At GUI scale 3 or
     * more it uses one step down (e.g. 3 -> 2), which keeps the pixel font sharp
     * while making text and buttons smaller and tidier.
     */
    static float uiScale(Platform p) {
        long g = Math.round(p.guiScale());
        return g >= 3 ? (g - 1f) / g : 1f;
    }

    private int s(int ui) {
        return Math.round(ui * k);
    }

    /** Call when the menu screen opens. */
    public void open() {
        openedAt = System.currentTimeMillis();
        listShownAt = openedAt;
        binding = null;
        lastFrame = 0;
        search = "";
        scroll = 0;
        smoothScroll = 0;
        editingHud = false;
        editor.open();
        ordered.clear();
        knob.clear();
        rowGlow.clear();
        lineW = 0;
        page = null;
        listSearch = "";
        searchFocused = false;
        typing = null;
        bindingKey = null;
        picker.close();
        dropdown = null;
        draggingSlider = null;
        hits.clear();
        sideSlide = -1;
        sideScroll = 0;
        MenuPanel pn = panel();
        if (pn != null) {
            pn.shown();
            pn.searchChanged("");
        }
    }

    static final class WindowPlacement {
        final int x, y, width, height;

        WindowPlacement(int x, int y, int width, int height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }
    }

    WindowPlacement windowPlacement() {
        return windowX < 0 || windowY < 0 ? null : new WindowPlacement(windowX, windowY, windowW, windowH);
    }

    void restoreWindowPlacement(WindowPlacement placement) {
        if (placement.x >= 0 && placement.y >= 0 && placement.width > 0 && placement.height > 0) {
            windowX = placement.x;
            windowY = placement.y;
            windowW = placement.width;
            windowH = placement.height;
        }
    }

    // ------------------------------------------------------------ the sidebar

    /** One line of the sidebar: a group (with children that drop down) or a page. */
    private static final class Node {
        final String id, label;
        final Icons icon;
        final Node[] kids;

        Node(String id, String label, Icons icon, Node... kids) {
            this.id = id;
            this.label = label;
            this.icon = icon;
            this.kids = kids;
        }
    }

    private static final Node[] SIDEBAR = {
        new Node("modules", "Modules", Icons.GRID),
        new Node("performance", "Performance", Icons.GAUGE),
        null,
        new Node("mods", "Mods", Icons.MODS, new Node("mods:installed", "Installed", null), new Node("mods:browse", "Browse", null)),
        new Node("shaders", "Shaders", Icons.SUN, new Node("shaders:installed", "Installed", null), new Node("shaders:browse", "Browse", null)),
        new Node("packs", "Packs", Icons.LAYERS, new Node("packs:installed", "Installed", null), new Node("packs:browse", "Browse", null)),
        new Node("schematics", "Schematics", Icons.CUBE),
        null,
        new Node("locker", "Locker", Icons.SHIRT),
        new Node("friends", "Friends", Icons.PEOPLE),
        new Node("news", "What's new", Icons.NEWS),
        null,
        new Node("keybinds", "Keybinds", Icons.KEYBOARD),
        new Node("settings", "Settings", Icons.SLIDERS),
    };

    /** The page shown for a sidebar choice (null for modules, settings and keybinds). */
    private MenuPanel panel() {
        if (view != 3) {
            return null;
        }
        MenuPanel pn = panels.get(section);
        if (pn == null) {
            if (section.equals("performance") || section.equals("news")) {
                pn = new LightPanel(pc, this, section.equals("performance"));
            } else if (section.equals("locker")) {
                pn = new LockerPanel(pc, this);
            } else if (section.equals("friends")) {
                pn = new FriendsPanel(pc, this);
            } else if (section.equals("schematics")) {
                pn = new SchematicsPanel(pc, this);
            } else if (section.equals("voice")) {
                pn = new VoicePanel(pc, this);
            } else if (section.equals("reaction")) {
                pn = new ReactionPanel(pc, this);
            } else {
                String[] parts = section.split(":");
                Library.Kind kind = parts[0].equals("mods") ? Library.Kind.MODS
                        : parts[0].equals("shaders") ? Library.Kind.SHADERS : Library.Kind.PACKS;
                pn = new LibraryPanel(pc, this, kind, parts.length > 1 && parts[1].equals("browse"));
            }
            panels.put(section, pn);
            pn.shown();
        }
        return pn;
    }

    /** Opens the reaction test (from the crosshair's settings). */
    public void showReactionTest() {
        choose("reaction");
    }

    /** Chooses something in the sidebar. */
    void choose(String id) {
        picker.close();
        dropdown = null;
        if (page != null) {
            closePage();
        }
        if (id.equals("modules")) {
            id = "cat:all";
        }
        if (id.startsWith("cat:")) {   // old names for the tabs: cat:all, cat:HUD, cat:PERFORMANCE
            String c = id.substring(4);
            chipScroll = 0;
            group = c.equals("HUD") ? ModuleGroups.HUD : c.equals("PERFORMANCE") ? ModuleGroups.PERF : null;
            id = "cat:all";
        }
        boolean changed = !id.equals(section);
        section = id;
        if (id.equals("cat:all")) {
            view = 0;
            expanded = "";
        } else if (id.equals("settings")) {
            view = 1;
        } else if (id.equals("keybinds")) {
            view = 2;
        } else {
            view = 3;
            int colon = id.indexOf(':');
            if (colon > 0) {
                expanded = id.substring(0, colon);
            }
        }
        scroll = 0;
        smoothScroll = 0;
        hits.clear();
        if (changed) {
            listShownAt = System.currentTimeMillis();
            if (view == 0) {
                search = listSearch;
            } else {
                search = "";
            }
            searchFocused = false;
            MenuPanel pn = panel();
            if (pn != null) {
                pn.shown();
                pn.searchChanged("");
            }
        }
    }

    /** A group's header was clicked: open it (choosing its first page), or fold it away again. */
    private void toggleGroup(Node n) {
        if (n.id.equals("modules") && section.startsWith("cat:") && !section.equals("cat:all")) {
            choose("cat:all");  // from HUD (or another category) to all of them
            expanded = n.id;
            return;
        }
        boolean inside = n.id.equals("modules") && section.equals("cat:all");
        for (Node k : n.kids) {
            inside |= k.id.equals(section);
        }
        if (inside && n.id.equals(expanded)) {  // clicked again: fold it away
            expanded = "";
            return;
        }
        if (!inside) {
            choose(n.id.equals("modules") ? "cat:all" : n.kids[0].id);
        }
        expanded = n.id;
    }

    // ---- for the menu's pages (MenuPanel)

    void clipArea(Draw d, int x, int y, int w, int h) {
        d.popScale();
        d.clip(s(x), s(y), s(w), s(h));
        d.pushScale(0, 0, k);
    }

    void unclipArea(Draw d) {
        d.popScale();
        d.unclip();
        d.pushScale(0, 0, k);
    }

    void scrollbar(Draw d, int top, int viewH, int scrollNow, int max, float smooth, int a) {
        scrollbar(d, top, viewH, max, smooth, a, null);
    }

    // The scrollbar drawn this frame, so it can be grabbed and dragged (or its track clicked).
    private int sbX = -1, sbTop, sbTrack, sbBarH, sbMax;
    private java.util.function.IntConsumer sbSet;
    private boolean sbDragging;
    private int sbGrab, guiMx, guiMy;
    private float sbGlow, frameTime;

    /** A scrollbar down the right edge; with set, it can be dragged and its track clicked. */
    void scrollbar(Draw d, int top, int viewH, int max, float smooth, int a, java.util.function.IntConsumer set) {
        if (max <= 0) {
            return;
        }
        int track = viewH - 4;
        int barH = Math.max(18, track * viewH / (viewH + max));
        int barY = top + 2 + Math.round((track - barH) * (Math.max(0f, Math.min(smooth, max)) / max));
        int x = px + pw - 8;
        if (set != null) {
            sbSmooth = smooth;
        }
        boolean hover = set != null && (sbDragging || in(guiMx, guiMy, x - 4, top, 12, viewH));
        sbGlow = follow(sbGlow, hover ? 1 : 0, 24, frameTime);
        int w = 2 + Math.round(2 * sbGlow);
        int bx = x + 2 - w / 2;
        d.roundRect(bx, top + 2, w, track, 1, Theme.withAlpha(a, Math.round(0x18 * sbGlow)));
        d.roundRect(bx, barY, w, barH, 1, sbDragging ? a : Theme.withAlpha(a, 0x56 + Math.round(0x94 * sbGlow)));
        if (set != null) {
            sbX = x;
            sbTop = top + 2;
            sbTrack = track;
            sbBarH = barH;
            sbMax = max;
            sbSet = set;
        }
    }

    /** Where the pointer puts the scroll while dragging the scrollbar. */
    private void sbFollow(int my) {
        if (sbSet == null || sbTrack <= sbBarH) {
            return;
        }
        float t = (my - sbGrab - sbTop) / (float) (sbTrack - sbBarH);
        sbSet.accept(Math.round(Math.max(0f, Math.min(1f, t)) * sbMax));
    }

    /** A click on the scrollbar: grab the thumb, or jump there and grab it. */
    private boolean sbClicked(int mx, int my) {
        if (sbX < 0 || sbSet == null || !in(mx, my, sbX - 4, sbTop - 2, 12, sbTrack + 4)) {
            return false;
        }
        int barY = sbTop + Math.round((sbTrack - sbBarH) * (Math.max(0f, Math.min(smoothNow(), sbMax)) / sbMax));
        sbGrab = my >= barY && my < barY + sbBarH ? my - barY : sbBarH / 2;
        sbDragging = true;
        sbFollow(my);
        return true;
    }

    private float sbSmooth;

    private float smoothNow() {
        return sbSmooth;
    }

    /** Opens a feature's settings page (the gear on its row, or right-click). */
    void openPage(Module m) {
        if (page == null) {
            listSearch = search;
            returnScroll = Math.round(smoothScroll);
        }
        search = "";
        picker.close();
        dropdown = null;
        searchFocused = false;
        page = m;
        pageOpenedAt = System.currentTimeMillis();
        scroll = 0;
        smoothScroll = 0;
        hits.clear();
        settingKnob.clear();
    }

    public Module page() {
        return page;
    }

    /** Every feature has a page: its keybind, plus options and (for HUD items) its look. */
    static boolean hasPage(Module m) {
        return true;
    }

    public Module binding() {
        return binding;
    }

    // ---- for the self-test (see SelfTest)

    boolean editingHud() {
        return editingHud;
    }

    /** True while the HUD editor is open (items that are normally hidden show a stand-in to place). */
    public boolean isEditingHud() {
        return editingHud;
    }

    String search() {
        return search;
    }

    String section() {
        return section;
    }

    /** Modrinth results showing on a Browse page (for the self-test). */
    int browseResults() {
        MenuPanel pn = panel();
        return pn instanceof LibraryPanel ? ((LibraryPanel) pn).resultCount() : -1;
    }

    HudEditor editor() {
        return editor;
    }

    /** Centre of something on screen, in GUI pixels, or null if it isn't showing. */
    int[] centerOf(String what) {
        if (editingHud) {
            return editor.centerOf(what);
        }
        layout(pc.platform());
        if (what.equals("search")) {
            return canSearch(panel()) && searchW > 0 ? new int[] {s(searchX + searchW / 2), s(searchY + TABBAR_H / 2)} : null;
        }
        if (what.equals("edit")) {
            return editW > 0 ? new int[] {s(editX + editW / 2), s(editY + editH / 2)} : null;
        }
        if (what.startsWith("view:") || what.startsWith("side:")) {
            String id = what.startsWith("side:") ? what.substring(5)
                    : what.equals("view:Settings") ? "settings" : what.equals("view:Keybinds") ? "keybinds" : "modules";
            for (Hit h : sideHits) {
                if (h.id.equals(id)) {
                    return new int[] {s(h.x + h.w / 2), s(h.y + h.h / 2)};
                }
            }
            return null;
        }
        if (what.startsWith("panel:") && panel() != null) {
            for (MenuPanel.Spot sp : panel().spots) {
                if (sp.id.equals(what.substring(6))) {
                    return new int[] {s(sp.x + sp.w / 2), s(sp.y + sp.h / 2)};
                }
            }
            return null;
        }
        if (page != null || view != 0) {
            for (Hit h : hits) {
                if (h.id.equals(what)) {
                    return new int[] {s(h.x + h.w / 2), s(h.y + h.h / 2)};
                }
            }
            return null;
        }
        List<Module> mods = visible();
        for (int i = 0; i < mods.size(); i++) {
            int[] c = card(i);
            if (what.equals("gear:" + mods.get(i).id)) {  // the tile itself opens its options
                int y = c[1] + tileH / 2;
                return y > listY && y < listY + listH ? new int[] {s(c[0] + c[2] / 2), s(y)} : null;
            }
            if (mods.get(i).id.equals(what)) {  // its switch
                int[] tg = toggleAt(c);
                int y = tg[1] + tg[3] / 2;
                return y > listY && y < listY + listH ? new int[] {s(tg[0] + tg[2] / 2), s(y)} : null;
            }
        }
        return null;
    }

    /** Call when the menu screen closes. */
    public void close() {
        search = "";
        listSearch = "";
        searchFocused = false;
        movingWindow = false;
        resizingWindow = false;
        resizeEdges = 0;
        pc.platform().setCursor(0);
        binding = null;
        editor.mouseReleased();
        editingHud = false;
        pc.markDirty();
    }

    /** The adapter dims the game behind the menu, but not while editing the HUD. */
    public boolean wantsShade() {
        return !editingHud;
    }

    private static boolean in(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static final java.util.Comparator<Module> BY_NAME = (left, right) -> {
        if (left.favorite != right.favorite) return left.favorite ? -1 : 1;
        return left.displayName().compareToIgnoreCase(right.displayName());
    };

    private final List<Module> ordered = new ArrayList<>();
    private final List<Module> filtered = new ArrayList<>();

    /** The registry is fixed during play. Re-sort only if a favorite or a rename changes the order. */
    private List<Module> visible() {
        List<Module> registry = pc.modules();
        if (ordered.size() != registry.size()) {
            ordered.clear();
            ordered.addAll(registry);
        }
        for (int i = 1; i < ordered.size(); i++) {
            if (BY_NAME.compare(ordered.get(i - 1), ordered.get(i)) > 0) {
                ordered.sort(BY_NAME);
                break;
            }
        }
        filtered.clear();
        for (Module m : ordered) {
            if (view == 0) {
                if (group != null && !group.equals(ModuleGroups.of(m))) continue;
                if ((onlyOn && !m.enabled()) || (favoritesOnly && !m.favorite)) continue;
            }
            if (m.matches(search) && pc.platform().supports(m.id)) filtered.add(m);
        }
        return filtered;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Center on first use and keep the saved window inside the current screen. */
    private void layout(Platform p) {
        int sw = Math.round(p.screenWidth() / k);
        int sh = Math.round(p.screenHeight() / k);
        int fitW = sw - 16, fitH = sh - 16;
        pw = Math.min(fitW, windowW > 0 ? windowW : clamp(Math.round(sw * 0.85f), 390, 650));
        ph = Math.min(fitH, windowH > 0 ? windowH : clamp(Math.round(sh * 0.85f), 226, 388));
        px = windowX < 0 ? (sw - pw) / 2 : clamp(windowX, 8, sw - pw - 8);
        py = windowY < 0 ? (sh - ph) / 2 : clamp(windowY, 8, sh - ph - 8);
        closeX = px + pw - 25;
        closeY = py + 10;
        boolean list = view == 0 && page == null;
        sideX = px + 7;
        sideW = pw < 402 ? 31 : clamp(pw / 5, 105, 118);
        sideY = py + TITLE_H + 1;
        editX = sideX;
        editW = sideW;
        editH = 20;
        editY = py + ph - 9 - editH;
        sideH = editY - sideY - 6;
        listX = sideX + sideW + 18;
        listY = py + TITLE_H + 6;
        listW = px + pw - 13 - listX;
        filterY = searchY = py + 8;
        onlyW = listW >= 326 ? 65 : 47;
        onlyX = closeX - 8 - onlyW;
        favoriteX = onlyX - 25;
        int searchRight = list ? favoriteX - 5 : closeX - 8;
        int space = searchRight - listX;
        searchW = clamp(Math.round(listW * 0.42f), 70, Math.min(176, space - 58));
        searchX = searchRight - searchW;
        menuBtnX = searchX - 2;
        tabsY = py + TITLE_H;
        if (list) {
            listY = tabsY + TABS_H + 6;
        }
        listH = py + ph - 10 - listY;
        cols = Math.max(1, (listW + TILE_GAP) / ((pc.compactRows() ? 149 : 176) + TILE_GAP));
        tileW = (listW - TILE_GAP * (cols - 1)) / cols;
        tileH = pc.compactRows() ? 22 : 33;
    }

    /** Tile i of the grid: x, y, width (menu pixels, scrolled). */
    private int[] card(int i) {
        int col = i % cols, row = i / cols;
        return new int[] {listX + col * (tileW + TILE_GAP), listY + row * (tileH + TILE_GAP) - Math.round(smoothScroll), tileW};
    }


    /** With animations off, every fade and slide counts as long finished. */
    private long anim(long started) {
        return pc.animations() ? started : 0L;
    }

    /** A row's switch, on the right: x, y, width, height. */
    private int[] toggleAt(int[] c) {
        return new int[] {c[0] + c[2] - 29, c[1] + (tileH - 10) / 2, 21, 10};
    }

    private static final int GRID_H = 15 * 7 + 26;

    private int[] starAt(int[] c) {
        return new int[] {c[0] + c[2] - 44, c[1] + (tileH - 10) / 2};
    }

    // ------------------------------------------------------------ drawing

    /** How far the opening fade has got, 0-1; adapters use it to fade the background shade too. */
    public float fade() {
        return FadeDraw.progress(anim(openedAt), 145);
    }

    public void render(Draw raw, int screenMx, int screenMy) {
        Platform p = pc.platform();
        k = uiScale(p);
        lastMx = screenMx;
        layout(p);
        if ((draggingSlider != null || movingWindow || resizingWindow || sbDragging) && p.mouseHeld() == 0) {
            mouseReleased();   // let go somewhere the menu didn't hear about
        }
        guiMx = Math.round(screenMx / k);
        guiMy = Math.round(screenMy / k);
        if (sbDragging) {
            sbFollow(guiMy);
        }
        sbX = -1;
        if (draggingSlider != null && !editingHud && screenMx > -500) {
            // A held slider follows the pointer the menu is drawn with (flat or 3D), every frame.
            float before = draggingSlider.value;
            slideTo(draggingSlider, Math.round(screenMx / k));
            dragSeenAt = Math.round(screenMx / k);
            if (draggingSlider.value != before) {
                styleChanged(draggingSlider);
            }
        }
        SelfTest.count(editingHud ? "editor" : "menu");
        long now = System.currentTimeMillis();
        float dt = lastFrame == 0 ? 0f : Math.max(0f, Math.min(0.1f, (now - lastFrame) / 1000f));
        lastFrame = now;
        frameTime = dt;
        if (editingHud) {
            editor.render(raw, screenMx, screenMy, k);
            return;
        }
        float t = fade();
        Draw d = t < 1f ? new FadeDraw(raw, t) : raw;
        d.pushScale(0, 0, k);
        sideHint = null;
        renderMenu(d, Math.round(screenMx / k), Math.round(screenMy / k), p, t, dt, now);
        if (sideHint != null && dropdown == null && !picker.open()) {
            int x = listX - 7, w = d.width(sideHint) + 14;
            d.roundRect(x, sideHintY, w, 18, 4, MenuStyle.FIELD);
            d.roundOutline(x, sideHintY, w, 18, 4, MenuStyle.BORDER);
            d.text(sideHint, x + 7, sideHintY + 5, Theme.TEXT, false);
        }
        d.popScale();
    }

    private void renderMenu(Draw d, int mx, int my, Platform p, float t, float dt, long now) {
        if (t < 1f) {
            int lift = Math.round((1f - t) * 4);
            py += lift;
            listY += lift;
            searchY += lift;
            filterY += lift;
            closeY += lift;
            editY += lift;
            tabsY += lift;
            sideY += lift;
        }
        int a = pc.accent();

        MenuPanel pn = page == null ? panel() : null;
        boolean searchable = canSearch(pn);
        boolean library = view == 0 && page == null;
        if (pc.menuBackground() == 0) {
            d.shadow(px, py, pw, ph);
        }
        d.roundRect(px, py, pw, ph, 7, pc.menuBg(MenuStyle.WINDOW));
        int divider = sideX + sideW + 7;
        int rail = pc.menuBg(MenuStyle.SIDE);
        d.roundRect(px, py, divider - px, ph, 7, rail);
        d.rect(divider - 7, py, 7, ph, rail);
        d.rect(divider, py + 1, 1, ph - 2, MenuStyle.DIVIDER);
        d.roundOutline(px, py, pw, ph, 7, MenuStyle.BORDER);
        if (!library) {
            d.rect(divider + 1, py + TITLE_H, px + pw - divider - 2, 1, MenuStyle.DIVIDER);
        }

        if (sideW < 50 || !d.hasTextures()) {
            Glass.logo(d, sideX + 5, py + 8, 2.25f, Theme.TEXT);
        } else {
            d.texture(Art.wordmark(50), sideX + 9, py + 12, 50, 13, 0, 0, 1, 1, Theme.TEXT);
        }

        int titleX = listX;
        if (page != null) {
            boolean back = in(mx, my, listX, searchY, 18, TABBAR_H);
            float glow = sideGlowOf("back", back, dt);
            d.roundRect(listX, searchY, 18, TABBAR_H, 4, Theme.withAlpha(a, Math.round(glow * 32)));
            Icons.BACK.draw(d, listX + 3, py + 12, 12, Theme.mix(MenuStyle.SECONDARY, Theme.TEXT, glow));
            titleX += 23;
        }
        if (!searchable) {
            menuBtnX = closeX - 2;
        }
        String title = d.fitLabel(crumb(), menuBtnX - titleX - 4);
        d.label(title, titleX, py + 14, Theme.TEXT);
        float cg = sideGlowOf("close", in(mx, my, closeX, closeY, 16, 16), dt);
        d.roundRect(closeX, closeY, 16, 16, 4, Theme.withAlpha(a, Math.round(cg * 24)));
        Icons.CLOSE.draw(d, closeX + 3, closeY + 3, 10, Theme.mix(MenuStyle.SECONDARY, Theme.TEXT, cg));
        if (library) {
            drawFilters(d, mx, my, dt, a);
        }
        if (searchable) {
            boolean searching = !search.isEmpty();
            boolean hovering = in(mx, my, searchX, searchY, searchW, TABBAR_H);
            float focus = sideGlowOf("search", searchFocused || hovering, dt);
            d.roundRect(searchX, searchY, searchW, TABBAR_H, 5, MenuStyle.FIELD);
            d.roundOutline(searchX, searchY, searchW, TABBAR_H, 5,
                    Theme.mix(MenuStyle.BORDER, searchFocused ? a : 0xFF565860, focus));
            Icons.SEARCH.draw(d, searchX + 6, searchY + 5, 10, searchFocused ? a : MenuStyle.SUBTLE);
            String hint = pn != null ? pn.placeholder() : page != null ? "Search settings" : view == 2 ? "Search keybinds" : "Search modules";
            int room = searchW - (searching ? 40 : 26);
            String shown = searchFocused ? tail(d, search, room) : d.trim(searching ? search : hint, room);
            d.text(shown, searchX + 20, searchY + 6, searching || searchFocused ? Theme.TEXT : MenuStyle.SUBTLE, false);
            if (searchFocused && (!pc.animations() || (now / 500) % 2 == 0)) {
                d.rect(searchX + 21 + d.width(shown), searchY + 5, 1, 10, a);
            }
            if (searching) {
                boolean clear = in(mx, my, searchX + searchW - 17, searchY, 17, TABBAR_H);
                Icons.CLOSE.draw(d, searchX + searchW - 13, searchY + 6, 8, clear ? Theme.TEXT : MenuStyle.SUBTLE);
            }
        }
        int hot = resizingWindow ? resizeEdges : movingWindow ? 0 : resizeEdgesAt(mx, my);
        p.setCursor(hot == 0 ? 0 : cursorFor(hot));
        if (hot != 0) {
            int len = (hot & 3) != 0 && (hot & 12) != 0 ? 16 : 0;
            int c = Theme.TEXT;
            if (len > 0) {
                int cx = (hot & 1) != 0 ? px : px + pw - 2, cy = (hot & 4) != 0 ? py : py + ph - 2;
                int hx = (hot & 1) != 0 ? px : px + pw - len, vy = (hot & 4) != 0 ? py : py + ph - len;
                d.rect(hx, cy, len, 2, c);
                d.rect(cx, vy, 2, len, c);
            } else if ((hot & 3) != 0) {
                d.rect((hot & 1) != 0 ? px : px + pw - 2, py + TITLE_H, 2, ph - TITLE_H, c);
            } else {
                d.rect(px, (hot & 4) != 0 ? py : py + ph - 2, pw, 2, c);
            }
        }
        drawSidebar(d, mx, my, dt, a);
        boolean editHover = in(mx, my, editX, editY, editW, editH);
        float eg = sideGlowOf("edit", editHover, dt);
        MenuStyle.button(d, editX, editY, editW, editH, false, eg, a, editHover && p.mouseHeld() == 1);
        Icons.HUD.draw(d, sideW < 50 ? editX + 10 : editX + 9, editY + 5, 11, Theme.TEXT);
        if (sideW >= 50) {
            d.text("Edit HUD", editX + 27, editY + 6, Theme.TEXT, false);
        } else if (editHover) {
            sideHint = "Edit HUD";
            sideHintY = editY + 1;
        }

        if (page != null) {
            renderPage(d, mx, my, p, dt, now, a);
            return;
        }
        if (view == 1) {
            renderSettingsView(d, mx, my, dt, a);
            return;
        }
        if (view == 2) {
            renderKeybindView(d, mx, my, dt, now, a);
            return;
        }
        if (pn != null) {
            pn.render(transition(d, listShownAt), mx, my, listX, listY, listW, listH, dt, now, a);
            return;
        }

        // Module cards
        List<Module> mods = visible();
        int rows = (mods.size() + cols - 1) / cols;
        maxScroll = Math.max(0, rows * (tileH + TILE_GAP) - TILE_GAP - listH);
        scroll = clamp(scroll, 0, maxScroll);
        smoothScroll = follow(smoothScroll, scroll, 24, dt);
        if (Math.abs(scroll - smoothScroll) < 0.5f) {
            smoothScroll = scroll;
        }

        clipArea(d, listX, listY, listW, listH);
        Draw content = transition(d, listShownAt);
        boolean mouseInList = in(mx, my, listX, listY, listW, listH);
        int stride = tileH + TILE_GAP;
        int first = Math.max(0, Math.round(smoothScroll) / stride * cols);
        int end = Math.min(mods.size(), first + (listH / stride + 2) * cols);
        for (int i = first; i < end; i++) {
            Module m = mods.get(i);
            int[] c = card(i);
            boolean hover = mouseInList && in(mx, my, c[0], c[1], c[2], tileH);
            float glow = follow(rowGlow.getOrDefault(m, 0f), hover ? 1 : 0, 30, dt);
            rowGlow.put(m, glow);
            drawTile(content, m, c, mx, my, hover, glow, animate(m, dt), a);
        }
        scrollEdges(d, listX, listY, listW, listH);
        unclipArea(d);
        if (mods.isEmpty()) {
            String none = !search.isEmpty() ? "No modules match “" + d.trim(search, listW - 110) + "”"
                    : favoritesOnly && onlyOn ? "No active favorites here"
                    : favoritesOnly ? "No favorites in this selection" : "No active modules in this selection";
            String hint = !search.isEmpty() ? "Clear the search to see more modules"
                    : favoritesOnly && onlyOn ? "Turn off Active to see disabled favorites"
                    : favoritesOnly ? "Star a module to keep it here" : "Turn off Active to see all modules";
            int center = listX + listW / 2;
            d.label(none, center - d.labelWidth(none) / 2, listY + listH / 2 - 12, Theme.TEXT);
            d.text(hint, center - d.width(hint) / 2, listY + listH / 2 + 4, MenuStyle.SUBTLE, false);
        }
        scrollbar(d, listY, listH, in(mx, my, listX, listY, listW + 8, listH), a);
    }

    /** Soften the cut through partial rows, leaving the first and last rows clear at rest. */
    private void scrollEdges(Draw d, int x, int y, int w, int h) {
        if (maxScroll == 0 || !d.hasTextures() || pc.menuBackground() != 0) return;
        int depth = 7;
        String mask = Draw.GUI + "spot.png";
        if (smoothScroll > 0) {
            d.texture(mask, x, y, w, depth, 0.5f, 0.5f, 0.5f, 1f,
                    Theme.withAlpha(MenuStyle.WINDOW, Math.round(228 * Math.min(1, smoothScroll / depth))));
        }
        if (smoothScroll < maxScroll) {
            d.texture(mask, x, y + h - depth, w, depth, 0.5f, 0f, 0.5f, 0.5f,
                    Theme.withAlpha(MenuStyle.WINDOW, Math.round(228 * Math.min(1, (maxScroll - smoothScroll) / depth))));
        }
    }

    private Draw transition(Draw d, long start) {
        float progress = FadeDraw.progress(anim(start), 130);
        return progress >= 1f ? d : new FadeDraw(d, 0.28f + 0.72f * progress);
    }

    private void drawFilters(Draw d, int mx, int my, float dt, int accent) {
        int active = 0;
        if (onlyW >= 60) {
            for (Module m : pc.modules()) {
                if (m.enabled() && pc.platform().supports(m.id)) active++;
            }
        }
        boolean overStar = in(mx, my, favoriteX, filterY, 20, TABBAR_H);
        boolean overActive = in(mx, my, onlyX, filterY, onlyW, TABBAR_H);
        MenuStyle.button(d, favoriteX, filterY, 20, TABBAR_H, favoritesOnly, sideGlowOf("stars", overStar, dt), accent);
        Icons.STAR.draw(d, favoriteX + 4, filterY + 4, 12, favoritesOnly ? Theme.onColor(accent) : Theme.TEXT);
        MenuStyle.button(d, onlyX, filterY, onlyW, TABBAR_H, onlyOn, sideGlowOf("active", overActive, dt), accent);
        int ink = onlyOn ? Theme.onColor(accent) : Theme.TEXT;
        String enabled = onlyW < 60 ? "Active" : "Active  " + active;
        if (onlyOn && onlyW >= 60) {
            MenuIcons.draw(d, "check", onlyX + 5, filterY + 6, 8, ink);
        }
        d.text(enabled, onlyX + (onlyW - d.width(enabled)) / 2 + (onlyOn && onlyW >= 60 ? 4 : 0), filterY + 6, ink, false);

        chipHits.clear();
        int tabCount = ModuleGroups.ALL.length + 1;
        int labels = d.width("All");
        for (String name : ModuleGroups.ALL) {
            labels += d.width(name);
        }
        boolean shorten = labels + tabCount * 9 > listW;
        if (shorten) {
            labels = d.width("All");
            for (String name : ModuleGroups.ALL) {
                labels += d.width(tabLabel(name, true));
            }
        }
        boolean overflow = labels + tabCount * 8 > listW;
        tabLeft = listX + (overflow ? 14 : 0);
        tabRight = listX + listW - (overflow ? 14 : 0);
        int padding = clamp((tabRight - tabLeft - labels) / tabCount, 8, 18);
        chipMax = Math.max(0, labels + tabCount * padding - (tabRight - tabLeft));
        chipScroll = clamp(chipScroll, 0, chipMax);
        if (overflow) {
            arrowLeft(d, listX + 3, tabsY + 7, chipScroll > 0 ? Theme.TEXT : MenuStyle.BORDER);
            arrowRight(d, tabRight + 5, tabsY + 7, chipScroll < chipMax ? Theme.TEXT : MenuStyle.BORDER);
        }
        d.rect(listX, tabsY + TABS_H - 1, listW, 1, MenuStyle.DIVIDER);
        clipArea(d, tabLeft, tabsY, tabRight - tabLeft, TABS_H);
        int x = tabLeft - chipScroll;
        for (int i = 0; i < tabCount; i++) {
            String g = i == 0 ? null : ModuleGroups.ALL[i - 1];
            String name = g == null ? "All" : tabLabel(g, shorten);
            int w = d.width(name) + padding;
            boolean selected = java.util.Objects.equals(group, g);
            boolean hover = in(mx, my, x, tabsY, w, TABS_H) && mx >= tabLeft && mx < tabRight;
            float glow = sideGlowOf("tab." + name, hover, dt);
            if (selected) {
                selX = x - tabLeft + chipScroll + padding / 2 - 2;
                selW = w - padding + 4;
            }
            int color = selected ? Theme.TEXT : Theme.mix(MenuStyle.SUBTLE, Theme.TEXT, glow);
            d.text(name, x + padding / 2, tabsY + 6, color, false);
            chipHits.add(new Hit(g == null ? "" : g, x, tabsY, w, TABS_H, null));
            x += w;
        }
        if (lineW <= 0) {
            lineX = selX;
            lineW = selW;
        }
        lineX = follow(lineX, selX, 30, dt);
        lineW = follow(lineW, selW, 30, dt);
        d.rect(tabLeft + Math.round(lineX) - chipScroll, tabsY + TABS_H - 2, Math.round(lineW), 2, accent);
        unclipArea(d);
    }

    /** A tab's name; the long ones get a short form when the window is narrow. */
    private static String tabLabel(String group, boolean shortNames) {
        if (!shortNames) return group;
        if (group.equals(ModuleGroups.HAND)) return "Items";
        if (group.equals(ModuleGroups.PERF)) return "Perf";
        return group;
    }

    /** True over the row of tabs (the wheel scrolls them sideways there). */
    private boolean overChips(int mx, int my) {
        return view == 0 && page == null && in(mx, my, listX, tabsY, listW, TABS_H);
    }

    private void drawTile(Draw d, Module m, int[] c, int mx, int my, boolean hover, float glow, float on, int accent) {
        int x = c[0], y = c[1], w = c[2];
        boolean compact = pc.compactRows();
        int[] toggle = toggleAt(c);
        int[] star = starAt(c);
        int fill = Theme.mix(MenuStyle.ROW, 0xFF292B30, on);
        d.roundRect(x, y, w, tileH, 5, Theme.mix(fill, 0xFF35373D, glow));
        int icon = compact ? 11 : 14;
        int tint = Theme.mix(MenuStyle.SECONDARY, accent, on);
        Icons.of(m).draw(d, x + 8, y + (tileH - icon) / 2, icon, Theme.mix(tint, Theme.TEXT, glow * 0.6f));

        int tx = x + (compact ? 25 : 29);
        int room = star[0] - tx - 2;
        int ty = compact ? y + 7 : y + 6;
        String title = m.displayName();
        if ((m.id.equals("place_animation") || m.id.equals("clean_menus")) && title.equals(m.name) && d.labelWidth(title) > room) {
            if (m.id.equals("place_animation")) title = "Block placement";
            if (m.id.equals("clean_menus")) title = "Menu textures";
        }
        String name = d.fitLabel(title, room);
        d.label(name, tx, ty, Theme.TEXT);
        if (m.key >= 0) {
            String key = Keys.name(m.key);
            int kx = tx + d.labelWidth(name) + 6;
            if (kx + d.width(key) + 5 <= tx + room) {
                d.roundRect(kx, ty - 1, d.width(key) + 5, 11, 2, MenuStyle.FIELD);
                d.text(key, kx + 3, ty, MenuStyle.SECONDARY, false);
            }
        }
        if (!compact) {
            String warning = hover ? m.warning() : null;
            String detail = warning == null ? summary(m) : warning;
            d.text(d.trim(detail, room), tx, y + 19, warning != null ? Theme.OK : MenuStyle.SUBTLE, false);
        }
        if (m.favorite) {
            MenuIcons.draw(d, "star", star[0], star[1], 10, accent);
        } else if (glow > 0.01f) {
            boolean over = in(mx, my, star[0] - 2, star[1] - 2, 14, 14);
            Icons.STAR.draw(d, star[0], star[1], 10, Theme.withAlpha(Theme.TEXT, Math.round((over ? 255 : 154) * glow)));
        }
        boolean overToggle = hover && mx >= toggle[0] - 3;
        MenuStyle.toggle(d, toggle[0], toggle[1], toggle[2], toggle[3], on, accent, overToggle);
    }

    /** In the effects library the saved style is more useful than a generic description. */
    private static String summary(Module m) {
        switch (m.id) {
            case "old_animations": return "Classic combat poses";
            case "menu_3d": return "Tilt menus in 3D";
            case "action_bar": return "Resize or hide text";
            case "anti_leak": return "Hide block rotations";
            case "anti_afk": return "Move while idle";
            case "area_miner": return "Mine a marked area";
            case "armor": return "Gear durability";
            case "arrows": return "Arrows remaining";
            case "auto_reconnect": return "Rejoin after a kick";
            case "better_f3": return "Custom debug screen";
            case "block_count": return "Blocks in your inventory";
            case "block_outline": return "Line color and width";
            case "chat": return "Time and spam filters";
            case "chunk_fade": return "Fade in new chunks";
            case "clips": return "Save recent gameplay";
            case "cooldowns": return "Item cooldown timers";
            case "coords": return "Position and facing";
            case "clean_menus": return "Use DART menu textures";
            case "place_animation": return "Ease blocks into place";
            case "crosshair": return "Draw or pick a reticle";
            case "entity_culling": return "Skip hidden entities";
            case "fly_stop": return "Stop flight drift";
            case "hand_position": return "Offset, size and angle";
            case "hit_color": return "Flash and crit colors";
            case "lyrics": return "Song lyrics in 3D";
            case "main_menu": return "DART home screen";
            case "nether_coords": return "Portal coordinates";
            case "nick_hider": return "Mask your name";
            case "pause_menu": return "DART pause screen";
            case "players": return "Server population";
            case "scoreboard": return "Size and position";
            case "static_sky": return "Freeze sky movement";
            case "tab_list": return "Names and ping";
            case "target": return "Target details";
            case "totems": return "Totems remaining";
            case "zero_delay": return "Crystal and anchor hits";
        }
        if (m.hasPreview() && !(m instanceof HudModule)) {
            for (Setting setting : m.settings()) {
                if (setting instanceof ChoiceSetting) {
                    return ((ChoiceSetting) setting).text();
                }
            }
        }
        return m.description;
    }

    /** Where you are, for the title: "Modules / HUD", "Mods / Browse"... */
    private String crumb() {
        if (page != null) {
            return page.displayName();
        }
        if (section.equals("cat:PERFORMANCE")) return "Performance / Modules";
        for (Node n : SIDEBAR) {
            if (n == null) {
                continue;
            }
            if (n.id.equals(section) || (n.id.equals("modules") && section.equals("cat:all"))) {
                return n.label;
            }
            for (Node c : n.kids) {
                if (c.id.equals(section)) {
                    return n.label + " / " + c.label;
                }
            }
        }
        return "";
    }

    private float follow(float value, float target, float speed, float dt) {
        return pc.animations() ? MenuStyle.follow(value, target, speed, dt) : target;
    }

    private float sideGlowOf(String id, boolean on, float dt) {
        float value = follow(sideGlow.getOrDefault(id, 0f), on ? 1 : 0, 28, dt);
        sideGlow.put(id, value);
        return value;
    }

    /** One drawn line of the sidebar, kept until the selection pill is under it. */
    private static final class Row {
        final Node n;
        final int y;
        final float alpha, open;
        final boolean kid;

        Row(Node n, int y, float alpha, float open, boolean kid) {
            this.n = n;
            this.y = y;
            this.alpha = alpha;
            this.open = open;
            this.kid = kid;
        }
    }

    private final List<Row> rows = new ArrayList<Row>();

    /** The sidebar: groups that drop down (Modules, Mods, Shaders, Resource packs) and single pages. */
    private void drawSidebar(Draw d, int mx, int my, float dt, int a) {
        sideHits.clear();
        rows.clear();
        boolean narrow = sideW < 50;
        int lines = 0, dividers = 0;
        for (Node n : SIDEBAR) {
            if (n == null) {
                dividers++;
            } else {
                lines += 1 + (n.id.equals(expanded) ? n.kids.length : 0);
            }
        }
        int rowH = clamp((sideH - 8 - dividers * 7) / (SIDEBAR.length - dividers), 16, SIDE_ROW);
        int ty = (rowH - 8) / 2 + 1;
        sideScroll = Math.min(sideScroll, Math.max(0, 8 + lines * rowH + dividers * 7 - sideH));
        clipArea(d, sideX, sideY, sideW, sideH);
        int y = sideY + 4 - sideScroll;
        float selY = Float.NaN;
        boolean selKid = false;
        for (Node n : SIDEBAR) {
            if (n == null) {
                d.rect(sideX + 8, y + 3, sideW - 16, 1, 0x18FFFFFF);
                y += 7;
                continue;
            }
            float ex = 0f;
            if (n.kids.length > 0) {
                Float e = expand.get(n.id);
                float target = n.id.equals(expanded) ? 1f : 0f;
                ex = e == null ? target : follow(e, target, 28, dt);
                if (Math.abs(target - ex) < 0.01f) {
                    ex = target;
                }
                expand.put(n.id, ex);
            }
            if (isSelected(n) || (ex <= 0.01f && section.startsWith(n.id + ":"))) {
                selY = y;
            }
            sideHits.add(new Hit(n.id, sideX + 3, y, sideW - 6, rowH, null));
            rows.add(new Row(n, y, 1f, ex, false));
            y += rowH;
            if (ex > 0.01f) {
                int kidsTop = y;
                for (Node c : n.kids) {
                    if (c.id.equals(section)) {
                        selY = y;
                        selKid = true;
                    }
                    if (ex > 0.9f) {
                        sideHits.add(new Hit(c.id, sideX + 3, y, sideW - 6, rowH - 2, null));
                    }
                    rows.add(new Row(c, y, Math.max(0f, (ex - 0.55f) / 0.45f), 0f, true));
                    y += Math.round((rowH - 1) * ex);
                }
                // a thin line of the accent joining the group's pages
                d.rect(sideX + (narrow ? 4 : 13), kidsTop, 1, Math.max(0, y - kidsTop - 3), Theme.withAlpha(a, Math.round(0x35 * ex)));
            }
        }
        maxSideScroll = Math.max(0, y + sideScroll + 4 - sideY - sideH);
        // hover washes, under everything else
        for (Row r : rows) {
            if (narrow && in(mx, my, sideX, sideY, sideW, sideH)
                    && in(mx, my, sideX + 3, r.y, sideW - 6, r.kid ? rowH - 2 : rowH)) {
                sideHint = r.n.label;
                sideHintY = r.y;
            }
            boolean selected = isSelected(r.n);
            int rx = sideX + 1, rw = sideW - 2, rh = r.kid ? rowH - 2 : rowH - 1;
            float g = sideGlowOf("n:" + r.n.id, r.alpha > 0.9f && in(mx, my, rx, r.y, rw, rh), dt);
            if (!selected && g > 0.01f) {
                d.roundRect(rx, r.y, rw, rh, 4, Theme.withAlpha(0xFFFFFF, Math.round(0x16 * g * r.alpha)));
            }
        }
        // The selection slides between sidebar rows.
        if (!Float.isNaN(selY)) {
            float target = selY - sideY + sideScroll;
            sideSlide = sideSlide < 0 ? target : follow(sideSlide, target, 32, dt);
            int sh = selKid ? rowH - 2 : rowH - 1;
            int sy = sideY - sideScroll + Math.round(sideSlide);
            d.roundRect(sideX + 1, sy, sideW - 2, sh, 4, Theme.mix(MenuStyle.ROW, a, 0.095f));
        }
        // icons and names on top
        for (Row r : rows) {
            if (r.alpha <= 0.01f) {
                continue;
            }
            Draw rd = r.alpha < 1f ? new FadeDraw(d, r.alpha) : d;
            if (narrow && in(mx, my, sideX, sideY, sideW, sideH)
                    && in(mx, my, sideX + 3, r.y, sideW - 6, r.kid ? rowH - 2 : rowH)) {
                sideHint = r.n.label;
                sideHintY = r.y;
            }
            boolean selected = isSelected(r.n);
            boolean inside = false;
            for (Node c : r.n.kids) {
                inside |= c.id.equals(section);
            }
            Float gl = sideGlow.get("n:" + r.n.id);
            float g = gl == null ? 0f : gl;
            int color = selected || inside ? Theme.TEXT : Theme.mix(MenuStyle.SECONDARY, Theme.TEXT, g);
            if (r.kid) {
                if (narrow) {
                    Icons icon = r.n.id.endsWith(":installed") ? Icons.LIST : Icons.SEARCH;
                    icon.draw(rd, sideX + 10, r.y + ty - 2, 11, color);
                } else {
                    rd.text(r.n.label, sideX + 26, r.y + ty - 1, color, false);
                }
            } else {
                r.n.icon.draw(rd, sideX + (narrow ? 9 : 8), r.y + (rowH - 12) / 2, 12, selected ? a : color);
                if (!narrow) {
                    int room = sideW - (r.n.kids.length > 0 ? 41 : 30);
                    rd.text(rd.trim(r.n.label, room), sideX + 26, r.y + ty - 1, color, false);
                    if (r.n.kids.length > 0) {
                        Glass.chevron(rd, sideX + sideW - 13, r.y + ty, r.open, MenuStyle.SUBTLE);
                    }
                }
            }
        }
        unclipArea(d);
        if (maxSideScroll > 0) {
            int thumb = Math.max(9, sideH * sideH / (sideH + maxSideScroll));
            int offset = (sideH - thumb) * Math.min(sideScroll, maxSideScroll) / maxSideScroll;
            d.rect(sideX + sideW - 2, sideY + offset, 1, thumb, Theme.withAlpha(a, 0x80));
        }
    }

    private boolean isSelected(Node n) {
        return n.id.equals(section) || (n.id.equals("modules") && section.startsWith("cat:"));
    }

    private void scrollbar(Draw d, int top, int viewH, boolean active, int a) {
        scrollbar(d, top, viewH, maxScroll, smoothScroll, a, v -> {
            scroll = clamp(v, 0, maxScroll);
            smoothScroll = scroll;
        });
    }

    /** Accent colors to pick from in Settings. */
    static final int[] ACCENTS = {
        Theme.AMBER, 0xFF4FB3FF, 0xFF6BE38B, 0xFFFF6B6B, 0xFFB57BFF, 0xFFFF7AD9, 0xFF5CE1E6, 0xFFFFE066, 0xFFEDEEF2,
    };

    private int settingsH;

    private void renderSettingsView(Draw d, int mx, int my, float dt, int a) {
        hits.clear();
        maxScroll = Math.max(0, settingsH - listH);
        scroll = clamp(scroll, 0, maxScroll);
        smoothScroll = follow(smoothScroll, scroll, 24, dt);
        if (Math.abs(scroll - smoothScroll) < 0.5f) {
            smoothScroll = scroll;
        }
        d.popScale();
        d.clip(s(listX), s(listY), s(listW), s(listH));
        d.pushScale(0, 0, k);
        int x = listX, w = listW, y = listY - Math.round(smoothScroll);
        int top = y;
        y = settingsRows(d, mx, my, dt, a, x, y, w);
        settingsH = y - top;
        scrollEdges(d, x, listY, w, listH);
        d.popScale();
        d.unclip();
        d.pushScale(0, 0, k);
        // only what's in view can be clicked
        hits.removeIf(h -> h.y + h.h / 2 < listY || h.y + h.h / 2 > listY + listH);
        if (maxScroll > 0) {
            scrollbar(d, listY, listH, in(mx, my, listX, listY, listW + 8, listH), a);
        }
        picker.render(d, mx, my, a);
    }

    private static final String[] DENSITY = {"Roomy", "Compact"};
    private static final String[] ANIMATION = {"On", "Off"};

    /** A single segmented control for short, mutually exclusive choices. */
    private int choiceRow(Draw d, int mx, int my, int a, String prefix, String label, String[] options, int chosen,
                          int x, int y, int w) {
        int end = x + w - 6;
        int bx = end - 4;
        for (String option : options) bx -= d.width(option) + 16;
        d.text(d.trim(label, bx - x - 10), x + 6, y + 7, MenuStyle.SECONDARY, false);
        d.roundRect(bx, y + 1, end - bx, 20, 5, MenuStyle.FIELD);
        bx += 2;
        for (int i = 0; i < options.length; i++) {
            String option = options[i];
            int ow = d.width(option) + 16;
            boolean on = chosen == i, hover = in(mx, my, bx, y + 3, ow, 16);
            if (on || hover) {
                d.roundRect(bx, y + 3, ow, 16, 4, on ? a : MenuStyle.ROW);
            }
            d.text(option, bx + 8, y + 7, on ? Theme.onColor(a) : hover ? Theme.TEXT : MenuStyle.SECONDARY, false);
            hit(prefix + i, bx, y + 3, ow, 16, null);
            bx += ow;
        }
        return y + SET_H + 2;
    }

    private int settingsRows(Draw d, int mx, int my, float dt, int a, int x, int y, int w) {
        heading(d, "Appearance", x, y);
        y += 14;
        d.text("Accent color", x + 6, y + 7, Theme.MUTED, false);
        int drawA = a;
        a = pc.userAccent();   // the swatches show your own colour, even while a holiday theme recolours the menus
        int sx = x + w - 6 - (ACCENTS.length + 1) * 14 + 2;
        {   // the last one: any colour, from the picker (the launcher takes it too)
            int cx = sx + ACCENTS.length * 14;
            boolean custom = true;
            for (int c : ACCENTS) {
                custom &= (c & 0xFFFFFF) != (a & 0xFFFFFF);
            }
            boolean hv = in(mx, my, cx - 1, y + 4, 12, 12);
            if (custom || hv) {
                d.roundOutline(cx - 2, y + 3, 14, 14, custom ? 0xFFFFFFFF : 0x80FFFFFF);
            }
            if (custom) {
                d.roundRect(cx, y + 5, 10, 10, a);
            } else {
                for (int i = 0; i < 10; i++) {
                    d.rect(cx + i, y + 5, 1, 10, 0xFF000000 | java.awt.Color.HSBtoRGB(i / 10f, 0.8f, 1f));
                }
            }
            hit("accent-pick", cx - 1, y + 4, 12, 12, null);
        }
        for (int i = 0; i < ACCENTS.length; i++) {
            int cx = sx + i * 14;
            boolean chosen = (ACCENTS[i] & 0xFFFFFF) == (a & 0xFFFFFF);
            boolean hv = in(mx, my, cx - 1, y + 4, 12, 12);
            if (chosen || hv) {
                d.roundOutline(cx - 2, y + 3, 14, 14, chosen ? 0xFFFFFFFF : 0x80FFFFFF);
            }
            d.roundRect(cx, y + 5, 10, 10, ACCENTS[i]);
            hit("accent:" + i, cx - 1, y + 4, 12, 12, null);
        }
        a = drawA;
        y += SET_H + 4;
        y = choiceRow(d, mx, my, a, "menubg:", "Menu opacity", Peregrine.MENU_BACKGROUNDS, pc.menuBackground(), x, y, w);
        y = choiceRow(d, mx, my, a, "choice:rows:", "Module rows", DENSITY, pc.compactRows() ? 1 : 0, x, y, w);
        y = choiceRow(d, mx, my, a, "choice:anim:", "Animations", ANIMATION, pc.animations() ? 0 : 1, x, y, w);
        y = moduleRow(d, mx, my, dt, a, "main_menu", "DART Client main menu", x, y, w);
        y = moduleRow(d, mx, my, dt, a, "pause_menu", "DART Client pause menu", x, y, w);
        y = moduleRow(d, mx, my, dt, a, "clean_menus", "Keep resource packs out of menus", x, y, w);
        y += 8;
        heading(d, "HUD", x, y);
        y += 16;
        y = buttonRow(d, mx, my, a, "all-hud", "One look for every HUD item", "Style all", x, y, w);
        y += 8;
        heading(d, "Profiles", x, y);
        y += 16;
        d.text(d.trim("Save and switch setting profiles", w - 12),
                x + 6, y + 2, Theme.FAINT, false);
        y += 14;
        for (String name : Profiles.list(pc)) {
            boolean cur = name.equals(Profiles.current(pc));
            d.text(d.trim(name, w / 2), x + 6, y + 7, cur ? a : Theme.TEXT, false);
            if (cur) {
                d.text("in use", x + 12 + Math.min(d.width(name), w / 2), y + 7, Theme.FAINT, false);
            }
            int pbx = x + w - 6;
            String[][] btns = {{"del", "Delete"}, {"save", "Update"}, {"load", "Use"}};
            for (String[] b : btns) {
                int bw = d.width(b[1]) + 14;
                pbx -= bw;
                boolean bh = in(mx, my, pbx, y + 3, bw, 16);
                boolean danger = b[0].equals("del");
                d.roundRect(pbx, y + 3, bw, 16, bh ? (danger ? Theme.withAlpha(Theme.BAD, 0x50) : Theme.withAlpha(a, 0x50)) : Theme.CARD);
                d.roundOutline(pbx, y + 3, bw, 16, bh ? (danger ? Theme.BAD : a) : Theme.HAIRLINE);
                d.text(b[1], pbx + 7, y + 7, bh ? Theme.TEXT : Theme.MUTED, false);
                hit("profile-" + b[0] + ":" + name, pbx, y + 3, bw, 16, null);
                pbx -= 4;
            }
            y += SET_H + 2;
        }
        y = buttonRow(d, mx, my, a, "profile-new", "Save what you have now", "New profile", x, y, w);
        y += 8;
        heading(d, "Game", x, y);
        y += 16;
        y = moduleRow(d, mx, my, dt, a, "stretched", "Stretched resolution", x, y, w);
        y = moduleRow(d, mx, my, dt, a, "place_animation", "Blocks grow when placed", x, y, w);
        y = moduleRow(d, mx, my, dt, a, "block_outline", "Rainbow block outline", x, y, w);
        y = moduleRow(d, mx, my, dt, a, "cosmetics", "Capes and badges", x, y, w);
        y = moduleRow(d, mx, my, dt, a, "smooth_inventory", "Smooth inventory", x, y, w);
        y = moduleRow(d, mx, my, dt, a, "motion_blur", "Motion blur", x, y, w);
        y += 8;
        heading(d, "Reset", x, y);
        y += 16;
        y = actionRow(d, mx, my, a, "reset-hud", "HUD layout", "Reset positions & looks", x, y, w);
        y = actionRow(d, mx, my, a, "clear-keys", "Keybinds", "Clear them all", x, y, w);
        return y;
    }

    private void heading(Draw d, String text, int x, int y) {
        d.label(text, x + 5, y + 2, Theme.TEXT);
        int start = x + 12 + d.labelWidth(text);
        d.rect(start, y + 6, listX + listW - 6 - start, 1, MenuStyle.DIVIDER);
    }

    private int moduleRow(Draw d, int mx, int my, float dt, int a, String id, String label, int x, int y, int w) {
        Module m = pc.module(id);
        if (m == null || !pc.platform().supports(id)) {
            return y;
        }
        boolean rh = in(mx, my, x, y, w, SET_H);
        if (rh) {
            d.roundRect(x, y, w, SET_H, Theme.ROW_HOVER);
        }
        d.text(label, x + 6, y + 7, rh ? Theme.TEXT : Theme.MUTED, false);
        MenuStyle.toggle(d, x + w - 30, y + 5, 24, 11, animate(m, dt), a, rh);
        hit("module:" + id, x, y, w, SET_H, null);
        return y + SET_H + 2;
    }

    /** A row with a label and an accent button on the right. */
    private int buttonRow(Draw d, int mx, int my, int a, String id, String label, String button, int x, int y, int w) {
        d.text(label, x + 6, y + 7, Theme.MUTED, false);
        int bw = d.width(button) + 16;
        int bx = x + w - 6 - bw;
        boolean bh = in(mx, my, bx, y + 3, bw, 16);
        d.roundRect(bx, y + 3, bw, 16, Theme.withAlpha(a, bh ? 0xFF : 0x2A));
        d.roundOutline(bx, y + 3, bw, 16, Theme.withAlpha(a, 0xA0));
        d.text(button, bx + 8, y + 7, bh ? Theme.onColor(a) : Theme.withAlpha(a, 0xFF), false);
        hit(id, bx, y + 3, bw, 16, null);
        return y + SET_H + 2;
    }

    private int actionRow(Draw d, int mx, int my, int a, String id, String label, String button, int x, int y, int w) {
        d.text(label, x + 6, y + 7, Theme.MUTED, false);
        int bw = d.width(button) + 16;
        int bx = x + w - 6 - bw;
        boolean bh = in(mx, my, bx, y + 3, bw, 16);
        d.roundRect(bx, y + 3, bw, 16, bh ? Theme.withAlpha(Theme.BAD, 0x50) : Theme.CARD);
        d.roundOutline(bx, y + 3, bw, 16, bh ? Theme.BAD : Theme.HAIRLINE);
        d.text(button, bx + 8, y + 7, bh ? Theme.TEXT : Theme.MUTED, false);
        hit(id, bx, y + 3, bw, 16, null);
        return y + SET_H + 2;
    }

    /** Every feature with its keybind, to set them all in one place. */
    private void renderKeybindView(Draw d, int mx, int my, float dt, long now, int a) {
        hits.clear();
        List<Module> mods = visible();
        int rowH = 18;
        maxScroll = Math.max(0, mods.size() * rowH - listH);
        scroll = clamp(scroll, 0, maxScroll);
        smoothScroll = follow(smoothScroll, scroll, 24, dt);
        if (Math.abs(scroll - smoothScroll) < 0.5f) {
            smoothScroll = scroll;
        }
        d.popScale();
        d.clip(s(listX), s(listY), s(listW), s(listH));
        d.pushScale(0, 0, k);
        int y = listY - Math.round(smoothScroll);
        for (Module m : mods) {
            if (y + rowH >= listY && y <= listY + listH) {
                boolean waiting = binding == m;
                boolean rh = in(mx, my, listX, y, listW, rowH) && in(mx, my, listX, listY, listW, listH);
                if (rh || waiting) {
                    d.roundRect(listX, y, listW, rowH - 1, waiting ? Theme.withAlpha(a, 0x20) : Theme.ROW_HOVER);
                }
                Icons.of(m).draw(d, listX + 6, y + 3, 11, m.enabled() ? a : MenuStyle.SUBTLE);
                d.text(d.trim(m.displayName(), listW - 100), listX + 23, y + 5, rh ? Theme.TEXT : Theme.MUTED, false);
                String val = waiting ? "Press a key…" : Keys.name(m.key);
                int bw = Math.max(44, d.width(val) + 12);
                int bx = listX + listW - 6 - bw;
                float pulse = waiting ? 0.5f + 0.5f * (float) Math.sin(now / 160.0) : 0f;
                d.roundRect(bx, y + 2, bw, rowH - 5, waiting ? Theme.withAlpha(a, 0x30 + Math.round(0x30 * pulse)) : Theme.FIELD);
                d.roundOutline(bx, y + 2, bw, rowH - 5, waiting ? a : Theme.HAIRLINE);
                d.text(val, bx + (bw - d.width(val)) / 2, y + 5, waiting ? a : m.key >= 0 ? Theme.TEXT : Theme.FAINT, false);
                if (y + rowH / 2 >= listY && y + rowH / 2 <= listY + listH) {
                    hit("bindrow:" + m.id, bx, y + 2, bw, rowH - 5, null);
                }
            }
            y += rowH;
        }
        d.popScale();
        d.unclip();
        d.pushScale(0, 0, k);
        scrollbar(d, listY, listH, in(mx, my, listX, listY, listW + 8, listH), a);
    }

    // ------------------------------------------------------- settings page

    private static final int SET_H = 22;

    private void hit(String id, int x, int y, int w, int h, Setting setting) {
        hits.add(new Hit(id, x, y, w, h, setting));
    }

    private void drawPreview(Draw d, Platform p, Module m, int x, int y, int w, int h, long now) {
        clipArea(d, x, y, w, h);
        try {
            if (m instanceof HudModule) {
                d.roundRect(x, y, w, h, 5, MenuStyle.FIELD);
                d.roundOutline(x, y, w, h, 5, MenuStyle.BORDER);
            }
            float time = pc.animations() ? (now - pageOpenedAt) / 1000f : m instanceof net.peregrine.client.core.modules.KillEffects ? 0.64f : 0.15f;
            m.preview(d, p, x, y, w, h, time);
        } catch (RuntimeException ex) {
            d.text("Preview unavailable", x + 7, y + 7, MenuStyle.SECONDARY, false);
        } finally {
            unclipArea(d);
        }
    }

    private void bindRow(Draw d, int x, int y, int w, int mx, int my, int accent) {
        boolean waiting = binding == page;
        String val = waiting ? "Press a key…" : Keys.name(page.key);
        int clearW = !waiting && page.key >= 0 ? 15 : 0;
        int width = Math.min(w - 52 - clearW, Math.max(43, d.width(val) + 14));
        int bx = x + w - width - clearW;
        boolean hover = in(mx, my, bx, y + 2, width, 17);
        d.text("Keybind", x, y + 7, MenuStyle.SECONDARY, false);
        MenuStyle.button(d, bx, y + 2, width, 17, waiting, hover ? 1 : 0, accent);
        String text = d.trim(val, width - 8);
        d.text(text, bx + (width - d.width(text)) / 2, y + 7, waiting ? Theme.onColor(accent) : Theme.TEXT, false);
        hit("bind", bx, y + 2, width, 17, null);
        if (clearW > 0) {
            boolean clear = in(mx, my, bx + width, y, clearW, SET_H);
            Icons.CLOSE.draw(d, x + w - 11, y + 6, 10, clear ? Theme.TEXT : MenuStyle.SUBTLE);
            hit("unbind", bx + width, y, clearW, SET_H, null);
        }
    }

    private void pageSwitch(Draw d, int right, int y, int mx, int my, int a, float dt) {
        boolean hover = in(mx, my, right - 27, y, 30, SET_H);
        MenuStyle.toggle(d, right - 22, y + 6, 22, 10, animate(page, dt), a, hover);
        hit("toggle", right - 27, y, 30, SET_H, null);
    }

    private void renderPage(Draw d, int mx, int my, Platform p, float dt, long now, int a) {
        Module m = page;
        hits.clear();
        hit("back", listX, searchY, 18, TABBAR_H, null);
        d = transition(d, pageOpenedAt);
        int x = listX, w = listW;
        boolean global = m == allHud;
        boolean preview = m.hasPreview() && !global;
        boolean split = preview && listW >= 356 && listH >= 181;
        int previewW = split ? Math.min(186, w * 39 / 100) : w - 4;
        int previewH = split ? Math.min(listH - 90, Math.round(previewW * 0.81f)) : 84;
        int top = listY, viewH = listH;
        if (split) {
            drawPreview(d, p, m, x, top + 4, previewW, previewH, now);
            int sy = top + previewH + 10;
            d.text("Enabled", x + 2, sy + 7, MenuStyle.SECONDARY, false);
            pageSwitch(d, x + previewW - 2, sy, mx, my, a, dt);
            bindRow(d, x + 2, sy + 24, previewW - 4, mx, my, a);
            int dy = sy + 54;
            String rest = m.description;
            while (!rest.isEmpty() && dy + 9 <= listY + listH) {
                int end = rest.length();
                while (end > 0 && d.width(rest.substring(0, end)) > previewW - 4) {
                    end = rest.lastIndexOf(' ', end - 1);
                }
                if (end <= 0 || dy + 20 > listY + listH) {
                    d.text(d.trim(rest, previewW - 4), x + 2, dy, MenuStyle.SUBTLE, false);
                    break;
                }
                d.text(rest.substring(0, end), x + 2, dy, MenuStyle.SUBTLE, false);
                rest = rest.substring(end).trim();
                dy += 11;
            }
            d.rect(x + previewW + 9, top + 4, 1, viewH - 8, MenuStyle.DIVIDER);
            x += previewW + 14;
            w -= previewW + 14;
        } else {
            d.text(d.trim(m.description, w - (global ? 10 : 44)), x + 5, top + 7, MenuStyle.SECONDARY, false);
            if (!global) pageSwitch(d, x + w - 8, top, mx, my, a, dt);
            d.rect(x + 5, top + 25, w - 13, 1, MenuStyle.DIVIDER);
            top += 28;
            viewH -= 28;
        }
        int fixedHits = hits.size();
        List<Setting> list = pageRows(m);
        int nOwn = ownCount(m, list);
        int contentH = global || split ? 0 : SET_H + 6;
        if (m instanceof HudModule && !global) {
            contentH += 26;
        }
        if (preview && !split) {
            contentH += previewH + 8;
        }
        contentH += list.size() * (SET_H + 1) + (nOwn < list.size() ? 18 : 0);
        for (Setting st : list) {
            if (st instanceof PixelGridSetting) {
                contentH += GRID_H - SET_H;
            } else if (st instanceof PlayerListSetting) {
                contentH += Math.max(1, ((PlayerListSetting) st).rows.get().size()) * (SET_H + 1);
            }
        }
        if (!list.isEmpty()) {
            contentH += 24;
        }
        maxScroll = Math.max(0, contentH - viewH);
        scroll = clamp(scroll, 0, maxScroll);
        smoothScroll = follow(smoothScroll, scroll, 24, dt);
        if (Math.abs(scroll - smoothScroll) < 0.5f) {
            smoothScroll = scroll;
        }

        clipArea(d, x, top, w, viewH);
        boolean inView = in(mx, my, x, top, w, viewH) && dropdown == null && !picker.open();
        int y = top + 2 - Math.round(smoothScroll);
        if (preview && !split) {
            if (y + previewH > top && y < top + viewH) {
                drawPreview(d, p, m, x, y, previewW, previewH, now);
            }
            y += previewH + 8;
        }
        if (!global && !split) {
            bindRow(d, x + 6, y, w - 14, mx, my, a);
            y += SET_H + 6;
        }

        if (m instanceof HudModule && !global) {
            String label = "Edit in HUD";
            int bw = d.width(label) + 28;
            boolean ch = inView && in(mx, my, x + 5, y, bw, 18);
            MenuStyle.button(d, x + 5, y, bw, 18, false, ch ? 1f : 0f, a);
            Icons.PENCIL.draw(d, x + 11, y + 4, 10, ch ? a : MenuStyle.SECONDARY);
            d.text(label, x + 24, y + 5, Theme.TEXT, false);
            hit("customize", x + 5, y, bw, 18, null);
            y += 26;
        }

        if (list.isEmpty() && !search.isEmpty()) {
            d.text("No settings match “" + d.trim(search, w - 100) + "”", x + 6, y + 6, Theme.MUTED, false);
        }
        for (int i = 0; i < list.size(); i++) {
            Setting st = list.get(i);
            if (i == nOwn) {   // the HUD item's look, under its own settings
                heading(d, "Style", x, y + 2);
                y += 18;
            }
            boolean rh = inView && in(mx, my, x, y, w - 4, SET_H);
            if (rh) {
                d.roundRect(x, y, w - 4, SET_H, Theme.withAlpha(0xFFFFFF, 0x0E));
            }
            int labelRoom = st instanceof BoolSetting ? w - 50 : w / 2 - 16;
            if (!st.isDefault()) labelRoom -= 14;
            String fieldLabel = d.trim(st.label, labelRoom);
            d.text(fieldLabel, x + 6, y + 7, rh ? Theme.TEXT : 0xFFD4D5DA, false);
            int right = x + w - 8;
            String id = "set:" + st.id;
            if (!st.isDefault()) {
                int rx = x + 10 + d.width(fieldLabel);
                boolean rhv = inView && in(mx, my, rx - 2, y + 4, 13, 13);
                MenuIcons.draw(d, "reset", rx, y + 6, rhv ? a : Theme.withAlpha(Theme.FAINT, 0xC0));
                hit("rs:" + i, rx - 2, y + 4, 13, 13, st);
            }
            if (st instanceof BoolSetting) {
                BoolSetting b = (BoolSetting) st;
                float target = b.value ? 1f : 0f;
                Float cur = settingKnob.get(st);
                float v = cur == null ? target : cur;
                v = follow(v, target, 32, dt);
                settingKnob.put(st, v);
                MenuStyle.toggle(d, right - 24, y + 5, 24, 11, v, a, rh);
                hit(id, x, y, w - 4, SET_H, st);
            } else if (st instanceof SliderSetting) {
                SliderSetting sl = (SliderSetting) st;
                String val = sl.text();
                int vw = Math.max(32, Math.max(d.width(val),
                        Math.max(d.width(sl.textAt(sl.min)), d.width(sl.textAt(sl.max)))) + 3);
                d.text(val, right - d.width(val), y + 7, draggingSlider == sl ? a : Theme.TEXT, false);
                int tw = clamp(w / 2 - 16 - vw, 24, 130);
                int tx = right - vw - 8 - tw;
                boolean active = draggingSlider == sl;
                MenuStyle.slider(d, tx, y + 11, tw, sl.fraction(), a, active || rh);
                hit(id, tx - 3, y + 2, tw + 6, SET_H - 4, st);
                sliderTrack.put(sl, new int[] {tx, tw});
            } else if (st instanceof TextSetting) {
                TextSetting ts = (TextSetting) st;
                boolean focused = typing == ts;
                int fw = Math.max(70, Math.min(150, w / 2 - 8));
                int bx = right - fw;
                boolean fh = inView && in(mx, my, bx, y + 3, fw, 16);
                d.roundRect(bx, y + 3, fw, 16, Theme.FIELD);
                d.roundOutline(bx, y + 3, fw, 16, focused ? Theme.withAlpha(a, 0xE0) : fh ? Theme.withAlpha(a, 0x90) : Theme.HAIRLINE);
                boolean caret = focused && (now / 500) % 2 == 0;
                String shown = ts.value.isEmpty() && !focused ? ts.placeholder : ts.value;
                // Long text shows its end while typing, its start otherwise.
                String fit = focused ? tail(d, shown, fw - 14) : d.trim(shown, fw - 10);
                d.text(fit + (caret ? "_" : ""), bx + 5, y + 7,
                        ts.value.isEmpty() && !focused ? Theme.FAINT : Theme.TEXT, false);
                hit(id, bx, y + 3, fw, 16, st);
            } else if (st instanceof KeySetting) {
                KeySetting ks = (KeySetting) st;
                boolean waiting = bindingKey == ks;
                String val = waiting ? "Press a key\u2026" : ks.text();
                int bw2 = Math.max(44, d.width(val) + 16);
                int bx = right - bw2;
                boolean bhv = inView && in(mx, my, bx, y + 3, bw2, 16);
                float pulse = waiting ? 0.5f + 0.5f * (float) Math.sin(now / 160.0) : 0f;
                d.roundRect(bx, y + 3, bw2, 16, waiting ? Theme.withAlpha(a, 0x30 + Math.round(0x30 * pulse))
                        : bhv ? Theme.ROW_HOVER : Theme.FIELD);
                d.roundOutline(bx, y + 3, bw2, 16, waiting || bhv ? Theme.withAlpha(a, 0xC0) : Theme.HAIRLINE);
                d.text(val, bx + (bw2 - d.width(val)) / 2, y + 7, waiting ? a : ks.key >= 0 ? Theme.TEXT : Theme.FAINT, false);
                hit(id, bx, y + 3, bw2, 16, st);
            } else if (st instanceof PlayerListSetting) {
                // players near you, each with Hide / Show and Report
                List<String[]> rows = ((PlayerListSetting) st).rows.get();
                int ry = y + SET_H + 1;
                if (rows.isEmpty()) {
                    d.text(((PlayerListSetting) st).empty, x + 14, ry + 7, Theme.FAINT, false);
                    ry += SET_H + 1;
                }
                for (String[] r : rows) {
                    boolean hidden = "hidden".equals(r[2]);
                    d.text(d.trim(r[1], w / 2), x + 14, ry + 7, hidden ? Theme.FAINT : Theme.TEXT, false);
                    int bx2 = x + w - 8;
                    String[][] btns = {{"report", "Report"}, {"hide", hidden ? "Show" : "Hide"}};
                    for (String[] b : btns) {
                        int bw2 = d.width(b[1]) + 14;
                        bx2 -= bw2;
                        boolean pbh = inView && in(mx, my, bx2, ry + 3, bw2, 16);
                        boolean danger = b[0].equals("report");
                        d.roundRect(bx2, ry + 3, bw2, 16, pbh ? Theme.withAlpha(danger ? Theme.BAD : a, 0x50) : Theme.CARD);
                        d.roundOutline(bx2, ry + 3, bw2, 16, pbh ? (danger ? Theme.BAD : a) : Theme.HAIRLINE);
                        d.text(b[1], bx2 + 7, ry + 7, pbh ? Theme.TEXT : Theme.MUTED, false);
                        hit("cape-" + b[0] + ":" + r[0], bx2, ry + 3, bw2, 16, st);
                        bx2 -= 4;
                    }
                    ry += SET_H + 1;
                }
                y = ry - (SET_H + 1);
            } else if (st instanceof PixelGridSetting) {
                // a grid of pixels to click, with the result at real size beside it
                PixelGridSetting pg = (PixelGridSetting) st;
                int n = PixelGridSetting.N, cell = 7;
                int gx = x + 6, gy = y + 18;
                d.roundRect(gx - 3, gy - 3, n * cell + 6, n * cell + 6, 3, 0x60000000);
                for (int yy = 0; yy < n; yy++) {
                    for (int xx = 0; xx < n; xx++) {
                        boolean onPx = pg.get(xx, yy);
                        boolean hv = inView && in(mx, my, gx + xx * cell, gy + yy * cell, cell, cell);
                        int c = onPx ? (hv ? Theme.mix(a, 0xFFFFFFFF, 0.3f) : a)
                                : hv ? 0x50FFFFFF : ((xx + yy) % 2 == 0 ? 0x18FFFFFF : 0x0CFFFFFF);
                        d.rect(gx + xx * cell, gy + yy * cell, cell - 1, cell - 1, c);
                        hit("px:" + (yy * n + xx), gx + xx * cell, gy + yy * cell, cell, cell, st);
                    }
                }
                d.rect(gx + n * cell / 2 - 1, gy - 6, 1, 3, Theme.FAINT);   // marks for the centre
                d.rect(gx - 6, gy + n * cell / 2 - 1, 3, 1, Theme.FAINT);
                int px2 = gx + n * cell + 16;
                d.text("Preview", px2, gy, Theme.FAINT, false);
                d.roundRect(px2, gy + 12, 40, 40, 4, 0xFF6B8F4E);
                for (int yy = 0; yy < n; yy++) {
                    for (int xx = 0; xx < n; xx++) {
                        if (pg.get(xx, yy)) {
                            d.rect(px2 + 20 - n + xx * 2, gy + 32 - n + yy * 2, 2, 2, 0xFFFFFFFF);
                        }
                    }
                }
                String clr = "Clear";
                int cw2 = d.width(clr) + 14;
                boolean ch = inView && in(mx, my, px2, gy + 60, cw2, 14);
                d.roundRect(px2, gy + 60, cw2, 14, ch ? Theme.ROW_HOVER : Theme.FIELD);
                d.roundOutline(px2, gy + 60, cw2, 14, ch ? Theme.MUTED : Theme.HAIRLINE);
                d.text(clr, px2 + 7, gy + 63, Theme.TEXT, false);
                hit("pxclear", px2, gy + 60, cw2, 14, st);
                y += GRID_H - SET_H;
            } else if (st instanceof ColorSetting) {
                ColorSetting cs = (ColorSetting) st;
                String val = cs.chroma ? "RGB" : cs.hex();
                int pw2 = d.width(val) + 30;
                int bx = right - pw2;
                boolean ph2 = inView && in(mx, my, bx, y + 3, pw2, 16);
                boolean editing = picker.open() && picker.target() instanceof SettingTarget
                        && ((SettingTarget) picker.target()).setting == cs;
                d.roundRect(bx, y + 3, pw2, 16, ph2 ? Theme.ROW_HOVER : Theme.FIELD);
                d.roundOutline(bx, y + 3, pw2, 16, ph2 || editing ? Theme.withAlpha(a, 0xC0) : Theme.HAIRLINE);
                // the swatch: the colour over a checker (so see-through shows), or a rainbow
                d.rect(bx + 4, y + 6, 10, 10, 0xFF888888);
                d.rect(bx + 4, y + 6, 5, 5, 0xFF555555);
                d.rect(bx + 9, y + 11, 5, 5, 0xFF555555);
                if (cs.chroma) {
                    for (int c = 0; c < 10; c++) {
                        d.rect(bx + 4 + c, y + 6, 1, 10, cs.value(c / 10.0));
                    }
                } else {
                    d.rect(bx + 4, y + 6, 10, 10, cs.color);
                }
                d.text(val, bx + 19, y + 7, Theme.TEXT, false);
                hit(id, bx, y + 3, pw2, 16, st);
            } else if (st instanceof ChoiceSetting || st instanceof ActionSetting) {
                boolean action = st instanceof ActionSetting;
                String val = action ? ((ActionSetting) st).button() : ((ChoiceSetting) st).text();
                int pw2 = Math.min(w / 2 - 6, Math.max(98, d.width(val) + (action ? 14 : 25)));
                int bx = right - pw2;
                boolean ph2 = inView && in(mx, my, bx, y + 3, pw2, 16) && dropdown == null;
                boolean open = !action && dropdown == st;
                if (open) {
                    ddAnchorX = bx;
                    ddAnchorY = y + 3;
                    ddAnchorW = pw2;
                }
                MenuStyle.button(d, bx, y + 3, pw2, 16, action, ph2 || open ? 1f : 0f, a);
                int tc = action ? Theme.onColor(a) : Theme.TEXT;
                d.text(d.trim(val, pw2 - (action ? 14 : 22)), bx + 7, y + 7, tc, false);
                if (!action) {  // a small arrow: opens the list of options
                    Glass.chevron(d, bx + pw2 - 11, y + 8, open ? -1f : 1f, ph2 || open ? a : MenuStyle.SECONDARY);
                }
                hit(id, bx, y + 3, pw2, 16, st);
            }
            y += SET_H;
            if (i < list.size() - 1) {
                d.rect(x + 6, y, w - 16, 1, 0x0CFFFFFF);
            }
            y += 1;
        }
        if (!list.isEmpty()) {
            String reset = global ? "Reset every item's look" : "Reset options";
            int rw = d.width(reset) + 14;
            int ry = y + 6;
            boolean rh = inView && in(mx, my, x, ry, rw, 14);
            d.roundRect(x, ry, rw, 14, rh ? Theme.ROW_HOVER : 0x00000000);
            d.roundOutline(x, ry, rw, 14, rh ? Theme.MUTED : Theme.HAIRLINE);
            d.text(reset, x + 7, ry + 3, rh ? Theme.TEXT : Theme.MUTED, false);
            hit("reset", x, ry, rw, 14, null);
        }
        scrollEdges(d, x, top, w, viewH);
        unclipArea(d);
        // Use the visible portion of each control as its hit target.
        for (int i = hits.size() - 1; i >= fixedHits; i--) {
            Hit h = hits.get(i);
            int y0 = Math.max(h.y, top), y1 = Math.min(h.y + h.h, top + viewH);
            if (y1 <= y0) {
                hits.remove(i);
            } else if (y0 != h.y || y1 != h.y + h.h) {
                hits.set(i, new Hit(h.id, h.x, y0, h.w, y1 - y0, h.setting));
            }
        }
        scrollbar(d, top, viewH, inView, a);
        picker.render(d, mx, my, a);
        renderDropdown(d, mx, my, a);

    }

    /** The end of a text that fits in maxW (what you're typing stays in view). */
    private static String tail(Draw d, String s, int maxW) {
        if (d.width(s) <= maxW) {
            return s;
        }
        int i = 0;
        while (i < s.length() && d.width("\u2026" + s.substring(i)) > maxW) {
            i++;
        }
        return "\u2026" + s.substring(i);
    }

    /** Where each slider's bar was last drawn (x, width): dragging follows the bar, not other things on its row. */
    private final java.util.Map<SliderSetting, int[]> sliderTrack = new java.util.IdentityHashMap<>();

    private void slideTo(SliderSetting sl, int mx) {
        int[] tr = sliderTrack.get(sl);
        if (tr == null) {
            return;
        }
        float t = (mx - tr[0]) / (float) Math.max(1, tr[1]);
        sl.set(sl.min + Math.max(0f, Math.min(1f, t)) * (sl.max - sl.min));
    }

    private boolean pageClicked(int mx, int my) {
        if (dropdown != null) {
            return dropdownClicked(mx, my);
        }
        if (picker.open()) {
            picker.click(mx, my);
            pc.markDirty();
            return true;
        }
        if (typing != null || bindingKey != null) {
            boolean onIt = false;
            for (Hit h : hits) {
                if ((h.setting == typing || h.setting == bindingKey) && in(mx, my, h.x, h.y, h.w, h.h)) {
                    onIt = true;
                }
            }
            if (!onIt) {
                if (typing != null) {
                    pc.markDirty();
                }
                typing = null;
                bindingKey = null;
            }
        }
        for (Hit h : new ArrayList<Hit>(hits)) {
            if (!in(mx, my, h.x, h.y, h.w, h.h)) {
                continue;
            }
            if (h.id.equals("bind")) {
                binding = binding == page ? null : page;
                return true;
            } else if (h.id.equals("unbind")) {
                page.key = Keys.NONE;
                binding = null;
            } else if (h.id.equals("back")) {
                closePage();
            } else if (h.id.equals("toggle")) {
                page.setEnabled(!page.enabled());
            } else if (h.id.equals("customize")) {
                HudModule hm = (HudModule) page;
                if (!hm.enabled()) {
                    hm.setEnabled(true);
                }
                editingHud = true;
                editor.openFor(hm);
            } else if (h.id.equals("reset")) {
                if (page == allHud) {
                    for (Module mm : pc.modules()) {
                        if (mm instanceof HudModule) {
                            HudModule hm = (HudModule) mm;
                            float fx = hm.fx, fy = hm.fy;
                            hm.resetStyle();   // the look, not where it is
                            hm.fx = fx;
                            hm.fy = fy;
                        }
                    }
                    allHud.resetStyle();
                } else {
                    for (Setting st : page.settings()) {
                        st.reset();
                    }
                    if (page instanceof HudModule) {
                        HudModule hm = (HudModule) page;
                        float fx = hm.fx, fy = hm.fy, sc = hm.scale;
                        hm.resetStyle();
                        hm.fx = fx;
                        hm.fy = fy;
                        hm.scale = sc;
                    }
                }
            } else if (h.id.startsWith("cape-hide:")) {
                net.peregrine.client.core.modules.Cosmetics.toggleHidden(h.id.substring(10));
            } else if (h.id.startsWith("cape-report:")) {
                net.peregrine.client.core.modules.Cosmetics.report(h.id.substring(12));
            } else if (h.id.startsWith("px:")) {
                int i = Integer.parseInt(h.id.substring(3));
                ((PixelGridSetting) h.setting).toggle(i % PixelGridSetting.N, i / PixelGridSetting.N);
            } else if (h.id.equals("pxclear")) {
                ((PixelGridSetting) h.setting).clear();
            } else if (h.id.startsWith("rs:")) {
                h.setting.reset();
                styleChanged(h.setting);
            } else if (h.setting instanceof BoolSetting) {
                ((BoolSetting) h.setting).value = !((BoolSetting) h.setting).value;
                styleChanged(h.setting);
            } else if (h.setting instanceof ChoiceSetting) {
                openDropdown((ChoiceSetting) h.setting, h);
                return true;
            } else if (h.setting instanceof ColorSetting) {
                ColorSetting cs = (ColorSetting) h.setting;
                picker.show(new SettingTarget(cs), h.x + h.w - ColorPicker.W, h.y + h.h + 3,
                        Math.round(pc.platform().screenWidth() / k), Math.round(pc.platform().screenHeight() / k));
            } else if (h.setting instanceof TextSetting) {
                typing = typing == h.setting ? null : (TextSetting) h.setting;
                bindingKey = null;
                return true;
            } else if (h.setting instanceof KeySetting) {
                bindingKey = bindingKey == h.setting ? null : (KeySetting) h.setting;
                typing = null;
                return true;
            } else if (h.setting instanceof ActionSetting) {
                ((ActionSetting) h.setting).action.run();
            } else if (h.setting instanceof SliderSetting) {
                draggingSlider = (SliderSetting) h.setting;
                dragClickedAt = mx;
                dragEventAt = dragSeenAt = Integer.MIN_VALUE;
                slideTo(draggingSlider, mx);
                styleChanged(draggingSlider);
            }
            pc.markDirty();
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------ page rows: own settings, then the look

    /** What a page lists: the feature's settings that match the search, then (HUD items) its look. */
    private List<Setting> pageRows(Module m) {
        List<Setting> out = new ArrayList<Setting>();
        String q = search.trim().toLowerCase();
        if (m != allHud) {
            for (Setting st : m.settings()) {
                if (st.visible() && (q.isEmpty() || st.label.toLowerCase().contains(q))) {
                    out.add(st);
                }
            }
        }
        if (m instanceof HudModule) {
            for (Setting st : styleOf((HudModule) m)) {
                if (q.isEmpty() || st.label.toLowerCase().contains(q)) {
                    out.add(st);
                }
            }
        }
        return out;
    }

    private int ownCount(Module m, List<Setting> rows) {
        if (!(m instanceof HudModule)) {
            return rows.size();
        }
        List<Setting> style = styleOf((HudModule) m);
        int n = 0;
        for (Setting st : rows) {
            if (!style.contains(st)) {
                n++;
            }
        }
        return n;
    }

    /** A HUD item's look as settings (kept in step with the item every frame). */
    private List<Setting> styleOf(HudModule h) {
        List<Setting> rows = styleRows.get(h);
        if (rows == null) {
            rows = new ArrayList<Setting>();
            rows.add(new SliderSetting("st_size", "Size", 40, 300, 5, 50, "%.0f%%"));
            rows.add(new ColorSetting("st_text", "Text color", Theme.TEXT, false));
            rows.add(new ColorSetting("st_label", "Label color", Theme.AMBER, false));
            rows.add(new TextSetting("st_name", "Label text", "", 24, "Its usual label"));
            rows.add(new BoolSetting("st_brackets", "[Brackets]", false));
            rows.add(new BoolSetting("st_shadow", "Text shadow", true));
            rows.add(new BoolSetting("st_outline", "Text outline", false));
            rows.add(new BoolSetting("st_bg", "Background", true));
            rows.add(new ColorSetting("st_bgcolor", "Background color", Theme.HUD_BG, true));
            rows.add(new SliderSetting("st_radius", "Corners", 0, HudModule.MAX_RADIUS, 1, HudModule.DEFAULT_RADIUS, "%.0f px"));
            rows.add(new BoolSetting("st_border", "Border", false));
            rows.add(new ColorSetting("st_bordercolor", "Border color", Theme.AMBER, true));
            rows.add(new SliderSetting("st_borderwidth", "Border thickness", 1, 3, 1, 1, "%.0f px"));
            if (h.hasValueColors()) {
                rows.add(new BoolSetting("st_values", "Color-coded values", false));
            }
            styleRows.put(h, rows);
        }
        pullStyle(h, rows);
        return rows;
    }

    private static Setting find(List<Setting> rows, String id) {
        for (Setting s : rows) {
            if (s.id.equals(id)) {
                return s;
            }
        }
        return null;
    }

    /** The item's look into its rows. */
    private void pullStyle(HudModule h, List<Setting> rows) {
        int acc = pc.accent();
        ((SliderSetting) find(rows, "st_size")).value = Math.round(h.scale * 100);
        ColorSetting text = (ColorSetting) find(rows, "st_text");
        text.color = h.textColor != 0 ? h.textColor : Theme.TEXT;
        text.chroma = h.chroma;
        ((ColorSetting) find(rows, "st_label")).color = h.labelColor != 0 ? h.labelColor : acc;
        TextSetting name = (TextSetting) find(rows, "st_name");
        if (typing != name) {
            name.value = h.customLabel;
        }
        ((BoolSetting) find(rows, "st_brackets")).value = h.brackets;
        ((BoolSetting) find(rows, "st_shadow")).value = h.shadow;
        ((BoolSetting) find(rows, "st_outline")).value = h.outline;
        ((BoolSetting) find(rows, "st_bg")).value = h.background;
        ((ColorSetting) find(rows, "st_bgcolor")).color = (h.backgroundAlpha << 24)
                | ((h.backgroundColor != 0 ? h.backgroundColor : Theme.HUD_BG) & 0xFFFFFF);
        ((SliderSetting) find(rows, "st_radius")).value = h.radius;
        ((BoolSetting) find(rows, "st_border")).value = h.border;
        ((ColorSetting) find(rows, "st_bordercolor")).color = h.borderColor != 0 ? h.borderColor
                : Theme.withAlpha(h.labelColor != 0 ? h.labelColor : acc, 0xD0);
        ((SliderSetting) find(rows, "st_borderwidth")).value = h.borderWidth;
        Setting v = find(rows, "st_values");
        if (v != null) {
            ((BoolSetting) v).value = h.valueColors;
        }
    }

    /** One row of an item's look back into the item (or, on "All HUD items", into every item). */
    private void pushStyle(HudModule h, Setting st) {
        int acc = pc.accent();
        switch (st.id) {
            case "st_size":
                h.scale = Math.max(HudModule.MIN_SCALE, Math.min(HudModule.MAX_SCALE, ((SliderSetting) st).value / 100f));
                break;
            case "st_text": {
                ColorSetting c = (ColorSetting) st;
                h.textColor = c.color == Theme.TEXT ? 0 : c.color;
                h.chroma = c.chroma;
                break;
            }
            case "st_label": {
                int c = ((ColorSetting) st).color;
                h.labelColor = (c & 0xFFFFFF) == (acc & 0xFFFFFF) || c == Theme.AMBER ? 0 : c;
                break;
            }
            case "st_name":
                h.customLabel = ((TextSetting) st).value.trim();
                h.mainLabel = null;
                break;
            case "st_brackets":
                h.brackets = ((BoolSetting) st).value;
                break;
            case "st_shadow":
                h.shadow = ((BoolSetting) st).value;
                break;
            case "st_outline":
                h.outline = ((BoolSetting) st).value;
                break;
            case "st_bg":
                h.background = ((BoolSetting) st).value;
                break;
            case "st_bgcolor": {
                int c = ((ColorSetting) st).color;
                h.backgroundAlpha = (c >>> 24) & 0xFF;
                h.backgroundColor = (c & 0xFFFFFF) == (Theme.HUD_BG & 0xFFFFFF) ? 0 : (0xFF000000 | c);
                break;
            }
            case "st_radius":
                h.radius = Math.round(((SliderSetting) st).value);
                break;
            case "st_border":
                h.border = ((BoolSetting) st).value;
                break;
            case "st_bordercolor": {
                int c = ((ColorSetting) st).color;
                h.borderColor = c == Theme.AMBER ? 0 : c;
                break;
            }
            case "st_borderwidth":
                h.borderWidth = Math.round(((SliderSetting) st).value);
                break;
            case "st_values":
                h.valueColors = ((BoolSetting) st).value;
                break;
            default:
                break;
        }
    }

    /** A setting on the page changed: if it's part of a HUD item's look, apply it. */
    private void styleChanged(Setting st) {
        if (!(page instanceof HudModule) || st == null || !st.id.startsWith("st_")) {
            return;
        }
        if (page == allHud) {
            pushStyle(allHud, st);
            for (Module mm : pc.modules()) {
                if (mm instanceof HudModule) {
                    pushStyle((HudModule) mm, st);
                }
            }
        } else {
            pushStyle((HudModule) page, st);
        }
        pc.markDirty();
    }

    /** The picker editing a colour setting. */
    private final class SettingTarget implements ColorPicker.Target {
        final ColorSetting setting;

        SettingTarget(ColorSetting s) {
            setting = s;
        }

        public int get() {
            return setting.color;
        }

        public void set(int argb) {
            setting.color = setting.alpha ? argb : (0xFF000000 | argb);
            styleChanged(setting);
            pc.markDirty();
        }

        public boolean chroma() {
            return setting.chroma;
        }

        public void setChroma(boolean on) {
            setting.chroma = on;
            styleChanged(setting);
            pc.markDirty();
        }

        public boolean alpha() {
            return setting.alpha;
        }
    }

    private void closePage() {
        if (typing != null) {
            pc.markDirty();
        }
        typing = null;
        bindingKey = null;
        binding = null;
        dropdown = null;
        page = null;
        search = view == 0 ? listSearch : "";
        searchFocused = false;
        draggingSlider = null;
        hits.clear();
        scroll = returnScroll;
        smoothScroll = returnScroll;
        listShownAt = System.currentTimeMillis();
    }

    private static void arrowLeft(Draw d, int x, int y, int c) {
        for (int i = 0; i < 4; i++) {
            d.rect(x + i, y + 3 - i, 1, 1, c);
            d.rect(x + i, y + 3 + i, 1, 1, c);
        }
        d.rect(x, y + 3, 1, 1, c);
    }

    // ------------------------------------------------------------ dropdowns (settings with a few options)

    /** The setting whose options are listed below it, or null. */
    private ChoiceSetting dropdown;
    private int ddAnchorX, ddAnchorY, ddAnchorW, ddAnchorH;
    private int ddHover = -1, ddScroll;
    private int ddMouseX, ddMouseY;
    private long ddOpenedAt;
    /** Where the open list was drawn: x, y, w, row height, first shown option, rows shown. */
    private final int[] ddBox = new int[6];
    private static final int DD_ROW = 18;

    private void openDropdown(ChoiceSetting cs, Hit h) {
        if (dropdown == cs) {
            dropdown = null;   // clicking it again closes it
            return;
        }
        dropdown = cs;
        ddAnchorX = h.x;
        ddAnchorY = h.y;
        ddAnchorW = h.w;
        ddAnchorH = 16;
        ddHover = cs.index;
        ddMouseX = ddMouseY = Integer.MIN_VALUE;
        ddBox[5] = 0;
        ddScroll = -1;
        ddOpenedAt = System.currentTimeMillis();
    }

    /** The open list of options: below its button (above when there's no room), the current one ticked. */
    private void renderDropdown(Draw d, int mx, int my, int a) {
        ChoiceSetting cs = dropdown;
        if (cs == null) {
            return;
        }
        Platform p = pc.platform();
        int sw = Math.round(p.screenWidth() / k), sh = Math.round(p.screenHeight() / k);
        int w = ddAnchorW;
        for (String o : cs.options) {
            w = Math.max(w, d.width(o) + 30);
        }
        w = Math.min(w, sw - 8);
        if (ddAnchorY + ddAnchorH < listY || ddAnchorY > listY + listH) {
            dropdown = null;
            return;
        }
        int below = ddAnchorY + ddAnchorH + 3;
        int spaceBelow = sh - below - 8, spaceAbove = ddAnchorY - 11;
        int fit = Math.max(1, Math.max(spaceBelow, spaceAbove) / DD_ROW);
        int shown = Math.min(cs.options.length, Math.min(fit, 10));
        int h = shown * DD_ROW + 4;
        int x = clamp(ddAnchorX + ddAnchorW - w, 4, sw - w - 4);
        int y = spaceBelow >= shown * DD_ROW ? below : ddAnchorY - 3 - h;
        y = clamp(y, 4, sh - h - 4);
        int maxScroll = cs.options.length - shown;
        if (ddScroll < 0) ddScroll = cs.index - shown / 2;
        ddScroll = clamp(ddScroll, 0, maxScroll);
        float t = pc.animations() ? Math.min(1f, (System.currentTimeMillis() - ddOpenedAt) / 110f) : 1f;
        t = t * (2f - t);
        ddBox[0] = x;
        ddBox[1] = y;
        ddBox[2] = w;
        ddBox[3] = DD_ROW;
        ddBox[4] = ddScroll;
        ddBox[5] = shown;
        Draw f = t < 1f ? new FadeDraw(d, t) : d;
        f.roundRect(x - 1, y + 2, w + 2, h + 1, 5, 0x48000000);
        f.roundRect(x, y, w, h, 5, MenuStyle.ROW);
        f.roundOutline(x, y, w, h, 5, MenuStyle.BORDER);
        int hoverRow = in(mx, my, x, y + 2, w, shown * DD_ROW) ? (my - y - 2) / DD_ROW + ddScroll : -1;
        if (hoverRow >= 0 && (mx != ddMouseX || my != ddMouseY)) {
            ddHover = hoverRow;
        }
        ddMouseX = mx;
        ddMouseY = my;
        for (int r = 0; r < shown; r++) {
            int i = r + ddScroll;
            int ry = y + 2 + r * DD_ROW;
            boolean chosen = i == cs.index, hover = i == ddHover;
            if (hover) {
                f.roundRect(x + 2, ry, w - 4, DD_ROW, 4, chosen ? Theme.withAlpha(a, 0x50) : Theme.ROW_HOVER);
            } else if (chosen) {
                f.roundRect(x + 2, ry, w - 4, DD_ROW, 4, Theme.withAlpha(a, 0x28));
            }
            if (chosen) {
                MenuIcons.draw(f, "check", x + 6, ry + (DD_ROW - 9) / 2, a);
            }
            f.text(f.trim(cs.options[i], w - 26), x + 18, ry + 5, chosen || hover ? Theme.TEXT : MenuStyle.SECONDARY, false);
        }
        if (maxScroll > 0) {   // a thin scrollbar
            int track = shown * DD_ROW - 4;
            int bar = Math.max(8, track * shown / cs.options.length);
            int by = y + 4 + (track - bar) * ddScroll / maxScroll;
            f.roundRect(x + w - 4, by, 2, bar, 1, 0x60FFFFFF);
        }
    }

    /** A click while the list is open: picks an option, or closes the list. Always used. */
    private boolean dropdownClicked(int mx, int my) {
        ChoiceSetting cs = dropdown;
        dropdown = null;
        if (in(mx, my, ddBox[0], ddBox[1] + 2, ddBox[2], ddBox[5] * ddBox[3])) {
            int i = (my - ddBox[1] - 2) / ddBox[3] + ddBox[4];
            if (i >= 0 && i < cs.options.length) {
                cs.index = i;
                styleChanged(cs);
                pc.markDirty();
            }
        } else if (in(mx, my, ddAnchorX, ddAnchorY, ddAnchorW, ddAnchorH)) {
            return true;   // its own button: just closes it
        }
        return true;
    }

    /** Keys while the list is open: up / down move, Enter picks, Esc closes. */
    private boolean dropdownKey(int key) {
        ChoiceSetting cs = dropdown;
        if (key == KEY_ESCAPE) {
            dropdown = null;
            return true;
        }
        if (key == 265 || key == 264) {   // up, down
            ddHover = Math.max(0, Math.min(cs.options.length - 1, (ddHover < 0 ? cs.index : ddHover) + (key == 264 ? 1 : -1)));
            if (ddHover < ddScroll) {
                ddScroll = ddHover;
            } else if (ddHover >= ddScroll + ddBox[5]) {
                ddScroll = ddHover - ddBox[5] + 1;
            }
            return true;
        }
        if (key == KEY_ENTER || key == 32) {
            if (ddHover >= 0 && ddHover < cs.options.length) {
                cs.index = ddHover;
                styleChanged(cs);
                pc.markDirty();
            }
            dropdown = null;
            return true;
        }
        return true;   // nothing else while it's open
    }

    private static void arrowRight(Draw d, int x, int y, int c) {
        for (int i = 0; i < 3; i++) {
            d.rect(x + i, y + i, 1, 1, c);
            d.rect(x + i, y + 4 - i, 1, 1, c);
        }
    }

    private float animate(Module m, float dt) {
        float target = m.enabled() ? 1f : 0f;
        float value = follow(knob.getOrDefault(m, target), target, 32, dt);
        knob.put(m, value);
        return value;
    }

    // -------------------------------------------------------------- input

    /** Returns true if the click was used. button: 0 = left, 1 = right. Screen pixels. */
    private boolean canSearch(MenuPanel pn) {
        return page != null || view == 0 || view == 2 || (pn != null && !pn.placeholder().isEmpty());
    }

    private boolean onResizeGrip(int mx, int my) {
        return resizeEdgesAt(mx, my) != 0;
    }

    /** Which edges of the window the pointer is on (a corner gives two), like a desktop window frame. */
    private int resizeEdgesAt(int mx, int my) {
        if (!in(mx, my, px, py, pw, ph)) {
            return 0;
        }
        int e = 0, edge = 5, corner = 13;
        boolean nearX = mx < px + corner || mx >= px + pw - corner;
        boolean nearY = my < py + corner || my >= py + ph - corner;
        if (mx < px + edge || (nearY && mx < px + corner)) e |= 1;
        if (mx >= px + pw - edge || (nearY && mx >= px + pw - corner)) e |= 2;
        if (my < py + edge || (nearX && my < py + corner)) e |= 4;
        if (my >= py + ph - edge || (nearX && my >= py + ph - corner)) e |= 8;
        // the top strip is the title bar; only its very top rows and corners resize
        if ((e & 12) == 4 && (e & 3) == 0 && my >= py + 3) e = 0;
        return e;
    }

    private static int cursorFor(int e) {
        if (e == 1 || e == 2) return 1;
        if (e == 4 || e == 8) return 2;
        return e == 5 || e == 10 ? 3 : 4;
    }

    public boolean mouseClicked(int screenMx, int screenMy, int button) {
        SelfTest.count("click@" + screenMx + "," + screenMy + "/" + button);
        Platform p = pc.platform();
        if (editingHud) {
            editor.mouseClicked(screenMx, screenMy, button);
            if (editor.wantsExit()) {
                editingHud = false;
                pc.markDirty();
            }
            return true;
        }
        int mx = Math.round(screenMx / k);
        int my = Math.round(screenMy / k);
        if (dropdown != null) {   // an open list takes the click, wherever it lands
            return dropdownClicked(mx, my);
        }
        if (binding != null) {
            boolean onBind = false;
            for (Hit h : hits) {
                if ((h.id.equals("bind") || h.id.startsWith("bindrow:")) && in(mx, my, h.x, h.y, h.w, h.h)) {
                    onBind = true;
                }
            }
            if (!onBind) {
                binding = null;  // clicking anywhere else cancels
                return true;
            }
        }
        if (button == 0 && sbClicked(mx, my)) {
            return true;
        }
        if (button == 1 && page == null && view == 0 && in(mx, my, listX, listY, listW, listH)) {
            // Right-click a tile to open its options, same as clicking the tile.
            List<Module> mods = visible();
            for (int i = 0; i < mods.size(); i++) {
                int[] c = card(i);
                if (in(mx, my, c[0], c[1], c[2], tileH)) {
                    openPage(mods.get(i));
                    return true;
                }
            }
        }
        if (button != 0) {
            return false;
        }
        if (!in(mx, my, px, py, pw, ph) || in(mx, my, closeX, closeY, 16, 16)) {
            // A click outside the window (or on ×) closes it, like any pop-up.
            p.openScreen(p.inWorld() ? Platform.Screen.NONE : Platform.Screen.TITLE);
            return true;
        }
        searchFocused = canSearch(panel()) && in(mx, my, searchX, searchY, searchW, TABBAR_H);
        if (searchFocused) {
            typing = null;
            if (!search.isEmpty() && mx >= searchX + searchW - 17) {
                search = "";
                scroll = 0;
                smoothScroll = 0;
                if (page == null && view == 0) listSearch = "";
                if (page == null && panel() != null) panel().searchChanged("");
            }
            return true;
        }
        if (page != null && in(mx, my, listX, searchY, 18, TABBAR_H)) {
            closePage();
            return true;
        }
        resizeEdges = resizeEdgesAt(mx, my);
        resizingWindow = resizeEdges != 0;
        movingWindow = in(mx, my, px + 6, py + 4, Math.max(0, menuBtnX - px - 8), TITLE_H - 9);
        if (resizingWindow || movingWindow) {
            windowX = px;
            windowY = py;
            windowW = pw;
            windowH = ph;
            startX = px;
            startY = py;
            startW = pw;
            startH = ph;
            dragX = mx;
            dragY = my;
            if (!resizingWindow) {
                dragX = mx - px;
                dragY = my - py;
            }
            return true;
        }
        for (Hit h : new ArrayList<Hit>(sideHits)) {
            if (in(mx, my, sideX, sideY, sideW, sideH) && in(mx, my, h.x, h.y, h.w, h.h)) {
                Node n = node(h.id);
                if (n != null && n.kids.length > 0) {
                    toggleGroup(n);
                } else {
                    choose(h.id);
                }
                return true;
            }
        }
        if (view == 0 && page == null && (in(mx, my, onlyX, filterY, onlyW, TABBAR_H)
                || in(mx, my, favoriteX, filterY, 20, TABBAR_H))) {
            if (mx < onlyX) favoritesOnly = !favoritesOnly;
            else onlyOn = !onlyOn;
            listShownAt = System.currentTimeMillis();
            scroll = 0;
            smoothScroll = 0;
            return true;
        }
        if (overChips(mx, my)) {
            if (mx < tabLeft || mx >= tabRight) {
                chipScroll = clamp(chipScroll + (mx < tabLeft ? -1 : 1) * (tabRight - tabLeft) / 2, 0, chipMax);
                return true;
            }
            for (Hit h : chipHits) {
                if (in(mx, my, h.x, h.y, h.w, h.h)) {
                    group = h.id.isEmpty() ? null : h.id;
                    chipScroll += Math.min(0, h.x - tabLeft) + Math.max(0, h.x + h.w - tabRight);
                    chipScroll = clamp(chipScroll, 0, chipMax);
                    listShownAt = System.currentTimeMillis();
                    scroll = 0;
                    smoothScroll = 0;
                    return true;
                }
            }
            return true;
        }
        if (in(mx, my, editX, editY, editW, editH)) {
            editingHud = true;
            editor.open();
            return true;
        }
        if (page != null) {
            pageClicked(mx, my);
            return true;
        }
        if (view == 3) {
            MenuPanel pn = panel();
            if (pn != null) {
                pn.click(mx, my, button);
            }
            return true;
        }
        if (view != 0) {
            viewClicked(mx, my);
            return true;
        }
        if (in(mx, my, listX, listY, listW, listH)) {
            List<Module> mods = visible();
            for (int i = 0; i < mods.size(); i++) {
                int[] c = card(i);
                if (in(mx, my, c[0], c[1], c[2], tileH)) {
                    Module m = mods.get(i);
                    int[] tg = toggleAt(c);
                    int[] st = starAt(c);
                    if (in(mx, my, tg[0] - 3, c[1], tg[2] + 10, tileH)) {  // the switch
                        m.setEnabled(!m.enabled());
                        pc.markDirty();
                    } else if (in(mx, my, st[0] - 2, st[1] - 2, 15, 15)) {  // the star
                        m.favorite = !m.favorite;
                        pc.markDirty();
                    } else {  // the options button, or anywhere else on the tile: its options
                        openPage(m);
                    }
                    return true;
                }
            }
        }
        return true;
    }

    private void viewClicked(int mx, int my) {
        if (picker.open()) {
            picker.click(mx, my);
            pc.markDirty();
            return;
        }
        for (Hit h : new ArrayList<Hit>(hits)) {
            if (!in(mx, my, h.x, h.y, h.w, h.h)) {
                continue;
            }
            if (h.id.equals("accent-pick")) {
                picker.show(new ColorPicker.Target() {
                    public int get() {
                        return pc.accent();
                    }

                    public void set(int argb) {
                        pc.setAccent(argb);
                    }

                    public boolean chroma() {
                        return false;
                    }

                    public void setChroma(boolean on) {
                    }

                    public boolean alpha() {
                        return false;
                    }

                    public boolean chromaAllowed() {
                        return false;
                    }
                }, h.x - ColorPicker.W + 12, h.y + h.h + 3, Math.round(pc.platform().screenWidth() / k),
                        Math.round(pc.platform().screenHeight() / k));
                return;
            }
            if (h.id.startsWith("accent:")) {
                pc.setAccent(ACCENTS[Integer.parseInt(h.id.substring(7))]);
            } else if (h.id.startsWith("menubg:")) {
                pc.setMenuBackground(Integer.parseInt(h.id.substring(7)));
            } else if (h.id.startsWith("choice:rows:")) {
                pc.setCompactRows(h.id.endsWith(":1"));
                listShownAt = System.currentTimeMillis();
            } else if (h.id.startsWith("choice:anim:")) {
                pc.setAnimations(h.id.endsWith(":0"));
            } else if (h.id.startsWith("module:")) {
                Module m = pc.module(h.id.substring(7));
                m.setEnabled(!m.enabled());
            } else if (h.id.equals("reset-hud")) {
                for (Module m : pc.modules()) {
                    if (m instanceof HudModule) {
                        ((HudModule) m).resetStyle();
                    }
                }
            } else if (h.id.equals("all-hud")) {
                openPage(allHud);
                return;
            } else if (h.id.equals("profile-new")) {
                Profiles.saveNew(pc);
            } else if (h.id.startsWith("profile-load:")) {
                Profiles.use(pc, h.id.substring(13));
                styleRows.clear();
            } else if (h.id.startsWith("profile-save:")) {
                Profiles.save(pc, h.id.substring(13));
            } else if (h.id.startsWith("profile-del:")) {
                Profiles.delete(pc, h.id.substring(12));
            } else if (h.id.equals("clear-keys")) {
                for (Module m : pc.modules()) {
                    m.key = Keys.NONE;
                }
            } else if (h.id.startsWith("bindrow:")) {
                Module m = pc.module(h.id.substring(8));
                binding = binding == m ? null : m;
                return;
            }
            pc.markDirty();
            return;
        }
    }

    private static Node node(String id) {
        for (Node n : SIDEBAR) {
            if (n != null && n.id.equals(id)) {
                return n;
            }
        }
        return null;
    }

    public boolean mouseDragged(int screenMx, int screenMy) {
        if (movingWindow || resizingWindow) {
            Platform p = pc.platform();
            int sw = Math.round(p.screenWidth() / k), sh = Math.round(p.screenHeight() / k);
            int mxs = Math.round(screenMx / k), mys = Math.round(screenMy / k);
            if (resizingWindow) {
                int dx = mxs - dragX, dy = mys - dragY;
                int minW = Math.min(startW, 340), minH = Math.min(startH, 200);
                int left = startX, top = startY, right = startX + startW, bottom = startY + startH;
                if ((resizeEdges & 1) != 0) left = clamp(left + dx, 8, right - minW);
                if ((resizeEdges & 2) != 0) right = clamp(right + dx, left + minW, sw - 8);
                if ((resizeEdges & 4) != 0) top = clamp(top + dy, 8, bottom - minH);
                if ((resizeEdges & 8) != 0) bottom = clamp(bottom + dy, top + minH, sh - 8);
                windowX = left;
                windowY = top;
                windowW = right - left;
                windowH = bottom - top;
            } else {
                windowX = clamp(mxs - dragX, 8, sw - pw - 8);
                windowY = clamp(mys - dragY, 8, sh - ph - 8);
            }
            return true;
        }
        MenuPanel pn = editingHud ? null : panel();
        if (pn instanceof LockerPanel && ((LockerPanel) pn).dragged(Math.round(screenMx / k))) {
            return true;
        }
        if (!editingHud && picker.drag(Math.round(screenMx / k), Math.round(screenMy / k))) {
            return true;
        }
        if (draggingSlider != null && !editingHud) {
            dragEventAt = Math.round(screenMx / k);   // the slider itself follows the pointer in render()
            return true;
        }
        if (sbDragging) {
            return true;   // followed in render()
        }
        return editingHud && editor.mouseDragged(screenMx, screenMy);
    }

    public boolean mouseReleased() {
        if (sbDragging) {
            sbDragging = false;
            return true;
        }
        if (movingWindow || resizingWindow) {
            movingWindow = false;
            resizingWindow = false;
            resizeEdges = 0;
            pc.markDirty();
            return true;
        }
        MenuPanel pn = editingHud ? null : panel();
        if (pn instanceof LockerPanel && ((LockerPanel) pn).released(Math.round(lastMx / k))) {
            return true;
        }
        picker.release();
        if (draggingSlider != null) {
            styleChanged(draggingSlider);
            draggingSlider = null;
            pc.markDirty();
            return true;
        }
        return editingHud && editor.mouseReleased();
    }

    /** amount: positive = scroll up. */
    public boolean mouseScrolled(double amount, int screenMx, int screenMy) {
        int mx = Math.round(screenMx / k), my = Math.round(screenMy / k);
        if (dropdown != null) {
            if (in(mx, my, ddBox[0], ddBox[1], ddBox[2], ddBox[5] * ddBox[3] + 4)) {
                ddScroll = Math.max(0, ddScroll - (int) Math.signum(amount));   // the list itself scrolls
            } else {
                dropdown = null;   // scrolling the page moves the button away: close it
            }
            return true;
        }
        if (editingHud) {
            return editor.mouseScrolled(amount, screenMx, screenMy);
        }
        if (in(mx, my, sideX, sideY, sideW, sideH)) {
            sideScroll = clamp(sideScroll - (int) Math.round(amount * 24), 0, maxSideScroll);
            sideSlide = -1;
            return true;
        }
        if (overChips(mx, my)) {
            chipScroll = clamp(chipScroll - (int) Math.round(amount * 30), 0, chipMax);
            return true;
        }
        if (!in(mx, my, listX, listY, listW + 8, listH)) {
            return false;
        }
        MenuPanel pn = page == null ? panel() : null;
        if (pn != null) {
            pn.scrolled(amount);
            return true;
        }
        scroll -= (int) Math.round(amount * (view == 0 && page == null ? tileH + TILE_GAP : 32));
        scroll = clamp(scroll, 0, maxScroll);
        return true;
    }

    /** Returns true if the key was used. Esc is used by the HUD editor and settings pages (to go back). */
    public boolean keyPressed(int key) {
        if (dropdown != null) {
            return dropdownKey(key);
        }
        if (bindingKey != null) {
            if (key == KEY_BACKSPACE || key == Keys.KEY_DELETE) {
                bindingKey.key = Keys.NONE;
            } else if (key != KEY_ESCAPE) {
                bindingKey.key = key;
                boundAt = System.currentTimeMillis();
            }
            bindingKey = null;
            pc.markDirty();
            return true;
        }
        if (typing != null) {
            if (key == KEY_BACKSPACE) {
                typing.backspace();
                styleChanged(typing);
            } else if (key == KEY_ESCAPE || key == KEY_ENTER) {
                typing = null;
                pc.markDirty();
            }
            return true;  // every other key just types (via charTyped)
        }
        if (searchFocused && (key == KEY_ESCAPE || (key == KEY_ENTER && (page != null || view != 0 || search.isEmpty())))) {
            searchFocused = false;   // done searching: keys go back to the game
            return true;
        }
        if (binding != null) {
            if (key == KEY_BACKSPACE || key == Keys.KEY_DELETE) {
                binding.key = Keys.NONE;
            } else if (key != KEY_ESCAPE) {
                binding.key = key;
                boundAt = System.currentTimeMillis();
            }
            binding = null;
            pc.markDirty();
            return true;
        }
        if (editingHud) {
            if (key == KEY_ESCAPE || key == KEY_ENTER) {
                editor.mouseReleased();
                editingHud = false;
                pc.markDirty();
                return true;
            }
            return editor.keyPressed(key);
        }
        if (page != null) {
            if (key == KEY_ESCAPE && picker.open()) {
                picker.close();
                return true;
            }
            if (key == KEY_BACKSPACE && !search.isEmpty()) {
                scroll = 0;
                smoothScroll = 0;
                search = search.substring(0, search.offsetByCodePoints(search.length(), -1));
                return true;
            }
            if (key == KEY_BACKSPACE && searchFocused) return true;
            if (key == KEY_ESCAPE || key == KEY_BACKSPACE) {
                closePage();
                return true;
            }
            return false;
        }
        MenuPanel own = panel();
        if (own != null && own.key(key)) {
            return true;
        }
        if (key == KEY_BACKSPACE && !search.isEmpty()) {
            search = search.substring(0, search.offsetByCodePoints(search.length(), -1));
            if (view == 0) listSearch = search;
            scroll = 0;
            smoothScroll = 0;
            MenuPanel pn = panel();
            if (pn != null) {
                pn.searchChanged(search);
            }
            return true;
        }
        if (key == KEY_ENTER && view == 0 && !search.isEmpty()) {
            List<Module> mods = visible();
            if (mods.size() == 1) {  // search narrowed to one: Enter toggles it
                mods.get(0).setEnabled(!mods.get(0).enabled());
                pc.markDirty();
                return true;
            }
        }
        return false;
    }

    /** True while something in the menu takes the keyboard: a search bar you clicked, a text box, a key being set. */
    public boolean wantsTyping() {
        MenuPanel pn = view == 3 ? panels.get(section) : null;
        return searchFocused || typing != null || bindingKey != null || binding != null || (pn != null && pn.wantsTyping());
    }

    public boolean charTyped(char c) {
        if (System.currentTimeMillis() - boundAt < 250) {
            boundAt = 0;
            return true;  // the character of the key that was just bound
        }
        if (binding != null || bindingKey != null) {
            return true;
        }
        if (typing != null) {
            typing.type(c);
            styleChanged(typing);
            return true;
        }
        if (editingHud || Character.isISOControl(c)) {
            return false;
        }
        MenuPanel own = view == 3 && page == null ? panel() : null;
        if (own != null && own.typed(c)) {   // a page with its own text box (the chat) gets every character, spaces too
            return true;
        }
        if (search.length() >= 24) {
            return false;
        }
        boolean free = searchFocused;   // typing only searches once the search bar is clicked
        if (search.isEmpty() && c == ' ') {
            return free;
        }
        if (page != null) {  // on a feature's page, typing searches its settings
            if (!free) {
                return false;
            }
            search += c;
            scroll = 0;
            smoothScroll = 0;
            return true;
        }
        MenuPanel pn = panel();
        if (pn != null) {  // a page with its own search (Browse searches Modrinth)
            if (pn.placeholder().isEmpty() || !free) {
                return false;
            }
            search += c;
            pn.searchChanged(search);
            return true;
        }
        if ((view != 0 && view != 2) || !free) {
            return false;
        }
        search += c;
        if (view == 0) listSearch = search;
        searchFocused = true;
        scroll = 0;
        smoothScroll = 0;  // results start at the top straight away
        return true;
    }
}
