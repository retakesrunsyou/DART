package net.peregrine.client.core.modules;

import net.peregrine.client.core.Module;
import net.peregrine.client.core.Platform;

/** Applies to the client and the integrated single-player server. */
public final class PileCollisions extends Module {
    public static volatile boolean active;

    private static volatile boolean failed;
    private static final long[] checks = new long[3];
    private static long fastNs, originalNs;

    public static void fail() {
        failed = true;
        active = false;
    }

    public static synchronized void verified(int type, long fast, long original) {
        fastNs += fast;
        originalNs += original;
        long count = ++checks[type];
        if ((count & (count - 1)) == 0) {
            System.out.println("[DART Client] Verified floor contacts. Items " + checks[0]
                    + ", XP " + checks[1] + ", TNT " + checks[2] + ". Sampled ns " + fastNs + " / " + originalNs);
        }
    }

    public PileCollisions() {
        super("pile_collisions", "Item, XP and TNT collisions",
                "Skips blocked downward movement on solid floors", Category.PERFORMANCE, false);
    }

    @Override public void tick(Platform platform) {
        active = !failed;
    }

    @Override protected void onDisable() {
        active = false;
    }
}
