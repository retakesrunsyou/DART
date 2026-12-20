package net.peregrine.client.core.modules;

import net.peregrine.client.core.Platform;
import net.peregrine.client.core.Theme;

/** Name, health and distance of whatever is under your crosshair. */
public final class TargetHud extends LineHud {

    private int color;

    public TargetHud() {
        super("target", "Target info", "Info on what you're aiming at",
                "Target", 0.5f, 0.62f);
    }

    @Override
    String value(Platform p) {
        String name = p.targetName();
        if (name.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder(name);
        float hp = p.targetHealth();
        double distance = p.targetDistance();
        color = 0;
        if (hp >= 0) {
            float f = hp / Math.max(1f, p.targetMaxHealth());
            color = f > 0.6f ? Theme.GOOD : f > 0.3f ? Theme.OK : Theme.BAD;
            sb.append("  ").append(HudText.fixed(hp, 1)).append(" hp");
        }
        if (distance >= 0) sb.append("  ").append(HudText.fixed(distance, 1)).append("m");
        return sb.toString();
    }

    @Override
    int labelColor(Platform p) {
        return color;
    }
}
