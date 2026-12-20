package net.peregrine.client.core.modules;

import net.peregrine.client.core.Platform;

public final class SpeedHud extends LineHud {

    private double lastX = Double.NaN;
    private double lastZ;
    private String text;
    private long lastTenth;
    private int lastUnit;
    private double speed;  // blocks per second, smoothed
    private final net.peregrine.client.core.settings.ChoiceSetting unit = add(
            new net.peregrine.client.core.settings.ChoiceSetting("unit", "Unit", 0, "Blocks a second", "km/h"));

    public SpeedHud() {
        super("speed", "Speed", "Speed in blocks per second", "Speed", 0f, 0.385f);
    }

    @Override
    public void tick(Platform p) {
        double x = p.x();
        double z = p.z();
        if (!Double.isNaN(lastX)) {
            double now = Math.sqrt((x - lastX) * (x - lastX) + (z - lastZ) * (z - lastZ)) * 20;
            speed = now > 200 ? 0 : speed * 0.7 + now * 0.3;
        }
        lastX = x;
        lastZ = z;
    }

    @Override
    protected void onDisable() {
        super.onDisable();
        lastX = Double.NaN;
        speed = 0;
    }

    @Override
    String value(Platform p) {
        double value = unit.index == 1 ? speed * 3.6 : speed;
        long tenth = Math.round(value * 10);
        if (text == null || lastUnit != unit.index || lastTenth != tenth) {
            lastUnit = unit.index;
            lastTenth = tenth;
            text = HudText.fixed(value, 1) + (unit.index == 1 ? " km/h" : " b/s");
        }
        return text;
    }
}
