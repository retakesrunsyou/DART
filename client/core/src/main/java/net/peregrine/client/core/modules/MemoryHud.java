package net.peregrine.client.core.modules;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.HudModule;
import net.peregrine.client.core.Platform;

/** Java memory in use: if it keeps hitting the max, give the instance more. */
public final class MemoryHud extends HudModule {

    private final net.peregrine.client.core.settings.ChoiceSetting mode = add(new net.peregrine.client.core.settings.ChoiceSetting(
            "mode", "Show", 0, "Used / max and percent", "Percent only", "Used only"));

    public MemoryHud() {
        super("memory", "Memory", "Memory usage", false, 0f, 0.525f);
    }

    private long sampledAt;
    private int format = -1, percent;
    private String text;

    private String value() {
        long now = System.nanoTime();
        if (format != mode.index || now - sampledAt >= 250_000_000L) {
            Runtime rt = Runtime.getRuntime();
            long used = rt.totalMemory() - rt.freeMemory();
            long max = rt.maxMemory();
            percent = (int) (used * 100 / Math.max(1, max));
            format = mode.index;
            sampledAt = now;
            text = switch (format) {
                case 1 -> percent + "%";
                case 2 -> (used >> 20) + " MB";
                default -> (used >> 20) + " / " + (max >> 20) + " MB (" + percent + "%)";
            };
        }
        return text;
    }

    @Override
    public int width(Draw d, Platform p) {
        return d.width("Memory ") + d.width(value()) + 8;
    }

    @Override
    public int height(Draw d, Platform p) {
        return d.lineHeight() + 6;
    }

    @Override
    public boolean hasValueColors() {
        return true;
    }

    @Override
    public void render(Draw d, Platform p, int x, int y) {
        panel(d, x, y, width(d, p), height(d, p));
        if (!valueColors) {
            labelled(d, x + 4, y + 4, "Memory", value());
            return;
        }
        int pc = percent;
        int c = pc < 60 ? net.peregrine.client.core.Theme.GOOD : pc < 85 ? net.peregrine.client.core.Theme.OK
                : net.peregrine.client.core.Theme.BAD;
        d.text("Memory", x + 4, y + 4, net.peregrine.client.core.Peregrine.get().accent(), true);
        d.text(value(), x + 4 + d.width("Memory "), y + 4, c, true);
    }
}
