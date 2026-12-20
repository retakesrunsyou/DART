package net.peregrine.client.core.modules;

import net.peregrine.client.core.Platform;
import net.peregrine.client.core.settings.ActionSetting;

/** A stopwatch, started and stopped from its settings page. */
public final class StopwatchHud extends LineHud {

    private long started;   // when it was last started, or 0 while stopped
    private long elapsed;   // time banked from earlier runs

    public StopwatchHud() {
        super("stopwatch", "Stopwatch", "Start, pause and reset a timer", "Timer", 1f, 0.54f);
        add(new ActionSetting("start", "Stopwatch", () -> started != 0 ? "Stop" : "Start", () -> {
            if (started != 0) {
                elapsed += System.nanoTime() - started;
                started = 0;
            } else {
                started = System.nanoTime();
            }
        }));
        add(new ActionSetting("reset", "Back to zero", () -> "Reset", () -> {
            elapsed = 0;
            started = started != 0 ? System.nanoTime() : 0;
        }));
    }

    long millis() {
        return (elapsed + (started != 0 ? System.nanoTime() - started : 0)) / 1_000_000L;
    }

    @Override
    String value(Platform p) {
        long ms = millis();
        long s = ms / 1000;
        return s >= 3600 ? HudText.duration(s) : HudText.duration(s) + "." + ms / 100 % 10;
    }
}
