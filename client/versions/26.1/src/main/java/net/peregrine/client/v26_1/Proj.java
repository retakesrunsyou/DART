package net.peregrine.client.v26_1;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.peregrine.client.core.Hooks;
import net.peregrine.client.core.fx.CameraProjection;

/** Projects world positions using the current camera and the angle drawn this frame. */
public final class Proj {
    public static volatile float fov = 70f;
    private static final CameraProjection VIEW = new CameraProjection();

    private Proj() {
    }

    static CameraProjection view(Minecraft mc, Camera camera) {
        var rotation = camera.rotation();
        var window = mc.getWindow();
        float aspect = (float) window.getWidth() / Math.max(1, window.getHeight());
        VIEW.update(rotation.x(), rotation.y(), rotation.z(), rotation.w(), camera.getFov(), aspect, Hooks.stretch);
        return VIEW;
    }

    public static float[] project(double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        Camera cam = mc.gameRenderer.getMainCamera();
        if (cam == null) return null;
        Vec3 c = cam.position();
        var window = mc.getWindow();
        return view(mc, cam).project((float) (x - c.x), (float) (y - c.y), (float) (z - c.z),
                window.getGuiScaledWidth(), window.getGuiScaledHeight());
    }
}
