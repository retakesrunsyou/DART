package net.peregrine.client.core;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.peregrine.client.core.modules.MainMenu;

/**
 * Saves which modules are on and where HUD items sit, in
 * config/peregrine-client.json. Uses only old Gson APIs so it works on every
 * Minecraft version's bundled Gson.
 */
public final class Config {

    static final int VERSION = 2;

    private Config() {
    }

    @SuppressWarnings("deprecation")
    static void load(Peregrine p) {
        loadFrom(p, p.configPath(), false);
    }

    /** Loads settings from another file (a saved profile). */
    static void loadFrom(Peregrine p, Path file) {
        loadFrom(p, file, true);
    }

    @SuppressWarnings("deprecation")
    private static void loadFrom(Peregrine p, Path file, boolean live) {
        if (!Files.isRegularFile(file)) {
            return;
        }
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonObject root = new JsonParser().parse(r).getAsJsonObject();
            if (root.has("accent")) {
                p.setAccent((int) Long.parseLong(root.get("accent").getAsString(), 16));
            }
            if (root.has("menuBackground")) {
                p.setMenuBackground(root.get("menuBackground").getAsInt());
            }
            if (root.has("compactRows")) {
                p.setCompactRows(root.get("compactRows").getAsBoolean());
            }
            if (root.has("animations")) {
                p.setAnimations(root.get("animations").getAsBoolean());
            }
            if (file.equals(p.configPath()) && root.has("menuWindow")) {
                restoreMenuWindow(p.menu(), root.get("menuWindow"));
            }
            // Files from before version 2 used the old defaults (most things on, full size);
            // those switch states are dropped so the new defaults apply once.
            if (root.has("lastServer") && root.get("lastServer").isJsonObject()) {
                JsonObject last = root.getAsJsonObject("lastServer");
                if (last.has("address")) {
                    p.setLastServer(last.get("address").getAsString(), last.has("name") ? last.get("name").getAsString() : null);
                }
            }
            boolean current = root.has("version") && root.get("version").getAsInt() >= VERSION;
            JsonObject mods = root.has("modules") ? root.getAsJsonObject("modules") : new JsonObject();
            splitOldModules(mods);
            for (Map.Entry<String, JsonElement> e : mods.entrySet()) {
                Module m = p.module(e.getKey());
                if (m == null || !e.getValue().isJsonObject()) {
                    continue;
                }
                try {
                    loadModule(p, m, e.getValue().getAsJsonObject(), current, live);
                } catch (Exception bad) {
                    // One odd value only resets that one feature, never everything else.
                    System.err.println("[DART Client] Couldn't read the settings of " + e.getKey() + ": " + bad);
                }
            }
        } catch (Exception e) {
            // A broken file shouldn't stop the game; start from defaults instead.
            System.err.println("[DART Client] Couldn't read " + file + ", using defaults: " + e);
        }
    }

    private static void restoreMenuWindow(Menu menu, JsonElement saved) {
        if (!saved.isJsonObject()) {
            return;
        }
        JsonObject window = saved.getAsJsonObject();
        try {
            menu.restoreWindowPlacement(new Menu.WindowPlacement(
                    window.get("x").getAsInt(), window.get("y").getAsInt(),
                    window.get("width").getAsInt(), window.get("height").getAsInt()));
        } catch (RuntimeException ignored) {
            // A partial placement leaves the menu centered.
        }
    }

    /** Features that used to be options inside another module are modules of their own now:
     *  carry over what the player had (clear water and lava were in Fog; the action bar and
     *  boss bars were in Titles). */
    public static void splitOldModules(JsonObject mods) {
        JsonObject fog = mods.has("fog") && mods.get("fog").isJsonObject() ? mods.getAsJsonObject("fog") : null;
        if (fog != null) {
            boolean on = fog.has("enabled") && fog.get("enabled").getAsBoolean();
            JsonObject so = fog.has("settings") && fog.get("settings").isJsonObject() ? fog.getAsJsonObject("settings") : new JsonObject();
            for (String[] k : new String[][] {{"water", "clear_water"}, {"lava", "clear_lava"}}) {
                if (!mods.has(k[1]) && so.has(k[0])) {
                    JsonObject n = new JsonObject();
                    n.addProperty("enabled", on && !"false".equals(so.get(k[0]).getAsString()));
                    mods.add(k[1], n);
                }
            }
        }
        JsonObject st = mods.has("screen_text") && mods.get("screen_text").isJsonObject() ? mods.getAsJsonObject("screen_text") : null;
        if (st != null && st.has("settings") && st.get("settings").isJsonObject()) {
            JsonObject so = st.getAsJsonObject("settings");
            boolean on = st.has("enabled") && st.get("enabled").getAsBoolean();
            for (String[] k : new String[][] {{"action_bar", "action", "hide_action"}, {"boss_bars", "boss", "hide_boss"}}) {
                if (!mods.has(k[0]) && (so.has(k[1]) || so.has(k[2]))) {
                    JsonObject n = new JsonObject();
                    n.addProperty("enabled", on);
                    JsonObject ns = new JsonObject();
                    for (int i = 1; i < 3; i++) {
                        if (so.has(k[i])) {
                            ns.add(k[i], so.get(k[i]));
                        }
                    }
                    n.add("settings", ns);
                    mods.add(k[0], n);
                }
            }
        }
    }

    private static void loadModule(Peregrine p, Module m, JsonObject o, boolean current, boolean live) {
        m.favorite = o.has("favorite") && o.get("favorite").getAsBoolean();
        if (m instanceof HudModule h) {
            if (o.has("x")) h.fx = fraction(o.get("x"), h.fx);
            if (o.has("y")) h.fy = fraction(o.get("y"), h.fy);
            if (o.has("scale")) {
                float scale = o.get("scale").getAsFloat();
                if (Float.isFinite(scale)) h.setScaleKeepingCorner(scale);
            }
            if (o.has("text")) {
                h.textColor = (int) Long.parseLong(o.get("text").getAsString(), 16);
            }
            if (o.has("label")) {
                h.labelColor = (int) Long.parseLong(o.get("label").getAsString(), 16);
            }
            if (o.has("background")) {
                h.background = o.get("background").getAsBoolean();
            }
            if (o.has("backgroundAlpha")) {
                h.backgroundAlpha = Math.max(0, Math.min(255, o.get("backgroundAlpha").getAsInt()));
            }
            if (o.has("shadow")) {
                h.shadow = o.get("shadow").getAsBoolean();
            }
            if (o.has("chroma")) {
                h.chroma = o.get("chroma").getAsBoolean();
            }
            if (o.has("chromaSpeed")) {
                float speed = o.get("chromaSpeed").getAsFloat();
                if (Float.isFinite(speed)) {
                    h.chromaSpeed = Math.max(HudModule.MIN_CHROMA_SPEED, Math.min(HudModule.MAX_CHROMA_SPEED, speed));
                }
            }
            if (o.has("outline")) {
                h.outline = o.get("outline").getAsBoolean();
            }
            if (o.has("border")) {
                h.border = o.get("border").getAsBoolean();
            }
            if (o.has("radius")) {
                h.radius = Math.max(0, Math.min(HudModule.MAX_RADIUS, o.get("radius").getAsInt()));
            }
            if (o.has("valueColors")) {
                h.valueColors = o.get("valueColors").getAsBoolean();
            }
            if (o.has("backgroundColor")) {
                h.backgroundColor = (int) Long.parseLong(o.get("backgroundColor").getAsString(), 16);
            }
            if (o.has("borderColor")) {
                h.borderColor = (int) Long.parseLong(o.get("borderColor").getAsString(), 16);
            }
            if (o.has("borderWidth")) {
                h.borderWidth = Math.max(1, Math.min(3, o.get("borderWidth").getAsInt()));
            }
            if (o.has("brackets")) {
                h.brackets = o.get("brackets").getAsBoolean();
            }
            if (o.has("customLabel")) {
                h.customLabel = o.get("customLabel").getAsString();
            }
        }
        if (o.has("key")) {
            int key = o.get("key").getAsInt();
            m.key = Keys.valid(key) ? key : Keys.NONE;
        } else if (live) {
            m.key = Keys.NONE;
        }
        if (o.has("settings") && o.get("settings").isJsonObject()) {
            JsonObject so = o.getAsJsonObject("settings");
            for (net.peregrine.client.core.settings.Setting s : m.settings()) {
                if (so.has(s.id) && so.get(s.id).isJsonPrimitive()) {
                    s.load(so.get(s.id).getAsString());
                }
            }
        }
        // Profile switches happen in a running game. Release old hooks and apply the newly loaded values.
        if (o.has("enabled") && (current || m instanceof MainMenu)) {
            boolean enabled = o.get("enabled").getAsBoolean();
            if (live && p.platform().supports(m.id)) m.setEnabled(enabled);
            else m.setEnabledQuietly(enabled);
        }
    }

    private static float fraction(JsonElement saved, float fallback) {
        float value = saved.getAsFloat();
        return Float.isFinite(value) ? Math.max(0f, Math.min(1f, value)) : fallback;
    }

    static void save(Peregrine p) {
        saveTo(p, p.configPath());
    }

    /** Saves the settings to another file too (a profile). */
    static void saveTo(Peregrine p, Path target) {
        JsonObject root = new JsonObject();
        root.addProperty("version", VERSION);
        root.addProperty("accent", Integer.toHexString(p.userAccent()));
        root.addProperty("menuBackground", p.menuBackground());
        root.addProperty("compactRows", p.compactRows());
        root.addProperty("animations", p.animations());
        if (target.equals(p.configPath())) {
            Menu.WindowPlacement placement = p.menu().windowPlacement();
            if (placement != null) {
                JsonObject window = new JsonObject();
                window.addProperty("x", placement.x);
                window.addProperty("y", placement.y);
                window.addProperty("width", placement.width);
                window.addProperty("height", placement.height);
                root.add("menuWindow", window);
            }
        }
        JsonObject mods = new JsonObject();
        for (Module m : p.modules()) {
            JsonObject o = new JsonObject();
            o.addProperty("enabled", m.enabled());
            if (m.key >= 0) {
                o.addProperty("key", m.key);
            }
            if (m.favorite) {
                o.addProperty("favorite", true);
            }
            if (m instanceof HudModule) {
                HudModule h = (HudModule) m;
                o.addProperty("x", h.fx);
                o.addProperty("y", h.fy);
                if (h.scale != HudModule.DEFAULT_SCALE) {
                    o.addProperty("scale", h.scale);
                }
                if (h.textColor != 0) {
                    o.addProperty("text", Integer.toHexString(h.textColor));
                }
                if (h.labelColor != 0) {
                    o.addProperty("label", Integer.toHexString(h.labelColor));
                }
                if (!h.background) {
                    o.addProperty("background", false);
                }
                if (h.backgroundAlpha != HudModule.DEFAULT_BG_ALPHA) {
                    o.addProperty("backgroundAlpha", h.backgroundAlpha);
                }
                if (!h.shadow) {
                    o.addProperty("shadow", false);
                }
                if (h.chroma) {
                    o.addProperty("chroma", true);
                    o.addProperty("chromaSpeed", h.chromaSpeed);
                }
                if (h.outline) {
                    o.addProperty("outline", true);
                }
                if (h.border) {
                    o.addProperty("border", true);
                }
                if (h.radius != HudModule.DEFAULT_RADIUS) {
                    o.addProperty("radius", h.radius);
                }
                if (h.valueColors) {
                    o.addProperty("valueColors", true);
                }
                if (h.backgroundColor != 0) {
                    o.addProperty("backgroundColor", Integer.toHexString(h.backgroundColor));
                }
                if (h.borderColor != 0) {
                    o.addProperty("borderColor", Integer.toHexString(h.borderColor));
                }
                if (h.borderWidth != 1) {
                    o.addProperty("borderWidth", h.borderWidth);
                }
                if (h.brackets) {
                    o.addProperty("brackets", true);
                }
                if (!h.customLabel.isEmpty()) {
                    o.addProperty("customLabel", h.customLabel);
                }
            }
            JsonObject so = new JsonObject();
            for (net.peregrine.client.core.settings.Setting s : m.settings()) {
                Object v = s.save();
                if (v instanceof Boolean) {
                    so.addProperty(s.id, (Boolean) v);
                } else if (v instanceof Number) {
                    so.addProperty(s.id, (Number) v);
                } else if (v instanceof String) {
                    so.addProperty(s.id, (String) v);
                }
            }
            if (so.entrySet().size() > 0) {
                o.add("settings", so);
            }
            mods.add(m.id, o);
        }
        root.add("modules", mods);
        if (p.lastServerAddress() != null) {
            JsonObject last = new JsonObject();
            last.addProperty("address", p.lastServerAddress());
            last.addProperty("name", p.lastServerName());
            root.add("lastServer", last);
        }

        Path file = target;
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                new GsonBuilder().setPrettyPrinting().create().toJson(root, w);
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            System.err.println("[DART Client] Couldn't save settings: " + e);
        }
    }
}
