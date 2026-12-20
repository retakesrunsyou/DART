package net.peregrine.client.core.modules;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.Peregrine;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.Theme;
import net.peregrine.client.core.settings.BoolSetting;

/** Items on cooldown (ender pearls, chorus fruit, wind charges, shields...), with time left. */
public final class CooldownsHud extends SampledHud<List<Object[]>> {

    private static final int ROW = 20;

    private final BoolSetting seconds = add(new BoolSetting("seconds", "Show seconds left", true));

    private static final class Timer {
        final long start;
        final float initial;
        float previous;
        long frame;

        Timer(float fraction, long now) {
            start = now;
            initial = previous = fraction;
        }
    }

    private final Map<String, Timer> seen = new HashMap<>();
    private long frame;

    @Override
    protected List<Object[]> sample(Platform p) {
        List<Object[]> list = p.cooldowns();
        if (list.isEmpty() || !seconds.value) seen.clear();
        return list;
    }

    @Override
    protected void onDisable() {
        seen.clear();
    }

    @Override
    public void onDisconnect() {
        seen.clear();
    }

    public CooldownsHud() {
        super("cooldowns", "Cooldowns", "Pearl, chorus and wind charge cooldowns",
                false, 0.5f, 0.62f);
    }

    @Override
    public boolean hasContent(Platform p) {
        return !current(p).isEmpty();
    }

    @Override
    public int width(Draw d, Platform p) {
        return 76;
    }

    @Override
    public int height(Draw d, Platform p) {
        int n = Math.max(1, current(p).size());
        return n * ROW + 4;
    }

    /** Restart when the bar refills, even if its new level is below the original sample. */
    String left(String key, float fraction, long now) {
        Timer timer = seen.get(key);
        if (timer == null || fraction > timer.previous + 0.001f) {
            timer = new Timer(fraction, now);
            seen.put(key, timer);
        }
        timer.previous = fraction;
        timer.frame = frame;
        float gone = timer.initial - fraction;
        long elapsed = now - timer.start;
        if (gone < 0.02f || elapsed < 80_000_000L) return "";
        return HudText.fixed(elapsed * 1e-9 * fraction / gone, 1) + "s";
    }

    @Override
    public void render(Draw d, Platform p, int x, int y) {
        List<Object[]> list = current(p);
        int w = width(d, p);
        panel(d, x, y, w, height(d, p));
        int a = Peregrine.get().accent();
        int ry = y + 2;
        long now = System.nanoTime();
        frame++;
        for (Object[] c : list) {
            float frac = Math.max(0f, Math.min(1f, (Float) c[1]));
            d.item(c[0], x + 3, ry + 2);
            int bx = x + 24, bw = w - 30;
            d.roundRect(bx, ry + 12, bw, 3, 0x40FFFFFF);
            d.roundRect(bx, ry + 12, Math.max(2, Math.round(bw * frac)), 3, a);
            if (seconds.value) {
                String t = left(String.valueOf(c[2]), frac, now);
                if (!t.isEmpty()) {
                    d.text(t, bx, ry + 2, Theme.TEXT, true);
                }
            }
            ry += ROW;
        }
        if (seen.size() > list.size()) seen.values().removeIf(timer -> timer.frame != frame);
    }
}
