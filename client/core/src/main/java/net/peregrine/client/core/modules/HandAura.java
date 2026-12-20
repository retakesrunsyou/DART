package net.peregrine.client.core.modules;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.fx.Fx;
import net.peregrine.client.core.fx.Preview;
import net.peregrine.client.core.fx.FxModule;
import net.peregrine.client.core.settings.ChoiceSetting;
import net.peregrine.client.core.settings.ColorSetting;
import net.peregrine.client.core.settings.SliderSetting;

/**
 * Light round your hands in first person: a glow that follows the exact outline of both hands
 * and whatever they hold (soft, a clean outline, flowing energy or neon), with an optional rim
 * of light just inside the edge, in one color or two. Particles (flames, energy, frost or a
 * spirit glow) can drift round the main hand as well. The glow itself is drawn on the GPU by
 * HandGlow; the particles here live in your view (they move with you, not left behind).
 */
public final class HandAura extends FxModule {

    public final ChoiceSetting glow = add(new ChoiceSetting("glow", "Glow", 1, "Off", "Soft", "Outline", "Energy", "Neon"));
    public final ColorSetting color = add(new ColorSetting("color", "Color", 0xFF5AC8FF, false));
    public final ColorSetting color2 = add(new ColorSetting("color2", "Second color", 0xFFA78BFA, false));
    public final SliderSetting strength = add(new SliderSetting("strength", "Strength", 20f, 100f, 5f, 70f, "%.0f%%"));
    public final SliderSetting glowSize = add(new SliderSetting("glow_size", "Glow size", 0.5f, 2.5f, 0.1f, 1f, "%.1fx"));
    public final SliderSetting inner = add(new SliderSetting("inner", "Inner light", 0f, 100f, 5f, 30f, "%.0f%%"));
    public final SliderSetting speed = add(new SliderSetting("speed", "Animation speed", 0f, 300f, 10f, 100f, "%.0f%%"));
    public final ChoiceSetting particles = add(new ChoiceSetting("particles", "Particles", 0, "Off", "Flame", "Energy", "Frost", "Spirit"));
    public final SliderSetting size = add(new SliderSetting("size", "Particle size", 0.5f, 1.5f, 0.05f, 1f, "%.2fx"));

    private final net.peregrine.client.core.fx.HandGlow.Look look = new net.peregrine.client.core.fx.HandGlow.Look();

    private static final int MAX = 48;
    // wisps in view space round the hand: right, up, forward (blocks), age and life
    private final float[] wx = new float[MAX], wy = new float[MAX], wz = new float[MAX], vy = new float[MAX], age = new float[MAX],
        life = new float[MAX], sz = new float[MAX], spin = new float[MAX];
    private float spawnDue;

    public HandAura() {
        super("hand_aura", "Hand aura", "Flames, energy or frost around your hand");
    }

    @Override
    protected void onDisable() {
        net.peregrine.client.core.fx.HandGlow.look = null;
        spawnDue = 0;
        java.util.Arrays.fill(life, 0);
    }

    @Override
    public void onDisconnect() {
        onDisable();
    }

    @Override
    public void draw(Fx.Frame f) {
        if (glow.index == 0) {
            net.peregrine.client.core.fx.HandGlow.look = null;
        } else {
            look.style = glow.index - 1;
            look.colorA = color.value(0) & 0xFFFFFF;
            look.colorB = color2.value(0.35) & 0xFFFFFF;
            look.intensity = strength.value / 100f * 1.15f;
            look.size = glowSize.value;
            look.inner = inner.value / 100f;
            look.speed = speed.value / 100f;
            look.time = (float) (f.time % 10000.0);
            net.peregrine.client.core.fx.HandGlow.look = look;
        }
        if (particles.index == 0 || !f.firstPerson || f.handHidden || !f.alive) {
            return;
        }
        // the camera's axes
        double yaw = Math.toRadians(f.lookYaw), pitch = Math.toRadians(f.lookPitch);
        double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch);
        double rx = -Math.cos(yaw), rz = -Math.sin(yaw);
        double ux = -rz * fy, uy = rz * fx - rx * fz, uz = rx * fy;   // up = right x forward
        // where the hand shows on screen (as a spot on the screen, -1..1 each way), at a set depth
        float depth = 0.9f;
        // Keep the camera-relative effect attached to the hand even at very wide angles.
        double tanWorld = Math.tan(Math.toRadians(f.fov / 2));
        double side = f.leftHanded ? -1 : 1;
        double ax = 0.74 * side * f.aspect * depth * tanWorld / net.peregrine.client.core.Hooks.stretch;
        double ay = -0.62 * depth * tanWorld;
        double cx = f.camX + fx * depth + rx * ax + ux * ay;
        double cy = f.camY + fy * depth + uy * ay;
        double cz = f.camZ + fz * depth + rz * ax + uz * ay;
        double scale = size.value * depth * tanWorld / Math.tan(Math.toRadians(35)) * 1.3;
        float k = strength.value / 100f;
        int c = color.value(0);
        double t = f.time;
        int st = particles.index - 1;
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
            if (age[i] >= life[i]) continue;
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
                    Fx.sprite(Fx.GLOW, px, py, pz, (float) (0.17 * scale * sz[i] * (1 - p * 0.6f)), 0, Fx.rgba(col, a * k));
                    break;
                }
            }
        }
        // a soft glow round the hand, drawn last: it sits in front, so drawn first it would hide the wisps behind it
        float pulse = 0.85f + 0.15f * (float) Math.sin(t * (st == 1 ? 9 : 2.5));
        Fx.sprite(Fx.GLOW, cx - fx * 0.05, cy - fy * 0.05, cz - fz * 0.05, (float) (0.75 * scale), 0, Fx.rgba(c, 0.7f * k * pulse));
    }

    @Override
    public boolean hasPreview() {
        return true;
    }

    /** A held sword (drawn from the game's own item) with the glow round it, and the particles if on. */
    @Override
    public void preview(Draw d, Platform p, int bx, int by, int w, int h, float t) {
        int c = color.value(0), c2 = color2.value(0.35);
        Preview.backdrop(d, bx, by, w, h, c);
        float cx = bx + w * 0.5f, cy = by + h * 0.52f, u = h * 0.78f;
        float k = strength.value / 100f, tt = t * speed.value / 100f;
        int g = glow.index;
        if (g > 0) {
            // light along the blade: from the grip (lower left) to the tip (upper right) of the picture
            float gs = glowSize.value;
            for (int i = 0; i <= 12; i++) {
                float q = i / 12f;
                float px = cx + (-0.36f + 0.78f * q) * u, py = cy + (0.36f - 0.78f * q) * u;
                float sweep = 0.5f + 0.5f * (float) Math.sin(q * 4 + tt * 1.4f);
                int col = Fx.mix(c, c2, sweep);
                float a = k * (g == 2 ? 0.35f : 0.55f);
                if (g == 3) {
                    a *= 0.45f + 0.9f * Math.max(0f, (float) Math.sin(q * 9 - tt * 3.0f));
                }
                float r = (g == 2 ? 0.2f : 0.34f) * u * gs * (i == 0 || i == 12 ? 0.8f : 1f);
                Preview.sprite(d, Fx.GLOW, px, py, r, r, 0, Fx.rgba(col, a));
                if (g == 2 || g == 4) {
                    Preview.sprite(d, Fx.GLOW, px, py, r * 0.45f, r * 0.45f, 0, Fx.rgba(g == 4 ? 0xFFFFFF : col, k * 0.55f));
                }
            }
        }
        int st = particles.index - 1;
        if (st >= 0) {
            float pu = u * 0.5f * size.value;
            for (int i = 0; i < 18; i++) {
                float life = st == 1 ? 0.4f : 0.8f;
                float q = ((t + Preview.r(i) * life) % life) / life;
                float a = Math.min(1, q * 8) * (1 - q) * k;
                float px, py, sz;
                String tex = Fx.GLOW;
                int col = c;
                float hx = cx - 0.3f * u, hy = cy + 0.3f * u;   // round the grip
                if (st == 1) {
                    double an = Preview.r(i) * 6.283 + t * 10;
                    px = hx + (float) Math.cos(an) * 0.3f * pu;
                    py = hy + (float) Math.sin(an * 0.7) * 0.2f * pu;
                    sz = 0.09f * pu;
                    tex = Fx.SPARK;
                    col = Fx.mix(c, 0xFFFFFF, 0.4f);
                } else {
                    px = hx + (Preview.r(i + 3) - 0.5f) * 0.4f * pu * (1 - q);
                    py = hy + 0.1f * pu - q * (st == 2 ? 0.25f : 0.7f) * pu;
                    sz = (st == 3 ? 0.3f * (1 + q) : st == 2 ? 0.12f : 0.26f * (1 - q * 0.6f)) * pu;
                    if (st == 2) {
                        tex = Fx.FLAKE;
                        col = Fx.mix(c, 0xFFFFFF, 0.6f);
                    } else if (st == 0) {
                        col = Fx.mix(0xFFFFFF, c, Math.min(1, q * 2.2f));
                    }
                }
                Preview.sprite(d, tex, px, py, sz, sz, q * 2, Fx.rgba(col, a));
            }
        }
        // the sword, from the game's own picture, held at an angle
        Object sword = p.icon("minecraft:diamond_sword");
        if (sword != null) {
            d.pushScale(Math.round(cx - u * 0.5f), Math.round(cy - u * 0.5f), u / 16f);
            d.item(sword, 0, 0);
            d.popScale();
        }
    }
}
