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

    private static final long FRESH = 450_000_000L, RECHECK = 60_000_000L;
    private static final int NEAR = 3, FAR = 96;

    private static final class Check {
        volatile boolean pending;
        volatile long checked;
        int streak;
        int openCorner = -1; // Worker only. Retest the last clear ray before the others.
        final long visibleRecheck;
        double x, y, z, sizeX, sizeY, sizeZ;

        Check(long key) {
            // Spread a crowd's visible checks over several frames. Recheck hidden
            // objects and potential occlusions at the original interval.
            int hash = Long.hashCode(key) * 0x9e3779b9;
            visibleRecheck = RECHECK + (hash >>> 27) * 1_000_000L;
        }

        boolean sameSize(double w, double h, double d) {
            return Math.abs(sizeX - w) < 1e-5 && Math.abs(sizeY - h) < 1e-5 && Math.abs(sizeZ - d) < 1e-5;
        }

        boolean matches(double x0, double y0, double z0) {
            return Math.abs(x - x0) < 1 && Math.abs(y - y0) < 1 && Math.abs(z - z0) < 1;
        }
    }

    private static final ConcurrentHashMap<Long, Check> STATE = new ConcurrentHashMap<>();
    private static final int Q = 4096;
    private static final Check[] jobs = new Check[Q];
    private static final double[] qBox = new double[Q * 6];
    private static int qHead, qTail;
    private static final Object LOCK = new Object();
    private static Thread worker;

    private Occlusion() {
    }

    /** The camera, from the game, once a frame or so. */
    public static void camera(double x, double y, double z) {
        long now = System.nanoTime();
        if (camAt != 0 && x == camX && y == camY && z == camZ && now - camAt < 10_000_000L) return;
        if (camAt != 0 && (Math.abs(x - camX) > 4 || Math.abs(y - camY) > 4 || Math.abs(z - camZ) > 4)) {
            reset();
        }
        camX = x;
        camY = y;
        camZ = z;
        camAt = now;
    }

    public static boolean cameraFresh() {
        long at = camAt;
        return at != 0 && System.nanoTime() - at < 250_000_000L;
    }

    /** A worker finishing an old job can only write to a detached Check. */
    public static void reset() {
        synchronized (LOCK) {
            camAt = 0;
            while (qHead != qTail) {
                jobs[qHead] = null;
                qHead = (qHead + 1) % Q;
            }
            STATE.clear();
        }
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
        if (!on || world == null) return false;
        long at = camAt;
        long now = System.nanoTime();
        if (at == 0 || now - at >= 250_000_000L) return false;
        double cx = camX, cy = camY, cz = camZ;
        // close by: always drawn (and big things right next to you)
        double nx = clamp(cx, x0, x1) - cx, ny = clamp(cy, y0, y1) - cy, nz = clamp(cz, z0, z1) - cz;
        double d2 = nx * nx + ny * ny + nz * nz;
        if (d2 < NEAR * NEAR || d2 > FAR * FAR) {
            return false;
        }
        Check check = STATE.get(key);
        if (check == null) {
            queue(key, check, x0, y0, z0, x1, y1, z1);
            return false;
        }
        long checked = check.checked;
        boolean moved = !check.matches(x0, y0, z0) || !check.sameSize(x1 - x0, y1 - y0, z1 - z0);
        boolean hidden = !moved && checked != 0 && now - checked < FRESH && check.streak >= 2;
        long delay = check.streak == 0 ? check.visibleRecheck : RECHECK;
        if (!check.pending && (moved || checked == 0 || now - checked > delay)) {
            queue(key, check, x0, y0, z0, x1, y1, z1);
        }
        return hidden && checked == check.checked;
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    private static void queue(long key, Check check, double x0, double y0, double z0, double x1, double y1, double z1) {
        synchronized (LOCK) {
            int next = (qTail + 1) % Q;
            if (next == qHead) {
                return;   // full: it'll be asked about again next frame
            }
            // A reset or prune may have detached an existing check. A late
            // job can finish on it safely, without repopulating the new map.
            if (check == null) check = STATE.computeIfAbsent(key, Check::new);
            if (check.pending) return;
            check.pending = true;
            jobs[qTail] = check;
            int o = qTail * 6;
            qBox[o] = x0;
            qBox[o + 1] = y0;
            qBox[o + 2] = z0;
            qBox[o + 3] = x1;
            qBox[o + 4] = y1;
            qBox[o + 5] = z1;
            boolean wasEmpty = qHead == qTail;
            qTail = next;
            if (worker == null) {
                worker = new Thread(Occlusion::run, "DART Client culling");
                worker.setDaemon(true);
                worker.setPriority(Thread.NORM_PRIORITY - 1);
                worker.start();
            } else if (wasEmpty) {
                LOCK.notify();
            }
        }
    }

    private static void run() {
        double[] box = new double[6];
        long lastPrune = 0;
        while (true) {
            Check check;
            synchronized (LOCK) {
                while (qHead == qTail) {
                    try {
                        LOCK.wait();
                    } catch (InterruptedException e) {
                        worker = null;
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
                check = jobs[qHead];
                jobs[qHead] = null;
                System.arraycopy(qBox, qHead * 6, box, 0, 6);
                qHead = (qHead + 1) % Q;
            }
            long now = System.nanoTime();
            boolean blocked;
            try {
                blocked = on && cameraFresh() && blocked(check, box);
            } catch (RuntimeException e) {
                blocked = false;
            }
            boolean recent = check.checked != 0 && now - check.checked < FRESH
                    && check.matches(box[0], box[1], box[2])
                    && check.sameSize(box[3] - box[0], box[4] - box[1], box[5] - box[2]);
            check.checked = 0;
            check.streak = blocked ? (recent ? Math.min(2, check.streak + 1) : 1) : 0;
            check.x = box[0];
            check.y = box[1];
            check.z = box[2];
            check.sizeX = box[3] - box[0];
            check.sizeY = box[4] - box[1];
            check.sizeZ = box[5] - box[2];
            check.checked = now;
            check.pending = false;
            if (STATE.size() > 20000 && now - lastPrune >= 1_000_000_000L) {
                lastPrune = now;
                STATE.entrySet().removeIf(entry -> {
                    Check c = entry.getValue();
                    return !c.pending && now - c.checked >= FRESH;
                });
            }
        }
    }

    /** True when every ray from the eye to the box (middle and corners, a hair inside) hits a solid block first. */
    private static boolean blocked(Check check, double[] b) {
        World w = world;
        if (w == null) {
            return false;
        }
        double ox = camX, oy = camY, oz = camZ;
        double ix = Math.min(0.05, (b[3] - b[0]) * 0.25), iy = Math.min(0.05, (b[4] - b[1]) * 0.25), iz = Math.min(0.05, (b[5] - b[2]) * 0.25);
        double x0 = b[0] + ix, y0 = b[1] + iy, z0 = b[2] + iz, x1 = b[3] - ix, y1 = b[4] - iy, z1 = b[5] - iz;
        // A partially exposed mob often stays visible through the same corner.
        // Always trace the ray afresh, and test all nine before accepting a wall.
        int preferred = check.openCorner;
        if (preferred >= 0 && clearCorner(w, ox, oy, oz, preferred, x0, y0, z0, x1, y1, z1)) return false;
        check.openCorner = -1;
        if (clear(w, ox, oy, oz, (x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2)) return false;
        for (int k = 0; k < 8; k++) {
            if (k != preferred && clearCorner(w, ox, oy, oz, k, x0, y0, z0, x1, y1, z1)) {
                check.openCorner = k;
                return false;
            }
        }
        return true;
    }

    private static boolean clearCorner(World w, double x, double y, double z, int k,
            double x0, double y0, double z0, double x1, double y1, double z1) {
        return clear(w, x, y, z, (k & 1) == 0 ? x0 : x1, (k & 2) == 0 ? y0 : y1, (k & 4) == 0 ? z0 : z1);
    }

    /** Walks the blocks from a to b (Amanatides and Woo): true if none is solid, not counting the first and last. */
    private static boolean clear(World w, double ax, double ay, double az, double bx, double by, double bz) {
        int x = floor(ax), y = floor(ay), z = floor(az);
        int ex = floor(bx), ey = floor(by), ez = floor(bz);
        if (x == ex && y == ey && z == ez) return true;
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
