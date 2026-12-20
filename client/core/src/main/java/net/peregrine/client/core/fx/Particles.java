package net.peregrine.client.core.fx;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * DART Client's own glowing particles (hit sparks, kill bursts, souls, motes). A fixed pool of
 * plain arrays, moved and drawn once a frame: no objects are made while you play, and when the
 * pool is full new ones are simply skipped, so a big fight can never slow the game down.
 */
final class Particles {

    static final int MAX = 1024;

    /** Floats in place, slowing down. */
    static final int FLOAT = 0;
    /** Falls like a spark. */
    static final int FALL = 1;
    /** Rises like a soul or an ember. */
    static final int RISE = 2;
    /** Spins round its start (spiral of sparkles). */
    static final int SPIN = 3;

    final double[] x = new double[MAX], y = new double[MAX], z = new double[MAX];
    final double[] vx = new double[MAX], vy = new double[MAX], vz = new double[MAX];
    final float[] age = new float[MAX], life = new float[MAX], size = new float[MAX], rot = new float[MAX];
    final int[] argb = new int[MAX], kind = new int[MAX];
    /** The ground under each (sparks bounce and skid on it); NaN: none known. */
    final double[] floor = new double[MAX];
    /** The ground given to particles started from now on (NaN: none). */
    double nextFloor = Double.NaN;
    final String[] tex = new String[MAX];
    private final Bucket[] material = new Bucket[MAX];
    private final int[] links = new int[MAX];
    private final Map<String, Bucket> materials = new HashMap<>();
    private final List<Bucket> visibleMaterials = new ArrayList<>();
    int count;

    private static final class Bucket {
        int first = -1, last;
    }

    int add(String t, double px, double py, double pz, double dx, double dy, double dz, float lf, float sz, int c, int k) {
        if (count >= MAX) {
            return -1;
        }
        int i = count++;
        x[i] = px;
        y[i] = py;
        z[i] = pz;
        vx[i] = dx;
        vy[i] = dy;
        vz[i] = dz;
        age[i] = 0;
        life[i] = Math.max(0.05f, lf);
        size[i] = sz;
        argb[i] = c;
        kind[i] = k;
        tex[i] = t;
        material[i] = materials.computeIfAbsent(t, ignored -> new Bucket());
        rot[i] = Fx.rnd() * 6.283f;
        floor[i] = nextFloor;
        return i;
    }

    void step(Fx.Frame f) {
        if (count == 0) {
            return;
        }
        float dt = f.dt;
        // Integrate drag over the whole frame. All particles of a kind share the coefficients.
        double fallDrag = Math.exp(-1.1 * dt), fallStep = (1 - fallDrag) / 1.1;
        double floatDrag = Math.exp(-2.5 * dt), floatStep = (1 - floatDrag) / 2.5;
        double riseDrag = Math.exp(-1.2 * dt);
        double spinCos = Math.cos(4 * dt), spinSin = Math.sin(4 * dt);
        int i = 0;
        while (i < count) {
            age[i] += dt;
            if (age[i] >= life[i]) {
                remove(i);
                continue;
            }
            switch (kind[i]) {
                case FALL: {
                    x[i] += vx[i] * fallStep;
                    z[i] += vz[i] * fallStep;
                    vx[i] *= fallDrag;
                    vz[i] *= fallDrag;
                    double ground = floor[i] + 0.02;
                    double bottom = y[i] + (vy[i] - 4.5 * dt) * dt;
                    if (bottom < ground && vy[i] < 9 * dt) { // NaN ground means no collision
                        // Only integrate the rebound for the part of this frame after contact.
                        double impact = Math.sqrt(vy[i] * vy[i] + 18 * Math.max(0, y[i] - ground));
                        double remaining = Math.max(0, dt - (vy[i] + impact) / 9);
                        double rebound = impact * 0.32;
                        if (rebound < Math.max(0.4, 4.5 * remaining)) {
                            vy[i] = 0;
                            y[i] = ground;
                        } else {
                            y[i] = ground + (rebound - 4.5 * remaining) * remaining;
                            vy[i] = rebound - 9 * remaining;
                        }
                        if (impact > 0) {
                            vx[i] *= 0.62;
                            vz[i] *= 0.62;
                        }
                    } else {
                        y[i] = bottom;
                        vy[i] -= 9 * dt;
                    }
                    break;
                }
                case RISE: {
                    double sway = Math.sin((age[i] - dt * 0.5) * 3.1 + rot[i] * 5) * 0.9 * dt;
                    double nx = vx[i] * riseDrag + Math.cos(rot[i]) * sway;
                    double nz = vz[i] * riseDrag + Math.sin(rot[i]) * sway;
                    x[i] += (vx[i] + nx) * 0.5 * dt;
                    z[i] += (vz[i] + nz) * 0.5 * dt;
                    y[i] += (vy[i] + 0.3 * dt) * dt;
                    vy[i] += 0.6 * dt;
                    vx[i] = nx;
                    vz[i] = nz;
                    break;
                }
                case SPIN: {
                    double nx = vx[i] * spinCos - vz[i] * spinSin, nz = vx[i] * spinSin + vz[i] * spinCos;
                    x[i] += (nz - vz[i]) * 0.25;
                    z[i] += (vx[i] - nx) * 0.25;
                    y[i] += vy[i] * dt;
                    vx[i] = nx;
                    vz[i] = nz;
                    break;
                }
                default:
                    x[i] += vx[i] * floatStep;
                    y[i] += vy[i] * floatStep;
                    z[i] += vz[i] * floatStep;
                    vx[i] *= floatDrag;
                    vy[i] *= floatDrag;
                    vz[i] *= floatDrag;
                    break;
            }
            // The longest streak is four times its base width. Keep integrating unseen particles.
            if (!f.visible(f.rx(x[i]), f.ry(y[i]), f.rz(z[i]), size[i] * (kind[i] == FALL ? 2.85f : 0.71f))) {
                i++;
                continue;
            }
            // Link particles by texture as they are updated. Their additive draws can share a batch.
            Bucket bucket = material[i];
            if (bucket.first < 0) {
                bucket.first = i;
                visibleMaterials.add(bucket);
            } else {
                links[bucket.last] = i;
            }
            links[i] = -1;
            bucket.last = i;
            i++;
        }
        for (int j = 0; j < visibleMaterials.size(); j++) {
            Bucket bucket = visibleMaterials.get(j);
            for (int k = bucket.first; k >= 0; k = links[k]) {
                draw(f, k);
            }
            bucket.first = -1;
        }
        visibleMaterials.clear();
    }

    private void draw(Fx.Frame f, int i) {
        float t = age[i] / life[i];
        // quick fade in, slow fade out, shrinking a little
        float a = Fx.particleOpacity(t);
        float s = size[i] * (1 - 0.4f * Fx.smooth(t));
        double d2 = f.distSq(x[i], y[i], z[i]);
        if (d2 < 4) {   // right in front of the camera: fade out, never fill the view
            a *= (float) Math.max(0, Math.min(1, (Math.sqrt(d2) - 0.7) / 1.3));
        }
        if (a <= 0.004f || d2 >= 256 * 256) {
            return;
        }
        if (Fx.HEART.equals(tex[i])) {
            // Keep the point down, with a small pendulum swing as the heart rises.
            float angle = (float) Math.sin(age[i] * 6 + rot[i]) * 0.18f;
            Fx.sprite(tex[i], x[i], y[i], z[i], s, angle, Fx.alpha(argb[i], a));
        } else if (kind[i] == FALL && (Fx.PIXEL.equals(tex[i]) || Fx.STAR.equals(tex[i]))) {
            float turn = vx[i] >= 0 ? 2.4f : -2.4f;
            Fx.sprite(tex[i], x[i], y[i], z[i], s, rot[i] + turn * t, Fx.alpha(argb[i], a));
        } else if (kind[i] == FALL) {
            // sparks: streaks along their flight, white hot at first, cooling to their color and dimming
            double speedSq = vx[i] * vx[i] + vy[i] * vy[i] + vz[i] * vz[i];
            int c = Fx.mix(0xFFFFFF, argb[i], Math.min(1f, t * 3.5f));
            float cool = 1f - 0.45f * t;
            c = Math.round(((c >> 16) & 255) * cool) << 16 | Math.round(((c >> 8) & 255) * cool) << 8 | Math.round((c & 255) * cool);
            int col = (Math.round((argb[i] >>> 24) * a) << 24) | c;
            if (speedSq < 0.0625) {   // come to rest: a fading point
                Fx.sprite(tex[i], x[i], y[i], z[i], s * 0.8f, rot[i], col);
            } else {
                Fx.streak(tex[i], x[i], y[i], z[i], vx[i], vy[i], vz[i], s, (float) Math.min(3, Math.sqrt(speedSq) * 0.6), col);
            }
        } else if (kind[i] == FLOAT) {
            // floating motes twinkle softly
            float tw = 0.78f + 0.22f * (float) Math.sin(age[i] * 9 + rot[i] * 7);
            Fx.sprite(tex[i], x[i], y[i], z[i], s, rot[i] + t * 2, Fx.alpha(argb[i], a * tw));
        } else {
            Fx.sprite(tex[i], x[i], y[i], z[i], s, rot[i] + t * 2, Fx.alpha(argb[i], a));
        }
    }

    private void remove(int i) {
        int last = --count;
        if (i != last) {
            x[i] = x[last];
            y[i] = y[last];
            z[i] = z[last];
            vx[i] = vx[last];
            vy[i] = vy[last];
            vz[i] = vz[last];
            age[i] = age[last];
            life[i] = life[last];
            size[i] = size[last];
            rot[i] = rot[last];
            argb[i] = argb[last];
            kind[i] = kind[last];
            tex[i] = tex[last];
            material[i] = material[last];
            floor[i] = floor[last];
        }
        tex[last] = null;
        material[last] = null;
    }
}
