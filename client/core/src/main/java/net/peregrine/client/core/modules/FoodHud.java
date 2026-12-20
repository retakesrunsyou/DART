package net.peregrine.client.core.modules;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.HudModule;
import net.peregrine.client.core.Platform;

/** Hunger plus the hidden saturation value Minecraft doesn't show. */
public final class FoodHud extends HudModule {

    public FoodHud() {
        super("food", "Food", "Hunger and saturation", false, 0f, 0.595f);
    }

    private int food, tenth;
    private String text;

    private String value(Platform p) {
        int level = p.food();
        float saturation = p.saturation();
        int rounded = Math.round(saturation * 10);
        if (text == null || food != level || tenth != rounded) {
            food = level;
            tenth = rounded;
            text = level + "   Saturation " + HudText.fixed(saturation, 1);
        }
        return text;
    }

    @Override
    public int width(Draw d, Platform p) {
        return d.width("Food ") + d.width(value(p)) + 8;
    }

    @Override
    public int height(Draw d, Platform p) {
        return d.lineHeight() + 6;
    }

    @Override
    public void render(Draw d, Platform p, int x, int y) {
        panel(d, x, y, width(d, p), height(d, p));
        labelled(d, x + 4, y + 4, "Food", value(p));
    }
}
