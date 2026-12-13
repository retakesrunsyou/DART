package net.peregrine.client.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The title's drawing, hit testing and editor use the same GUI-pixel rectangles. */
final class TitleGrid {
    static final class Slot {
        final String id;
        final int[] box = new int[4];
        final boolean uniform;
        int baseW, baseH;

        Slot(String id, boolean uniform) {
            this.id = id;
            this.uniform = uniform;
        }

        boolean contains(int x, int y) {
            return box[2] > 0 && x >= box[0] && y >= box[1] && x < box[0] + box[2] && y < box[1] + box[3];
        }

        float textScale() {
            return Math.min(box[2] / (float) baseW, box[3] / (float) baseH);
        }

        void resize(TitleLayout.Entry entry, int width, int height, int oldWidth, int oldHeight) {
            float sx = width / (float) baseW;
            float sy = height / (float) baseH;
            if (uniform) {
                float scale = Math.abs(width - oldWidth) >= Math.abs(height - oldHeight) ? sx : sy;
                sx = sy = scale;
            }
            entry.size(sx, sy);
        }
    }

    private final Map<String, Slot> slots = new LinkedHashMap<>();
    private final TitleLayout layout;
    private final Slot header = add("header", true), recent = add("recent", false);
    private final Slot[][] rows = {
        {header}, {recent}, {add("singleplayer", false)}, {add("multiplayer", false)},
        {add("menu", false), add("locker", false)},
        {add("settings", false), add("quit", false)},
        {add("news", false), add("realms", false), add("language", false),
                add("accessibility", false), add("edit", false)}
    };
    private final Slot player = add("player", true), version = add("client-version", true),
            credits = add("credits", true), update = add("update", true), greeting = add("greeting", true);
    private final Slot[] footer = {version, credits};
    final List<String> ids = List.copyOf(slots.keySet());
    private final int[] heights = new int[rows.length];
    private int width, height, gap;
    private int startX, startY;
    private float remaining;

    TitleGrid(TitleLayout layout) {
        this.layout = layout;
    }

    boolean resized(int sw, int sh) {
        return width != 0 && (width != sw || height != sh);
    }

    private Slot add(String id, boolean uniform) {
        Slot slot = new Slot(id, uniform);
        slots.put(id, slot);
        return slot;
    }

    Slot get(String id) { return slots.get(id); }

    private void measure(Slot slot, int w, int h, boolean visible) {
        slot.baseW = w;
        slot.baseH = h;
        TitleLayout.Entry entry = layout.get(slot.id);
        if (entry.hidden || !visible) {
            slot.box[2] = slot.box[3] = 0;
            return;
        }
        float sx = entry.sx, sy = slot.uniform ? sx : entry.sy;
        if (slot.uniform) {
            sx = sy = Math.min(sx, Math.min((width - 4f) / w, (height - 4f) / h));
        }
        slot.box[2] = Math.min(width - 4, Math.max(1, Math.round(w * sx)));
        slot.box[3] = Math.min(height - 4, Math.max(slot.uniform ? 1 : 14, Math.round(h * sy)));
    }

    // A moved piece has its own anchor. Keep its original space, so the rest
    // of the stack stays still when a player starts dragging a button.
    private int space(Slot slot, int axis) {
        if (slot.box[2] == 0) return 0;
        return layout.moved(slot.id) ? (axis == 2 ? slot.baseW : slot.baseH) : slot.box[axis];
    }

    private int rowWidth(Slot[] row) {
        int used = 0;
        for (Slot slot : row) {
            int w = space(slot, 2);
            if (w > 0) used += w + (used == 0 ? 0 : gap);
        }
        return used;
    }

    private int rowHeight(Slot[] row) {
        int h = 0;
        for (Slot slot : row) h = Math.max(h, space(slot, 3));
        return h;
    }

    private void position(Slot slot, int x, int y) {
        int[] box = slot.box;
        int rw = width - box[2], rh = height - box[3];
        TitleLayout.Entry entry = layout.get(slot.id);
        if (entry.moved()) {
            x = Math.round(entry.fx * (entry.travel ? rw : width));
            y = Math.round(entry.fy * (entry.travel ? rh : height));
        }
        box[0] = clamp(x + Math.round(startX * remaining), 0, rw);
        box[1] = clamp(y + Math.round(startY * remaining), 0, rh);
    }

    private void row(Slot[] row, int top, int h) {
        int used = rowWidth(row);
        float fit = Math.min(1f, (width - 8f) / Math.max(1, used));
        int x = (width - Math.round(used * fit)) / 2;
        for (Slot slot : row) {
            if (slot.box[2] == 0) continue;
            int w = Math.max(1, Math.round(space(slot, 2) * fit));
            if (!layout.moved(slot.id)) {
                if (slot.uniform) {
                    float scale = Math.min(w / (float) slot.box[2], h / (float) slot.box[3]);
                    slot.box[2] = Math.max(1, Math.round(slot.box[2] * scale));
                    slot.box[3] = Math.max(1, Math.round(slot.box[3] * scale));
                } else {
                    slot.box[2] = w;
                    slot.box[3] = Math.min(h, slot.box[3]);
                }
            }
            int left = row.length == 1 ? (width - slot.box[2]) / 2 : x + (w - slot.box[2]) / 2;
            position(slot, left, top + (h - slot.box[3]) / 2);
            x += w + Math.round(gap * fit);
        }
    }

    void arrange(int sw, int sh, int logoW, int logoH, int versionW, int creditsW, int updateW, int greetingW,
                 boolean showPlayer, boolean showRecent, boolean animate, float dt) {
        sw = Math.max(16, sw);
        sh = Math.max(16, sh);
        if (resized(sw, sh) && animate) {
            // Keep the travel short even on a switch between very different monitors.
            startX = clamp((width - sw) / 2 + Math.round(startX * remaining), -28, 28);
            startY = clamp((height - sh) / 2 + Math.round(startY * remaining), -20, 20);
            remaining = 1f;
        } else if (!animate) remaining = 0f;
        else if (remaining > 0) remaining = MenuStyle.follow(remaining, 0, 19, dt);
        width = sw;
        height = sh;
        // Leave room for a wrapped footer and an update line without nudging the main stack.
        boolean compact = sh < 230 || (showRecent && sh < 278 + (updateW > 0 ? 16 : 0));
        gap = compact ? 3 : 4;
        int w = Math.max(96, Math.min(196, sw - (showPlayer && sw >= 296 ? 146 : 18)));
        int h = compact ? 19 : 22;
        int half = (w - gap) / 2;
        int icon = compact ? 18 : 20;
        int shortW = (w - 4 * gap - 3 * icon) / 2;
        measure(header, logoW, logoH, true);
        measure(recent, w, compact ? 28 : 34, showRecent);
        for (int i = 2; i <= 5; i++) {
            measure(rows[i][0], i < 4 ? w : half, h, true);
            if (i >= 4) measure(rows[i][1], w - gap - half, h, true);
        }
        for (int i = 0; i < 5; i++) {
            measure(rows[6][i], i == 0 ? shortW : i == 4 ? w - 4 * gap - 3 * icon - shortW : icon, icon, true);
        }
        measure(version, versionW, 11, true);
        measure(credits, creditsW, 11, true);
        measure(update, Math.max(1, updateW), 11, updateW > 0);
        gap = 12;
        boolean wrap = rowWidth(footer) > sw - 12;
        int footerH = wrap ? space(version, 3) + space(credits, 3) : rowHeight(footer);
        int bottom = sh - 5 - footerH;
        if (wrap) {
            position(version, (sw - version.box[2]) / 2, bottom);
            position(credits, (sw - credits.box[2]) / 2, bottom + space(version, 3));
        } else row(footer, bottom, footerH);
        gap = compact ? 3 : 4;
        bottom -= space(update, 3);
        position(update, (sw - update.box[2]) / 2, bottom);

        int total = 0, spaces = 0, widest = 0;
        for (int i = 0; i < rows.length; i++) {
            heights[i] = rowHeight(rows[i]);
            if (heights[i] == 0) continue;
            total += heights[i];
            widest = Math.max(widest, rowWidth(rows[i]));
            spaces += spacing(i);
        }
        int top = 5;
        int available = Math.max(1, bottom - top - 5);
        float fit = Math.min(1f, available / (float) Math.max(1, total + spaces));
        int y = clamp((sh - Math.round((total + spaces) * fit)) / 2, top,
                bottom - 5 - Math.round((total + spaces) * fit));
        // Keep the seasonal greeting out of the controls on short screens.
        measure(greeting, Math.max(1, greetingW), 14, greetingW > 0);
        if (!layout.moved(greeting.id) && y < 10 + greeting.box[3]) {
            if (y < 24) {
                greeting.box[2] = greeting.box[3] = 0;
            } else {
                greeting.box[3] = y - 10;
                greeting.box[2] = Math.round(greetingW * (y - 10) / 14f);
            }
        }
        position(greeting, (sw - greeting.box[2]) / 2, 5);
        int before = 0;
        for (int i = 0; i < rows.length; i++) {
            if (heights[i] == 0) continue;
            int r = y + Math.round(before * fit);
            before += heights[i];
            row(rows[i], r, Math.max(1, y + Math.round(before * fit) - r));
            before += spacing(i);
        }

        int right = (sw + widest) / 2;
        int room = Math.max(1, sw - right - 12);
        int pw = Math.min(96, Math.max(54, room));
        measure(player, pw, Math.max(48, Math.min(158, Math.min(sh - 40, pw * 2))), showPlayer && sw >= 296 && sh >= 100);
        int px = right + Math.min(36, Math.max(6, (sw - right - player.box[2]) / 2));
        position(player, px, Math.min((sh - player.box[3]) / 2, bottom - player.box[3] - 3));
    }

    private int spacing(int index) {
        if (index == 0) return gap * 3;
        if (index == 5) return gap * 2;
        return index == 6 ? 0 : gap;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(Math.max(min, max), value));
    }
}
