package net.peregrine.client.core.fx;

import java.util.UUID;
import java.util.Random;
import net.peregrine.client.core.modules.CustomFov;
import net.peregrine.client.core.settings.SliderSetting;

/** Can also run with each packaged client JAR as the only production classpath entry. */
public final class CameraProjectionTest {
    private static final CameraProjection view = new CameraProjection();

    private static void close(double actual, double expected) {
        assert Math.abs(actual - expected) < 0.002 : actual + " vs " + expected;
    }

    private static void angles() {
        CustomFov fov = new CustomFov();
        SliderSetting slider = (SliderSetting) fov.settings().getFirst();
        assert !fov.enabled() && fov.id.equals("custom_fov") && fov.name.equals("Custom FOV");
        assert fov.base(74) == 74 && fov.finish(182, 1) == 182;
        fov.setEnabled(true);
        assert fov.base(74) == 110 && slider.text().contains("110");
        for (int degrees = 30; degrees <= 160; degrees++) {
            slider.load(Integer.toString(degrees));
            assert fov.base(74) == degrees && (float) slider.save() == degrees;
            assert fov.finish(degrees, 4) == degrees / 4.0;
            assert fov.finish(degrees * 1.3, 1) == Math.min(170, degrees * 1.3);
            for (float aspect : new float[] {0.75f, 4f / 3, 16f / 9, 21f / 9}) {
                for (float stretch : new float[] {0.8f, 1, 1.25f}) {
                    view.update(0, 0, 0, 1, fov.base(74), aspect, stretch);
                    float edge = (float) (10 * Math.tan(Math.toRadians(degrees / 2.0)));
                    float x = edge * aspect / stretch;
                    float[] marker = view.project(x, edge, -10, 1920, 1080);
                    close(marker[0], 1920);
                    close(marker[1], 0);
                    close(marker[2], Math.sqrt(x * x + edge * edge + 100));
                    assert view.visible(x, edge, -10, 0);
                    assert !view.visible(0, 0, 10, 1);
                    assert view.project(0, 0, 10, 800, 600) == null;
                }
            }
        }
        slider.load("999");
        slider.load("NaN");
        assert fov.base(80) == 160;
        slider.load("-1");
        assert fov.base(80) == 30;
        slider.reset();
        assert fov.base(80) == 110;
        fov.setEnabled(false);
        assert fov.base(84) == 84;
    }

    private static void rotations() {
        var random = new Random(1946);
        for (int i = 0; i < 10000; i++) {
            double yaw = random.nextDouble() * Math.PI * 2;
            double pitch = (random.nextDouble() - 0.5) * Math.PI;
            double cy = Math.cos(yaw / 2), sy = Math.sin(yaw / 2);
            double cp = Math.cos(pitch / 2), sp = Math.sin(pitch / 2);
            view.update((float) (cy * sp), (float) (sy * cp), (float) (-sy * sp),
                    (float) (cy * cp), 80, 1, 1);
            float x = (float) (-Math.sin(yaw) * Math.cos(pitch));
            float y = (float) Math.sin(pitch);
            float z = (float) (-Math.cos(yaw) * Math.cos(pitch));
            float[] p = view.project(x, y, z, 1280, 720);
            close(p[0], 640);
            close(p[1], 360);
            assert view.visible(x, y, z, 0);
            assert !view.visible(-x, -y, -z, 0);
        }
        view.update(0, 0, 0, 0, 60, 1, 1);
        assert view.visible(0, 0, 20, 0);
        assert view.project(0, 0, -1, 1, 1) == null;
    }

    private static void geometry() {
        view.update(0, 0, 0, 1, 65, 1, 1);
        Fx.FRAME.projection = view;
        Fx.OUT.clear();
        Fx.sprite(Fx.GLOW, 0, 0, 5, 1, 0, -1);
        Fx.flat(Fx.GLOW, 0, 0, 5, 1, 0, -1);
        Fx.tipped(Fx.GLOW, 0, 0, 5, 1, 0, 1, -1);
        Fx.groundRing(0, 0, 5, 1, 0.3f, 0.5f, -1, 1);
        Fx.band(Fx.GLOW, 0, -1, 1, 5, 1, 32, 0, -1, -1);
        assert Fx.OUT.verts == 0;
        Fx.streak(Fx.SPARK, 0, 0, -5, 0, 0, 0, 1, 2, -1);
        assert Fx.OUT.verts == 4;
        for (int i = 0; i < 32; i++) assert Float.isFinite(Fx.OUT.v[i]);
        for (int segments : new int[] {3, 8, 24, 48, 127}) {
            Fx.OUT.clear();
            Fx.band(Fx.GLOW, 1, -1, 1, -5, 1, segments, 0.5f, -1, -1);
            assert Fx.OUT.verts == 8 * segments;
            for (int i = 0; i < segments; i++) {
                double t = 0.5 + 2 * Math.PI * i / segments;
                close(Fx.OUT.v[i * 64], 1 + Math.cos(t));
                close(Fx.OUT.v[i * 64 + 2], -5 + Math.sin(t));
            }
            assert Fx.OUT.v[0] == Fx.OUT.v[(segments - 1) * 64 + 8];
        }

        // Looking away must never freeze simulation, reserve geometry or extend particle life.
        Particles particles = new Particles();
        Fx.OUT.clear();
        Fx.FRAME.dt = 0.1f;
        particles.add(Fx.GLOW, 0, 0, 5, 1, 0, 0, 0.25f, 0.5f, -1, Particles.FLOAT);
        particles.step(Fx.FRAME);
        assert Fx.OUT.verts == 0 && particles.x[0] > 0;
        view.update(0, 1, 0, 0, 65, 1, 1);
        particles.step(Fx.FRAME);
        assert Fx.OUT.verts == 4;
        particles.step(Fx.FRAME);
        assert particles.count == 0;
        Fx.disconnect();
    }

    private static void sharedEffects() {
        var id = UUID.fromString("f0c5b7d3-08a2-49f4-9631-8f5e1ecced85");
        String key = id.toString().replace("-", "");
        SharedFx.update(key, "h0ff1010");
        var frame = new Fx.Frame();
        for (int i = 0; i < 100; i++) assert frame.addPlayer(new UUID(0, i)) == -1;
        assert frame.addPlayer(id) == 0;
        assert frame.oCode[0].equals("h0ff1010");
        SharedFx.update(key, null);
        assert frame.addPlayer(id) == -1;
    }

    public static void main(String[] args) {
        if (!CameraProjectionTest.class.desiredAssertionStatus()) throw new IllegalStateException("Use -ea");
        angles();
        rotations();
        geometry();
        sharedEffects();
        for (int alpha = 0; alpha <= 255; alpha++) {
            for (int channel = 0; channel <= 255; channel++) {
                int src = alpha << 24 | channel * 0x010101;
                int expected = 0xff000000 | Math.round(channel * (alpha / 255f)) * 0x010101;
                assert Fx.additiveColor(src) == expected;
            }
        }
        System.out.println("Passed 131 FOV values, projection, rotation, geometry, shared effects and 65536 blend cases");
    }
}
