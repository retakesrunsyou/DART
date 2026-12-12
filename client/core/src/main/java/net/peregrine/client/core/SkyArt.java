package net.peregrine.client.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

/**
 * DART Client's painted skies. Each one is a whole sky round the camera, painted by this code
 * (nothing from anywhere else) onto the six faces of a cube, so it joins up with no seams.
 * They're painted once, in the background, the first time a sky is chosen, and kept in
 * DART Client's folder after that: the mod itself carries no big pictures.
 *
 * Directions are the game's: x east, y up, z south. The sunset glow sits in the west, where
 * Minecraft's sun goes down.
 */
public final class SkyArt {

    /** The painted skies, after Skies' own ones in the sky list. */
    public static final String[] NAMES = {"Nebula", "Crimson void", "Galaxy core", "Deep space", "Sunset", "Pastel dawn",
        "Moonlit clouds", "Cyan drift", "Ringed planet", "Eclipse", "Thunderstorm", "Alien twilight"};
    /** Skies with a layer of clouds that drifts across them (painted on its own, as a band round the horizon). */
    public static final boolean[] CLOUDS = {false, false, false, false, true, true, true, false, false, false, true, false};
    /** The cloud band's size: round the horizon, and from just under it up to CLOUD_TOP. */
    public static final int BAND_W = 2048, BAND_H = 512;
    public static final double CLOUD_TOP = Math.toRadians(42), CLOUD_LOW = Math.toRadians(-4);
    /** Skies that look right by day too (shown all day, not only at night). */
    public static final boolean[] DAY = {false, false, false, false, true, true, false, false, false, true, true, true};
    /** Skies with a second layer of glowing gas (its own six faces) that flows over the first. */
    public static final boolean[] WISPS = {true, true, false, false, false, false, false, true, false, false, false, false};
    /** Parts of a painted sky: 0..5 its faces, 6 the cloud band, 7..12 the gas layer's faces, 13 its picture (planet, corona...). */
    public static final int BAND = 6, WISP0 = 7, FEATURE = 13;
    /** The skies with a picture of their own drawn live (planet, eclipse, lightning, moons). */
    public static boolean feature(int sky) {
        return sky >= 8;
    }
    /** Paint version: bump when the art changes, so saved copies are painted again. */
    static final int VERSION = 6;

    public static boolean hasPart(int sky, int part) {
        return part >= 0 && part < 6 || part == BAND && CLOUDS[sky]
                || part >= WISP0 && part < FEATURE && WISPS[sky] || part == FEATURE && feature(sky);
    }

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

    public static String previewName(int sky) {
        return "preview_" + VERSION + "_" + sky + ".png";
    }

    public static String previewFeatureName(int sky) {
        return "preview_feature_" + VERSION + "_" + sky + ".png";
    }

    /** Paint a small panorama from the same sky and cloud colours used in the world. */
    public static void paintPreview(int sky, Path file) throws IOException {
        final int width = 576, height = 144;
        byte[] rgb = new byte[width * height * 3];
        float[] color = new float[3];
        float[] cloud = new float[4];
        double[] cx = new double[width], cz = new double[width];
        for (int i = 0; i < width; i++) {
            double longitude = (i + 0.5) * (2 * Math.PI / width);
            cx[i] = Math.cos(longitude);
            cz[i] = Math.sin(longitude);
        }
        for (int j = 0; j < height; j++) {
            double latitude = Math.toRadians(63 - (j + 0.5) * 69 / height);
            double y = Math.sin(latitude), r = Math.cos(latitude);
            boolean paintClouds = CLOUDS[sky] && latitude >= CLOUD_LOW && latitude <= CLOUD_TOP;
            for (int i = 0; i < width; i++) {
                double x = cx[i] * r, z = cz[i] * r;
                sample(sky, x, y, z, color);
                if (paintClouds) {
                    java.util.Arrays.fill(cloud, 0f);
                    clouds(sky, x, y, z, cloud);
                    float opacity = Math.min(1f, Math.max(0f, cloud[3]));
                    for (int channel = 0; channel < 3; channel++) {
                        color[channel] += (cloud[channel] - color[channel]) * opacity;
                    }
                }
                int offset = (j * width + i) * 3;
                for (int channel = 0; channel < 3; channel++) {
                    rgb[offset + channel] = (byte) Math.max(0, Math.min(255, Math.round(toSrgb(color[channel]) * 255)));
                }
            }
        }
        Files.createDirectories(file.getParent());
        if (feature(sky)) {
            int featureWidth = sky == 10 ? 48 : 192;
            byte[] pixels = feature(sky, featureWidth, 192);
            writePreview(file.resolveSibling(previewFeatureName(sky)), png(pixels, featureWidth, 192, 4));
        }
        writePreview(file, png(rgb, width, height));
    }

    private static void writePreview(Path file, byte[] bytes) throws IOException {
        Path temporary = Files.createTempFile(file.getParent(), "sky-preview-", ".png");
        try {
            Files.write(temporary, bytes);
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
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
        // pictures from an older painter are never used again: free the space
        try (java.nio.file.DirectoryStream<Path> old = Files.newDirectoryStream(dir, "painted_*.png")) {
            for (Path o : old) {
                if (!o.getFileName().toString().startsWith("painted_" + VERSION + "_")) {
                    Files.deleteIfExists(o);
                }
            }
        } catch (IOException ignored) {
            // not important
        }
        java.util.List<Integer> parts = new java.util.ArrayList<Integer>();
        for (int f = 0; f <= FEATURE; f++) {
            if (hasPart(sky, f) && !Files.isRegularFile(dir.resolve(fileName(sky, f)))) {
                parts.add(f);
            }
        }
        if (parts.isEmpty()) {
            return;
        }
        int threads = Runtime.getRuntime().availableProcessors() >= 6 ? 2 : 1;
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "DART Client sky painter");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
        try {
            java.util.List<java.util.concurrent.Future<?>> all = new java.util.ArrayList<java.util.concurrent.Future<?>>();
            for (final int face : parts) {
                all.add(pool.submit(() -> {
                    Path out = dir.resolve(fileName(sky, face));
                    if (Files.exists(out)) {
                        return null;
                    }
                    byte[] png;
                    if (face == BAND) {
                        png = png(band(sky), BAND_W, BAND_H, 4);
                    } else if (face >= WISP0 && face < FEATURE) {
                        int n = faceSize(face - WISP0, size) / 2;
                        png = png(wisps(sky, face - WISP0, n), n, n, 4);
                    } else if (face == FEATURE) {
                        int fw = sky == 10 ? 256 : 1024, fh = sky == 10 ? 1024 : 1024;
                        png = png(feature(sky, fw, fh), fw, fh, 4);
                    } else {
                        png = png(face(sky, face, faceSize(face, size)), faceSize(face, size), faceSize(face, size), 3);
                    }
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
            case 0: nebula(x, y, z, out, NEBULA, 11); break;
            case 1: nebula(x, y, z, out, CRIMSON, 23); break;
            case 2: galaxy(x, y, z, out); break;
            case 3: deepSpace(x, y, z, out); break;
            case 4: sunset(x, y, z, out, false); break;
            case 5: sunset(x, y, z, out, true); break;
            case 6: moonlit(x, y, z, out); break;
            case 7: nebula(x, y, z, out, CYAN, 37); break;
            case 8: planetSky(x, y, z, out); break;
            case 9: eclipseSky(x, y, z, out); break;
            case 10: stormSky(x, y, z, out); break;
            default: alienSky(x, y, z, out); break;
        }
    }

    private static final float[][] NEBULA = {lin(0x060B15), lin(0x42728D), lin(0x82516A), lin(0xCEA984)};
    private static final float[][] CRIMSON = {lin(0x0D070B), lin(0x6A2D32), lin(0xA35439), lin(0xC08D6A)};
    private static final float[][] CYAN = {lin(0x051017), lin(0x2E6570), lin(0x37638B), lin(0x80B5AE)};

    /** 1 while painting the gas layer: only the bright wisps and cores, no dark base or stars. */
    private static final ThreadLocal<int[]> LAYER = ThreadLocal.withInitial(() -> new int[1]);

    private static void nebula(double x, double y, double z, float[] out, float[][] palette, int s) {
        boolean layer = LAYER.get()[0] == 1;
        // domain warp: the gas curls and stretches like the real thing
        double wx = fbm(x * 1.3 + s, y * 1.3, z * 1.3, 3), wy = fbm(x * 1.3, y * 1.3 + s * 2, z * 1.3, 3);
        double wz = fbm(x * 1.3, y * 1.3, z * 1.3 + s * 3, 3);
        double px = x * 1.8 + wx * 1.1, py = y * 1.8 + wy * 1.1, pz = z * 1.8 + wz * 1.1;
        // the nebula lies along a broad band across the sky; away from it space is nearly black
        double bx = 0.35, by = 0.8, bz = -0.45;
        double off = (x * bx + y * by + z * bz) / Math.sqrt(bx * bx + by * by + bz * bz);
        double band = Math.exp(-sq((off + fbm(x * 2 + 1, y * 2, z * 2, 3) * 0.25) / 0.37));
        double body = smooth(0.30, 0.78, fbm(px, py, pz, 5) * 0.5 + 0.5);
        // Keep the finest filaments near the lit knots instead of tracing every fold.
        double rid = 1 - Math.abs(fbm(px * 2.1 + 3, py * 2.1, pz * 2.1 - 1, 4));
        double wisp = sq(sq(rid)) * sq(rid) * smooth(0.18, 0.60, body);
        double mix = smooth(0.3, 0.7, fbm(px * 0.8 - 4, py * 0.8, pz * 0.8 + 6, 3) * 0.5 + 0.5);
        double dust = smooth(0.47, 0.70, fbm(px * 3.0 - 7, py * 3.0, pz * 3.0 + 3, 4) * 0.5 + 0.5);
        double keep = (1 - 0.72 * dust) * (0.55 + 0.45 * smooth(-0.18, 0.42, y));
        double gas = (body * 0.76 + wisp * 0.38) * band * band * keep;
        double hot = sq(body * wisp) * band * band * band * keep;
        float[] b = palette[0], k1 = palette[1], k2 = palette[2], kc = palette[3];
        if (layer) {
            // the flowing layer: just the threads of light and the hot cores
            double thread = wisp * band * band * keep;
            for (int i = 0; i < 3; i++) {
                double tint = lerp(k1[i], k2[i], mix);
                out[i] = (float) (tint * thread * 0.35 + kc[i] * hot * 0.50);
            }
            return;
        }
        for (int i = 0; i < 3; i++) {
            double tint = lerp(k1[i], k2[i], mix);
            out[i] = (float) (b[i] * (0.5 + 0.30 * band) + tint * gas + kc[i] * hot * 0.85);
        }
        stars(x, y, z, out, 0.67 - band * 0.27, s);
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

    /** One face of a sky's flowing gas layer, as RGBA: light where the wisps are, see-through elsewhere. */
    public static byte[] wisps(int sky, int f, int n) {
        byte[] rgba = new byte[n * n * 4];
        double[] c = FACES[f][0], r = FACES[f][1], u = FACES[f][2];
        float[] col = new float[3];
        LAYER.get()[0] = 1;
        try {
            for (int j = 0; j < n; j++) {
                double b = 1 - 2 * (j + 0.5) / n;
                for (int i = 0; i < n; i++) {
                    double a = 2 * (i + 0.5) / n - 1;
                    double x = c[0] + r[0] * a + u[0] * b, y = c[1] + r[1] * a + u[1] * b, z = c[2] + r[2] * a + u[2] * b;
                    double l = 1 / Math.sqrt(x * x + y * y + z * z);
                    col[0] = col[1] = col[2] = 0;
                    sample(sky, x * l, y * l, z * l, col);
                    putGlow(rgba, (j * n + i) * 4, col);
                }
            }
        } finally {
            LAYER.get()[0] = 0;
        }
        return rgba;
    }

    /** A glowing colour as RGBA for blending over: as bright as it is solid. */
    private static void putGlow(byte[] rgba, int o, float[] col) {
        double r = toSrgb(col[0]), g = toSrgb(col[1]), bl = toSrgb(col[2]);
        double a = Math.min(1, Math.max(r, Math.max(g, bl)) * 1.15);
        if (a < 1e-3) {
            return;
        }
        rgba[o] = (byte) Math.min(255, Math.round(r / a * 255));
        rgba[o + 1] = (byte) Math.min(255, Math.round(g / a * 255));
        rgba[o + 2] = (byte) Math.min(255, Math.round(bl / a * 255));
        rgba[o + 3] = (byte) Math.round(a * 255);
    }

    /** A sky's own picture, drawn live over it: the planet, the eclipse's corona, a lightning bolt, a moon. RGBA, w x h. */
    public static byte[] feature(int sky, int w, int h) {
        byte[] rgba = new byte[w * h * 4];
        for (int j = 0; j < h; j++) {
            for (int i = 0; i < w; i++) {
                double x = 2 * (i + 0.5) / w - 1, y = 1 - 2 * (j + 0.5) / h;
                int o = (j * w + i) * 4;
                switch (sky) {
                    case 8: planetPixel(x, y, rgba, o); break;
                    case 9: coronaPixel(x, y, rgba, o); break;
                    case 10: boltPixel(x, y, rgba, o); break;
                    default: moonPixel(x, y, rgba, o); break;
                }
            }
        }
        return rgba;
    }

    private static void put(byte[] rgba, int o, double r, double g, double b, double a) {
        rgba[o] = (byte) Math.max(0, Math.min(255, Math.round(r * 255)));
        rgba[o + 1] = (byte) Math.max(0, Math.min(255, Math.round(g * 255)));
        rgba[o + 2] = (byte) Math.max(0, Math.min(255, Math.round(b * 255)));
        rgba[o + 3] = (byte) Math.max(0, Math.min(255, Math.round(a * 255)));
    }

    /** A gas giant lit from the left, banded, with a thin atmosphere and wide tilted rings (front half over it). */
    private static void planetPixel(double x, double y, byte[] rgba, int o) {
        double R = 0.42;
        // rings: an ellipse tilted a little, in the plane through the planet's middle
        double tilt = 0.22, cosT = Math.cos(tilt), sinT = Math.sin(tilt);
        double rx = x * cosT + y * sinT, ry = -x * sinT + y * cosT;
        double ringR = Math.sqrt(rx * rx + (ry / 0.24) * (ry / 0.24));
        boolean front = ry < 0;   // the near half of the rings, below the middle
        double ringA = 0;
        double[] ringC = {0, 0, 0};
        if (ringR > 0.55 && ringR < 0.98) {
            double q = (ringR - 0.55) / 0.43;
            double bands = 0.55 + 0.45 * Math.sin(q * 38 + Math.sin(q * 9) * 2);
            double gap = smooth(0.6, 0.62, q) * (1 - smooth(0.66, 0.68, q));
            ringA = (0.25 + 0.65 * bands) * (1 - gap * 0.9) * smooth(0, 0.05, q) * smooth(1, 0.9, q);
            double shade = 0.75 + 0.25 * (-rx / 0.98);
            ringC = new double[] {0.86 * shade, 0.78 * shade, 0.66 * shade};
        }
        double d2 = x * x + y * y;
        if (d2 < R * R) {
            double z = Math.sqrt(R * R - d2);
            double nx = x / R, ny = y / R, nz = z / R;
            double lat = ny;
            double band = fbm(lat * 9, 0.5, 2.1, 4) * 0.5 + 0.5;
            band = 0.5 * band + 0.5 * (0.5 + 0.5 * Math.sin(lat * 22 + fbm(nx * 3, lat * 5, 1, 3) * 3));
            double r = lerp(0.62, 0.95, band), g = lerp(0.42, 0.78, band), b = lerp(0.36, 0.6, band);
            // a big storm
            double sx = nx + 0.25, sy = ny + 0.28;
            double storm = Math.exp(-(sx * sx / 0.012 + sy * sy / 0.004));
            r = lerp(r, 0.9, storm * 0.8);
            g = lerp(g, 0.45, storm * 0.8);
            b = lerp(b, 0.35, storm * 0.8);
            double light = Math.max(0, -nx * 0.75 + ny * 0.25 + nz * 0.6);
            light = 0.06 + 0.94 * Math.pow(light, 0.8);
            double rim = Math.pow(1 - nz, 3) * 0.6 * Math.max(0, -nx + 0.3);
            // the rings' shadow across it
            double shadowRy = -(x + 0.06) * sinT + (y + 0.05) * cosT;
            double shadow = Math.abs(shadowRy) < 0.02 ? 0.55 : 1;
            r = r * light * shadow + rim * 0.5;
            g = g * light * shadow + rim * 0.65;
            b = b * light * shadow + rim * 0.9;
            if (front && ringA > 0) {
                r = lerp(r, ringC[0], ringA);
                g = lerp(g, ringC[1], ringA);
                b = lerp(b, ringC[2], ringA);
            }
            double edge = smooth(R, R - 0.004, Math.sqrt(d2));
            put(rgba, o, r, g, b, edge);
            return;
        }
        // a thin glow of atmosphere just outside
        double rr = Math.sqrt(d2);
        double glow = Math.exp(-(rr - R) / 0.012) * 0.6 * Math.max(0, -x / rr + 0.4);
        double a = Math.max(ringA, glow);
        if (a > 0.003) {
            double r = ringA >= glow ? ringC[0] : 0.6, g = ringA >= glow ? ringC[1] : 0.75, b = ringA >= glow ? ringC[2] : 1.0;
            put(rgba, o, r, g, b, a);
        }
    }

    /** The eclipse: a black moon over the sun, and the corona's streamers round it. */
    private static void coronaPixel(double x, double y, byte[] rgba, int o) {
        double r = Math.sqrt(x * x + y * y), a = Math.atan2(y, x);
        double R = 0.2;
        if (r < R) {
            put(rgba, o, 0.01, 0.01, 0.015, smooth(R, R - 0.004, r));
            return;
        }
        double streak = 0.5 + 0.5 * fbm(Math.cos(a) * 3, Math.sin(a) * 3, 0.5, 4);
        streak = Math.pow(streak, 2.2) * 1.6;
        double fall = Math.exp(-(r - R) / (0.06 + 0.12 * streak));
        double inner = Math.exp(-(r - R) / 0.012) * 1.2;
        double v = Math.min(1.4, fall * (0.5 + streak) + inner);
        double warm = Math.exp(-(r - R) / 0.03);
        double cr = 1.0, cg = 0.92 - 0.12 * warm, cb = 0.82 - 0.3 * warm;
        double alpha = Math.min(1, v);
        put(rgba, o, cr, cg, cb, alpha * smooth(1, 0.85, r));
    }

    /** A lightning bolt from top to bottom: a jagged bright line with a couple of forks and a glow. */
    private static void boltPixel(double x, double y, byte[] rgba, int o) {
        double t = (1 - y) / 2;   // 0 at the top
        double path = boltX(t, 0);
        double d = Math.abs(x - path);
        double core = Math.exp(-d * d / 0.0004);
        double glow = Math.exp(-d * d / 0.02) * 0.5;
        // two forks off the main line
        for (int k = 1; k <= 2; k++) {
            double start = 0.25 + 0.25 * k;
            if (t > start && t < start + 0.3) {
                double fx = boltX(start, 0) + (t - start) * (k == 1 ? 1.4 : -1.2) + (boltX(t, k) - boltX(start, k)) * 0.6;
                double fd = Math.abs(x - fx);
                double fade = 1 - (t - start) / 0.3;
                core = Math.max(core, Math.exp(-fd * fd / 0.00025) * fade);
                glow = Math.max(glow, Math.exp(-fd * fd / 0.012) * 0.35 * fade);
            }
        }
        double v = Math.min(1, core + glow) * smooth(0, 0.04, t) * smooth(1, 0.9, t);
        put(rgba, o, 0.85, 0.9, 1.0, v);
    }

    private static double boltX(double t, int seed) {
        double x = 0;
        for (int i = 1; i <= 5; i++) {
            x += Math.sin(t * (7 + i * 5.3) + seed * 3.1 + i * 1.7) * 0.18 / i;
        }
        return x * Math.min(1, t * 6);
    }

    /** A moon (white, tinted when it's drawn): craters, lit from one side. */
    private static void moonPixel(double x, double y, byte[] rgba, int o) {
        double R = 0.9, d2 = x * x + y * y;
        if (d2 >= R * R) {
            double rr = Math.sqrt(d2), glow = Math.exp(-(rr - R) / 0.04) * 0.5;
            if (glow > 0.003) {
                put(rgba, o, 1, 1, 1, glow);
            }
            return;
        }
        double z = Math.sqrt(R * R - d2), nx = x / R, ny = y / R, nz = z / R;
        double spots = fbm(nx * 4 + 3, ny * 4, nz * 4, 5) * 0.5 + 0.5;
        double crater = smooth(0.62, 0.7, fbm(nx * 9, ny * 9 + 2, nz * 9, 3) * 0.5 + 0.5);
        double albedo = 0.75 - 0.25 * smooth(0.45, 0.7, spots) - 0.12 * crater;
        double light = Math.max(0, nx * 0.6 + ny * 0.3 + nz * 0.7);
        double v = albedo * (0.12 + 0.88 * light);
        put(rgba, o, v, v, v, smooth(R, R - 0.01, Math.sqrt(d2)));
    }

    /** Deep space with a faint haze of colour, for the ringed planet to hang in. */
    private static void planetSky(double x, double y, double z, float[] out) {
        double haze = smooth(0.45, 0.85, fbm(x * 1.5 + 9, y * 1.5, z * 1.5, 5) * 0.5 + 0.5);
        double haze2 = smooth(0.5, 0.9, fbm(x * 2.2, y * 2.2 - 4, z * 2.2, 5) * 0.5 + 0.5);
        out[0] = (float) (0.002 + 0.03 * haze2 + 0.008 * haze);
        out[1] = (float) (0.004 + 0.012 * haze2 + 0.02 * haze);
        out[2] = (float) (0.012 + 0.04 * haze + 0.03 * haze2);
        stars(x, y, z, out, 1.4, 81);
    }

    /** The sky during an eclipse: dark overhead, a sunset glow all the way round the horizon. */
    private static void eclipseSky(double x, double y, double z, float[] out) {
        double h = Math.max(-0.2, y);
        float[] zen = lin(0x060912), mid = lin(0x231A35), hor = lin(0xC4683A);
        double t1 = smooth(-0.03, 0.09, h), t2 = smooth(0.06, 0.55, h);
        for (int i = 0; i < 3; i++) {
            double v = lerp(hor[i], mid[i], t1);
            out[i] = (float) lerp(v, zen[i], t2);
        }
        if (y < 0) {
            double d = smooth(0, -0.2, y);
            float[] ground = lin(0x24121A);
            for (int i = 0; i < 3; i++) {
                out[i] = (float) lerp(out[i], ground[i], d);
            }
        }
        stars(x, y, z, out, 0.9 * smooth(0.15, 0.6, y), 91);
    }

    /** A storm overhead: low dark cloud everywhere, a lighter band at the horizon. */
    private static void stormSky(double x, double y, double z, float[] out) {
        double h = Math.max(-0.2, y);
        float[] top = lin(0x1E242E), low = lin(0x4A5563);
        double t = smooth(-0.05, 0.5, h);
        for (int i = 0; i < 3; i++) {
            out[i] = (float) lerp(low[i], top[i], t);
        }
        if (y > -0.05) {
            double k = 1 / (Math.max(0.02, y) + 0.08);
            double cx = x * k * 0.35, cz = z * k * 0.35;
            double d = fbm(cx + 1.3, 0.4, cz - 2.2, 6) * 0.5 + 0.5;
            double dark = smooth(0.35, 0.75, d);
            double lit = smooth(0.62, 0.8, fbm(cx * 2 + 5, 1.1, cz * 2, 4) * 0.5 + 0.5);
            for (int i = 0; i < 3; i++) {
                out[i] = (float) (out[i] * (1 - 0.55 * dark) + 0.05 * lit * (1 - dark));
            }
        }
        if (y < 0) {
            float[] ground = lin(0x161A20);
            double dd = smooth(0, -0.2, y);
            for (int i = 0; i < 3; i++) {
                out[i] = (float) lerp(out[i], ground[i], dd);
            }
        }
    }

    /** Another world's dusk: teal low down, magenta, then violet overhead, and a planet's ring arching across. */
    private static void alienSky(double x, double y, double z, float[] out) {
        double h = Math.max(-0.2, y);
        float[] low = lin(0x4FB8A8), mid = lin(0x8A3D73), top = lin(0x140A26);
        double t1 = smooth(-0.04, 0.35, h), t2 = smooth(0.2, 0.9, h);
        for (int i = 0; i < 3; i++) {
            out[i] = (float) lerp(lerp(low[i], mid[i], t1), top[i], t2);
        }
        // soft streaks of high cloud catching the light
        double k = 1 / (Math.max(0.03, y) + 0.1);
        double streak = smooth(0.55, 0.85, fbm(x * k * 0.25, 3.3, z * k * 1.2, 5) * 0.5 + 0.5) * smooth(0.02, 0.15, y) * smooth(0.7, 0.3, y);
        float[] sc = lin(0xFFB3C8);
        for (int i = 0; i < 3; i++) {
            out[i] = (float) lerp(out[i], sc[i], streak * 0.35);
        }
        // light shafts fanning up from the horizon
        double az = Math.atan2(x, -z);
        double shafts = Math.pow(0.5 + 0.5 * Math.sin(az * 7 + fbm(Math.cos(az), Math.sin(az), 1, 3) * 3), 8) * smooth(0.45, 0.0, h) * 0.1;
        out[0] += (float) (shafts * 0.6);
        out[1] += (float) (shafts * 0.9);
        out[2] += (float) (shafts * 0.8);
        // the ring: a thin bright band on a tilted great circle, broken into strands
        double nx = 0.25, ny = 0.55, nz = 0.8;
        double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
        double off = (x * nx + y * ny + z * nz) / nl;
        double strands = 0.6 + 0.4 * Math.sin(off * 900);
        double ring = Math.exp(-sq(off / 0.012)) * strands * smooth(-0.05, 0.1, y);
        out[0] += (float) (ring * 0.9);
        out[1] += (float) (ring * 0.8);
        out[2] += (float) (ring * 0.75);
        if (y < 0) {
            float[] ground = lin(0x123A3A);
            double dd = smooth(0, -0.2, y);
            for (int i = 0; i < 3; i++) {
                out[i] = (float) lerp(out[i], ground[i], dd);
            }
        }
        stars(x, y, z, out, 0.6 * smooth(0.4, 0.9, y), 111);
    }

    /** The clouds of a sky in a direction: colour (linear) and how solid (out[3], 0..1). */
    static void clouds(int sky, double x, double y, double z, float[] out) {
        if (sky == 10) {
            stormClouds(x, y, z, out);
            return;
        }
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

    /** Low ragged storm cloud racing past under the cloud deck. */
    private static void stormClouds(double x, double y, double z, float[] out) {
        if (y > -0.05) {
            double k = 1 / (Math.max(0.01, y) + 0.05);
            double cx = x * k * 0.6, cz = z * k * 0.6;
            double d = fbm(cx - 3, 2.2, cz + 7, 6) * 0.5 + 0.5;
            double a = smooth(0.5, 0.7, d) * smooth(Math.sin(CLOUD_TOP), Math.sin(CLOUD_TOP) - 0.15, y) * smooth(-0.05, 0.03, y);
            double v = 0.04 + 0.05 * smooth(0.6, 0.85, d);
            out[0] = (float) v;
            out[1] = (float) (v * 1.05);
            out[2] = (float) (v * 1.15);
            out[3] = (float) (a * 0.85);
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
