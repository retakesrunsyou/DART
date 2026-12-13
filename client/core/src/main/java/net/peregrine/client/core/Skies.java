package net.peregrine.client.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * DART Client's custom skies: the Milky Way, northern lights, a meteor shower, a black hole and
 * shooting stars, with a real sun by day and a detailed moon in its phase. Each sky is a short list
 * of textured four-sided pieces on the sky dome, already animated: the aurora's curtains ripple,
 * meteors fly, the black hole's disk swirls. A version adapter only has to draw the list, in order,
 * with the camera at the centre, after Minecraft's sky and before the world.
 *
 * Kept cheap: the parts that don't move between frames (the dark dome, the Milky Way and about a
 * thousand stars, each a tiny point of light where a real-looking star would be) are built once and
 * only rebuilt when the sky turns, at most once a game tick; each frame just fades them. Pictures
 * are sized for what they cover on screen, never full-sky photos.
 */
public final class Skies {

    /** One textured piece: four corners (directions times RADIUS, camera at 0), their UVs, a tint. */
    public static final class Quad {
        public String texture;
        public final float[] xyz = new float[12];
        public final float[] uv = new float[8];
        public int argb;
        int base;   // the colour at full strength, for pieces that are kept between frames

        Quad(String texture) {
            this.texture = texture;
        }
    }

    public static final String[] OWN = {"Milky Way", "Northern lights", "Meteor shower", "Black hole", "Shooting stars"};
    /** Every sky in the list: the built ones, then the painted ones (SkyArt). */
    public static final String[] NAMES = concat(OWN, SkyArt.NAMES);

    private static String[] concat(String[] a, String[] b) {
        String[] r = java.util.Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    /** The painted sky chosen (index into SkyArt.NAMES), or -1. */
    public static int painted() {
        int s = sky;
        return s >= OWN.length ? s - OWN.length : -1;
    }
    public static final float RADIUS = 100f;
    public static final String T = "peregrine-client:textures/sky/";

    private Skies() {
    }

    // ------------------------------------------------------------------ settings, set by the module

    public static volatile int sky = -1;            // index into NAMES, -1 = off (vanilla sky)
    public static volatile float brightness = 1f;
    public static volatile float speed = 1f;
    public static volatile boolean daytime;         // also show it during the day (faded)
    public static volatile boolean moon = true;     // a detailed moon, in its real phase
    public static volatile boolean sun = true;      // a real sun by day (Minecraft's square one is hidden)
    public static volatile boolean clouds = true;   // thin night clouds drifting low in the sky
    public static volatile boolean turning;         // the stars turn with the time of day (off: they stay put)
    public static volatile int moonPhase;           // 0 full .. 4 new .. 7, from the world's day
    public static volatile long day;                // the world's day: the stars shift a little each night
    public static volatile float weather;           // 0 clear .. 1 full rain: clouds hide the sky

    /**
     * Turns a picture's name into a texture id. The module sets this to load the pictures
     * straight from DART Client's own files, so no resource pack can replace them; without it,
     * the pictures' resource ids are used.
     */
    public static volatile java.util.function.Function<String, String> loader;
    /** Published by CustomSky once the selected painted sky has finished uploading. */
    public static volatile String[] paintedParts;
    private static final java.util.Map<String, String> ids = new java.util.HashMap<String, String>();

    static String tex(String name) {
        java.util.function.Function<String, String> l = loader;
        if (l == null) {
            return T + name;
        }
        String id = ids.get(name);
        if (id == null) {
            id = l.apply(name);
            if (id == null) {
                id = T + name;
            }
            ids.put(name, id);
        }
        return id;
    }

    /** Every picture a sky uses, to load ahead of time. */
    public static final String[] TEXTURES = {"white.png", "horizon.png", "star.png", "point.png", "sun.png", "sunglow.png", "milkyway.png",
        "aurora.png", "meteor.png", "train.png", "blackhole.png", "clouds.png", "moonglow.png",
        "moon_0.png", "moon_1.png", "moon_2.png", "moon_3.png", "moon_4.png", "moon_5.png", "moon_6.png", "moon_7.png"};

    // ------------------------------------------------------------------ building a frame

    private static final List<Quad> pool = new ArrayList<Quad>();
    private static final List<Quad> frame = new ArrayList<Quad>();
    private static int used;

    /** The pieces kept between frames, and what they were built for. */
    private static final List<Quad> fixed = new ArrayList<Quad>();
    private static String fixedKey = "";
    private static boolean toFixed;

    private static Quad quad(String tex) {
        if (toFixed) {
            Quad q = new Quad(tex);
            fixed.add(q);
            return q;
        }
        Quad q;
        if (used < pool.size()) {
            q = pool.get(used);
            q.texture = tex;
        } else {
            q = new Quad(tex);
            pool.add(q);
        }
        used++;
        return q;
    }

    /** How much of the custom sky shows at this time of day (0 by day unless "daytime"). */
    public static float visibility(long worldTime) {
        float t = (worldTime % 24000L + 24000L) % 24000L;
        // night is about 13000-23000: fade in over dusk, out over dawn
        float night;
        if (t >= 13500 && t <= 22500) {
            night = 1f;
        } else if (t > 12000 && t < 13500) {
            night = (t - 12000) / 1500f;
        } else if (t > 22500 && t < 24000) {
            night = (24000 - t) / 1500f;
        } else {
            night = 0f;
        }
        night = night * night * (3 - 2 * night);
        return daytime ? 0.35f + 0.65f * night : night;
    }

    /**
     * The pieces to draw this frame, back to front. ms: a clock in milliseconds (for animation);
     * worldTime: the world's time of day (the stars turn with it). Empty when no sky is chosen or
     * it's daytime. The list and its pieces are reused next frame: copy anything you keep.
     */
    public static List<Quad> build(long ms, long worldTime) {
        used = 0;
        int which = sky;
        List<Quad> out = frame;
        out.clear();
        if (which < 0) {
            return out;
        }
        float clear = 1f - Math.max(0f, Math.min(1f, weather));
        float night = visibility(worldTime);
        int art = which - OWN.length;
        if (art >= 0) {
            painted(art, night, clear, worldTime, ms);
            for (int i = 0; i < used; i++) {
                out.add(pool.get(i));
            }
            return out;
        }
        float vis = night * Math.max(0f, Math.min(2f, brightness)) * clear;
        double secs = ms / 1000.0 * Math.max(0.05f, speed);
        // the real sky for someone at 40° north: it turns once a Minecraft day, and starts each
        // night two hours further on, so different constellations come round over the nights
        Sky f = new Sky(worldTime, day);
        now = f;

        if (vis > 0.004f) {
            String key = which + "|" + (turning ? worldTime + "|" + day : "still") + "|" + (loader != null);
            if (!key.equals(fixedKey)) {
                fixed.clear();
                toFixed = true;
                try {
                    // a dark, slightly blue dome over Minecraft's own sky
                    int zen = which == 3 ? 0x020208 : which == 1 ? 0x020611 : 0x02040B;
                    int hor = which == 3 ? 0x0C0A1A : which == 1 ? 0x07182A : 0x0A1226;
                    dome(out, zen, hor, 1f);
                    // airglow: the faint green light of the upper air, low all round
                    glowRing(tex("horizon.png"), Math.toRadians(-6), Math.toRadians(24), argb(which == 1 ? 0.5f : 0.38f, which == 1 ? 0x1E5A3A : 0x173322));
                    // the Milky Way, then the stars over it, where they are in the real sky
                    celestial(f, tex("milkyway.png"), which == 0 ? 1f : 0.8f);
                    stars(f);
                } finally {
                    toFixed = false;
                }
                for (Quad q : fixed) {
                    q.base = q.argb;
                }
                fixedKey = key;
            }
            for (Quad q : fixed) {
                q.argb = fade(q.base, vis);
                out.add(q);
            }
            twinkles(f, vis, secs);
        }
        if (sun) {
            sun(worldTime, clear);
        }
        if (moon && which != 3) {
            // the moon shows whenever it's up, more strongly as the sky darkens
            moon(clear * (0.55f + 0.45f * night) * Math.max(0.6f, Math.min(1.4f, brightness)), worldTime);
        }
        if (vis > 0.004f) {
            switch (which) {
                case 1:
                    aurora(vis, secs);
                    break;
                case 2:
                    meteors(vis, ms, true);
                    break;
                case 3:
                    blackHole(vis, secs);
                    break;
                case 4:
                case 0:
                    meteors(vis, ms, false);
                    break;
                default:
                    break;
            }
            if (clouds) {
                clouds(vis, secs, which);
            }
        }
        for (int i = 0; i < used; i++) {
            out.add(pool.get(i));
        }
        return out;
    }

    /** Live stars over a painted night sky: direction, size and twinkle speed, made once per sky. */
    private static double[][] liveStars;
    private static int liveStarsFor = -1;
    static final int LIVE_STARS = 48;
    private static final double[] NEBULA_AXIS = norm(new double[] {0.3, 0.9, 0.3});
    private static final double[] CRIMSON_AXIS = norm(new double[] {0.5, 0.8, -0.3});
    private static final double[] CYAN_AXIS = norm(new double[] {-0.4, 0.7, 0.6});

    /**
     * A painted sky, each moving its own way: night skies turn slowly; nebulas have a second
     * layer of glowing gas flowing over the first; cloudy skies have clouds drifting past; and
     * the newer skies have something of their own alive in them (a planet, an eclipse,
     * lightning, moons). Over it all, stars twinkle and now and then one shoots. Parts not
     * painted yet are left out (they're painted in the background, the first time).
     */
    private static void painted(int art, float night, float clear, long worldTime, long ms) {
        boolean day = SkyArt.DAY[art];
        float vis = (day ? 1f : night) * Math.max(0f, Math.min(1.5f, brightness)) * (0.25f + 0.75f * clear);
        double secs = ms / 1000.0 * Math.max(0.05f, speed);
        if (vis > 0.004f) {
            String[] ids = paintedParts;
            if (ids == null) {
                return;
            }
            // night skies turn slowly (once every 40 minutes at normal speed); day skies stay put
            double turn = day ? 0 : secs * Math.PI * 2 / 2400.0;
            double ct = Math.cos(turn), st = Math.sin(turn);
            int a = Math.round(Math.min(1f, vis) * 255) << 24;
            cube(ids, 0, ct, st, null, 0, a | 0xFFFFFF);
            if (SkyArt.WISPS[art]) {
                // the gas flows: its layer turns round another axis, at its own pace, breathing a little
                double[] axis = art == 1 ? CRIMSON_AXIS : art == 7 ? CYAN_AXIS : NEBULA_AXIS;
                double flow = secs * (art == 1 ? 0.006 : art == 7 ? -0.005 : 0.004) + Math.sin(secs * 0.05) * 0.025;
                float breathe = 0.68f + 0.10f * (float) Math.sin(secs * (art == 1 ? 0.28 : 0.18));
                cube(ids, SkyArt.WISP0, ct, st, axis, flow, argb(Math.min(1f, vis) * breathe, 0xFFFFFF));
            }
            if (!day || art == 9 || art == 11) {
                twinkleOver(art, vis * (art == 11 ? 0.6f : 1f), secs, ct, st);
            }
            alive(art, ids, vis, secs, ms, ct, st, worldTime);
            if (clouds && SkyArt.CLOUDS[art]) {
                // the clouds drift slowly round the sky (the band itself turns, so its picture never wraps)
                double drift = secs * Math.PI * 2 * (art == 10 ? 0.006 : 0.0016);
                int segs = 48;
                for (int k = 0; k < segs; k++) {
                    double a0 = Math.PI * 2 * k / segs + drift, a1 = Math.PI * 2 * (k + 1) / segs + drift;
                    double u0 = (double) k / segs, u1 = (double) (k + 1) / segs;
                    strip(ids[SkyArt.BAND], dir(a0, SkyArt.CLOUD_TOP), dir(a0, SkyArt.CLOUD_LOW), dir(a1, SkyArt.CLOUD_LOW),
                            dir(a1, SkyArt.CLOUD_TOP), u0, u1, 0f, 1f, argb(Math.min(1f, vis), 0xFFFFFF));
                }
            }
        }
        if (moon && !day && art != 8) {
            moon(clear * (0.55f + 0.45f * night) * Math.max(0.6f, Math.min(1.4f, brightness)), worldTime);
        }
    }

    /** Six faces (base or gas layer) round the camera: turned about the vertical, then about axis by angle. */
    private static void cube(String[] ids, int first, double ct, double st, double[] axis, double angle, int argb) {
        double cAngle = Math.cos(angle), sAngle = Math.sin(angle);
        for (int f = 0; f < 6; f++) {
            double[][] fc = SkyArt.FACES[f];
            double[] c = fc[0], r = fc[1], u = fc[2];
            Quad q = quad(ids[first + f]);
            // Neighbouring faces share exact vertices. Overlap would blend the sky
            // twice along an edge, especially when the base is translucent at dawn.
            for (int i = 0; i < 4; i++) {
                int side = i == 0 || i == 3 ? -1 : 1;
                int up = i < 2 ? 1 : -1;
                double[] pt = spin(c[0] + r[0] * side + u[0] * up, c[1] + r[1] * side + u[1] * up,
                        c[2] + r[2] * side + u[2] * up, ct, st);
                if (axis != null) {
                    turnAbout(pt, axis, cAngle, sAngle);
                }
                corner(q, i, pt, side < 0 ? 0f : 1f, up > 0 ? 0f : 1f);
            }
            q.argb = argb;
        }
    }

    /** Rotates p in place around a unit axis (Rodrigues). */
    private static void turnAbout(double[] p, double[] axis, double c, double s) {
        double x = p[0], y = p[1], z = p[2];
        double kx = axis[0], ky = axis[1], kz = axis[2];
        double along = (kx * x + ky * y + kz * z) * (1 - c);
        p[0] = x * c + (ky * z - kz * y) * s + kx * along;
        p[1] = y * c + (kz * x - kx * z) * s + ky * along;
        p[2] = z * c + (kx * y - ky * x) * s + kz * along;
    }

    /** What lives in each painted sky. */
    private static void alive(int art, String[] ids, float vis, double secs, long ms, double ct, double st, long worldTime) {
        float v = Math.min(1f, vis);
        switch (art) {
            case 0:
            case 7: {   // a bright core in the gas glowing brighter and dimmer
                double[] core = spin(-0.35, 0.62, 0.7, ct, st);
                float pulse = 0.5f + 0.5f * (float) Math.sin(secs * 0.4);
                billboard(quad(tex("sunglow.png")), norm(core), 0.42, 0, argb(v * (0.035f + 0.035f * pulse), art == 7 ? 0xA3CCC4 : 0xCBB498));
                meteors(vis, ms, false);
                break;
            }
            case 1: {   // embers rising slowly through the red gas
                for (int i = 0; i < 12; i++) {
                    double ph = Fx(i), sp = 0.004 + 0.006 * Fx(i + 40);
                    double el = Math.asin(Math.min(0.98, ((ph + secs * sp) % 1.0) * 1.1 - 0.05));
                    double az = Fx(i + 80) * Math.PI * 2 + Math.sin(secs * 0.1 + i) * 0.05;
                    float fade = (float) Math.sin(Math.max(0, Math.min(1, (ph + secs * sp) % 1.0)) * Math.PI);
                    billboard(quad(tex("point.png")), spin3(dir(az, el), ct, st), 0.008 + 0.007 * Fx(i + 3), 0,
                            argb(v * fade * 0.65f, i % 3 == 0 ? 0xE4B28B : 0xC16E4D));
                }
                meteors(vis, ms, false);
                break;
            }
            case 2: {   // the galaxy's heart breathing
                float pulse = 0.5f + 0.5f * (float) Math.sin(secs * 0.3);
                double[] core = norm(spin(0.02, 0.35, 0.94, ct, st));
                billboard(quad(tex("sunglow.png")), core, 0.7, 0, argb(v * (0.1f + 0.1f * pulse), 0xFFE2B8));
                meteors(vis, ms, false);
                break;
            }
            case 3: {   // a comet now and then, crawling across
                double cyc = 40, k = (secs % cyc) / cyc;
                int n = (int) (secs / cyc);
                if (k < 0.6) {
                    double q = k / 0.6;
                    double az0 = Fx(n) * Math.PI * 2, el = Math.toRadians(25 + 35 * Fx(n + 9));
                    double az = az0 + q * 0.9;
                    float a = (float) Math.sin(q * Math.PI);
                    double[] head = spin3(dir(az, el + Math.sin(q * Math.PI) * 0.05), ct, st);
                    billboard(quad(tex("sunglow.png")), head, 0.05, 0, argb(v * a * 0.9f, 0xCFE8FF));
                    for (int i = 1; i <= 8; i++) {
                        double[] tail = spin3(dir(az - i * 0.03, el + Math.sin(q * Math.PI) * 0.05 + i * 0.006), ct, st);
                        billboard(quad(tex("point.png")), tail, 0.03 * (1 - i / 10.0), 0, argb(v * a * 0.5f * (1 - i / 9f), 0xA8D0FF));
                    }
                }
                meteors(vis, ms, false);
                break;
            }
            case 4:
            case 5: {   // rays of light fanning from the low sun, turning very slowly
                double sunAz = Math.atan2(-0.96, -0.2), sunEl = art == 5 ? 0.09 : 0.035;
                for (int i = 0; i < 9; i++) {
                    double ang = -1.2 + 2.4 * i / 8 + Math.sin(secs * 0.05 + i) * 0.04;
                    float a = (float) (0.05 + 0.05 * Math.sin(secs * 0.3 + i * 1.7)) * v;
                    double[] base = dir(sunAz, sunEl);
                    double[] tip = dir(sunAz + Math.sin(ang) * 0.6, sunEl + Math.cos(ang) * 0.5 + 0.1);
                    double[] side = dir(sunAz + Math.sin(ang) * 0.6 + 0.04, sunEl + Math.cos(ang) * 0.5 + 0.1);
                    Quad q = quad(tex("horizon.png"));
                    corner(q, 0, tip, 0, 0);
                    corner(q, 1, base, 0, 1);
                    corner(q, 2, base, 1, 1);
                    corner(q, 3, side, 1, 0);
                    q.argb = argb(a, art == 5 ? 0xFFF1D6 : 0xFFD27A);
                }
                break;
            }
            case 6:
                meteors(vis, ms, false);
                break;
            case 8: {
                ringedPlanet(ids[SkyArt.FEATURE], v, secs, ct, st);
                meteors(vis, ms, false);
                break;
            }
            case 9: {   // the eclipse: the corona turning, a second one the other way, a glow breathing behind
                double[] at = dir(Math.toRadians(200), Math.toRadians(34));
                float pulse = 0.5f + 0.5f * (float) Math.sin(secs * 0.6);
                // the wide outer corona breathes (drawn under the sharp one, whose black moon covers the middle)
                billboard(quad(ids[SkyArt.FEATURE]), at, 0.5 + 0.03 * pulse, -secs * 0.01, argb(v * (0.35f + 0.25f * pulse), 0xFFD0A0));
                billboard(quad(ids[SkyArt.FEATURE]), at, 0.38, secs * 0.015, argb(v, 0xFFFFFF));
                break;
            }
            case 10: {   // lightning: the sky flashes, a bolt cracks down somewhere low
                long period = 6500;
                long n = ms / period;
                long into = ms % period;
                long when = (long) (Fx((int) n) * 3000);
                long since = into - when;
                if (since >= 0 && since < 420) {
                    float f = since < 60 ? 1f : since < 120 ? 0.3f : since < 180 ? 0.8f : (float) (1 - (since - 180) / 240.0);
                    f = Math.max(0, f);
                    int flash = argb(v * f * 0.28f, 0xC8D8FF);
                    String white = tex("white.png");
                    for (int fc = 0; fc < 6; fc++) {
                        double[][] F = SkyArt.FACES[fc];
                        Quad q = quad(white);
                        corner(q, 0, new double[] {F[0][0] - F[1][0] + F[2][0], F[0][1] - F[1][1] + F[2][1], F[0][2] - F[1][2] + F[2][2]}, 0, 0);
                        corner(q, 1, new double[] {F[0][0] + F[1][0] + F[2][0], F[0][1] + F[1][1] + F[2][1], F[0][2] + F[1][2] + F[2][2]}, 1, 0);
                        corner(q, 2, new double[] {F[0][0] + F[1][0] - F[2][0], F[0][1] + F[1][1] - F[2][1], F[0][2] + F[1][2] - F[2][2]}, 1, 1);
                        corner(q, 3, new double[] {F[0][0] - F[1][0] - F[2][0], F[0][1] - F[1][1] - F[2][1], F[0][2] - F[1][2] - F[2][2]}, 0, 1);
                        q.argb = flash;
                    }
                    if (since < 260) {
                        double az = Fx((int) n + 5) * Math.PI * 2;
                        double[] top = dir(az, Math.toRadians(32)), bottom = dir(az, Math.toRadians(-1));
                        double[] side = dir(az + 0.06, Math.toRadians(32)), side2 = dir(az + 0.06, Math.toRadians(-1));
                        Quad q = quad(ids[SkyArt.FEATURE]);
                        corner(q, 0, top, 0, 0);
                        corner(q, 1, bottom, 0, 1);
                        corner(q, 2, side2, 1, 1);
                        corner(q, 3, side, 1, 0);
                        q.argb = argb(v * Math.min(1f, f * 1.4f), 0xFFFFFF);
                    }
                }
                break;
            }
            case 11: {   // two moons on slow arcs, motes of light rising
                double t1 = secs * 0.006, t2 = secs * 0.0045 + 2;
                double[] m1 = dir(Math.toRadians(60) + Math.sin(t1) * 0.5, Math.toRadians(40) + Math.cos(t1) * 0.12);
                double[] m2 = dir(Math.toRadians(150) + Math.sin(t2) * 0.4, Math.toRadians(22) + Math.cos(t2) * 0.08);
                billboard(quad(ids[SkyArt.FEATURE]), m1, 0.16, 0.4, argb(v, 0xBFF6EE));
                billboard(quad(ids[SkyArt.FEATURE]), m2, 0.09, -0.8, argb(v * 0.95f, 0xFFC4E1));
                for (int i = 0; i < 30; i++) {
                    double ph = Fx(i + 300), sp = 0.003 + 0.004 * Fx(i + 340);
                    double life = (ph + secs * sp) % 1.0;
                    double el = Math.asin(Math.min(0.95, life * 0.6));
                    double az = Fx(i + 380) * Math.PI * 2;
                    billboard(quad(tex("star.png")), dir(az, el), 0.014, secs * 0.3 + i, argb(v * (float) Math.sin(life * Math.PI) * 0.8f,
                            i % 2 == 0 ? 0xBFFFF4 : 0xFFD3EC));
                }
                break;
            }
            default:
                break;
        }
    }

    /** A repeatable random 0..1. */
    private static double Fx(int i) {
        int h = i * 0x9E3779B1 + 0x7F4A7C15;
        h ^= h >>> 15;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        return (h & 0xFFFFFF) / (double) 0xFFFFFF;
    }

    private static double[] spin3(double[] d, double c, double s) {
        return spin(d[0], d[1], d[2], c, s);
    }

    private static double[] norm(double[] v) {
        double l = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        return new double[] {v[0] / l, v[1] / l, v[2] / l};
    }

    private static double[] spin(double x, double y, double z, double c, double s) {
        return new double[] {x * c - z * s, y, x * s + z * c};
    }

    /** The live stars: placed once per sky (more along its bright band), turning with it, each twinkling at its own pace. */
    private static void twinkleOver(int art, float vis, double secs, double ct, double st) {
        if (liveStarsFor != art || liveStars == null) {
            Random r = new Random(0xC0FFEEL + art * 7919L);
            liveStars = new double[LIVE_STARS][];
            for (int i = 0; i < LIVE_STARS; i++) {
                double az = r.nextDouble() * Math.PI * 2, el = Math.asin(0.05 + r.nextDouble() * 0.95);
                double[] d = dir(az, el);
                double mag = Math.pow(r.nextDouble(), 2.2);           // mostly faint, a few bright
                liveStars[i] = new double[] {d[0], d[1], d[2], mag, 2 + r.nextDouble() * 5, r.nextDouble() * 100,
                    STAR_COLORS[r.nextInt(STAR_COLORS.length)]};
            }
            liveStarsFor = art;
        }
        String tex = tex("star.png");
        for (int i = 0; i < LIVE_STARS; i++) {
            double[] s = liveStars[i];
            double[] d = spin(s[0], s[1], s[2], ct, st);
            double h = 1 - Math.max(0, d[1]);
            double tw = 1 - (0.08 + 0.25 * h * h * h) * (0.5 + 0.5 * Math.sin(secs * s[4] + s[5]));
            float al = (float) ((0.12 + 0.64 * s[3]) * tw) * Math.min(1f, vis);
            double size = Math.toRadians(0.20 + 0.62 * s[3]);
            billboard(quad(tex), d, size, 0, argb(al, (int) s[6]));
        }
    }

    /** A colour with its alpha scaled by k. */
    private static int fade(int argb, float k) {
        int a = Math.round((argb >>> 24) * Math.max(0f, Math.min(1f, k)));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    // ------------------------------------------------------------------ geometry helpers

    /**
     * The real sky's position: converts right ascension and declination to a direction in the
     * game (x east, y up, z south), for an observer at 40° north. Local sidereal time follows the
     * world's clock: at midnight on day 0 it's 18h30, Sagittarius (the Milky Way's core) due south.
     */
    private static Sky now;

    static final class Sky {
        static final double LAT = Math.toRadians(40);
        final double lst;

        Sky(long worldTime, long day) {
            if (!turning) {
                // still: the Milky Way arched high across the sky (Cygnus overhead), as on a summer night
                lst = Math.toRadians(20.3 * 15);
                return;
            }
            double t = ((worldTime % 24000L) + 24000L) % 24000L;
            lst = (t - 18000) / 24000.0 * Math.PI * 2 + Math.toRadians(18.5 * 15) + Math.floorMod(day, 12L) * Math.toRadians(2 * 15);
        }

        double[] local(double ra, double dec) {
            double h = lst - ra;
            double cd = Math.cos(dec), sd = Math.sin(dec), sl = Math.sin(LAT), cl = Math.cos(LAT);
            double up = sl * sd + cl * cd * Math.cos(h);
            double north = cl * sd - sl * cd * Math.cos(h);
            double east = -cd * Math.sin(h);
            return new double[] {east, up, -north};
        }
    }

    /** A direction from azimuth (0 = north, clockwise) and elevation, in radians. */
    static double[] dir(double az, double el) {
        double ce = Math.cos(el);
        return new double[] {Math.sin(az) * ce, Math.sin(el), -Math.cos(az) * ce};
    }

    private static void corner(Quad q, int i, double[] d, float u, float v) {
        corner(q, i, d[0], d[1], d[2], u, v);
    }

    private static void corner(Quad q, int i, double x, double y, double z, float u, float v) {
        q.xyz[i * 3] = (float) (x * RADIUS);
        q.xyz[i * 3 + 1] = (float) (y * RADIUS);
        q.xyz[i * 3 + 2] = (float) (z * RADIUS);
        q.uv[i * 2] = u;
        q.uv[i * 2 + 1] = v;
    }

    private static int argb(float a, int rgb) {
        int al = Math.round(Math.max(0f, Math.min(1f, a)) * 255);
        return (al << 24) | (rgb & 0xFFFFFF);
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] add(double[] c, double[] u, double su, double[] v, double sv) {
        return new double[] {c[0] + u[0] * su + v[0] * sv, c[1] + u[1] * su + v[1] * sv, c[2] + u[2] * su + v[2] * sv};
    }

    /** Two directions at right angles to d, for building things round a point in the sky. */
    private static double[][] tangents(double[] d) {
        double[] up = Math.abs(d[1]) > 0.95 ? new double[] {1, 0, 0} : new double[] {0, 1, 0};
        double[] u = norm(cross(up, d));
        double[] v = norm(cross(d, u));
        return new double[][] {u, v};
    }

    // ------------------------------------------------------------------ layers

    /** The dark dome: one colour all over, then a soft glow of the horizon colour rising from below. */
    private static void dome(List<Quad> out, int zenith, int horizon, float vis) {
        int segs = 24;
        for (int r = 0; r < 6; r++) {
            double e0 = Math.toRadians(-90 + 30.0 * r), e1 = Math.toRadians(-90 + 30.0 * (r + 1));
            for (int s = 0; s < segs; s++) {
                double a0 = Math.PI * 2 * s / segs, a1 = Math.PI * 2 * (s + 1) / segs;
                Quad q = quad(tex("white.png"));
                corner(q, 0, dir(a0, e1), 0, 0);
                corner(q, 1, dir(a0, e0), 0, 1);
                corner(q, 2, dir(a1, e0), 1, 1);
                corner(q, 3, dir(a1, e1), 1, 0);
                q.argb = argb(vis, zenith);
            }
        }
        // the glow: from 10° below the horizon (solid) up to 55° (gone)
        double lo = Math.toRadians(-10), hi = Math.toRadians(55);
        for (int s = 0; s < segs; s++) {
            double a0 = Math.PI * 2 * s / segs, a1 = Math.PI * 2 * (s + 1) / segs;
            Quad q = quad(tex("horizon.png"));
            corner(q, 0, dir(a0, hi), 0, 0);
            corner(q, 1, dir(a0, lo), 0, 1);
            corner(q, 2, dir(a1, lo), 1, 1);
            corner(q, 3, dir(a1, hi), 1, 0);
            q.argb = argb(vis, horizon);
        }
    }

    /** A ring of a vertical gradient round the whole horizon, from elevation lo (solid) to hi (gone). */
    private static void glowRing(String tex, double lo, double hi, int argb) {
        int segs = 24;
        for (int s = 0; s < segs; s++) {
            double a0 = Math.PI * 2 * s / segs, a1 = Math.PI * 2 * (s + 1) / segs;
            Quad q = quad(tex);
            corner(q, 0, dir(a0, hi), 0, 0);
            corner(q, 1, dir(a0, lo), 0, 1);
            corner(q, 2, dir(a1, lo), 1, 1);
            corner(q, 3, dir(a1, hi), 1, 0);
            q.argb = argb;
        }
    }

    /**
     * A strip piece whose picture scrolls sideways (u can run past 1): split where the picture
     * wraps, so every piece's UVs stay within 0..1 (textures here don't repeat by themselves).
     * Corners: a0/a1 along the top (v = vTop), b0/b1 along the bottom.
     */
    private static void strip(String tex, double[] a0, double[] b0, double[] b1, double[] a1, double u0, double u1,
                              float vTop, float vBot, int argb) {
        double base = Math.floor(u0);
        u0 -= base;
        u1 -= base;
        if (u1 <= 1.0 + 1e-6) {
            Quad q = quad(tex);
            corner(q, 0, a0, (float) u0, vTop);
            corner(q, 1, b0, (float) u0, vBot);
            corner(q, 2, b1, (float) Math.min(1, u1), vBot);
            corner(q, 3, a1, (float) Math.min(1, u1), vTop);
            q.argb = argb;
            return;
        }
        double k = (1 - u0) / (u1 - u0);
        double[] am = lerp(a0, a1, k), bm = lerp(b0, b1, k);
        strip(tex, a0, b0, bm, am, u0, 1.0, vTop, vBot, argb);
        strip(tex, am, bm, b1, a1, 0.0, u1 - 1.0, vTop, vBot, argb);
    }

    /** The Moon where Minecraft has it (rising in the east at dusk, high at midnight), in its phase. */
    private static void moon(float vis, long worldTime) {
        double t = (worldTime % 24000L + 24000L) % 24000L;
        double phi = (t - 12000) / 24000.0 * Math.PI * 2;      // 0 east at dusk, up at midnight
        double[] d = norm(new double[] {Math.cos(phi), Math.sin(phi), 0.18});
        if (d[1] < -0.08 || vis <= 0.004f) {
            return;
        }
        vis *= smooth((float) ((d[1] + 0.08) / 0.12));   // sinks behind the horizon gently
        int ph = Math.floorMod(moonPhase, 8);
        float lit = (float) (0.5 + 0.5 * Math.cos(ph / 8.0 * Math.PI * 2));   // 1 full .. 0 new
        double size = Math.toRadians(6.5);
        // a soft halo, brighter the fuller it is
        billboard(quad(tex("moonglow.png")), d, size * 4.5, 0, argb(vis * 0.35f * (0.15f + 0.85f * lit), 0xC8D6FF));
        billboard(quad(tex("moon_" + ph + ".png")), d, size, Math.PI, argb(vis, 0xFFFFFF));
    }

    private static float smooth(float x) {
        x = Math.max(0f, Math.min(1f, x));
        return x * x * (3 - 2 * x);
    }

    /**
     * The Sun where Minecraft has it (up in the east at dawn, overhead at noon): a bright disc,
     * warmer and dimmer as it nears the horizon, in a wide soft glow. Hidden by rain.
     */
    private static void sun(long worldTime, float clear) {
        double t = (worldTime % 24000L + 24000L) % 24000L;
        double phi = t / 24000.0 * Math.PI * 2;                // 0 east at dawn, up at noon
        double[] d = norm(new double[] {Math.cos(phi), Math.sin(phi), -0.12});
        if (d[1] < -0.1 || clear <= 0.01f) {
            return;
        }
        float up = smooth((float) ((d[1] + 0.1) / 0.16));
        float low = (float) Math.pow(1 - Math.max(0, Math.min(1, d[1] / 0.45)), 2.2);   // 1 at the horizon
        int disc = mix(0xFFFFFF, 0xFFB068, low);
        int glow = mix(0xFFF4DC, 0xFF9A4A, low);
        float a = up * clear;
        double size = Math.toRadians(7.5);
        billboard(quad(tex("sunglow.png")), d, size * 9, 0, argb(a * (0.38f + 0.22f * low), glow));
        billboard(quad(tex("sunglow.png")), d, size * 3.2, 0, argb(a * 0.55f, glow));
        billboard(quad(tex("sun.png")), d, size, 0, argb(a * (1f - 0.15f * low), disc));
    }

    // ------------------------------------------------------------------ the stars
    // About a thousand stars, made up once but laid out like the real sky's: crowded along the
    // Milky Way, many faint ones and few bright ones, in the colours real stars have (blue-white
    // to orange). Each is a small soft point; they dim and redden near the horizon. The brightest
    // real ones (BRIGHT, below) are drawn on top and twinkle.

    static final int STAR_COUNT = 560;
    /** ra, dec (radians), magnitude, colour per star. */
    private static final int[] STAR_COLORS = {0xCFDDFF, 0xDDE6FF, 0xF2F4FF, 0xF2F4FF, 0xFFF6EA, 0xFFF1DE, 0xFFE4C6, 0xFFD6B0, 0xFFC79C};
    static final double[][] STARS = makeStars();

    static double[][] makeStars() {
        Random r = new Random(0x5EED5L);
        double[][] out = new double[STAR_COUNT][];
        // the north pole of the galaxy (RA 192.86°, Dec 27.13°): stars crowd near the plane at right angles to it
        double gra = Math.toRadians(192.859), gdec = Math.toRadians(27.128);
        int n = 0;
        while (n < STAR_COUNT) {
            double ra = r.nextDouble() * Math.PI * 2;
            double dec = Math.asin(r.nextDouble() * 2 - 1);
            double sinB = Math.sin(dec) * Math.sin(gdec) + Math.cos(dec) * Math.cos(gdec) * Math.cos(ra - gra);
            double b = Math.toDegrees(Math.asin(sinB));
            if (r.nextDouble() > 0.32 + 0.68 * Math.exp(-(b * b) / (2 * 16.0 * 16.0))) {
                continue;
            }
            // many more faint stars than bright ones (about 2.8x more per magnitude)
            double lo = 2.3, hi = 5.3, k = 0.45;
            double mag = lo + Math.log10(1 + r.nextDouble() * (Math.pow(10, k * (hi - lo)) - 1)) / k;
            out[n++] = new double[] {ra, dec, mag, STAR_COLORS[r.nextInt(STAR_COLORS.length)]};
        }
        return out;
    }

    private static void stars(Sky f) {
        String tex = tex("point.png");
        for (double[] s : STARS) {
            double[] d = f.local(s[0], s[1]);
            if (d[1] < -0.03) {
                continue;
            }
            double flux = Math.pow(10, -0.4 * (s[2] - 2.3));          // 1 for the brightest here
            float air = smooth((float) ((d[1] + 0.03) / 0.30));        // fainter through thick air near the horizon
            float a = (float) Math.min(1, 0.30 + 0.75 * Math.sqrt(flux)) * (0.35f + 0.65f * air);
            double size = Math.toRadians(0.34 + 0.40 * Math.pow(flux, 0.35));
            int col = mix((int) s[3], 0xFFD2A8, (1 - air) * 0.5f);
            billboard(quad(tex), d, size, 0, argb(a, col));
        }
    }

    /** Thin clouds low round the sky, drifting slowly; they pass in front of everything else. */
    private static void clouds(float vis, double secs, int which) {
        int segs = 48;
        double lo = Math.toRadians(-4), hi = Math.toRadians(20);
        double drift = secs * 0.0025;
        float a = vis * (which == 3 ? 0.35f : 0.5f);
        for (int s = 0; s < segs; s++) {
            double a0 = Math.PI * 2 * s / segs, a1 = Math.PI * 2 * (s + 1) / segs;
            double u0 = s / (double) segs * 2 + drift, u1 = (s + 1) / (double) segs * 2 + drift;
            strip(tex("clouds.png"), dir(a0, hi), dir(a0, lo), dir(a1, lo), dir(a1, hi), u0, u1, 0f, 1f, argb(a, 0xFFFFFF));
        }
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int g = Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return (r << 16) | (g << 8) | bl;
    }

    /** A picture of the whole sky (right ascension across, declination down) on a sphere, where the real sky is. */
    private static void celestial(Sky f, String tex, float vis) {
        int segs = 36, rows = 18;
        for (int r = 0; r < rows; r++) {
            double d0 = Math.toRadians(90 - 180.0 * r / rows), d1 = Math.toRadians(90 - 180.0 * (r + 1) / rows);
            float v0 = r / (float) rows, v1 = (r + 1) / (float) rows;
            for (int s = 0; s < segs; s++) {
                double a0 = Math.PI * 2 * s / segs, a1 = Math.PI * 2 * (s + 1) / segs;
                double[] p00 = f.local(a0, d0), p01 = f.local(a0, d1), p11 = f.local(a1, d1), p10 = f.local(a1, d0);
                if (p00[1] < -0.2 && p01[1] < -0.2 && p11[1] < -0.2 && p10[1] < -0.2) {
                    continue;  // all below the ground
                }
                Quad q = quad(tex);
                float u0 = s / (float) segs, u1 = (s + 1) / (float) segs;
                corner(q, 0, p00, u0, v0);
                corner(q, 1, p01, u0, v1);
                corner(q, 2, p11, u1, v1);
                corner(q, 3, p10, u1, v0);
                q.argb = argb(vis, 0xFFFFFF);
            }
        }
    }

    /** The brightest real stars (RA hours, Dec degrees, magnitude, colour): they get a soft glow and twinkle. */
    private static final double[][] BRIGHT = {
        {6.752, -16.716, -1.46, 0xE1EAFF}, // Sirius
        {6.399, -52.696, -0.74, 0xE8EEFF}, // Canopus
        {14.660, -60.834, -0.27, 0xFFF6EE}, // Rigil Kentaurus
        {14.261, 19.182, -0.05, 0xFFE7D4}, // Arcturus
        {18.616, 38.784, 0.03, 0xE1EAFF}, // Vega
        {5.278, 45.998, 0.08, 0xFFF3E9}, // Capella
        {5.242, -8.202, 0.13, 0xDFE9FF}, // Rigel
        {7.655, 5.225, 0.34, 0xFCFAFF}, // Procyon
        {1.629, -57.237, 0.46, 0xDAE6FF}, // Achernar
        {5.919, 7.407, 0.50, 0xFFD9BA}, // Betelgeuse
        {14.064, -60.373, 0.61, 0xD7E4FF}, // Hadar
        {19.846, 8.868, 0.76, 0xECF1FF}, // Altair
        {12.443, -63.099, 0.76, 0xD6E3FF}, // Acrux
        {4.599, 16.509, 0.86, 0xFFE0C7}, // Aldebaran
        {16.490, -26.432, 0.96, 0xFFDABB}, // Antares
        {13.420, -11.161, 0.97, 0xD7E4FF}, // Spica
        {7.755, 28.026, 1.14, 0xFFEDDE}, // Pollux
        {22.961, -29.622, 1.16, 0xE5ECFF}, // Fomalhaut
        {20.690, 45.280, 1.25, 0xE5ECFF}, // Deneb
        {12.795, -59.689, 1.25, 0xD7E4FF}, // Mimosa
        {10.140, 11.967, 1.35, 0xDCE7FF}, // Regulus
        {6.977, -28.972, 1.50, 0xD8E4FF}, // Adhara
        {7.577, 31.888, 1.58, 0xE2EBFF}, // Castor
        {17.560, -37.104, 1.62, 0xD7E4FF}, // Shaula
        {12.519, -57.113, 1.63, 0xFFDFC4}, // Gacrux
        {5.419, 6.350, 1.64, 0xD7E4FF}, // Bellatrix
        {5.438, 28.608, 1.65, 0xDBE6FF}, // Elnath
        {9.220, -69.717, 1.68, 0xE4ECFF}, // Miaplacidus
        {5.604, -1.202, 1.69, 0xD9E5FF}, // Alnilam
        {22.137, -46.961, 1.73, 0xDBE6FF}, // Alnair
        {5.679, -1.943, 1.77, 0xD8E4FF}, // Alnitak
        {12.900, 55.960, 1.77, 0xE0E9FF}, // Alioth
        {11.062, 61.751, 1.79, 0xFFEBDB}, // Dubhe
        {3.405, 49.861, 1.79, 0xFFFEFB}, // Mirfak
        {7.140, -26.393, 1.84, 0xFFF7EF}, // Wezen
        {18.403, -34.385, 1.85, 0xDFE9FF}, // Kaus Australis
        {17.622, -42.998, 1.86, 0xFAF9FF}, // Sargas
        {8.375, -59.510, 1.86, 0xFFE6D1}, // Avior
        {13.792, 49.313, 1.86, 0xD9E5FF}, // Alkaid
        {5.992, 44.947, 1.90, 0xE4ECFF}, // Menkalinan
        {16.811, -69.028, 1.91, 0xFFE2CB}, // Atria
        {6.629, 16.399, 1.93, 0xE1EAFF}, // Alhena
        {20.427, -56.735, 1.94, 0xD8E5FF}, // Peacock
        {8.745, -54.708, 1.96, 0xE3EBFF}, // Alsephina
        {2.530, 89.264, 1.98, 0xFFF9F4}, // Polaris
        {6.378, -17.956, 1.98, 0xD7E4FF}, // Mirzam
        {9.460, -8.659, 1.98, 0xFFE2CB}, // Alphard
        {2.120, 23.462, 2.00, 0xFFE9D7}, // Hamal
        {10.333, 19.842, 2.01, 0xFFE9D8}, // Algieba
        {0.727, -17.987, 2.04, 0xFFECDD}, // Diphda
        {18.921, -26.297, 2.05, 0xDBE6FF}, // Nunki
        {1.162, 35.621, 2.05, 0xFFDFC5}, // Mirach
        {14.111, -36.370, 2.06, 0xFFECDE}, // Menkent
        {0.140, 29.091, 2.06, 0xDCE7FF}, // Alpheratz
        {22.711, -46.885, 2.07, 0xFFDEC4}, // Tiaki
        {17.582, 12.560, 2.08, 0xE8EEFF}, // Rasalhague
        {14.845, 74.156, 2.08, 0xFFE1C9}, // Kochab
        {5.796, -9.670, 2.09, 0xD9E5FF}, // Saiph
        {2.065, 42.330, 2.10, 0xFFE3CE}, // Almach
        {3.136, 40.956, 2.12, 0xDFE9FF}, // Algol
    };

    private static void twinkles(Sky f, float vis, double secs) {
        for (int i = 0; i < BRIGHT.length; i++) {
            double[] s = BRIGHT[i];
            double[] d = f.local(Math.toRadians(s[0] * 15), Math.toRadians(s[1]));
            if (d[1] < -0.02) {
                continue;  // set
            }
            double flux = Math.pow(10, -0.4 * (s[2] - 1.0));
            // stars twinkle more low down, where their light crosses more air
            double low = Math.pow(1 - Math.max(0, d[1]), 3);
            double amp = 0.06 + 0.40 * low;
            double ph = i * 12.9898;
            float tw = (float) (1 - amp * (0.5 + 0.5 * Math.sin(secs * (5 + i % 7) + ph)) * (0.6 + 0.4 * Math.sin(secs * 13.1 + ph * 2)));
            float a = (float) Math.min(1, 0.25 + 0.35 * Math.pow(flux, 0.5)) * tw;
            double size = Math.toRadians(0.5 + 0.75 * Math.pow(Math.min(flux, 12), 0.35));
            billboard(quad(tex("star.png")), d, size, 0, argb(vis * a, (int) s[3]));
        }
    }

    private static final int PLANET_RING_SEGMENTS = 48;
    private static final double[][] PLANET_RING = new double[PLANET_RING_SEGMENTS + 1][];

    static {
        double c = Math.cos(RingedPlanet.TILT), s = Math.sin(RingedPlanet.TILT);
        for (int i = 0; i < PLANET_RING_SEGMENTS; i++) {
            double angle = i * Math.PI * 2 / PLANET_RING_SEGMENTS;
            double across = Math.cos(angle), away = Math.sin(angle);
            PLANET_RING[i] = new double[] {c * across - s * RingedPlanet.OPENING * away,
                s * across + c * RingedPlanet.OPENING * away, RingedPlanet.DEPTH * away};
        }
        PLANET_RING[PLANET_RING_SEGMENTS] = PLANET_RING[0];
    }

    private static void ringedPlanet(String atlas, float vis, double secs, double ct, double st) {
        double az = Math.toRadians(115) + Math.sin(secs * 0.01) * 0.03;
        double el = Math.toRadians(24) + Math.sin(secs * 0.013) * 0.01;
        double[] at = spin3(dir(az, el), ct, st);
        double[][] axes = tangents(at);
        double roll = Math.sin(secs * 0.02) * 0.045;
        double c = Math.cos(roll), s = Math.sin(roll);
        double[] right = add(new double[3], axes[0], c, axes[1], s);
        double[] up = add(new double[3], axes[0], -s, axes[1], c);
        double orbit = secs * 0.043 + 0.55;
        double away = Math.sin(orbit);
        double moonDepth = 1 + 0.38 * away;
        double[] satellite = moon ? add(new double[] {at[0] * moonDepth, at[1] * moonDepth, at[2] * moonDepth},
                right, 0.46 * Math.cos(orbit), up, 0.18 * away) : null;
        int tint = argb(vis, 0xFFFFFF);

        if (satellite != null && away >= 0) {
            planetMoon(satellite, moonDepth, vis);
        }
        // The sky uses painter's order. The two half-rings meet at the globe's centre depth.
        int half = PLANET_RING_SEGMENTS / 2;
        planetRing(atlas, at, right, up, 0, half, tint);
        double h = RingedPlanet.GLOBE_HALF;
        Quad globe = quad(atlas);
        planetCorner(globe, 0, at, right, up, -h, h, 1, 0, 0);
        planetCorner(globe, 1, at, right, up, -h, -h, 1, 0, 1);
        planetCorner(globe, 2, at, right, up, h, -h, 1, 0.5f, 1);
        planetCorner(globe, 3, at, right, up, h, h, 1, 0.5f, 0);
        globe.argb = tint;
        planetRing(atlas, at, right, up, half, PLANET_RING_SEGMENTS, tint);
        if (satellite != null && away < 0) {
            planetMoon(satellite, moonDepth, vis);
        }
    }

    private static void planetMoon(double[] at, double depth, float vis) {
        billboard(quad(tex("moon_0.png")), norm(at), 0.047 / depth, 0.13, argb(vis * 0.9f, 0xCFD8DF));
    }

    private static void planetRing(String atlas, double[] at, double[] right, double[] up, int start, int end, int tint) {
        for (int i = start; i < end; i++) {
            double[] a = PLANET_RING[i], b = PLANET_RING[i + 1];
            float v0 = i / (float) PLANET_RING_SEGMENTS, v1 = (i + 1f) / PLANET_RING_SEGMENTS;
            Quad q = quad(atlas);
            planetRingCorner(q, 0, at, right, up, a, RingedPlanet.INNER_RING, 0.5f, v0);
            planetRingCorner(q, 1, at, right, up, a, RingedPlanet.OUTER_RING, 1, v0);
            planetRingCorner(q, 2, at, right, up, b, RingedPlanet.OUTER_RING, 1, v1);
            planetRingCorner(q, 3, at, right, up, b, RingedPlanet.INNER_RING, 0.5f, v1);
            q.argb = tint;
        }
    }

    private static void planetRingCorner(Quad q, int i, double[] at, double[] right, double[] up,
                                         double[] orbit, double radius, float u, float v) {
        planetCorner(q, i, at, right, up, orbit[0] * radius, orbit[1] * radius, 1 + orbit[2] * radius, u, v);
    }

    private static void planetCorner(Quad q, int i, double[] at, double[] right, double[] up,
                                     double x, double y, double depth, float u, float v) {
        corner(q, i, at[0] * depth + right[0] * x + up[0] * y, at[1] * depth + right[1] * x + up[1] * y,
                at[2] * depth + right[2] * x + up[2] * y, u, v);
    }

    /** A square picture facing you at direction d, `size` radians across, turned by `rot`. */
    private static void billboard(Quad q, double[] d, double size, double rot, int argb) {
        double[][] t = tangents(d);
        double c = Math.cos(rot) * size / 2, s = Math.sin(rot) * size / 2;
        double[] u = {t[0][0] * c + t[1][0] * s, t[0][1] * c + t[1][1] * s, t[0][2] * c + t[1][2] * s};
        double[] v = {-t[0][0] * s + t[1][0] * c, -t[0][1] * s + t[1][1] * c, -t[0][2] * s + t[1][2] * c};
        corner(q, 0, norm(add(d, u, -1, v, 1)), 0, 0);
        corner(q, 1, norm(add(d, u, -1, v, -1)), 0, 1);
        corner(q, 2, norm(add(d, u, 1, v, -1)), 1, 1);
        corner(q, 3, norm(add(d, u, 1, v, 1)), 1, 0);
        q.argb = argb;
    }

    // ------------------------------------------------------------------ northern lights

    private static void aurora(float vis, double t) {
        String haze = tex("sunglow.png");
        for (int i = 0; i < 4; i++) {
            double centre = Math.toRadians(-75 + i * 43);
            double lo = centre - 0.66, hi = centre + 0.66;
            float fade = (float) (0.10 + 0.022 * Math.sin(t * 0.2 + i));
            strip(haze, dir(lo, 0.70), dir(lo, -0.25), dir(hi, -0.25), dir(hi, 0.70), 0, 1, 0, 1,
                    argb(vis * fade, 0x48C986));
        }
        String texture = tex("aurora.png");
        int segments = 28;
        for (double[] curtain : CURTAINS) {
            double start = curtain[0], span = curtain[1], low = curtain[2], high = curtain[3], phase = curtain[4];
            float pulse = (float) (0.84 + 0.16 * Math.sin(t * 0.35 + phase));
            double[][] left = new double[3][3], right = new double[3][3];
            curtainSection(left, start, span, low, high, 0, t, phase);
            for (int s = 0; s < segments; s++) {
                double x0 = s / (double) segments, x1 = (s + 1) / (double) segments;
                curtainSection(right, start, span, low, high, x1, t, phase);
                double mid = (x0 + x1) * 0.5;
                double edge = Math.min(1, Math.min(mid, 1 - mid) / 0.16);
                edge = edge * edge * (3 - 2 * edge);
                double wave = 0.72 + 0.18 * Math.sin(mid * 12 - t * 0.65 + phase)
                        + 0.10 * Math.sin(mid * 25 + t * 0.94 + phase * 3);
                double u0 = x0 * 1.6 + t * 0.012 + phase, u1 = x1 * 1.6 + t * 0.012 + phase;
                int tint = argb((float) (vis * pulse * edge * wave * curtain[5]), 0xFFFFFF);
                strip(texture, left[2], left[1], right[1], right[2], u0, u1, 0f, 0.48f, tint);
                strip(texture, left[1], left[0], right[0], right[1], u0, u1, 0.48f, 1f, tint);
                double[][] swap = left;
                left = right;
                right = swap;
            }
        }
    }

    private static final double[][] CURTAINS = {
        {Math.toRadians(-95), Math.toRadians(90), Math.toRadians(8), Math.toRadians(37), 4.4, 0.70},
        {Math.toRadians(-40), Math.toRadians(110), Math.toRadians(16), Math.toRadians(55), 2.1, 0.83},
        {Math.toRadians(-70), Math.toRadians(150), Math.toRadians(10), Math.toRadians(46), 0.0, 1.0},
    };

    private static double curtainLift(double x, double t, double phase) {
        return 0.12 * Math.sin(x * 4.3 + t * 0.16 + phase) + 0.035 * Math.sin(x * 13 - t * 0.4 + phase);
    }

    /** Project the two closest curtains onto the small settings viewport. */
    public static void previewAurora(Draw d, String texture, int x, int y, int w, int h, float t, float brightness) {
        d.texture(T + "sunglow.png", x, y, w, h, 0, 0, 1, 1, argb(0.24f * brightness, 0x48C986));
        if (!d.supportsQuads()) {
            d.texture(texture, x, y, w, h, 0, 0, 1, 1, argb(brightness, 0xFFFFFF));
            return;
        }
        int count = Math.min(28, Math.max(12, w / 6));
        for (int layer = 0; layer < 2; layer++) {
            double phase = 1.55 + 3.1 * layer;
            float top = y + h * (0.07f + 0.16f * layer);
            float lean = w * (layer == 0 ? 0.13f : -0.09f);
            float left = (float) curtainLift(0, t, phase) * h;
            for (int i = 0; i < count; i++) {
                float a = i / (float) count, b = (i + 1f) / count;
                float right = (float) curtainLift(b, t, phase) * h;
                float u = 0.12f + 0.09f * (float) Math.sin(t * 0.19f + phase);
                float pulse = (float) (0.82 + 0.18 * Math.sin(a * 12 - t * 0.65 + phase));
                float alpha = pulse * brightness * (layer == 0 ? 0.65f : 0.95f);
                d.textureQuad(texture, x + (a * 1.3f - 0.15f) * w, top + left,
                        1.3f * w / count, right - left, lean, h * 0.65f,
                        u + a * 0.76f, 0, u + b * 0.76f, 1, argb(alpha, 0xFFFFFF));
                left = right;
            }
        }
    }

    private static void curtainSection(double[][] points, double start, double span, double low, double high,
                                       double x, double t, double phase) {
        double fold = x * 11 - t * 0.33 + phase;
        double sway = Math.sin(fold);
        double az = start + span * x + 0.12 * Math.sin(x * 6 + t * 0.22 + phase) + 0.065 * sway;
        double lift = curtainLift(x, t, phase);
        double lean = 0.09 * Math.sin(x * 3.6 - t * 0.19 + phase) + 0.04 * sway;
        double depth = 1 + 0.07 * Math.cos(fold);
        curtainVertex(points[0], az, low + lift, depth);
        curtainVertex(points[1], az + lean * 0.35, low * 0.48 + high * 0.52 + lift, depth + 0.03 * sway);
        curtainVertex(points[2], az + lean, high + lift + 0.12 * Math.sin(x * 2.7 - t * 0.11 + phase), depth + 0.10 * sway);
    }

    private static void curtainVertex(double[] point, double az, double elevation, double distance) {
        double ground = Math.cos(elevation) * distance;
        point[0] = Math.sin(az) * ground;
        point[1] = Math.sin(elevation) * distance;
        point[2] = -Math.cos(az) * ground;
    }

    // ------------------------------------------------------------------ meteors and shooting stars

    private static final class Meteor {
        double[] from, to;
        long start;
        long life;
        float bright;
        int color;
        boolean fireball;   // a bright one that leaves a glowing trail behind for a few seconds
    }

    private static final List<Meteor> trains = new ArrayList<Meteor>();
    /** Real meteor colours: mostly white, some green (magnesium), some orange (sodium), a few blue. */
    private static final int[] METEOR_COLORS = {0xFFFFFF, 0xFFFFFF, 0xFFFFFF, 0xC8FFD8, 0xFFDDB0, 0xD8E4FF};

    private static final List<Meteor> meteors = new ArrayList<Meteor>();
    private static long nextMeteor;
    private static final Random rnd = new Random();

    private static void meteors(float vis, long ms, boolean shower) {
        if (ms >= nextMeteor) {
            Meteor m = new Meteor();
            // a shower all comes from one point: the Perseids' radiant in Perseus (RA 3h12m, Dec +58°)
            double[] radiant = now != null ? now.local(Math.toRadians(48), Math.toRadians(58)) : dir(Math.toRadians(40), Math.toRadians(62));
            if (radiant[1] < 0.15) {
                radiant = dir(Math.toRadians(40), Math.toRadians(35));
            }
            double[] start;
            if (shower) {
                start = norm(add(radiant, tangents(radiant)[0], (rnd.nextDouble() - 0.5) * 0.9, tangents(radiant)[1], (rnd.nextDouble() - 0.5) * 0.9));
            } else {
                start = dir(rnd.nextDouble() * Math.PI * 2, Math.toRadians(30 + rnd.nextDouble() * 45));
            }
            double[] away = shower ? norm(new double[] {start[0] - radiant[0], start[1] - radiant[1], start[2] - radiant[2]})
                    : norm(new double[] {rnd.nextDouble() - 0.5, -0.4 - rnd.nextDouble() * 0.4, rnd.nextDouble() - 0.5});
            double len = shower ? 0.25 + rnd.nextDouble() * 0.35 : 0.45 + rnd.nextDouble() * 0.35;
            m.from = start;
            m.to = norm(add(start, away, len, away, 0));
            m.start = ms;
            m.life = shower ? 500 + rnd.nextInt(700) : 900 + rnd.nextInt(700);
            m.bright = shower ? 0.6f + rnd.nextFloat() * 0.4f : 1f;
            m.color = METEOR_COLORS[rnd.nextInt(METEOR_COLORS.length)];
            m.fireball = rnd.nextFloat() < (shower ? 0.08f : 0.25f);
            if (m.fireball) {
                m.bright = 1f;
                m.life += 300;
            }
            meteors.add(m);
            long gap = shower ? 120 + rnd.nextInt(650) : 2500 + rnd.nextInt(6000);
            nextMeteor = ms + Math.round(gap / Math.max(0.2f, speed));
        }
        for (int i = meteors.size() - 1; i >= 0; i--) {
            Meteor m = meteors.get(i);
            float k = (ms - m.start) / (float) m.life;
            if (k >= 1f || k < 0f) {
                if (m.fireball && k >= 1f) {   // its trail lingers
                    m.start = ms;
                    m.life = 3500 + rnd.nextInt(2500);
                    trains.add(m);
                }
                meteors.remove(i);
                continue;
            }
            // head moves from `from` to `to`; the tail trails behind, longest mid-flight
            double head = k, tail = Math.max(0, k - 0.35 - 0.2 * Math.sin(Math.PI * k));
            double[] h = norm(lerp(m.from, m.to, head)), tl = norm(lerp(m.from, m.to, tail));
            float fade = (float) (Math.sin(Math.PI * Math.min(1, k * 1.15)));
            double width = Math.toRadians(m.fireball ? 1.5 : 0.9);
            streak(quad(tex("meteor.png")), tl, h, width, argb(vis * fade * m.bright, m.color));
            if (m.fireball) {   // a flare round its head
                billboard(quad(tex("star.png")), h, Math.toRadians(3.0 + 2.0 * Math.sin(Math.PI * k)), k * 3, argb(vis * fade * 0.9f, m.color));
            }
        }
        for (int i = trains.size() - 1; i >= 0; i--) {
            Meteor m = trains.get(i);
            float k = (ms - m.start) / (float) m.life;
            if (k >= 1f || k < 0f) {
                trains.remove(i);
                continue;
            }
            float a = (float) Math.pow(1 - k, 1.6) * 0.55f;
            streak(quad(tex("train.png")), m.from, m.to, Math.toRadians(0.7 + 2.2 * k), argb(vis * a, 0xB8FFD0));
        }
        if (trains.size() > 12) {
            trains.subList(0, trains.size() - 12).clear();
        }
        if (meteors.size() > 40) {
            meteors.subList(0, meteors.size() - 40).clear();
        }
    }

    private static double[] lerp(double[] a, double[] b, double t) {
        return new double[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }

    /** A streak from tail to head, `width` radians wide, facing you. */
    private static void streak(Quad q, double[] tail, double[] head, double width, int argb) {
        double[] mid = norm(lerp(tail, head, 0.5));
        double[] along = norm(new double[] {head[0] - tail[0], head[1] - tail[1], head[2] - tail[2]});
        double[] side = norm(cross(mid, along));
        double w = width / 2;
        corner(q, 0, norm(add(tail, side, w, side, 0)), 0, 0);
        corner(q, 1, norm(add(tail, side, -w, side, 0)), 0, 1);
        corner(q, 2, norm(add(head, side, -w, side, 0)), 1, 1);
        corner(q, 3, norm(add(head, side, w, side, 0)), 1, 0);
        q.argb = argb;
    }

    // ------------------------------------------------------------------ the black hole
    // blackhole.png is a 4 x 3 grid of frames from a ray-traced simulation (tools/blackhole_raytrace.py):
    // one third of a turn of the swirling disk, looping. Frames are cross-faded for smooth motion.

    static final int BH_FRAMES = 12, BH_COLS = 4, BH_ROWS = 3;
    private static final float BH_PAD_U = 0.5f / 2560f, BH_PAD_V = 0.5f / 1920f;

    public static void previewBlackHole(Draw d, int x, int y, int w, int h, float seconds) {
        int size = Math.min(w - 4, h - 4);
        if (size <= 0) {
            return;
        }
        float position = (seconds * 1.25f) % BH_FRAMES;
        int first = (int) position;
        int left = x + (w - size) / 2, top = y + (h - size) / 2;
        previewBlackHoleFrame(d, left, top, size, first, 255);
        int nextAlpha = Math.round((position - first) * 255);
        if (nextAlpha > 0) {
            previewBlackHoleFrame(d, left, top, size, (first + 1) % BH_FRAMES, nextAlpha);
        }
    }

    private static void previewBlackHoleFrame(Draw d, int x, int y, int size, int frame, int alpha) {
        float u = (frame % BH_COLS) / (float) BH_COLS, v = (frame / BH_COLS) / (float) BH_ROWS;
        d.texture(T + "blackhole.png", x, y, size, size, u + BH_PAD_U, v + BH_PAD_V,
                u + 1f / BH_COLS - BH_PAD_U, v + 1f / BH_ROWS - BH_PAD_V, Theme.withAlpha(0xFFFFFF, alpha));
    }

    private static void blackHole(float vis, double t) {
        double[] c = dir(Math.toRadians(200), Math.toRadians(30));
        double size = Math.toRadians(46);          // the whole frame, edge to edge
        double pos = (t * 1.25) % BH_FRAMES;       // about 10 seconds a loop
        int f0 = (int) Math.floor(pos), f1 = (f0 + 1) % BH_FRAMES;
        float w = (float) (pos - f0);
        // a slight tilt, so the disk isn't perfectly level with the horizon
        double rot = Math.toRadians(-8);
        frame(c, size, rot, f0, vis);
        if (w > 0.01f) {
            frame(c, size, rot, f1, vis * w);
        }
    }

    private static void frame(double[] c, double size, double rot, int f, float a) {
        Quad q = quad(tex("blackhole.png"));
        billboard(q, c, size, rot, argb(a, 0xFFFFFF));
        float u0 = (f % BH_COLS) / (float) BH_COLS + BH_PAD_U, v0 = (f / BH_COLS) / (float) BH_ROWS + BH_PAD_V;
        float du = 1f / BH_COLS - 2 * BH_PAD_U, dv = 1f / BH_ROWS - 2 * BH_PAD_V;
        for (int i = 0; i < 4; i++) {
            q.uv[i * 2] = u0 + q.uv[i * 2] * du;
            q.uv[i * 2 + 1] = v0 + q.uv[i * 2 + 1] * dv;
        }
    }
}
