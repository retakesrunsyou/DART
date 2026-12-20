package net.peregrine.client.core.modules;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.Theme;
import net.peregrine.client.core.settings.BoolSetting;
import net.peregrine.client.core.settings.TextSetting;

/** Counts the items you pick (elytras, pearls, golden apples...) with their icons. */
public final class ItemTrackerHud extends SampledHud<List<ItemTrackerHud.Entry>> {

    private final TextSetting items = add(new TextSetting("items", "Items (comma separated)",
            "ender_pearl, golden_apple, experience_bottle", 160, "ender_pearl, elytra"));
    private final BoolSetting hideZero = add(new BoolSetting("hide_zero", "Hide items you have none of", false));
    private final BoolSetting vertical = add(new BoolSetting("vertical", "Stack them up and down", true));

    record Entry(Object icon, String count) {}

    private String cachedText;
    private String[] ids = new String[0];

    public ItemTrackerHud() {
        super("item_tracker", "Item counter", "Counts chosen items",
                false, 1f, 0.42f);
    }

    private String[] ids() {
        if (!items.value.equals(cachedText)) {
            cachedText = items.value;
            Set<String> out = new LinkedHashSet<>();
            for (String part : items.value.split("[,;\\s]+")) {
                String id = part.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
                if (!id.isEmpty()) {
                    out.add(id.contains(":") ? id : "minecraft:" + id);
                }
            }
            ids = out.toArray(new String[0]);
        }
        return ids;
    }

    @Override
    protected List<Entry> sample(Platform p) {
        List<Entry> out = new ArrayList<>(ids().length);
        for (String id : ids()) {
            Object icon = p.icon(id);
            if (icon == null) continue;
            int count = p.countItem(id);
            if (!hideZero.value || count > 0) out.add(new Entry(icon, String.valueOf(count)));
        }
        return out;
    }

    @Override
    public boolean hasContent(Platform p) {
        return !current(p).isEmpty();
    }

    private int cellW(Draw d, Platform p) {
        int w = d.width("999");
        for (Entry entry : current(p)) w = Math.max(w, d.width(entry.count));
        return 18 + w + 4;
    }

    @Override
    public int width(Draw d, Platform p) {
        int n = Math.max(1, current(p).size());
        return vertical.value ? cellW(d, p) + 4 : n * cellW(d, p) + 4;
    }

    @Override
    public int height(Draw d, Platform p) {
        int n = Math.max(1, current(p).size());
        return vertical.value ? n * 18 + 4 : 22;
    }

    @Override
    public void render(Draw d, Platform p, int x, int y) {
        panel(d, x, y, width(d, p), height(d, p));
        int cx = x + 2, cy = y + 2;
        int step = vertical.value ? 0 : cellW(d, p);
        for (Entry entry : current(p)) {
            d.item(entry.icon, cx + 1, cy + 1);
            d.text(entry.count, cx + 19, cy + 5, entry.count.equals("0") ? Theme.FAINT : Theme.TEXT, true);
            if (vertical.value) {
                cy += 18;
            } else {
                cx += step;
            }
        }
    }
}
