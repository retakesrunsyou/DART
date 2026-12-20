package net.peregrine.client.core.modules;

import net.peregrine.client.core.Module;
import net.peregrine.client.core.settings.SliderSetting;

/** Overrides the world camera's base angle without writing to Minecraft's options. */
public final class CustomFov extends Module {
    private final SliderSetting degrees = add(new SliderSetting("fov", "FOV", 30, 160, 1, 110, "%.0f°"));

    public CustomFov() {
        super("custom_fov", "Custom FOV", "Set your field of view from 30° to 160°", Category.VISUALS, false);
    }

    public int base(int vanilla) {
        return enabled() ? Math.round(degrees.value) : vanilla;
    }

    public double finish(double worldAngle, double zoom) {
        // Flight, sprint and speed can push a wide angle past the projection singularity at 180°.
        double angle = enabled() ? Math.min(170.0, worldAngle) : worldAngle;
        return zoom == 1.0 ? angle : angle / zoom;
    }
}
