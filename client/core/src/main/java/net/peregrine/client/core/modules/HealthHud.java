package net.peregrine.client.core.modules;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.HudModule;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.Theme;

/** Exact health as a number, colored green to red as it drops. */
public final class HealthHud extends HudModule {

    public HealthHud() {
        super("health", "Health", "Exact health", false, 1f, 0.30f);
    }

    private float hp, max;
    private String value;

    private String value(Platform p) {
        float current = p.health(), limit = p.maxHealth();
        if (value == null || hp != current || max != limit) {
            hp = current;
            max = limit;
            String hearts = max % 2 == 0 ? Integer.toString((int) (max / 2)) : HudText.fixed(max / 2, 1);
            value = HudText.fixed(Math.max(0, hp) / 2f, 1) + " / " + hearts;
        }
        return value;
    }

    @Override
    public int width(Draw d, Platform p) {
        return d.width("Health ") + d.width(value(p)) + 8;
    }

    @Override
    public int height(Draw d, Platform p) {
        return d.lineHeight() + 6;
    }

    @Override
    public boolean hasContent(Platform p) {
        return p.health() >= 0;
    }

    @Override
    public void render(Draw d, Platform p, int x, int y) {
        if (!hasContent(p)) {
            return;
        }
        panel(d, x, y, width(d, p), height(d, p));
        float f = hp / Math.max(1f, max);
        int color = f > 0.6f ? Theme.GOOD : f > 0.3f ? Theme.OK : Theme.BAD;
        d.text("Health", x + 4, y + 4, color, true);
        d.text(value, x + 4 + d.width("Health "), y + 4, Theme.TEXT, true);
    }
}
