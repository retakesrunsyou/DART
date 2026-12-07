package net.peregrine.client.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

/**
 * Light Client's painted skies. Each one is a whole sky round the camera, painted by this code
 * (nothing from anywhere else) onto the six faces of a cube, so it joins up with no seams.
 * They're painted once, in the background, the first time a sky is chosen, and kept in
 * Peregrine's folder after that: the mod itself carries no big pictures.
 *
 * Directions are the game's: x east, y up, z south. The sunset glow sits in the west, where
 * Minecraft's sun goes down.
 */
public final class SkyArt {

    /** The painted skies, after Skies' own ones in the sky list. */
    public static final String[] NAMES = {"Nebula", "Crimson void", "Galaxy core", "Deep space", "Sunset", "Pastel dawn",
        "Moonlit clouds", "Cyan drift"};
    /** Skies with a layer of clouds that drifts across them (painted on its own, as a band round the horizon). */
    public static final boolean[] CLOUDS = {false, false, false, false, true, true, true, false};
    /** The cloud band's size: round the horizon, and from just under it up to CLOUD_TOP. */
    public static final int BAND_W = 2048, BAND_H = 512;
    public static final double CLOUD_TOP = Math.toRadians(42), CLOUD_LOW = Math.toRadians(-4);
    /** Skies that look right by day too (shown all day, not only at night). */
    public static final boolean[] DAY = {false, false, false, false, true, true, false, false};
    /** Paint version: bump when the art changes, so saved copies are painted again. */
    static final int VERSION = 4;

    /** Faces in the order +x, -x, +y, -y, +z, -z: centre, right and up of each. */
    static final double[][][] FACES = {
        {{1, 0, 0}, {0, 0, 1}, {0, 1, 0}},
        {{-1, 0, 0}, {0, 0, -1}, {0, 1, 0}},
        {{0, 1, 0}, {1, 0, 0}, {0, 0, -1}},
        {{0, -1, 0}, {1, 0, 0}, {0, 0, 1}},
        {{0, 0, 1}, {-1, 0, 0}, {0, 1, 0}},
        {{0, 0, -1}, {1, 0, 0}, {0, 1, 0}},
    };

    private SkyArt() {
    }

    /** face 0..5, or 6 for the cloud band. */
    public static String fileName(int sky, int face) {
        return "painted_" + VERSION + "_" + sky + "_" + face + ".png";
    }

    /** How many pixels a face is across: sharp round the horizon, less overhead, little underfoot. */
    public static int faceSize(int face, int base) {
        return face == 3 ? base / 3 : face == 2 ? base * 2 / 3 : base;
    }

    /**
     * Paints every face of a sky (and its cloud band) into dir, skipping what's already there,
     * a few at once on background threads. Slow: call off the game thread.
     */
    public static void paint(final int sky, final Path dir, final int size) throws IOException {
        Files.createDirectories(dir);
        int jobs = CLOUDS[sky] ? 7 : 6;
        int threads = Math.max(1, Math.min(3, Runtime.getRuntime().availableProcessors() - 1));
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "Light Client sky painter");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
        try {
            java.util.List<java.util.concurrent.Future<?>> all = new java.util.ArrayList<java.util.concurrent.Future<?>>();
            for (int f = 0; f < jobs; f++) {
                final int face = f;
                all.add(pool.submit(() -> {
                    Path out = dir.resolve(fileName(sky, face));
                    if (Files.exists(out)) {
                        return null;
                    }
                    byte[] png = face == 6 ? png(band(sky), BAND_W, BAND_H, 4)
                            : png(face(sky, face, faceSize(face, size)), faceSize(face, size), faceSize(face, size), 3);
                    Path tmp = dir.resolve(fileName(sky, face) + ".tmp");
                    Files.write(tmp, png);
                    Files.move(tmp, out, StandardCopyOption.REPLACE_EXISTING);
                    return null;
                }));
            }
            for (java.util.concurrent.Future<?> f : all) {
                f.get();
            }
        } catch (InterruptedException | java.util.concurrent.ExecutionException e) {
            throw new IOException(e);
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * The cloud band: round the horizon (across) from CLOUD_TOP down to CLOUD_LOW (down), with
     * see-through sky between the clouds. It joins up where its ends meet.
     */
    public static byte[] band(int sky) {
        int w = BAND_W, h = BAND_H;
        byte[] rgba = new byte[w * h * 4];
        float[] c = new float[4];
        long seed = 0x2545F4914F6CDD1DL + sky;
        for (int j = 0; j < h; j++) {
            double el = CLOUD_TOP + (CLOUD_LOW - CLOUD_TOP) * (j + 0.5) / h;
            double ce = Math.cos(el), y = Math.sin(el);
            for (int i = 0; i < w; i++) {
                double az = Math.PI * 2 * (i + 0.5) / w;
                double x = Math.sin(az) * ce, z = -Math.cos(az) * ce;
                c[0] = c[1] = c[2] = c[3] = 0;
                clouds(sky, x, y, z, c);
                int o = (j * w + i) * 4;
                for (int k = 0; k < 3; k++) {
                    seed = seed * 6364136223846793005L + 1442695040888963407L;
                    double dither = (((seed >>> 33) & 1023) + ((seed >>> 13) & 1023)) / 1023.0 - 1;
                    rgba[o + k] = (byte) Math.max(0, Math.min(255, (int) Math.round(toSrgb(c[k]) * 255 + dither * 0.75)));
                }
                rgba[o + 3] = (byte) Math.max(0, Math.min(255, Math.round(c[3] * 255)));
            }
        }
        return rgba;
    }

    /** One face as RGB bytes. */
    public static byte[] face(int sky, int f, int n) {
        byte[] rgb = new byte[n * n * 3];
        double[] c = FACES[f][0], r = FACES[f][1], u = FACES[f][2];
        float[] col = new float[3];
        long seed = 0x9E3779B97F4A7C15L * (f + 1) + sky;
        for (int j = 0; j < n; j++) {
            double b = 1 - 2 * (j + 0.5) / n;
            for (int i = 0; i < n; i++) {
                double a = 2 * (i + 0.5) / n - 1;
                double x = c[0] + r[0] * a + u[0] * b, y = c[1] + r[1] * a + u[1] * b, z = c[2] + r[2] * a + u[2] * b;
                double l = 1 / Math.sqrt(x * x + y * y + z * z);
                x *= l;
                y *= l;
                z *= l;
                sample(sky, x, y, z, col);
                int o = (j * n + i) * 3;
                for (int k = 0; k < 3; k++) {
                    // a little noise before rounding: smooth gradients without bands
                    seed = seed * 6364136223846793005L + 1442695040888963407L;
                    double dither = (((seed >>> 33) & 1023) + ((seed >>> 13) & 1023)) / 1023.0 - 1;
                    double v = toSrgb(col[k]) * 255 + dither * 0.75;
                    rgb[o + k] = (byte) Math.max(0, Math.min(255, (int) Math.round(v)));
                }
            }
        }
        return rgb;
    }

    // ------------------------------------------------------------------ the skies

    /** The sky's colour in a direction, in linear light (0..1+). */
    static void sample(int sky, double x, double y, double z, float[] out) {
        switch (sky) {
            case 0: nebula(x, y, z, out, 0x0B1030, 0x1B6F9C, 0xB0397A, 0xF2B26B, 11); break;
            case 1: nebula(x, y, z, out, 0x10050A, 0x8C1B1B, 0xD8572A, 0xFFD08A, 23); break;
            case 2: galaxy(x, y, z, out); break;
            case 3: deepSpace(x, y, z, out); break;
            case 4: sunset(x, y, z, out, false); break;
            case 5: sunset(x, y, z, out, true); break;
            case 6: moonlit(x, y, z, out); break;
            default: nebula(x, y, z, out, 0x02101A, 0x0E7E8C, 0x2E5BD6, 0xA8FFF0, 37); break;
        }
    }

    /** Gas clouds lit from inside: dark space, wisps of two colours along a band, bright cores, dust lanes, stars. */
    private static void nebula(double x, double y, double z, float[] out, int base, int c1, int c2, int core, int s) {
        // domain warp: the gas curls and stretches like the real thing
        double wx = fbm(x * 1.3 + s, y * 1.3, z * 1.3, 4), wy = fbm(x * 1.3, y * 1.3 + s * 2, z * 1.3, 4);
        double wz = fbm(x * 1.3, y * 1.3, z * 1.3 + s * 3, 4);
        double px = x * 1.8 + wx * 1.1, py = y * 1.8 + wy * 1.1, pz = z * 1.8 + wz * 1.1;
        // the nebula lies along a broad band across the sky; away from it space is nearly black
        double bx = 0.35, by = 0.8, bz = -0.45;
        double off = (x * bx + y * by + z * bz) / Math.sqrt(bx * bx + by * by + bz * bz);
        double band = Math.exp(-sq((off + fbm(x * 2 + 1, y * 2, z * 2, 3) * 0.25) / 0.42));
        double body = smooth(0.25, 0.85, fbm(px, py, pz, 6) * 0.5 + 0.5);
        // wisps: thin bright threads where the noise crosses zero
        double rid = 1 - Math.abs(fbm(px * 2.3 + 3, py * 2.3, pz * 2.3 - 1, 5));
        double wisp = Math.pow(rid, 7);
        double mix = smooth(0.3, 0.7, fbm(px * 0.8 - 4, py * 0.8, pz * 0.8 + 6, 3) * 0.5 + 0.5);
        double dust = smooth(0.52, 0.72, fbm(px * 3.4 - 7, py * 3.4, pz * 3.4 + 3, 5) * 0.5 + 0.5);
        double keep = 1 - 0.75 * dust;
        double gas = (body * 0.55 + wisp * 0.9) * band * band * keep;
        double hot = Math.pow(body * wisp, 2.5) * band * band * band * keep;
        float[] b = lin(base), k1 = lin(c1), k2 = lin(c2), kc = lin(core);
        for (int i = 0; i < 3; i++) {
            double tint = lerp(k1[i], k2[i], mix);
            out[i] = (float) (b[i] * (0.25 + 0.5 * band) + tint * gas * 0.85 + kc[i] * hot * 2.2);
        }
        stars(x, y, z, out, 0.7 + band * 0.6, s);
    }

    /** The bright heart of a galaxy low over one horizon, with its band rising across the sky. */
    private static void galaxy(double x, double y, double z, float[] out) {
        // the band: a great circle tilted across the sky, its centre near the southern horizon
        double nx = 0.9, ny = 0.38, nz = 0.12;   // the band's pole
        double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
        nx /= nl;
        ny /= nl;
        nz /= nl;
        double off = x * nx + y * ny + z * nz;              // distance from the band
        // the core sits on the band, low in the south
        double cx = 0.0, cy = 0.22, cz = 0.97;
        double cn = cx * nx + cy * ny + cz * nz;
        cx -= nx * cn;
        cy -= ny * cn;
        cz -= nz * cn;
        double cl = Math.sqrt(cx * cx + cy * cy + cz * cz);
        double toCore = (x * cx + y * cy + z * cz) / cl;    // 1 at the core
        double ang = Math.acos(Math.max(-1, Math.min(1, toCore)));
        double warp = fbm(x * 3 + 4, y * 3, z * 3, 4) * 0.06;
        double width = 0.07 + 0.09 * Math.pow(Math.max(0, toCore), 2);
        double band = Math.exp(-sq((off + warp) / width));
        double glow = Math.exp(-sq(off / 0.14) - sq(ang / 0.45)) * 0.6 + Math.exp(-sq(off / 0.06) - sq(ang / 0.14)) * 1.2;
        double grain = fbm(x * 14, y * 14, z * 14, 5) * 0.5 + 0.5;
        double grain2 = fbm(x * 40 + 2, y * 40, z * 40, 3) * 0.5 + 0.5;
        double starCloud = band * Math.pow(0.35 + 0.65 * grain, 2) * (0.7 + 0.5 * grain2);
        // dark dust lanes down the band, and a darker rift near the core
        double rift = smooth(0.42, 0.7, fbm(x * 6 - 3, y * 6 + 1, z * 6, 6) * 0.5 + 0.5) * Math.exp(-sq((off + warp * 0.5) / (width * 0.5)));
        double lanes = smooth(0.5, 0.68, fbm(x * 11 + 5, y * 11, z * 11 - 2, 5) * 0.5 + 0.5);
        double light = (starCloud * 0.6 + glow * (0.55 + 0.6 * grain) * (1 - 0.55 * lanes)) * (1 - 0.85 * rift);
        double warm = Math.max(0, toCore) * 0.8 + 0.2;
        out[0] = (float) (0.004 + light * (0.55 + 0.45 * warm));
        out[1] = (float) (0.005 + light * (0.5 + 0.25 * warm));
        out[2] = (float) (0.012 + light * (0.62 - 0.25 * warm));
        // pink and blue nebulae dotted along the band
        double neb = smooth(0.6, 0.9, fbm(x * 4 + 9, y * 4, z * 4 - 9, 5) * 0.5 + 0.5) * band;
        out[0] += (float) (neb * 0.22);
        out[1] += (float) (neb * 0.03);
        out[2] += (float) (neb * 0.09);
        stars(x, y, z, out, 1.2 + band * 2.5, 41);
    }

    /** Black space, sharp stars and a few far galaxies. */
    private static void deepSpace(double x, double y, double z, float[] out) {
        double faint = fbm(x * 2, y * 2, z * 2, 5) * 0.5 + 0.5;
        out[0] = (float) (0.0015 + 0.004 * faint);
        out[1] = (float) (0.002 + 0.004 * faint);
        out[2] = (float) (0.005 + 0.009 * faint);
        // far galaxies: soft tilted ovals with bright middles
        double[][] g = {{0.62, 0.55, -0.56, 0.9, 1}, {-0.7, 0.32, 0.63, 1.4, 0}, {0.1, 0.83, 0.55, 0.7, 1}, {-0.3, 0.6, -0.74, 0.5, 0},
            {0.85, 0.15, 0.5, 0.45, 1}};
        for (double[] k : g) {
            double gl = Math.sqrt(k[0] * k[0] + k[1] * k[1] + k[2] * k[2]);
            double dx = x - k[0] / gl, dy = y - k[1] / gl, dz = z - k[2] / gl;
            double d2 = dx * dx + dy * dy + dz * dz;
            if (d2 > 0.02) {
                continue;
            }
            // squash along a tilt so each one is an oval
            double t = dx * 0.8 + dy * 0.6 * (k[4] > 0 ? 1 : -1);
            double e = d2 + t * t * 3;
            double size = 0.00009 * k[3];
            double v = Math.exp(-e / size) * 0.9 + Math.exp(-e / (size * 0.08)) * 1.5;
            out[0] += (float) (v * (k[4] > 0 ? 0.9 : 0.6));
            out[1] += (float) (v * 0.75);
            out[2] += (float) (v * (k[4] > 0 ? 0.65 : 1.0));
        }
        stars(x, y, z, out, 1.6, 53);
    }

    /** Low sun in the west under layers of cloud lit from below; pastel is the soft morning version. */
    private static void sunset(double x, double y, double z, float[] out, boolean pastel) {
        double sx = -0.96, sy = pastel ? 0.09 : 0.035, sz = 0.2;
        double sl = Math.sqrt(sx * sx + sy * sy + sz * sz);
        sx /= sl;
        sy /= sl;
        sz /= sl;
        double toSun = x * sx + y * sy + z * sz;
        double h = Math.max(-0.2, y);
        // the sky's gradient: warm low down, deep blue up high, warmer toward the sun
        float[] zen = lin(pastel ? 0x5C7FC4 : 0x1D2E66);
        float[] mid = lin(pastel ? 0xC9A6D6 : 0x8E4F86);
        float[] hor = lin(pastel ? 0xFFD3B5 : 0xFF8A4C);
        float[] sunc = lin(pastel ? 0xFFF1D6 : 0xFFD27A);
        double t1 = smooth(0.0, 0.35, h), t2 = smooth(0.25, 0.9, h);
        double near = Math.pow(Math.max(0, toSun * 0.5 + 0.5), 4);
        for (int i = 0; i < 3; i++) {
            double v = lerp(hor[i], mid[i], t1);
            v = lerp(v, zen[i], t2);
            v = lerp(v, sunc[i], near * (1 - t2) * 0.55);
            out[i] = (float) v;
        }
        // below the horizon: a darker band so the world's edge sits on it
        if (y < 0) {
            double d = smooth(0, -0.25, y);
            float[] ground = lin(pastel ? 0x7C6E8E : 0x3A2238);
            for (int i = 0; i < 3; i++) {
                out[i] = (float) lerp(out[i], ground[i], d);
            }
        }
        // the sun and its glow
        double disc = smooth(0.9992, 0.9996, toSun);
        double halo = Math.pow(Math.max(0, toSun), 220) * 1.4 + Math.pow(Math.max(0, toSun), 18) * 0.35;
        for (int i = 0; i < 3; i++) {
            out[i] += (float) (sunc[i] * (halo + disc * 4));
        }
        if (!pastel) {
            // the first stars, high on the side away from the sun
            double dark = smooth(0.3, 0.9, y) * smooth(0.2, -0.6, toSun);
            if (dark > 0) {
                float[] before = {out[0], out[1], out[2]};
                stars(x, y, z, out, 0.6, 61);
                for (int i = 0; i < 3; i++) {
                    out[i] = (float) lerp(before[i], out[i], dark);
                }
            }
        }
    }

    /** The clouds of a sky in a direction: colour (linear) and how solid (out[3], 0..1). */
    static void clouds(int sky, double x, double y, double z, float[] out) {
        if (sky == 6) {
            moonClouds(x, y, z, out);
            return;
        }
        boolean pastel = sky == 5;
        double sx = -0.96, sy = pastel ? 0.09 : 0.035, sz = 0.2;
        double sl = Math.sqrt(sx * sx + sy * sy + sz * sz);
        double toSun = (x * sx + y * sy + z * sz) / sl;
        float[] sunc = lin(pastel ? 0xFFF1D6 : 0xFFD27A);
        if (y > 0.015) {
            double k = 1 / (y + 0.06);
            double cx = x * k * 0.55, cz = z * k * 0.55;
            double d = fbm(cx + 3.1, 0.7, cz - 1.7, 6) * 0.5 + 0.5;
            d += 0.25 * (fbm(cx * 3, 2.1, cz * 3, 4));
            double cover = pastel ? 0.47 : 0.44;
            double a = smooth(cover, cover + 0.22, d) * smooth(0.015, 0.09, y) * (1 - smooth(0.55, 0.95, y) * 0.6);
            // fade out toward the band's top edge, so it never shows
            a *= smooth(Math.sin(CLOUD_TOP), Math.sin(CLOUD_TOP) - 0.12, y);
            if (a > 0) {
                double lit = Math.max(0, toSun * 0.5 + 0.5);
                double rim = Math.pow(lit, 3);
                float[] dark = lin(pastel ? 0x8B7BA8 : 0x3B2A4D);
                float[] bright = lin(pastel ? 0xFFE3D0 : 0xFFB067);
                double thick = smooth(cover + 0.1, cover + 0.45, d);
                for (int i = 0; i < 3; i++) {
                    double c = lerp(bright[i], dark[i], thick * (1 - rim * 0.7));
                    c += sunc[i] * rim * (1 - thick) * 0.8;
                    out[i] = (float) c;
                }
                out[3] = (float) a;
            }
        }
    }

    private static void moonClouds(double x, double y, double z, float[] out) {
        double mx = 0.45, my = 0.55, mz = -0.7;
        double ml = Math.sqrt(mx * mx + my * my + mz * mz);
        if (y < 0.35) {
            double k = 1 / (y + 0.12);
            double cx = x * k * 0.35, cz = z * k * 0.35;
            double d = fbm(cx - 4, 1.3, cz + 2, 6) * 0.5 + 0.5 + 0.15 * fbm(cx * 4, 0.2, cz * 4, 3);
            double a = smooth(0.45, 0.66, d) * smooth(0.33, 0.06, y);
            double lit = Math.pow(Math.max(0, (x * mx + z * mz) / ml) * 0.5 + 0.5, 2);
            float[] c = lin(0x9AAED6), cs = lin(0x18203A);
            double thick = smooth(0.52, 0.85, d);
            for (int i = 0; i < 3; i++) {
                out[i] = (float) (lerp(c[i], cs[i], thick * 0.85) * (0.35 + 0.9 * lit));
            }
            out[3] = (float) a;
        }
    }

    /** A clear night above a sea of clouds lit by the moon. */
    private static void moonlit(double x, double y, double z, float[] out) {
        double mx = 0.45, my = 0.55, mz = -0.7;
        double ml = Math.sqrt(mx * mx + my * my + mz * mz);
        double toMoon = (x * mx + y * my + z * mz) / ml;
        double h = Math.max(-0.2, y);
        float[] zen = lin(0x050A1C), hor = lin(0x1B2B4E);
        double t = smooth(-0.05, 0.6, h);
        for (int i = 0; i < 3; i++) {
            out[i] = (float) lerp(hor[i], zen[i], t);
        }
        double halo = Math.pow(Math.max(0, toMoon), 60) * 0.25 + Math.pow(Math.max(0, toMoon), 8) * 0.06;
        out[0] += (float) (halo * 0.7);
        out[1] += (float) (halo * 0.8);
        out[2] += (float) (halo * 1.0);
        stars(x, y, z, out, 1.0 * smooth(0.05, 0.4, y), 71);
    }

    /**
     * Stars: each cell of a grid on the sphere may hold one, a tiny soft point of a star-like
     * colour. Two grids: many faint stars and a few bright ones.
     */
    private static void stars(double x, double y, double z, float[] out, double amount, int s) {
        if (amount <= 0) {
            return;
        }
        star(x, y, z, out, 150, 0.32 * amount, 0.0000008, s);
    }

    private static void star(double x, double y, double z, float[] out, int grid, double power, double size, int s) {
        double gx = x * grid, gy = y * grid, gz = z * grid;
        int ix = (int) Math.floor(gx), iy = (int) Math.floor(gy), iz = (int) Math.floor(gz);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    int cx = ix + dx, cy = iy + dy, cz = iz + dz;
                    long h = hash(cx, cy, cz, s);
                    if ((h & 15) != 0) {
                        continue;   // most cells are empty
                    }
                    double px = (cx + unit(h >>> 8)) / grid, py = (cy + unit(h >>> 20)) / grid, pz = (cz + unit(h >>> 32)) / grid;
                    double pl = Math.sqrt(px * px + py * py + pz * pz);
                    double ex = x - px / pl, ey = y - py / pl, ez = z - pz / pl;
                    double d2 = ex * ex + ey * ey + ez * ez;
                    if (d2 > size * 40) {
                        continue;
                    }
                    double b = Math.pow(unit(h >>> 44), 6) * power;
                    double v = b * Math.exp(-d2 / size);
                    double temp = unit(h >>> 50);
                    out[0] += (float) (v * (temp > 0.7 ? 1.0 : 0.75 + 0.25 * temp));
                    out[1] += (float) (v * 0.88);
                    out[2] += (float) (v * (temp < 0.3 ? 1.0 : 1.05 - 0.35 * temp));
                }
            }
        }
    }

    // ------------------------------------------------------------------ noise

    private static long hash(int x, int y, int z, int s) {
        long h = x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L ^ s * 0x27D4EB2F165667C5L;
        h ^= h >>> 31;
        h *= 0x7FB5D329728EA185L;
        h ^= h >>> 27;
        h *= 0x81DADEF4BC2DD44DL;
        return h ^ (h >>> 33);
    }

    private static double unit(long h) {
        return (h & 0xFFFFF) / (double) 0xFFFFF;
    }

    /** Smooth 3D noise, -1..1 (gradient noise on a grid). */
    static double noise(double x, double y, double z) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
        double fx = x - ix, fy = y - iy, fz = z - iz;
        double ux = fx * fx * fx * (fx * (fx * 6 - 15) + 10);
        double uy = fy * fy * fy * (fy * (fy * 6 - 15) + 10);
        double uz = fz * fz * fz * (fz * (fz * 6 - 15) + 10);
        double n000 = grad(ix, iy, iz, fx, fy, fz), n100 = grad(ix + 1, iy, iz, fx - 1, fy, fz);
        double n010 = grad(ix, iy + 1, iz, fx, fy - 1, fz), n110 = grad(ix + 1, iy + 1, iz, fx - 1, fy - 1, fz);
        double n001 = grad(ix, iy, iz + 1, fx, fy, fz - 1), n101 = grad(ix + 1, iy, iz + 1, fx - 1, fy, fz - 1);
        double n011 = grad(ix, iy + 1, iz + 1, fx, fy - 1, fz - 1), n111 = grad(ix + 1, iy + 1, iz + 1, fx - 1, fy - 1, fz - 1);
        double a = lerp(n000, n100, ux), b = lerp(n010, n110, ux), c = lerp(n001, n101, ux), d = lerp(n011, n111, ux);
        return lerp(lerp(a, b, uy), lerp(c, d, uy), uz) * 1.15;
    }

    private static double grad(int x, int y, int z, double dx, double dy, double dz) {
        int h = (int) (hash(x, y, z, 7) & 15);
        double u = h < 8 ? dx : dy, v = h < 4 ? dy : (h == 12 || h == 14 ? dx : dz);
        return ((h & 1) == 0 ? u : -u) + ((h & 2) == 0 ? v : -v);
    }

    /** Layers of noise, each finer and fainter: about -1..1. */
    static double fbm(double x, double y, double z, int octaves) {
        double sum = 0, amp = 0.5, norm = 0;
        for (int i = 0; i < octaves; i++) {
            sum += noise(x, y, z) * amp;
            norm += amp;
            amp *= 0.5;
            // turn a little each octave so the layers don't line up
            double nx = x * 1.6 + z * 1.2, nz = -x * 1.2 + z * 1.6;
            x = nx + 1.7;
            y = y * 2.0 + 3.1;
            z = nz - 0.9;
        }
        return sum / norm;
    }

    // ------------------------------------------------------------------ small helpers

    private static double sq(double v) {
        return v * v;
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private static double smooth(double e0, double e1, double v) {
        double t = Math.max(0, Math.min(1, (v - e0) / (e1 - e0)));
        return t * t * (3 - 2 * t);
    }

    private static float[] lin(int rgb) {
        return new float[] {(float) toLinear(((rgb >> 16) & 255) / 255.0), (float) toLinear(((rgb >> 8) & 255) / 255.0),
            (float) toLinear((rgb & 255) / 255.0)};
    }

    private static double toLinear(double c) {
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /** Linear light to the screen's colour, with a soft shoulder so bright parts roll off instead of clipping. */
    private static double toSrgb(double c) {
        c = Math.max(0, c);
        c = c / (1 + c * 0.35) * 1.35;   // soft shoulder
        c = Math.min(1, c);
        return c <= 0.0031308 ? c * 12.92 : 1.055 * Math.pow(c, 1 / 2.4) - 0.055;
    }

    // ------------------------------------------------------------------ PNG writing

    static byte[] png(byte[] rgb, int w, int h) throws IOException {
        return png(rgb, w, h, 3);
    }

    static byte[] png(byte[] rgb, int w, int h, int ch) throws IOException {
        // each row filtered by its left neighbour ("sub"): smooth skies pack much smaller
        byte[] raw = new byte[h * (w * ch + 1)];
        for (int y = 0; y < h; y++) {
            int o = y * (w * ch + 1);
            raw[o] = 1;
            int row = y * w * ch;
            for (int x = 0; x < w * ch; x++) {
                int left = x >= ch ? rgb[row + x - ch] & 255 : 0;
                raw[o + 1 + x] = (byte) ((rgb[row + x] & 255) - left);
            }
        }
        Deflater d = new Deflater(6);
        d.setInput(raw);
        d.finish();
        ByteArrayOutputStream z = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        while (!d.finished()) {
            int n = d.deflate(buf);
            z.write(buf, 0, n);
        }
        d.end();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});
        byte[] ihdr = new byte[13];
        int32(ihdr, 0, w);
        int32(ihdr, 4, h);
        ihdr[8] = 8;   // bits
        ihdr[9] = (byte) (ch == 4 ? 6 : 2);   // RGB or RGBA
        chunk(out, "IHDR", ihdr);
        chunk(out, "IDAT", z.toByteArray());
        chunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    private static void chunk(ByteArrayOutputStream out, String type, byte[] data) throws IOException {
        byte[] len = new byte[4];
        int32(len, 0, data.length);
        out.write(len);
        byte[] t = type.getBytes("US-ASCII");
        out.write(t);
        out.write(data);
        CRC32 crc = new CRC32();
        crc.update(t);
        crc.update(data);
        byte[] c = new byte[4];
        int32(c, 0, (int) crc.getValue());
        out.write(c);
    }

    private static void int32(byte[] b, int o, int v) {
        b[o] = (byte) (v >>> 24);
        b[o + 1] = (byte) (v >>> 16);
        b[o + 2] = (byte) (v >>> 8);
        b[o + 3] = (byte) v;
    }
}
