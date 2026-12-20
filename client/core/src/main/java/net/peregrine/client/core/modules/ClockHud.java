package net.peregrine.client.core.modules;

import java.text.SimpleDateFormat;
import java.util.Date;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.HudModule;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.Theme;

public final class ClockHud extends HudModule {

    private final SimpleDateFormat format12 = new SimpleDateFormat("h:mm a");
    private final SimpleDateFormat format24 = new SimpleDateFormat("HH:mm");
    private final SimpleDateFormat seconds12 = new SimpleDateFormat("h:mm:ss a");
    private final SimpleDateFormat seconds24 = new SimpleDateFormat("HH:mm:ss");
    private final net.peregrine.client.core.settings.BoolSetting h24 = add(
            new net.peregrine.client.core.settings.BoolSetting("24h", "24-hour clock", false));
    private final net.peregrine.client.core.settings.BoolSetting seconds = add(
            new net.peregrine.client.core.settings.BoolSetting("seconds", "Show seconds", false));

    private final net.peregrine.client.core.settings.BoolSetting date = add(
            new net.peregrine.client.core.settings.BoolSetting("date", "Show the date", false));
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("EEE d MMM  ");

    public ClockHud() {
        super("clock", "Clock", "Real time", false, 1f, 0f);
    }

    private SimpleDateFormat lastFormat;
    private boolean showDate;
    private long interval;
    private String cached;

    private String value() {
        SimpleDateFormat format = seconds.value ? (h24.value ? seconds24 : seconds12) : (h24.value ? format24 : format12);
        long now = System.currentTimeMillis();
        long slot = now / (seconds.value ? 1_000 : 60_000);
        if (format != lastFormat || showDate != date.value || interval != slot) {
            Date instant = new Date(now);
            lastFormat = format;
            showDate = date.value;
            interval = slot;
            cached = (showDate ? dateFormat.format(instant) : "") + format.format(instant);
        }
        return cached;
    }

    @Override
    public int width(Draw d, Platform p) {
        return d.width(value()) + 8;
    }

    @Override
    public int height(Draw d, Platform p) {
        return d.lineHeight() + 6;
    }

    @Override
    public void render(Draw d, Platform p, int x, int y) {
        panel(d, x, y, width(d, p), height(d, p));
        d.text(value(), x + 4, y + 4, Theme.TEXT, true);
    }
}
