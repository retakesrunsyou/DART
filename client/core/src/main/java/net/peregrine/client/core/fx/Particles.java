package net.peregrine.client.core.fx;

/**
 * Light Client's own glowing particles (hit sparks, kill bursts, souls, motes). A fixed pool of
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
    int count;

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
        rot[i] = Fx.rnd() * 6.283f;
        floor[i] = nextFloor;
        return i;
    }

    private final String[] texs = new String[16];

    void step(Fx.Frame f) {
        float dt = f.dt;
        int i = 0;
        while (i < count) {
            age[i] += dt;
            if (age[i] >= life[i]) {
                remove(i);
                continue;
            }
            switch (kind[i]) {
                case FALL:
                    vy[i] -= 9.0 * dt;
                    vx[i] *= 1 - 1.1 * dt;
                    vz[i] *= 1 - 1.1 * dt;
                    // on the ground: a low bounce, then skidding along it, losing speed
                    if (!Double.isNaN(floor[i]) && y[i] + vy[i] * dt < floor[i] + 0.02 && vy[i] < 0) {
                        y[i] = floor[i] + 0.02;
                        vy[i] = -vy[i] * 0.32;
                        vx[i] *= 0.62;
                        vz[i] *= 0.62;
                        if (vy[i] < 0.4) {
                            vy[i] = 0;
                        }
                    }
                    break;
                case RISE: {
                    // rising, swaying a little as it goes, like something carried on warm air
                    vy[i] += 0.6 * dt;
                    double sway = Math.sin(age[i] * 3.1 + rot[i] * 5) * 0.9 * dt;
                    vx[i] = vx[i] * (1 - 1.2 * dt) + Math.cos(rot[i]) * sway;
                    vz[i] = vz[i] * (1 - 1.2 * dt) + Math.sin(rot[i]) * sway;
                    break;
                }
                case SPIN: {
                    // turn the sideways speed round the vertical
                    double c = Math.cos(4 * dt), s = Math.sin(4 * dt);
                    double nx = vx[i] * c - vz[i] * s, nz = vx[i] * s + vz[i] * c;
                    vx[i] = nx;
                    vz[i] = nz;
                    break;
                }
                default:
                    vx[i] *= 1 - 2.5 * dt;
                    vy[i] *= 1 - 2.5 * dt;
                    vz[i] *= 1 - 2.5 * dt;
                    break;
            }
            x[i] += vx[i] * dt;
            y[i] += vy[i] * dt;
            z[i] += vz[i] * dt;
            i++;
        }
        // drawn a picture at a time, so each kind of particle is one batch for the game to draw
        int nt = 0;
        for (int k = 0; k < count; k++) {
            int j = 0;
            while (j < nt && !texs[j].equals(tex[k])) {
                j++;
            }
            if (j == nt && nt < texs.length) {
                texs[nt++] = tex[k];
            }
        }
        for (int j = 0; j < nt; j++) {
            String t0 = texs[j];
            for (int k = 0; k < count; k++) {
                if (tex[k].equals(t0)) {
                    draw(f, k);
                }
            }
            texs[j] = null;
        }
    }

    private void draw(Fx.Frame f, int i) {
        float t = age[i] / life[i];
        // quick fade in, slow fade out, shrinking a little
        float a = Math.min(1f, t * 12f) * (1 - t * t);
        float s = size[i] * (1 - 0.4f * t);
        double d2 = f.distSq(x[i], y[i], z[i]);
        if (d2 < 4) {   // right in front of the camera: fade out, never fill the view
            a *= (float) Math.max(0, Math.min(1, (Math.sqrt(d2) - 0.7) / 1.3));
        }
        if (a <= 0.004f || d2 >= 256 * 256) {
            return;
        }
        if (kind[i] == FALL) {
            // sparks: streaks along their flight, white hot at first, cooling to their color and dimming
            double sp = Math.sqrt(vx[i] * vx[i] + vy[i] * vy[i] + vz[i] * vz[i]);
            int c = Fx.mix(0xFFFFFF, argb[i], Math.min(1f, t * 3.5f));
            float cool = 1f - 0.45f * t;
            c = Math.round(((c >> 16) & 255) * cool) << 16 | Math.round(((c >> 8) & 255) * cool) << 8 | Math.round((c & 255) * cool);
            int col = (Math.round((argb[i] >>> 24) * a) << 24) | c;
            if (sp < 0.25) {   // come to rest: a fading point
                Fx.sprite(tex[i], x[i], y[i], z[i], s * 0.8f, rot[i], col);
            } else {
                Fx.streak(tex[i], x[i], y[i], z[i], vx[i], vy[i], vz[i], s, (float) Math.min(3, sp * 0.6), col);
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
            floor[i] = floor[last];
        }
        tex[last] = null;
    }
}
