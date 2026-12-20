package net.peregrine.client.core.modules;

import net.peregrine.client.core.Platform;

public final class DayHud extends LineHud {

    public DayHud() {
        super("day", "World clock", "In-game day and time", "Day", 1f, 0.07f);
    }

    private long day, minute;
    private String text;

    private static long minuteOfDay(long ticks) {
        return ((Math.floorMod(ticks, 24000L) + 6000) % 24000) * 60 / 1000;
    }

    /** Minecraft ticks (0 = 6:00) to a 24-hour clock. */
    static String time(long ticks) {
        long m = minuteOfDay(ticks);
        return HudText.two(m / 60) + ":" + HudText.two(m % 60);
    }

    @Override
    String value(Platform p) {
        long ticks = p.worldTime(), today = p.worldDay(), now = minuteOfDay(ticks);
        if (text == null || today != day || minute != now) {
            day = today;
            minute = now;
            text = day + "   " + time(ticks);
        }
        return text;
    }
}
