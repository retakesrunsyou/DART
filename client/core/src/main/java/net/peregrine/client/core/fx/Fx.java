package net.peregrine.client.core.fx;

import java.util.ArrayList;
import java.util.List;

import net.peregrine.client.core.knife.Out;

/**
 * DART Client's world effects: trails, jump circles, hit and kill effects, halos, the target
 * ring and floating motes. Everything here is glowing quads added as light, built once a frame
 * into one reused list (no garbage) and drawn by the version adapter in a single pass after
 * the world, hidden by blocks in front like anything else.
 *
 * Positions are relative to the camera (the adapter tells us where it is), so numbers stay small
 * and precise far from spawn. When no effect is on, adapters skip all of it (wanted() is false).
 */
public final class Fx {

    private Fx() {
    }

    public static final String T = "peregrine-client:textures/fx/";
    public static final String GLOW = T + "glow.png", SPARK = T + "spark.png", STAR = T + "star.png", RING = T + "ring.png",
        RING_SEG = T + "ring_seg.png", TRAIL = T + "trail.png", HALO = T + "halo.png", DIGITS = T + "digits.png",
        SHOCK = T + "shock.png", HEART = T + "heart.png", PIXEL = T + "pixel.png", BEAM = T + "beam.png", FLAKE = T + "flake.png",
        RUNE = T + "rune_ring.png", SLASH = T + "slash.png", DIGITS_SHADE = T + "digits_shade.png", LOGO = T + "logo.png", LOGO_RING = T + "logo_ring.png";

    /** Effects ask to be drawn here (the modules add themselves when made). */
    static final List<Effect> EFFECTS = new ArrayList<Effect>();

    public interface Effect {
        boolean active();

        /** Build this frame's quads. */
        void draw(Fx.Frame f);

        default void hit(Fx.Frame f, double x, double y, double z, boolean crit) {
        }

        default void kill(Fx.Frame f, double x, double y, double z, float width, float height) {
        }

        default void damage(Fx.Frame f, double x, double y, double z, float amount, boolean crit) {
        }

        default void jump(Fx.Frame f, double x, double y, double z) {
        }

        default void land(Fx.Frame f, double x, double y, double z, float fall) {
        }
    }

    public static void register(Effect e) {
        if (!EFFECTS.contains(e)) {
            EFFECTS.add(e);
        }
    }

    /** True when any effect is on (or particles are still fading out). */
    public static boolean wanted() {
        for (int i = 0; i < EFFECTS.size(); i++) {
            if (EFFECTS.get(i).active()) {
                return true;
            }
        }
        return PARTS.count > 0 || otherPlayersWanted();
    }

    public static boolean otherPlayersWanted() {
        return SharedFx.showOthers && !SharedFx.REMOTE.isEmpty();
    }

    // ------------------------------------------------------------------ what the adapter tells us

    /** One frame's view of the world. Positions are in world coordinates unless named "r" (relative). */
    public static final class Frame {
        public double camX, camY, camZ;
        public CameraProjection projection;

        public boolean visible(float x, float y, float z, float radius) {
            return projection == null || projection.visible(x, y, z, radius);
        }
        /** You: feet, size, state. */
        public double x, y, z;
        public float height = 1.8f, yaw;
        public boolean onGround, firstPerson, alive = true, sneaking, swimming, flying;
        /** Where you look (Minecraft degrees: yaw 0 = south, pitch + = down), the field of view, your main hand. */
        public float lookYaw, lookPitch, fov = 70, aspect = 16 / 9f;
        public boolean leftHanded, handHidden;
        /** Nearby players with shared effects. Reserve slots only for actual contributors. */
        public int others;
        final java.util.UUID[] oId = new java.util.UUID[32];
        final String[] oCode = new String[oId.length];

        public boolean full() {
            return others == oId.length;
        }

        public int addPlayer(java.util.UUID id) {
            if (full() || id == null) return -1;
            String code = SharedFx.REMOTE.get(id);
            if (code == null) return -1;
            oId[others] = id;
            oCode[others] = code;
            return others++;
        }

        public final double[] ox = new double[32], oy = new double[32], oz = new double[32];
        public final float[] oh = new float[32];
        public double vx, vy, vz;
        /** The player you're fighting (last hit in the last few seconds), if any: feet and size. */
        public boolean hasTarget;
        public double tx, ty, tz;
        public float tw = 0.6f, th = 1.8f;
        /** Seconds since start, and since the last frame (capped). */
        public double time;
        public float dt;

        // ---- helpers for effects

        /** Camera-relative position of a world point. */
        public float rx(double wx) {
            return (float) (wx - camX);
        }

        public float ry(double wy) {
            return (float) (wy - camY);
        }

        public float rz(double wz) {
            return (float) (wz - camZ);
        }

        public double distSq(double wx, double wy, double wz) {
            double dx = wx - camX, dy = wy - camY, dz = wz - camZ;
            return dx * dx + dy * dy + dz * dz;
        }
    }

    public static final Frame FRAME = new Frame();
    public static final Out OUT = new Out();
    static final Particles PARTS = new Particles();

    /** Scale additive RGB by coverage with the same rounding as the original vertex path. */
    public static int additiveColor(int argb) {
        int a = argb >>> 24;
        if (a == 255) return argb;
        if (a == 0) return 0xff000000;
        int r = ((argb >> 16 & 255) * a + 127) / 255;
        int g = ((argb >> 8 & 255) * a + 127) / 255;
        int b = ((argb & 255) * a + 127) / 255;
        return 0xff000000 | r << 16 | g << 8 | b;
    }

    private static long lastNs;
    private static boolean inAir;
    private static double airTopY, groundY, prevY;

    public static void disconnect() {
        PARTS.count = 0;
        PARTS.nextFloor = Double.NaN;
        OUT.clear();
        FRAME.hasTarget = false;
        FRAME.projection = null;
        FRAME.others = 0;
        java.util.Arrays.fill(FRAME.oId, null);
        java.util.Arrays.fill(FRAME.oCode, null);
        SharedFx.clearTrails();
        lastNs = 0;
        inAir = false;
    }

    /** The adapter filled in FRAME's camera, you and the target: build this frame. */
    public static Out build() {
        Frame f = FRAME;
        long ns = System.nanoTime();
        float dt = lastNs == 0 ? 0f : (ns - lastNs) / 1e9f;
        // Establish a ground reference before detecting jumps, including after a teleport or pause.
        if (lastNs == 0 || dt > 0.5f || Math.abs(f.y - prevY) > 8) {
            prevY = groundY = airTopY = f.y;
            inAir = false;
        }
        lastNs = ns;
        f.dt = Math.max(0f, Math.min(0.1f, dt));
        f.time = ns / 1e9 % 100000.0;
        // jumps and landings, read from how you move (the game's on-ground flag can lag a frame or more)
        double dy = f.y - prevY;
        boolean still = Math.abs(dy) < 1e-4;
        if (!inAir) {
            if (f.onGround && still) {
                groundY = f.y;
            }
            if (f.y > groundY + 0.12 && dy > 0) {          // left the ground going up: a jump
                inAir = true;
                airTopY = f.y;
                for (int i = 0; i < EFFECTS.size(); i++) {
                    if (EFFECTS.get(i).active()) {
                        EFFECTS.get(i).jump(f, f.x, groundY, f.z);
                    }
                }
            } else if (!f.onGround && f.y < groundY - 0.4) {  // walked off an edge
                inAir = true;
                airTopY = groundY;
            }
        } else {
            airTopY = Math.max(airTopY, f.y);
            if (f.onGround && still && f.y < airTopY - 0.05) {
                inAir = false;
                groundY = f.y;
                float fall = (float) (airTopY - f.y);
                for (int i = 0; i < EFFECTS.size(); i++) {
                    if (EFFECTS.get(i).active()) {
                        EFFECTS.get(i).land(f, f.x, f.y, f.z, fall);
                    }
                }
            }
        }
        prevY = f.y;
        OUT.clear();
        for (int i = 0; i < EFFECTS.size(); i++) {
            Effect e = EFFECTS.get(i);
            if (e.active()) {
                try {
                    e.draw(f);
                } catch (RuntimeException ex) {
                    // one effect going wrong never takes the others (or the game) with it
                }
            }
        }
        try {
            SharedFx.draw(f);
        } catch (RuntimeException ex) {
            // others' effects never take ours down
        }
        PARTS.step(f);
        return OUT;
    }

    /** You hit something at this point (its middle). */
    public static void hit(double x, double y, double z, boolean crit) {
        // the ground under what was hit, for sparks to land on: its feet when it's the one being fought
        Frame f = FRAME;
        boolean known = f.hasTarget && Math.abs(f.tx - x) < 1.5 && Math.abs(f.tz - z) < 1.5;
        PARTS.nextFloor = known ? f.ty : y - 0.9;
        try {
            for (int i = 0; i < EFFECTS.size(); i++) {
                if (EFFECTS.get(i).active()) {
                    EFFECTS.get(i).hit(FRAME, x, y, z, crit);
                }
            }
        } finally {
            PARTS.nextFloor = Double.NaN;
        }
    }

    /** Something you hit died: its feet and size. */
    public static void kill(double x, double y, double z, float width, float height) {
        PARTS.nextFloor = y;
        try {
            for (int i = 0; i < EFFECTS.size(); i++) {
                if (EFFECTS.get(i).active()) {
                    EFFECTS.get(i).kill(FRAME, x, y, z, width, height);
                }
            }
        } finally {
            PARTS.nextFloor = Double.NaN;
        }
    }

    /** What you hit lost this much health (half-hearts), seen above its head. */
    public static void damage(double x, double y, double z, float amount, boolean crit) {
        for (int i = 0; i < EFFECTS.size(); i++) {
            if (EFFECTS.get(i).active()) {
                EFFECTS.get(i).damage(FRAME, x, y, z, amount, crit);
            }
        }
    }

    // ------------------------------------------------------------------ drawing helpers

    /** A sprite facing the camera at a world point: size in blocks, turned by rot (radians). */
    public static void sprite(String tex, double wx, double wy, double wz, float size, float rot, int argb) {
        sprite(tex, wx, wy, wz, size, size, rot, argb, 0, 0, 1, 1);
    }

    public static void sprite(String tex, double wx, double wy, double wz, float w, float h, float rot, int argb,
                              float u0, float v0, float u1, float v1) {
        sprite(Out.ADD, tex, wx, wy, wz, w, h, rot, argb, u0, v0, u1, v1);
    }

    /** layer: Out.ADD (added as light) or Out.LIT (blended over, can darken: shadows behind text). */
    static void sprite(int layer, String tex, double wx, double wy, double wz, float w, float h, float rot, int argb,
                       float u0, float v0, float u1, float v1) {
        billboard(layer, tex, wx, wy, wz, w, h, argb, u0, v0, u1, v1, rot, false, 0, 0, 0);
    }

    public static void streak(String tex, double wx, double wy, double wz, double dx, double dy, double dz,
                              float size, float stretch, int argb) {
        billboard(Out.ADD, tex, wx, wy, wz, size * (1 + stretch), size * 0.55f, argb,
                0, 0, 1, 1, 0, true, dx, dy, dz);
    }

    private static void billboard(int layer, String tex, double wx, double wy, double wz, float w, float h, int argb,
                                  float u0, float v0, float u1, float v1, float rot, boolean streak,
                                  double vx, double vy, double vz) {
        if ((argb >>> 24) == 0) return;
        Frame f = FRAME;
        float x = f.rx(wx), y = f.ry(wy), z = f.rz(wz);
        if (!f.visible(x, y, z, 0.71f * Math.max(Math.abs(w), Math.abs(h)))) return;
        float length = (float) Math.sqrt(x * x + y * y + z * z);
        if (length < 0.05f) return;
        float dx = x / length, dy = y / length, dz = z / length;
        float horizontal = (float) Math.sqrt(dx * dx + dz * dz);
        float rx = horizontal < 1e-4f ? 1f : -dz / horizontal;
        float rz = horizontal < 1e-4f ? 0f : dx / horizontal;
        float ux = -rz * dy, uy = rz * dx - rx * dz, uz = rx * dy;

        float c = 1, s = 0;
        if (streak) {
            // Normalize velocity in the sprite plane directly, avoiding atan2 and a second basis.
            double right = vx * rx + vz * rz, up = vx * ux + vy * uy + vz * uz;
            double speed = Math.sqrt(right * right + up * up);
            if (speed > 0) {
                c = (float) (right / speed);
                s = (float) (up / speed);
            }
        } else if (rot != 0) {
            c = (float) Math.cos(rot);
            s = (float) Math.sin(rot);
        }
        float ax = (rx * c + ux * s) * w * 0.5f, ay = uy * s * w * 0.5f, az = (rz * c + uz * s) * w * 0.5f;
        float bx = (ux * c - rx * s) * h * 0.5f, by = uy * c * h * 0.5f, bz = (uz * c - rz * s) * h * 0.5f;
        Out o = OUT;
        o.begin(layer, tex);
        o.vertex(x - ax + bx, y - ay + by, z - az + bz, 0, 1, 0, u0, v0, argb);
        o.vertex(x + ax + bx, y + ay + by, z + az + bz, 0, 1, 0, u1, v0, argb);
        o.vertex(x + ax - bx, y + ay - by, z + az - bz, 0, 1, 0, u1, v1, argb);
        o.vertex(x - ax - bx, y - ay - by, z - az - bz, 0, 1, 0, u0, v1, argb);
    }

    /**
     * A flat disc tipped toward the camera by tilt (radians) from lying level: halos read as a
     * ring from the usual third-person view instead of a line.
     */
    public static void tipped(String tex, double wx, double wy, double wz, float radius, float rot, float tilt, int argb) {
        Frame f = FRAME;
        float x = f.rx(wx), y = f.ry(wy), z = f.rz(wz);
        if ((argb >>> 24) == 0 || !f.visible(x, y, z, 1.415f * Math.abs(radius))) return;
        // turn round the horizontal axis at right angles to the camera's direction
        float hx = -x, hz = -z;
        float hl = (float) Math.sqrt(hx * hx + hz * hz);
        if (hl < 1e-4f) {
            flat(tex, wx, wy, wz, radius, rot, argb);
            return;
        }
        hx /= hl;
        hz /= hl;   // toward the camera, level
        float ct = (float) Math.cos(tilt), st = (float) Math.sin(tilt);
        // the disc's two axes: a = level, sideways; b = toward the camera, tipped up
        float ax = -hz, az = hx;
        float bx = hx * ct, by = st, bz = hz * ct;
        float c = (float) Math.cos(rot) * radius, s = (float) Math.sin(rot) * radius;
        float px = ax * c + bx * s, py = by * s, pz = az * c + bz * s;
        float qx = -ax * s + bx * c, qy = by * c, qz = -az * s + bz * c;
        Out o = OUT;
        o.begin(Out.ADD, tex);
        o.vertex(x - px - qx, y - py - qy, z - pz - qz, 0, 1, 0, 0, 0, argb);
        o.vertex(x + px - qx, y + py - qy, z + pz - qz, 0, 1, 0, 1, 0, argb);
        o.vertex(x + px + qx, y + py + qy, z + pz + qz, 0, 1, 0, 1, 1, argb);
        o.vertex(x - px + qx, y - py + qy, z - pz + qz, 0, 1, 0, 0, 1, argb);
        o.vertex(x - px + qx, y - py + qy, z - pz + qz, 0, -1, 0, 0, 1, argb);
        o.vertex(x + px + qx, y + py + qy, z + pz + qz, 0, -1, 0, 1, 1, argb);
        o.vertex(x + px - qx, y + py - qy, z + pz - qz, 0, -1, 0, 1, 0, argb);
        o.vertex(x - px - qx, y - py - qy, z - pz - qz, 0, -1, 0, 0, 0, argb);
    }

    /** A flat square lying level at a world point (seen from above and below), turned by rot. */
    public static void flat(String tex, double wx, double wy, double wz, float radius, float rot, int argb) {
        if ((argb >>> 24) == 0) {
            return;
        }
        Frame f = FRAME;
        float x = f.rx(wx), y = f.ry(wy), z = f.rz(wz);
        if (!f.visible(x, y, z, 1.415f * Math.abs(radius))) return;
        float c = (float) Math.cos(rot) * radius, s = (float) Math.sin(rot) * radius;
        Out o = OUT;
        o.begin(Out.ADD, tex);
        // corners (-1,-1) (1,-1) (1,1) (-1,1) turned
        o.vertex(x - c + s, y, z - s - c, 0, 1, 0, 0, 0, argb);
        o.vertex(x + c + s, y, z + s - c, 0, 1, 0, 1, 0, argb);
        o.vertex(x + c - s, y, z + s + c, 0, 1, 0, 1, 1, argb);
        o.vertex(x - c - s, y, z - s + c, 0, 1, 0, 0, 1, argb);
        // and the other side, for anyone looking from below
        o.vertex(x - c - s, y, z - s + c, 0, -1, 0, 0, 1, argb);
        o.vertex(x + c - s, y, z + s + c, 0, -1, 0, 1, 1, argb);
        o.vertex(x + c + s, y, z + s - c, 0, -1, 0, 1, 0, argb);
        o.vertex(x - c + s, y, z - s - c, 0, -1, 0, 0, 0, argb);
    }

    private static final float[] RING_NEAR = circle(48), RING_MID = circle(32), RING_FAR = circle(16);

    private static float[] circle(int segments) {
        float[] points = new float[segments * 2];
        for (int i = 0; i < segments; i++) {
            double angle = Math.PI * 2 * i / segments;
            points[2 * i] = (float) Math.cos(angle);
            points[2 * i + 1] = (float) Math.sin(angle);
        }
        return points;
    }

    /** A swept ridge with inward and outward slopes, sitting just above the ground. */
    public static void groundRing(double wx, double wy, double wz, float radius, float width, float height, int color, float alpha) {
        Frame f = FRAME;
        float x = f.rx(wx), y = f.ry(wy), z = f.rz(wz);
        float distance = x * x + y * y + z * z, radiusSq = radius * radius;
        if (distance > 36f * 36f) {
            alpha *= (48f * 48f - distance) / (48f * 48f - 36f * 36f);
        }
        if (alpha < 0.01f || !f.visible(x, y, z, Math.abs(radius) + Math.abs(width) + Math.abs(height))) {
            return;
        }
        float[] circle = distance < 36 * radiusSq ? RING_NEAR : distance < 225 * radiusSq ? RING_MID : RING_FAR;
        float crest = radius - width * 0.35f, inset = radius - width, top = y + height;
        // Both slopes share the same correction for the chord between two circle points.
        float planeScale = 1 + circle[2];
        float outerFacing = planeScale * (height * crest + top * (radius - crest));
        float innerFacing = planeScale * (height * crest + top * (inset - crest));
        int edge = rgba(color, alpha * 0.14f);
        int inner = rgba(color, alpha * 0.24f);
        int light = rgba(mix(color, 0xFFFFFF, 0.34f), alpha * 0.9f);
        int shade = rgba(color, alpha * 0.58f);
        OUT.begin(Out.ADD, PIXEL);
        int i = circle.length - 2;
        for (int j = 0; j < circle.length; j += 2) {
            float ux = circle[i], uz = circle[i + 1], vx = circle[j], vz = circle[j + 1];
            float facing = (-(ux + vx) * x - (uz + vz) * z) * height;
            float x0 = x + crest * ux, z0 = z + crest * uz, x1 = x + crest * vx, z1 = z + crest * vz;
            floorSlope(x0, z0, x1, z1, top,
                    x + radius * ux, z + radius * uz, x + radius * vx, z + radius * vz, y,
                    light, edge, facing >= outerFacing);
            floorSlope(x0, z0, x1, z1, top,
                    x + inset * ux, z + inset * uz, x + inset * vx, z + inset * vz, y,
                    shade, inner, facing >= innerFacing);
            i = j;
        }
    }

    private static void floorSlope(float x0, float z0, float x1, float z1, float top,
                                   float x2, float z2, float x3, float z3, float base,
                                   int ridge, int edge, boolean outward) {
        // Choose the camera-facing winding once, including when viewed from below.
        if (outward) {
            OUT.vertex(x0, top, z0, 0, 1, 0, 0.5f, 0.5f, ridge);
            OUT.vertex(x1, top, z1, 0, 1, 0, 0.5f, 0.5f, ridge);
            OUT.vertex(x3, base, z3, 0, 1, 0, 0.5f, 0.5f, edge);
            OUT.vertex(x2, base, z2, 0, 1, 0, 0.5f, 0.5f, edge);
        } else {
            OUT.vertex(x2, base, z2, 0, 1, 0, 0.5f, 0.5f, edge);
            OUT.vertex(x3, base, z3, 0, 1, 0, 0.5f, 0.5f, edge);
            OUT.vertex(x1, top, z1, 0, 1, 0, 0.5f, 0.5f, ridge);
            OUT.vertex(x0, top, z0, 0, 1, 0, 0.5f, 0.5f, ridge);
        }
    }

    /**
     * A band round a vertical axis: a ring of upright quads from y0 to y1 at this radius, the
     * texture running round it (u) and up it (v). Both sides drawn.
     */
    public static void band(String tex, double wx, double y0, double y1, double wz, float radius, int segs, float turn,
                            int argbBottom, int argbTop) {
        Frame f = FRAME;
        float x = f.rx(wx), z = f.rz(wz), a = f.ry(y0), b = f.ry(y1);
        if (segs < 1 || ((argbBottom | argbTop) >>> 24) == 0
                || !f.visible(x, (a + b) * 0.5f, z, Math.abs(radius) + Math.abs(b - a) * 0.5f)) return;
        Out o = OUT;
        o.begin(Out.ADD, tex);
        double step = Math.PI * 2 / segs;
        double sin = Math.sin(step), cos = Math.cos(step);
        double dx = Math.cos(turn) * radius, dz = Math.sin(turn) * radius;
        float firstX = x + (float) dx, firstZ = z + (float) dz;
        float x0 = firstX, z0 = firstZ;
        for (int i = 0; i < segs; i++) {
            // Rotate the shared edge one step. Close the final seam exactly.
            double nextX = dx * cos - dz * sin;
            dz = dx * sin + dz * cos;
            dx = nextX;
            float x1 = i + 1 == segs ? firstX : x + (float) dx;
            float z1 = i + 1 == segs ? firstZ : z + (float) dz;
            float u0 = (float) i / segs, u1 = (float) (i + 1) / segs;
            o.vertex(x0, b, z0, 0, 1, 0, u0, 0, argbTop);
            o.vertex(x1, b, z1, 0, 1, 0, u1, 0, argbTop);
            o.vertex(x1, a, z1, 0, 1, 0, u1, 1, argbBottom);
            o.vertex(x0, a, z0, 0, 1, 0, u0, 1, argbBottom);
            o.vertex(x0, a, z0, 0, 1, 0, u0, 1, argbBottom);
            o.vertex(x1, a, z1, 0, 1, 0, u1, 1, argbBottom);
            o.vertex(x1, b, z1, 0, 1, 0, u1, 0, argbTop);
            o.vertex(x0, b, z0, 0, 1, 0, u0, 0, argbTop);
            x0 = x1;
            z0 = z1;
        }
    }

    /**
     * A ribbon through world points, always turned to face the camera, the texture's v across it
     * and u along it. widths and colours per point. n points, n >= 2.
     */
    public static void ribbon(String tex, double[] px, double[] py, double[] pz, float[] width, int[] argb, int n) {
        Frame f = FRAME;
        Out o = OUT;
        o.begin(Out.ADD, tex);
        float lx = 0, ly = 0, lz = 0, lsx = 0, lsy = 0, lsz = 0;
        for (int i = 0; i < n; i++) {
            float x = f.rx(px[i]), y = f.ry(py[i]), z = f.rz(pz[i]);
            int j = i == n - 1 ? i - 1 : i + 1;
            float tx = f.rx(px[j]) - x, ty = f.ry(py[j]) - y, tz = f.rz(pz[j]) - z;
            if (i == n - 1) {
                tx = -tx;
                ty = -ty;
                tz = -tz;
            }
            // across = along x to-camera
            float sx = ty * -z - tz * -y, sy = tz * -x - tx * -z, sz = tx * -y - ty * -x;
            float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
            if (sl < 1e-5f) {
                sx = lsx;
                sy = lsy;
                sz = lsz;
            } else {
                float k = width[i] * 0.5f / sl;
                sx *= k;
                sy *= k;
                sz *= k;
            }
            if (i > 0) {
                float u0 = (float) (i - 1) / (n - 1), u1 = (float) i / (n - 1);
                o.vertex(lx + lsx, ly + lsy, lz + lsz, 0, 1, 0, u0, 0, argb[i - 1]);
                o.vertex(x + sx, y + sy, z + sz, 0, 1, 0, u1, 0, argb[i]);
                o.vertex(x - sx, y - sy, z - sz, 0, 1, 0, u1, 1, argb[i]);
                o.vertex(lx - lsx, ly - lsy, lz - lsz, 0, 1, 0, u0, 1, argb[i - 1]);
            }
            lx = x;
            ly = y;
            lz = z;
            lsx = sx;
            lsy = sy;
            lsz = sz;
        }
    }

    /** A number facing the camera (damage numbers): one digit per sprite from the digits sheet. */
    public static void number(String text, double wx, double wy, double wz, float size, int argb) {
        int n = text.length();
        float w = size * 0.56f;
        Frame f = FRAME;
        // step along the camera's right, so the digits sit side by side however you look
        float x = f.rx(wx), z = f.rz(wz);
        float l = (float) Math.sqrt(x * x + z * z);
        float sx = l < 1e-4f ? 1 : -z / l, sz = l < 1e-4f ? 0 : x / l;
        // a point or ! takes less room than a digit
        double total = 0;
        for (int i = 0; i < n; i++) {
            total += text.charAt(i) == '.' || text.charAt(i) == '!' ? w * 0.5 : w;
        }
        double off = -total * 0.5;
        for (int i = 0; i < n; i++) {
            char ch = text.charAt(i);
            int cell = ch >= '0' && ch <= '9' ? ch - '0' : ch == '.' ? 10 : ch == '!' ? 11 : -1;
            double step = ch == '.' || ch == '!' ? w * 0.5 : w;
            off += step * 0.5;
            if (cell < 0) {
                off += step * 0.5;
                continue;
            }
            double px = wx + sx * off, pz = wz + sz * off;
            // a soft dark edge behind each digit, a touch further back, so numbers read against a bright sky too
            double bx = px - f.camX, by = wy - f.camY, bz = pz - f.camZ;
            double bl = Math.sqrt(bx * bx + by * by + bz * bz);
            double back = bl > 1e-3 ? 0.04 / bl : 0;
            sprite(Out.LIT, DIGITS_SHADE, px + bx * back, wy + by * back, pz + bz * back, size * 1.08f, size * 1.08f, 0,
                    ((Math.round((argb >>> 24) * 0.7f)) << 24), cell / 12f, 0, (cell + 1) / 12f, 1);
            sprite(DIGITS, px, wy, pz, size, size, 0, argb, cell / 12f, 0, (cell + 1) / 12f, 1);
            off += step * 0.5;
        }
    }

    // ------------------------------------------------------------------ particles

    /** Start a particle. kind: Particles.FLOAT, FALL, RISE. Returns its slot or -1 when full. */
    public static int spawn(String tex, double x, double y, double z, double vx, double vy, double vz, float life, float size,
                            int argb, int kind) {
        return PARTS.add(tex, x, y, z, vx, vy, vz, life, size, argb, kind);
    }

    // ------------------------------------------------------------------ colour helpers

    /** argb with its alpha scaled by k. */
    public static int alpha(int argb, float k) {
        int a = Math.round((argb >>> 24) * Math.max(0f, Math.min(1f, k)));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    /** Clamped Hermite ramp. The velocity is zero at both ends. */
    public static float smooth(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t * t * (3f - 2f * t);
    }

    public static float particleOpacity(float ageFraction) {
        return smooth(ageFraction * 12f) * (1f - smooth((ageFraction - 0.2f) / 0.8f));
    }

    /** rgb at alpha k (0..1). */
    public static int rgba(int rgb, float k) {
        return (Math.round(Math.max(0f, Math.min(1f, k)) * 255) << 24) | (rgb & 0xFFFFFF);
    }

    /** a blended toward b by t. */
    public static int mix(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }

    /** A cheap repeatable random number 0..1 from an int. */
    public static float rand(int seed) {
        int h = seed * 0x9E3779B1;
        h ^= h >>> 15;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        return (h & 0xFFFFFF) / (float) 0xFFFFFF;
    }

    private static int seed = 12345;

    /** The next random number 0..1 (shared, for spawning). */
    public static float rnd() {
        return rand(seed++);
    }
}
