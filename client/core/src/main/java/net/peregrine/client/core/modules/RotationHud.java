package net.peregrine.client.core.modules;

import net.peregrine.client.core.Platform;

/** Exact yaw and pitch, for lining up builds and bridges. */
public final class RotationHud extends LineHud {

    public RotationHud() {
        super("rotation", "Rotation", "Yaw and pitch", "Yaw/Pitch", 0f, 0.92f);
    }

    private float lastYaw, lastPitch;
    private String text;

    @Override
    String value(Platform p) {
        float yaw = p.yaw() % 360f;
        if (yaw > 180f) {
            yaw -= 360f;
        } else if (yaw < -180f) {
            yaw += 360f;
        }
        float pitch = p.pitch();
        if (text == null || yaw != lastYaw || pitch != lastPitch) {
            lastYaw = yaw;
            lastPitch = pitch;
            text = HudText.fixed(yaw, 1) + " / " + HudText.fixed(pitch, 1);
        }
        return text;
    }
}
