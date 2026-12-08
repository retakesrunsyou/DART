package net.peregrine.client.core.fx;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Entity culling: mobs, dropped items, frames and block entities (chests, signs, banners...)
 * hidden behind solid blocks aren't drawn at all. Minecraft only skips what's outside your view;
 * behind a wall still costs full price, which is most of what's around you in a base or a cave.
 *
 * The game asks about each thing as it draws: the answer comes from a helper thread that casts
 * rays from your eye to the thing's box (its middle and its eight corners) through the blocks
 * around you. Something counts as hidden only after two checks in a row agree and only while
 * the answer is fresh; anything new, close by, glowing, or not yet checked is simply drawn. So
 * the worst a late answer can do is draw something you can't see, never hide one you can.
 */
public final class Occlusion {

    /** Read by the game hooks. */
    public static volatile boolean on, blockEntities = true, players;

    /** Whether a block is solid enough to hide what's behind it (set by the version adapter; safe to call off the game thread). */
    public interface World {
        boolean opaque(int x, int y, int z);
    }

    public static volatile World world;

    // where you look from (the last one the game gave us)
    private static volatile double camX, camY, camZ;
    private static volatile long camAt;

    private static final int FRESH_MS = 450, RECHECK_MS = 60, NEAR = 3, FAR = 96;

    /** key -> state: bits 0-1 hidden streak (0..2), bit 2 checked, upper bits: when (ms) */
    private static final ConcurrentHashMap<Long, long[]> STATE = new ConcurrentHashMap<Long, long[]>();
    // jobs for the helper: key and box, in a ring
    private static final int Q = 4096;
    private static final long[] qKey = new long[Q];
    private static final double[] qBox = new double[Q * 6];
    private static int qHead, qTail;
    private static final Object LOCK = new Object();
    private static Thread worker;

    private Occlusion() {
    }

    /** The camera, from the game, once a frame or so. */
    public static void camera(double x, double y, double z) {
        camX = x;
        camY = y;
        camZ = z;
        camAt = System.currentTimeMillis();
    }

    public static boolean cameraFresh() {
        return System.currentTimeMillis() - camAt < 250;
    }

    /** An entity about to be drawn (its id and box): true if it's hidden behind blocks and can be skipped. */
    public static boolean hiddenEntity(int id, double x0, double y0, double z0, double x1, double y1, double z1) {
        return hidden(0x100000000L | (id & 0xFFFFFFFFL), x0, y0, z0, x1, y1, z1);
    }

    /** A block entity about to be drawn: true if it's hidden behind blocks. */
    public static boolean hiddenBlock(int x, int y, int z) {
        if (!blockEntities) {
            return false;
        }
        long key = 0x8000000000000000L | ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
        return hidden(key, x, y, z, x + 1, y + 1, z + 1);
    }

    private static boolean hidden(long key, double x0, double y0, double z0, double x1, double y1, double z1) {
        if (!on || world == null || !cameraFresh()) {
            return false;
        }
        double cx = camX, cy = camY, cz = camZ;
        // close by: always drawn (and big things right next to you)
        double nx = clamp(cx, x0, x1) - cx, ny = clamp(cy, y0, y1) - cy, nz = clamp(cz, z0, z1) - cz;
        double d2 = nx * nx + ny * ny + nz * nz;
        if (d2 < NEAR * NEAR || d2 > FAR * FAR) {
            return false;
        }
        long now = System.currentTimeMillis();
        long[] s = STATE.get(key);
        if (s == null || now - (s[0] >>> 3) > RECHECK_MS) {
            queue(key, x0, y0, z0, x1, y1, z1);
        }
        if (s == null) {
            return false;
        }
        long v = s[0];
        return (v & 3) >= 2 && now - (v >>> 3) < FRESH_MS;
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    private static void queue(long key, double x0, double y0, double z0, double x1, double y1, double z1) {
        synchronized (LOCK) {
            int next = (qTail + 1) % Q;
            if (next == qHead) {
                return;   // full: it'll be asked about again next frame
            }
            qKey[qTail] = key;
            int o = qTail * 6;
            qBox[o] = x0;
            qBox[o + 1] = y0;
            qBox[o + 2] = z0;
            qBox[o + 3] = x1;
            qBox[o + 4] = y1;
            qBox[o + 5] = z1;
            qTail = next;
            if (worker == null) {
                worker = new Thread(Occlusion::run, "Light Client culling");
                worker.setDaemon(true);
                worker.setPriority(Thread.NORM_PRIORITY - 1);
                worker.start();
            }
            LOCK.notify();
        }
    }

    private static void run() {
        double[] box = new double[6];
        while (true) {
            long key;
            synchronized (LOCK) {
                while (qHead == qTail) {
                    try {
                        LOCK.wait(500);
                    } catch (InterruptedException e) {
                        return;
                    }
                    if (qHead == qTail && STATE.size() > 20000) {
                        STATE.clear();   // left a busy place: start over rather than grow
                    }
                }
                key = qKey[qHead];
                System.arraycopy(qBox, qHead * 6, box, 0, 6);
                qHead = (qHead + 1) % Q;
            }
            long now = System.currentTimeMillis();
            long[] s = STATE.get(key);
            if (s != null && now - (s[0] >>> 3) <= RECHECK_MS) {
                continue;   // asked twice before we got to it
            }
            boolean blocked;
            try {
                blocked = blocked(box);
            } catch (Throwable e) {
                blocked = false;   // a chunk changing under us: count it as seen
            }
            if (s == null) {
                s = new long[1];
                STATE.put(key, s);
            }
            long streak = blocked ? Math.min(2, (s[0] & 3) + 1) : 0;
            s[0] = (now << 3) | 4 | streak;
        }
    }

    /** True when every ray from the eye to the box (middle and corners, a hair inside) hits a solid block first. */
    private static boolean blocked(double[] b) {
        World w = world;
        if (w == null) {
            return false;
        }
        double ox = camX, oy = camY, oz = camZ;
        double ix = Math.min(0.05, (b[3] - b[0]) * 0.25), iy = Math.min(0.05, (b[4] - b[1]) * 0.25), iz = Math.min(0.05, (b[5] - b[2]) * 0.25);
        double x0 = b[0] + ix, y0 = b[1] + iy, z0 = b[2] + iz, x1 = b[3] - ix, y1 = b[4] - iy, z1 = b[5] - iz;
        if (clear(w, ox, oy, oz, (x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2)) {
            return false;
        }
        for (int k = 0; k < 8; k++) {
            if (clear(w, ox, oy, oz, (k & 1) == 0 ? x0 : x1, (k & 2) == 0 ? y0 : y1, (k & 4) == 0 ? z0 : z1)) {
                return false;
            }
        }
        return true;
    }

    /** Walks the blocks from a to b (Amanatides and Woo): true if none is solid, not counting the first and last. */
    private static boolean clear(World w, double ax, double ay, double az, double bx, double by, double bz) {
        int x = floor(ax), y = floor(ay), z = floor(az);
        int ex = floor(bx), ey = floor(by), ez = floor(bz);
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        int sx = dx > 0 ? 1 : dx < 0 ? -1 : 0, sy = dy > 0 ? 1 : dy < 0 ? -1 : 0, sz = dz > 0 ? 1 : dz < 0 ? -1 : 0;
        double tdx = sx != 0 ? Math.abs(1 / dx) : Double.MAX_VALUE, tdy = sy != 0 ? Math.abs(1 / dy) : Double.MAX_VALUE,
                tdz = sz != 0 ? Math.abs(1 / dz) : Double.MAX_VALUE;
        double tmx = sx > 0 ? (x + 1 - ax) * tdx : sx < 0 ? (ax - x) * tdx : Double.MAX_VALUE;
        double tmy = sy > 0 ? (y + 1 - ay) * tdy : sy < 0 ? (ay - y) * tdy : Double.MAX_VALUE;
        double tmz = sz > 0 ? (z + 1 - az) * tdz : sz < 0 ? (az - z) * tdz : Double.MAX_VALUE;
        for (int n = 0; n < 512; n++) {
            if (tmx < tmy && tmx < tmz) {
                x += sx;
                tmx += tdx;
            } else if (tmy < tmz) {
                y += sy;
                tmy += tdy;
            } else {
                z += sz;
                tmz += tdz;
            }
            if (x == ex && y == ey && z == ez) {
                return true;
            }
            if (w.opaque(x, y, z)) {
                return false;
            }
        }
        return true;
    }

    private static int floor(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }
}
