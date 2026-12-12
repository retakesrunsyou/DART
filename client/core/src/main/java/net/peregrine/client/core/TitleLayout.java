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
 * Where the player has put the main menu's buttons: each one can be hidden, or moved to a
 * spot of the player's choosing (kept as a fraction of the screen, so it survives a window
 * resize). Saved as title-layout.txt beside the client's config, one line per button:
 * {@code id hidden fx fy}, with fx = -1 for "not moved".
 */
final class TitleLayout {

    static final class Entry {
        boolean hidden;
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
                    Entry e = get(t[0]);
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
                if (e.hidden || e.moved()) {
                    lines.add(en.getKey() + " " + (e.hidden ? 1 : 0) + " " + e.fx + " " + e.fy);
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

    /** Back to the default layout. */
    void reset() {
        entries.clear();
        save();
    }

    boolean customised() {
        for (Entry e : entries.values()) {
            if (e.hidden || e.moved()) {
                return true;
            }
        }
        return false;
    }
}
