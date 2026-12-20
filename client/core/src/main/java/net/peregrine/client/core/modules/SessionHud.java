package net.peregrine.client.core.modules;

import net.peregrine.client.core.Platform;

/** How long you've been in this world or server. */
public final class SessionHud extends LineHud {

    private final net.peregrine.client.core.settings.BoolSetting seconds = add(new net.peregrine.client.core.settings.BoolSetting("seconds", "Show seconds", true));
    private long started;
    private long shown = -1;
    private boolean precise;
    private String text;

    public SessionHud() {
        super("session", "Session time", "Time played this session", "Session", 1f, 0.36f);
    }

    @Override
    public void tick(Platform p) {
        if (started == 0) started = System.nanoTime();
    }

    @Override
    protected void onDisable() {
        super.onDisable();
        started = 0;
        shown = -1;
    }

    @Override
    String value(Platform p) {
        long s = started == 0 ? 0 : (System.nanoTime() - started) / 1_000_000_000L;
        long slot = seconds.value ? s : s / 60;
        if (slot != shown || precise != seconds.value) {
            shown = slot;
            precise = seconds.value;
            text = precise ? HudText.duration(s) : s >= 3600
                    ? s / 3600 + "h " + HudText.two(s / 60 % 60) + "m" : s / 60 + " min";
        }
        return text;
    }
}
