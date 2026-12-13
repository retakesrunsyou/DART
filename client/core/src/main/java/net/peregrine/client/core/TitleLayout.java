package net.peregrine.client.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One line per title element. Old four-field entries use fractions of screen size.
 * New entries also store scale on each axis and the coordinate mode. Travel means
 * the fraction of available movement, so a centered item stays centered at any size.
 */
final class TitleLayout {

    static final class Entry {
        boolean hidden, travel;
        float sx = 1f, sy = 1f;

        void size(float width, float height) {
            sx = scale(width);
            sy = scale(height);
        }

        private static float scale(float value) {
            return Float.isFinite(value) ? Math.max(0.60f, Math.min(2.5f, value)) : 1f;
        }

        boolean changed() {
            return hidden || moved() || sx != 1f || sy != 1f;
        }

        void anchor(int x, int y, int roomX, int roomY) {
            travel = true;
            fx = roomX > 0 ? Math.max(0f, Math.min(1f, x / (float) roomX)) : 0.5f;
            fy = roomY > 0 ? Math.max(0f, Math.min(1f, y / (float) roomY)) : 0.5f;
        }
        float fx = -1f, fy = -1f;

        boolean moved() {
            return Float.isFinite(fx) && Float.isFinite(fy) && fx >= 0f && fy >= 0f;
        }
    }

    private final Map<String, Entry> entries = new HashMap<String, Entry>();
    private Path file;

    Entry get(String id) {
        Entry e = entries.get(id);
        if (e == null) {
            e = new Entry();
            entries.put(id, e);
        }
        return e;
    }

    boolean hidden(String id) {
        Entry e = entries.get(id);
        return e != null && e.hidden;
    }

    boolean moved(String id) {
        Entry e = entries.get(id);
        return e != null && e.moved();
    }

    /** Reads the saved layout from the file next to configFile (once). */
    void load(Path configFile, int sw, int sh) {
        if (file != null || configFile == null || configFile.getParent() == null || sw <= 0 || sh <= 0) {
            return;
        }
        file = configFile.getParent().resolve("title-layout.txt");
        try {
            if (!Files.isRegularFile(file)) {
                return;
            }
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String[] t = line.trim().split("\\s+");
                if (t.length < 4) {
                    continue;
                }
                try {
                    float fx = Float.parseFloat(t[2]);
                    float fy = Float.parseFloat(t[3]);
                    float sx = t.length >= 6 ? Float.parseFloat(t[4]) : 1f;
                    float sy = t.length >= 6 ? Float.parseFloat(t[5]) : 1f;
                    Entry e = get(t[0]);
                    e.size(sx, sy);
                    e.travel = t.length >= 7 && "travel".equals(t[6]);
                    e.hidden = "1".equals(t[1]);
                    e.fx = fx;
                    e.fy = fy;
                } catch (NumberFormatException ignored) {
                    // a damaged line: keep the default for that button
                }
            }
            migrateLayout(sw, sh);
        } catch (IOException e) {
            System.out.println("[dart-client] couldn't read the menu layout: " + e.getMessage());
        }
    }

    private void migrateLayout(int sw, int sh) {
        if (!entries.containsKey("header")) {
            if (moved("logo")) {
                moveHeaderFrom("logo", 0, 1, sw, sh);
            } else if (moved("brand")) {
                moveHeaderFrom("brand", hidden("logo") ? 0 : 26, 0, sw, sh);
            } else if (moved("game-version")) {
                moveHeaderFrom("game-version", hidden("logo") ? 0 : 26, 17, sw, sh);
            }
            if (hidden("logo") && hidden("brand") && hidden("game-version")) {
                get("header").hidden = true;
            }
        }
        entries.keySet().removeAll(List.of("logo", "brand", "game-version", "player-name"));
    }

    private void moveHeaderFrom(String id, int dx, int dy, int sw, int sh) {
        Entry old = get(id);
        Entry header = get("header");
        header.fx = Math.max(0f, old.fx - dx / (float) sw);
        header.fy = Math.max(0f, old.fy - dy / (float) sh);
    }

    void save() {
        if (file == null) {
            return;
        }
        try {
            List<String> lines = new ArrayList<String>();
            for (Map.Entry<String, Entry> en : entries.entrySet()) {
                Entry e = en.getValue();
                if (e.changed()) {
                    lines.add(en.getKey() + " " + (e.hidden ? 1 : 0) + " " + e.fx + " " + e.fy
                            + " " + e.sx + " " + e.sy + (e.travel ? " travel" : " screen"));
                }
            }
            if (lines.isEmpty()) {
                Files.deleteIfExists(file);
            } else {
                Files.createDirectories(file.getParent());
                Path temporary = Files.createTempFile(file.getParent(), "title-layout-", ".tmp");
                try {
                    Files.write(temporary, lines, StandardCharsets.UTF_8);
                    try {
                        Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    } catch (AtomicMoveNotSupportedException ignored) {
                        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
                    }
                } finally {
                    Files.deleteIfExists(temporary);
                }
            }
        } catch (IOException e) {
            System.out.println("[dart-client] couldn't save the menu layout: " + e.getMessage());
        }
    }

    void reset(String id) {
        entries.remove(id);
        save();
    }

    /** Back to the default layout. */
    void reset() {
        entries.clear();
        save();
    }

    boolean customised() {
        for (Entry e : entries.values()) {
            if (e.changed()) {
                return true;
            }
        }
        return false;
    }
}
