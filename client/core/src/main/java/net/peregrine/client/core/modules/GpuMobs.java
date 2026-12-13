package net.peregrine.client.core.modules;

import java.util.Arrays;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.Module;
import net.peregrine.client.core.Peregrine;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.settings.ActionSetting;
import net.peregrine.client.core.settings.BoolSetting;

/** Controls the per-version instanced renderer and measures alternating baseline and GPU runs. */
public final class GpuMobs extends Module {

    /** Read by the game hooks. */
    public static volatile boolean on;
    /** Additional passes are opt-in. */
    public static volatile boolean blockEntities, items, glint;
    /** Set by the adapter: what it drew last frame, and why it stopped if it did. */
    public static volatile int instances, draws, models, passedBack;
    public static volatile String broken = "";
    /** Time the game spends on its solid models (mobs) so far, added up by the adapter. */
    public static volatile long solidNanos;
    /** Monotonic counter. Last-frame statistics can outlive the frame that produced them. */
    public static volatile long submitted;

    public final BoolSetting chests;

    private final BoolSetting itemModels, enchantment;

    public final ActionSetting test;

    public GpuMobs(String version) {
        super("gpu_mobs", "GPU mobs (experimental)",
                "Draws compatible entity models on the GPU",
                Category.PERFORMANCE, false);
        boolean extended = "1.21.11".equals(version);
        boolean atlas = extended || version.startsWith("26.1") || version.startsWith("26.2");
        chests = atlas ? add(new BoolSetting("chests",
                extended ? "Chests, signs and shulker boxes" : "Chests and shulker boxes", false)) : null;
        itemModels = extended ? add(new BoolSetting("items", "Items, frames and displays", false)) : null;
        enchantment = extended ? add(new BoolSetting("glint", "Enchantment glint", false)) : null;
        add(new ActionSetting("scene_test", "Compare this scene", this::buttonText, () -> toggleTest(false)));
        test = add(new ActionSetting("ab_test", "300 mobs (creative world)", this::buttonText, () -> toggleTest(true)));
    }

    @Override
    public void tick(Platform p) {
        on = (enabled() || testState != 0) && broken.isEmpty() && (testState == 0 || testOn);
        blockEntities = on && chests != null && chests.value && (testState == 0 || !spawnTest);
        items = on && itemModels != null && itemModels.value && (testState == 0 || !spawnTest);
        glint = on && enchantment != null && enchantment.value && (testState == 0 || !spawnTest);
        if (testState != 0) {
            testTick(p);
        }
    }

    @Override
    protected void onDisable() {
        if (testState != 0) {
            finishTest(platform(), "stopped");
        }
        on = false;
        blockEntities = items = glint = false;
    }

    /** One line for the menu and the log. */
    public static String summary() {
        if (!broken.isEmpty()) {
            return "Switched off: " + broken;
        }
        return instances + " instances in " + draws + " draws, " + models + " shapes on the graphics card, "
                + passedBack + " left to the normal path";
    }

    // ------------------------------------------------------------------ the before / after test

    private Platform.TestCrowd crowd;
    private static final float CROWD_PITCH = 3f;
    private float crowdYaw, originalPitch;
    static final int COLS = 20, ROWS = 15;
    static final long PHASE_MS = 6_000, SETTLE_MS = 1_500;
    static final int PHASES = 8;
    /** off, on, on, off, off, on, on, off: anything that drifts over the minute (a laptop warming up) hits both alike. */
    static final boolean[] ORDER = {false, true, true, false, false, true, true, false};

    private int testState;        // 0 off, 1 spawning, 2 measuring
    private boolean testOn, spawnTest;
    private int spawned, phase;
    private long phaseStart;
    private long[] frames = new long[1024];
    private int frameCount;
    private long lastFrame;
    private final double[][] results = new double[PHASES][];
    private final long[] perPhaseMobs = new long[PHASES];
    private long submittedSnap;
    private long solidSnap;
    private boolean measuring;
    private String testWorld;

    public boolean testing() {
        return testState != 0;
    }

    private boolean sameWorld(Platform p) {
        return p.inWorld() && (!spawnTest || p.localWorld()) && java.util.Objects.equals(testWorld, p.worldKey());
    }

    public void disconnect(Platform p) {
        if (testState != 0) finishTest(p, "disconnected");
        on = blockEntities = items = glint = false;
    }

    private String buttonText() {
        return testState == 0 ? "Start" : "Stop (" + Math.min(PHASES, phase + (testState == 2 ? 1 : 0)) + "/" + PHASES + ")";
    }

    private void toggleTest(boolean spawn) {
        Platform p = platform();
        if (p == null) {
            return;
        }
        if (testState != 0) {
            finishTest(p, "stopped");
            return;
        }
        if (!p.inWorld() || (spawn && (!p.localWorld() || p.gameMode() != 1)) || !broken.isEmpty()) {
            p.showMessage(broken.isEmpty() ? "Use a singleplayer creative world for the crowd test." : summary());
            return;
        }
        testWorld = p.worldKey();
        spawnTest = spawn;
        testState = 1;
        testOn = false;
        spawned = 0;
        phase = 0;
        Arrays.fill(results, null);
        if (spawn) {
            crowdYaw = p.yaw();
            originalPitch = p.pitch();
            crowd = p.createTestCrowd();
            if (crowd == null) {
                testState = 0;
                p.showMessage("This version cannot create a test crowd.");
                return;
            }
        } else {
            testState = 2;
            startPhase(System.currentTimeMillis());
        }
        p.openScreen(Platform.Screen.NONE);
        if (spawn) phaseStart = System.currentTimeMillis();
    }

    private void testTick(Platform p) {
        if (!sameWorld(p) || (spawnTest && p.gameMode() != 1) || !broken.isEmpty()) {
            finishTest(p, "interrupted");
            return;
        }
        long now = System.currentTimeMillis();
        if (testState == 1) {
            // Closing a screen returns mouse control to the game. Let that first camera update finish.
            if (now - phaseStart < 750) return;
            if (spawned == 0) p.afkLook(crowdYaw - p.yaw(), CROWD_PITCH - p.pitch());
            double yaw = Math.toRadians(crowdYaw);
            double fx = -Math.sin(yaw), fz = Math.cos(yaw), sx = -fz, sz = fx;
            for (int i = 0; i < 15 && spawned < COLS * ROWS; i++, spawned++) {
                int c = spawned % COLS, r = spawned / COLS;
                double side = (c - (COLS - 1) * 0.5) * 1.4, ahead = 9 + r * 1.4;
                if (!crowd.add(spawned, fx * ahead + sx * side, fz * ahead + sz * side)) {
                    finishTest(p, "could not prepare crowd");
                    return;
                }
            }
            if (spawned >= COLS * ROWS) {
                Peregrine.get().log("GPU mobs test created " + spawned + " client-side mobs");
                testState = 2;
                phase = 0;
                startPhase(now);
            }
        } else if (testState == 2) {
            if (now - phaseStart >= SETTLE_MS + PHASE_MS) {
                if (spawnTest && !crowd.present()) {
                    finishTest(p, "crowd unloaded");
                    return;
                }
                double[] st = stats();
                int n = (int) st[2];
                double drawMs = n > 0 ? (solidNanos - solidSnap) / 1e6 / n : 0;
                results[phase] = new double[] {st[0], st[1], st[2], drawMs};
                perPhaseMobs[phase] = measuring ? submitted - submittedSnap : 0;
                phase++;
                if (phase >= PHASES) {
                    finishTest(p, "done");
                } else {
                    startPhase(now);
                }
            }
        }
    }

    private void startPhase(long now) {
        testOn = ORDER[phase];
        on = testOn && broken.isEmpty();
        phaseStart = now;
        measuring = false;
        frameCount = 0;
        lastFrame = 0;
    }

    /** Every frame while the test runs: how long it took. */
    @Override
    public void renderWorld(Draw d, Platform p) {
        if (testState == 0) {
            return;
        }
        String line = testState == 1 ? "GPU mobs test: spawning mobs... don't move or turn"
                : "GPU mobs test " + (phase + 1) + "/" + PHASES + ": " + (testOn ? "ON" : "off") + " - don't move or turn";
        d.text(line, (p.screenWidth() - d.width(line)) / 2, 6, 0xFFFFFFFF, true);
        if (testState != 2) {
            return;
        }
        long t = System.nanoTime();
        if (System.currentTimeMillis() - phaseStart >= SETTLE_MS && !measuring) {
            measuring = true;          // settled: start counting from here
            solidSnap = solidNanos;
            submittedSnap = submitted;
            lastFrame = 0;
            frameCount = 0;
        }
        if (measuring && lastFrame != 0) {
            if (frameCount == frames.length) frames = Arrays.copyOf(frames, frames.length * 2);
            frames[frameCount++] = t - lastFrame;
        }
        lastFrame = t;
    }

    /** {average FPS, 1% low FPS, frames}. */
    private double[] stats() {
        long[] f = Arrays.copyOf(frames, frameCount);
        if (f.length < 10) {
            return new double[] {0, 0, f.length};
        }
        long sum = 0;
        for (long v : f) {
            sum += v;
        }
        Arrays.sort(f);
        int n = Math.max(1, f.length / 100);
        long worst = 0;
        for (int i = f.length - n; i < f.length; i++) {
            worst += f[i];
        }
        return new double[] {1e9 * f.length / sum, 1e9 * n / worst, f.length};
    }

    private void finishTest(Platform p, String how) {
        testState = 0;
        testOn = false;
        on = enabled() && broken.isEmpty();
        if (crowd != null) {
            if (spawned > 0 && sameWorld(p) && Math.abs(p.pitch() - CROWD_PITCH) < 0.01f
                    && Math.abs(p.yaw() - crowdYaw) < 0.01f) {
                p.afkLook(0, originalPitch - p.pitch());
            }
            crowd.clear();
            crowd = null;
        }
        StringBuilder b = new StringBuilder("GPU mobs test (" + how + ", " + (spawnTest ? "300 mobs" : "scene") + "):");
        double[] sum = new double[4];   // FPS off, FPS on, drawing ms off, drawing ms on
        int[] cnt = new int[2];
        for (int i = 0; i < PHASES; i++) {
            if (results[i] != null && results[i][2] >= 10 && ORDER[i] == (perPhaseMobs[i] > 0)) {
                int k = ORDER[i] ? 1 : 0;
                sum[k] += results[i][0];
                sum[2 + k] += results[i][3];
                cnt[k]++;
            }
            if (results[i] != null) {
                b.append(String.format(java.util.Locale.ROOT, " | %d %s: %.0f FPS, 1%% low %.0f, model pass %.2f ms/frame, %d frames, %d GPU instances",
                        i + 1, ORDER[i] ? "ON" : "off", results[i][0], results[i][1], results[i][3], (int) results[i][2], perPhaseMobs[i]));
            }
        }
        if (cnt[0] + cnt[1] == PHASES && broken.isEmpty() && "done".equals(how)) {
            p.showMessage(String.format(java.util.Locale.ROOT, "GPU mobs  •  Off %.0f FPS  /  On %.0f FPS",
                    sum[0] / cnt[0], sum[1] / cnt[1]));
            b.append(String.format(java.util.Locale.ROOT, " || AVERAGE off: %.0f FPS, model pass %.2f ms | ON: %.0f FPS, model pass %.2f ms",
                    sum[0] / cnt[0], sum[2] / cnt[0], sum[1] / cnt[1], sum[3] / cnt[1]));
        } else {
            if (sameWorld(p)) p.showMessage(broken.isEmpty()
                    ? "GPU test inconclusive. Check the log for frame and draw counts." : summary());
            b.append(" | Inconclusive. Need all eight phases, at least 10 frames each and GPU draws only during ON phases.");
        }
        if (!broken.isEmpty()) b.append(" | ").append(summary());
        Peregrine.get().log(b.toString());
    }
}
