package net.peregrine.client.core.modules;

import net.peregrine.client.core.fx.Fx;
import net.peregrine.client.core.fx.FxModule;
import net.peregrine.client.core.settings.ChoiceSetting;
import net.peregrine.client.core.settings.ColorSetting;
import net.peregrine.client.core.settings.SliderSetting;

/**
 * An aura round your hand in first person: flames licking up, crackling energy, frost or a
 * drifting spirit glow. It's drawn just behind your hand, so the hand and what you hold stay
 * crisp in front of it. The wisps live in your view (they move with you, not left behind).
 */
public final class HandAura extends FxModule {

    public final ChoiceSetting style = add(new ChoiceSetting("style", "Style", 0, "Flame", "Energy", "Frost", "Spirit"));
    public final ColorSetting color = add(new ColorSetting("color", "Color", 0xFF5AC8FF, false));
    public final SliderSetting strength = add(new SliderSetting("strength", "Strength", 20f, 100f, 5f, 70f, "%.0f%%"));
    public final SliderSetting size = add(new SliderSetting("size", "Size", 0.5f, 1.5f, 0.05f, 1f, "%.2fx"));

    private static final int MAX = 48;
    // wisps in view space round the hand: right, up, forward (blocks), age and life
    private final float[] wx = new float[MAX], wy = new float[MAX], wz = new float[MAX], vy = new float[MAX], age = new float[MAX],
        life = new float[MAX], sz = new float[MAX], spin = new float[MAX];
    private float spawnDue;

    public HandAura() {
        super("hand_aura", "Hand aura", "Flames, energy or frost round your hand in first person");
    }

    @Override
    public void draw(Fx.Frame f) {
        if (!f.firstPerson || f.handHidden || !f.alive) {
            return;
        }
        // the camera's axes
        double yaw = Math.toRadians(f.lookYaw), pitch = Math.toRadians(f.lookPitch);
        double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch);
        double rx = -Math.cos(yaw), rz = -Math.sin(yaw);
        double ux = -rz * fy, uy = rz * fx - rx * fz, uz = rx * fy;   // up = right x forward
        // where the hand shows on screen (Minecraft draws it with a 70° view), at a set depth
        float depth = 0.9f;
        double tanHand = Math.tan(Math.toRadians(35)), tanWorld = Math.tan(Math.toRadians(f.fov / 2));
        double side = f.leftHanded ? -1 : 1;
        double sx = 0.62 * side * tanHand / 0.75, sy = -0.62 * tanHand / 0.75;   // screen spot of the hand (as a slope at fov 70)
        double ax = sx * depth * tanWorld / tanHand, ay = sy * depth * tanWorld / tanHand;
        double cx = f.camX + fx * depth + rx * ax + ux * ay;
        double cy = f.camY + fy * depth + uy * ay;
        double cz = f.camZ + fz * depth + rz * ax + uz * ay;
        double scale = size.value * depth * tanWorld / tanHand * 0.9;
        float k = strength.value / 100f;
        int c = color.value(0);
        double t = f.time;
        int st = style.index;
        // a soft glow behind the hand
        float pulse = 0.85f + 0.15f * (float) Math.sin(t * (st == 1 ? 9 : 2.5));
        Fx.sprite(Fx.GLOW, cx - fx * 0.05, cy - fy * 0.05, cz - fz * 0.05, (float) (0.75 * scale), 0, Fx.rgba(c, 0.45f * k * pulse));
        // new wisps
        spawnDue -= f.dt;
        while (spawnDue <= 0) {
            spawnDue += st == 1 ? 0.025f : 0.035f;
            for (int i = 0; i < MAX; i++) {
                if (age[i] >= life[i]) {
                    float a = (float) (Fx.rnd() * Math.PI * 2);
                    float r = (st == 1 ? 0.18f : 0.12f) * Fx.rnd();
                    wx[i] = (float) Math.cos(a) * r;
                    wz[i] = (float) Math.sin(a) * r * 0.5f;
                    wy[i] = -0.1f + Fx.rnd() * 0.1f;
                    vy[i] = st == 2 ? 0.05f + Fx.rnd() * 0.08f : st == 1 ? 0 : 0.18f + Fx.rnd() * 0.2f;
                    age[i] = 0;
                    life[i] = st == 1 ? 0.25f + Fx.rnd() * 0.2f : 0.5f + Fx.rnd() * 0.4f;
                    sz[i] = 0.6f + Fx.rnd() * 0.6f;
                    spin[i] = a;
                    break;
                }
            }
        }
        // move and draw them
        for (int i = 0; i < MAX; i++) {
            if (age[i] >= life[i]) {
                continue;
            }
            age[i] += f.dt;
            float p = age[i] / life[i];
            wy[i] += vy[i] * f.dt;
            if (st == 0 || st == 3) {   // flames and spirits drift in toward the middle as they rise
                wx[i] *= 1 - 1.2f * f.dt;
                wx[i] += (float) Math.sin(t * 7 + spin[i] * 3) * 0.02f * f.dt * 10;
            }
            double ox, oy, oz;
            if (st == 1) {   // energy: sparks orbiting the hand
                double a = spin[i] + age[i] * 10;
                double r = 0.16 * scale;
                ox = Math.cos(a) * r;
                oy = Math.sin(a * 0.7) * r * 0.6;
                oz = Math.sin(a) * r * 0.5;
            } else {
                ox = wx[i] * scale;
                oy = wy[i] * scale;
                oz = wz[i] * scale;
            }
            double px = cx + rx * ox + ux * oy + fx * oz, py = cy + uy * oy + fy * oz, pz = cz + rz * ox + uz * oy + fz * oz;
            float a = Math.min(1, p * 8) * (1 - p);
            switch (st) {
                case 1:
                    Fx.sprite(Fx.SPARK, px, py, pz, (float) (0.05 * scale * sz[i]), 0, Fx.rgba(Fx.mix(c, 0xFFFFFF, 0.4f), a * k));
                    break;
                case 2:
                    Fx.sprite(Fx.FLAKE, px, py, pz, (float) (0.06 * scale * sz[i]), spin[i] + p * 2, Fx.rgba(Fx.mix(c, 0xFFFFFF, 0.6f), a * k));
                    break;
                case 3:
                    Fx.sprite(Fx.GLOW, px, py, pz, (float) (0.16 * scale * sz[i] * (1 + p)), 0, Fx.rgba(c, a * 0.6f * k));
                    break;
                default: {
                    // flames: hot white cores fading to the aura colour as they rise and shrink
                    int col = Fx.mix(0xFFFFFF, c, Math.min(1, p * 2.2f));
                    Fx.sprite(Fx.GLOW, px, py, pz, (float) (0.13 * scale * sz[i] * (1 - p * 0.6f)), 0, Fx.rgba(col, a * 0.9f * k));
                    break;
                }
            }
        }
    }
}
