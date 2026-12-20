package net.peregrine.client.core;

import net.peregrine.client.core.modules.PerformancePresets;
import net.peregrine.client.core.modules.Saturation;

/** The Performance page (DART presets, saturation) and the What's new page in the Right Shift menu. */
final class LightPanel extends MenuPanel {

    /** What changed, newest first: {version, title, what it does}. */
    static final String[][] NEWS = {
        {"6.3.1", "Frame times", "See 1% lows and slow frames in the Library"},
        {"6.3.1", "Custom FOV", "Set your field of view on every version"},
        {"6.3.1", "HUD", "Repeated labels now use less memory per frame"},
        {"6.3.0", "Start screen", "Centered menus and buttons that press down"},
        {"6.3.0", "Edit layout", "Drag a corner or scroll to resize any piece"},
        {"6.3.0", "Frame times", "Check 1% lows and stutters alongside FPS"},
        {"6.2.0", "Hand glow", "A glow round both hands and what they hold"},
        {"6.2.0", "Entity culling", "Nothing drawn behind walls, more frames"},
        {"6.2.0", "Livelier particles", "Sparks cool and bounce, trails bend smoothly"},
        {"6.1.0", "Previews", "A live preview on every effect and HUD item"},
        {"6.1.0", "Moving skies", "Painted skies flow and move, each its own way"},
        {"6.1.0", "Four new skies", "Ringed planet, Eclipse, Thunderstorm, Alien twilight"},
        {"6.1.0", "Effect presets", "Angel, Inferno, Frost and Void in one switch"},
        {"6.0.0", "Effects", "Trails, hit sparks, kill effects, halos, a hand aura and more"},
        {"6.0.0", "Painted skies", "Eight new skies made for DART Client"},
        {"6.0.0", "Custom sky", "Works on every version from 1.21 on"},
        {"5.0.5", "Pie chart", "Works on every version again"},
        {"5.0.5", "26.3", "World scale, skeletons, clear water, still clouds"},
        {"5.0.4", "1.21 capes", "Your cape and voice chat reach others on 1.21.x"},
        {"5.0.4", "Custom sky", "Works on 1.21.11"},
        {"5.0.3", "Fireworks", "No more crash from fireworks with Particles on"},
        {"5.0.2", "Capes", "Every cape shows for other players again"},
        {"5.0.2", "Calls", "HD voice with noise suppression, and calls ring over the game"},
        {"5.0.1", "Joining servers", "The launcher looks up a server's real address first, so Play avoids the unknown host screen"},
        {"5.0.1", "Light cape for others", "Other players see your Light cape again"},
        {"5.0.0", "Friends in game", "The in-game menu now has the launcher's Friends: text and call from inside Minecraft"},
        {"5.0.0", "Sleeker capes", "Static capes at 2048 x 1024 with clean edges; moving capes at about 30 frames a second"},
        {"5.0.0", "Eight new capes", "Aurora, Fragments, Dawn, Mint, Rose, Midnight, Sunbeam and Obsidian"},
        {"5.0.0", "Light Fragments", "Earn fragments every day and buy capes with them in the launcher's Locker"},
        {"4.2.0", "Grey and white", "One neutral look across launcher, installers and game"},
        {"4.2.0", "Lexend", "A bolder typeface used everywhere"},
        {"4.2.0", "Light cape", "New grey cape with the logo; sharper 1024 px capes"},
        {"4.2.0", "Stacked Esc menu", "Matches the main menu, music card kept"},
        {"4.2.0", "More module options", "Text case, refresh rate, CPS, ping, memory, clock, Fullbright fade"},
        {"4.1.0", "Resizable mod menu", "Drag any edge or corner to resize it"},
        {"4.1.0", "New Light logo", "A monochrome split-beam mark"},
        {"4.1.0", "Module controls", "Rename modules, keybind notifications, finer sliders"},
        {"4.0.0", "Textured buttons", "Classic beveled buttons in the launcher and in-game menus"},
        {"4.0.0", "In-game menu", "Simpler controls and panels with the same motion"},
        {"4.0.0", "Inter", "One typeface for the launcher, in-game menus and lyrics"},
        {"4.0.0", "Pause menu", "Clicks follow animated buttons and 3D panels"},
        {"4.0.0", "Launcher", "Refreshed navigation, controls and Home page"},
        {"4.0.0", "Skeleton Look", "Player skeletons and first-person bones on 1.21 and 1.21.1"},
        {"3.0.0", "Every version", "Knives, clips, skeletons and more on older versions"},
        {"3.0.0", "26.3", "Knives, clips, sky, world scale and HD look"},
        {"3.0.0", "Fixes", "Fog off crash on 1.21.6-1.21.11 fixed"},
        {"2.2.4", "1.7 animations", "Old sneak and sword blocking"},
        {"2.2.4", "Fog off", "Clears the fog in front of you too"},
        {"2.2.4", "Fly stop", "No more sliding when you let go while flying"},
        {"2.2.3", "Pause menu", "Buttons work on every version again"},
        {"2.2.2", "Pause menu", "Clicks work even if the mouse moves a little"},
        {"2.2.1", "Friends", "Chat and call DART Client friends from the launcher"},
        {"2.2.1", "Tidier mod menu", "Tabs, Only on, a draggable scrollbar, compact rows"},
        {"2.2.1", "New Lyrics", "3D words around you, overhead or on the floor"},
        {"2.2.1", "Chat and scoreboard", "Move and resize them in Edit HUD"},
        {"2.2.0", "GPU mobs", "Mobs drawn on the graphics card (experimental)"},
        {"2.2.0", "Holiday themes", "Seasonal colors and effects"},
        {"2.2.0", "Music in the pause menu", "Song, cover and controls"},
        {"2.2.0", "New skies", "Realistic stars, sun and moon"},
        {"2.2.0", "DART presets", "One-click FPS presets"},
        {"2.2.0", "Lyrics", "Synced lyrics on screen or in 3D"},
        {"2.2.0", "Dropdown menus", "Pick options from a list"},
        {"2.2.0", "Server icons", "Real icons in the HUD and pause menu"},
        {"2.1.3", "Pie chart", "Minecraft's own profiler pie chart as a HUD item you can move and size"},
        {"2.1.3", "Sliders", "Dragging a slider follows your mouse again, in the flat and 3D menus"},
        {"2.1.2", "Sharper shared capes", "Other players see your cape twice as sharp, every frame"},
        {"2.1.2", "Toggle sneak", "Stays crouched in menus and when you tab out, on every version"},
    };

    private final boolean performance;
    private String feedback = "";
    private long feedbackAt;

    LightPanel(Peregrine pc, Menu menu, boolean performance) {
        super(pc, menu);
        this.performance = performance;
    }

    @Override
    String placeholder() {
        return "";
    }

    @Override
    void draw(Draw d, int mx, int my, float dt, long now, int accent) {
        menu.clipArea(d, x, this.y, w, h);
        int y = this.y + 3 - Math.round(smooth);
        if (performance) {
            y = performance(d, mx, my, dt, now, accent, y);
        } else {
            y = news(d, accent, y);
        }
        maxScroll = Math.max(0, y + 13 + Math.round(smooth) - this.y - h);
        menu.unclipArea(d);
    }

    // ---- Performance

    private int performance(Draw d, int mx, int my, float dt, long now, int accent, int y) {
        PerformancePresets engine = (PerformancePresets) pc.module("light_engine");
        Platform p = pc.platform();
        d.textScaled("DART presets", x + 8, y + 4, Theme.TEXT, 1.28f, false);
        String fps = p == null ? "" : p.fps() + " FPS";
        d.text(fps, x + w - 8 - d.width(fps), y + 7, accent, false);
        d.text("One-click FPS presets", x + 8, y + 20, Theme.MUTED, false);
        y += 34;
        // the switch
        boolean on = engine != null && engine.enabled();
        int bx = x + 3, bw = w - 6;
        float hv = glow("engine", in(mx, my, bx, y, bw, 30), dt);
        MenuStyle.panel(d, bx, y, bw, 30, Theme.mix(MenuStyle.ROW, MenuStyle.ROW_HOVER, hv));
        d.text(on ? "On: " + PerformancePresets.PRESETS[engine.preset.index] : "Off: your own settings", bx + 10, y + 6, Theme.TEXT, false);
        d.text(on ? "Turn off to restore your settings" : "Turn on to apply the preset", bx + 10, y + 17,
                Theme.MUTED, false);
        toggle(d, bx + bw - 34, y + 9, on, accent);
        spot("engine", bx, y, bw, 30);
        y += 36;
        // presets, two to a row
        int gap = 4, cw = (bw - gap) / 2;
        for (int i = 0; i < PerformancePresets.PRESETS.length; i++) {
            int cx = bx + (i % 2) * (cw + gap), cy = y + (i / 2) * 42;
            boolean picked = on && engine.preset.index == i;
            float g = glow("preset:" + i, in(mx, my, cx, cy, cw, 38), dt);
            d.roundRect(cx, cy, cw, 38, 3, Theme.mix(MenuStyle.ROW, MenuStyle.ROW_HOVER, g));
            if (picked) {
                d.roundOutline(cx, cy, cw, 38, 3, Theme.withAlpha(accent, 0xC0));
            }
            d.text(PerformancePresets.PRESETS[i], cx + 8, cy + 6, picked ? accent : Theme.TEXT, false);
            d.text(d.trim(PerformancePresets.ABOUT[i], cw - 14), cx + 8, cy + 19, Theme.MUTED, false);
            spot("preset:" + i, cx, cy, cw, 38);
        }
        y += 2 * 42 + 4;
        // saturation
        Saturation sat = (Saturation) pc.module("saturation");
        if (sat != null && (p == null || p.supports("saturation"))) {
            boolean son = sat.enabled();
            d.roundRect(bx, y, bw, 30, 3, MenuStyle.ROW);
            d.text("World saturation", bx + 10, y + 6, Theme.TEXT, false);
            d.text(son ? "How vivid everything is" : "Off: the game's own colours", bx + 10, y + 17, Theme.MUTED, false);
            String val = son ? Math.round(sat.amount.value) + "%" : "Off";
            int right = bx + bw - 8;
            chip(d, mx, my, dt, accent, "sat+", "+", right - 16, y + 7);
            d.text(val, right - 22 - d.width(val), y + 11, son ? accent : Theme.MUTED, false);
            chip(d, mx, my, dt, accent, "sat-", "-", right - 22 - d.width(val) - 22, y + 7);
            y += 36;
        }
        y = row(d, mx, my, dt, accent, "Every performance feature", "Fine-tune each one", y, "modules");
        if (!feedback.isEmpty() && System.currentTimeMillis() - feedbackAt < 4000) {
            d.text(d.trim(feedback, w - 16), x + 8, y + 2, accent, false);
            y += 12;
        }
        return y;
    }

    private void toggle(Draw d, int x, int y, boolean on, int accent) {
        MenuStyle.toggle(d, x, y, 24, 12, on ? 1f : 0f, accent, false);
    }

    private void chip(Draw d, int mx, int my, float dt, int accent, String id, String label, int x, int y) {
        float g = glow(id, in(mx, my, x, y, 16, 16), dt);
        d.roundRect(x, y, 16, 16, 4, Theme.mix(MenuStyle.ROW, MenuStyle.ROW_HOVER, g));
        d.text(label, x + (16 - d.width(label)) / 2, y + 4, Theme.TEXT, false);
        spot(id, x, y, 16, 16);
    }

    private int row(Draw d, int mx, int my, float dt, int accent, String name, String detail, int y, String action) {
        int x = this.x + 3, w = this.w - 6;
        if (y + 29 > this.y && y < this.y + h) {
            float hover = action == null ? 0 : glow(action, in(mx, my, x, y, w, 28), dt);
            d.roundRect(x, y, w, 28, 3, Theme.mix(MenuStyle.ROW, MenuStyle.ROW_HOVER, hover));
            d.rect(x + 1, y + 6, 2, 16, Theme.withAlpha(accent, 0xA0));
            d.text(d.trim(name, w - 30), x + 9, y + 5, Theme.TEXT, false);
            d.text(d.trim(detail, w - 30), x + 9, y + 16, Theme.MUTED, false);
            if (action != null) {
                d.text("›", x + w - 12, y + 10, accent, false);
                spot(action, x, y, w, 28);
            }
        }
        return y + 32;
    }

    // ---- What's new

    private int news(Draw d, int accent, int y) {
        d.textScaled("What's new", x + 8, y + 4, Theme.TEXT, 1.28f, false);
        d.text(TitleMenu.BRAND + (System.getProperty("peregrine.version", "").isEmpty() ? "" : " " + System.getProperty("peregrine.version")), x + 8, y + 20, accent, false);
        y += 34;
        String last = "";
        for (String[] n : NEWS) {
            if (!n[0].equals(last)) {
                last = n[0];
                d.text("Version " + n[0], x + 8, y + 2, Theme.FAINT, false);
                y += 13;
            }
            int bx = x + 3, bw = w - 6;
            if (y + 29 > this.y && y < this.y + h) {
                d.roundRect(bx, y, bw, 28, 3, MenuStyle.ROW);
                d.roundRect(bx + 7, y + 11, 6, 6, 3, accent);
                d.text(d.trim(n[1], bw - 30), bx + 19, y + 5, Theme.TEXT, false);
                d.text(d.trim(n[2], bw - 26), bx + 19, y + 16, Theme.MUTED, false);
            }
            y += 32;
        }
        return y;
    }

    // ---- clicks

    @Override
    boolean clicked(String id, int mx, int my, int button) {
        if (button != 0 || !performance) {
            return false;
        }
        PerformancePresets engine = (PerformancePresets) pc.module("light_engine");
        Platform p = pc.platform();
        if (id.equals("modules")) {
            menu.choose("cat:PERFORMANCE");
            return true;
        }
        if (id.equals("engine") && engine != null) {
            engine.setEnabled(!engine.enabled());
            say(engine.enabled() ? "Preset enabled • " + PerformancePresets.PRESETS[engine.preset.index]
                    : "Preset off • Settings restored");
            pc.markDirty();
            return true;
        }
        if (id.startsWith("preset:") && engine != null) {
            int i = Integer.parseInt(id.substring(7));
            engine.preset.index = i;
            if (!engine.enabled()) {
                engine.setEnabled(true);
            }
            if (p != null && p.inWorld()) {
                engine.apply(p, i);
            }
            say(PerformancePresets.PRESETS[i] + " is on");
            pc.markDirty();
            return true;
        }
        Saturation sat = (Saturation) pc.module("saturation");
        if ((id.equals("sat+") || id.equals("sat-")) && sat != null) {
            float v = sat.enabled() ? sat.amount.value : 100f;
            v += id.equals("sat+") ? 25f : -25f;
            v = Math.max(0f, Math.min(200f, v));
            sat.amount.value = v;
            sat.setEnabled(v != 100f);
            Hooks.saturation = sat.enabled() ? v / 100f : 1f;
            pc.markDirty();
            return true;
        }
        return false;
    }

    private void say(String s) {
        feedback = s;
        feedbackAt = System.currentTimeMillis();
    }
}
