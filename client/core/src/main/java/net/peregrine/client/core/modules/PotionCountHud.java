package net.peregrine.client.core.modules;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.Platform;

public final class PotionCountHud extends SampledHud<String> {

    public PotionCountHud() {
        super("potion_count", "Potion counter", "Potions left", false, 1f, 0.92f);
    }

    private int count;
    private String text;

    @Override
    protected String sample(Platform p) {
        int n = p.potionCount();
        if (text == null || count != n) {
            count = n;
            text = Integer.toString(n);
        }
        return text;
    }

    @Override
    public int width(Draw d, Platform p) {
        return d.width("Potions ") + d.width(current(p)) + 8;
    }

    @Override
    public int height(Draw d, Platform p) {
        return d.lineHeight() + 6;
    }

    @Override
    public void render(Draw d, Platform p, int x, int y) {
        panel(d, x, y, width(d, p), height(d, p));
        labelled(d, x + 4, y + 4, "Potions", current(p));
    }
}
