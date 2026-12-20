package net.peregrine.client.core.modules;

import java.util.Arrays;

import net.peregrine.client.core.Benchmark;
import net.peregrine.client.core.Draw;
import net.peregrine.client.core.Module;
import net.peregrine.client.core.Peregrine;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.settings.ActionSetting;
import net.peregrine.client.core.settings.BoolSetting;
import net.peregrine.client.core.settings.ChoiceSetting;

/** Controls the per-version instanced renderer and measures alternating baseline and GPU runs. */
public final class GpuMobs extends Module implements Module.WorldOverlay {

    /** Read by the game hooks. */
    public static volatile boolean on;
    public static volatile boolean repeatedOnly, timing;
    /** Additional passes are opt-in. */
    public static volatile boolean blockEntities, items, glint;
    /** Set by the adapter: what it drew last frame, and why it stopped if it did. */
    public static volatile int instances, draws, models, passedBack;
    public static volatile String broken = "";
    /** Cumulative CPU time spent in the instrumented model passes. */
    public static volatile long solidNanos;
    /** Monotonic counter. Last-frame statistics can outlive the frame that produced them. */
    public static volatile long submitted;

    public final BoolSetting chests;

    private final BoolSetting itemModels, enchantment;
    private final ChoiceSetting batching;

    public final ActionSetting test;

    public GpuMobs(String version) {
        super("gpu_mobs", "GPU mobs (experimental)",
                "Draws compatible entity models on the GPU",
                Category.PERFORMANCE, false);
        boolean extended = "1.21.11".equals(version) || (version != null && version.startsWith("26.1"));
        boolean integratedGlint = version != null && version.startsWith("26.3");
        boolean atlas = extended || (version != null && (version.startsWith("26.2") || version.startsWith("26.3")));
        batching = extended ? add(new ChoiceSetting("batching", "Batch size", 0,
                "4 or more", "All sizes")) : null;
        chests = atlas ? add(new BoolSetting("chests",
                extended ? "Chests, signs and shulker boxes" : "Chests and shulker boxes", false)) : null;
        itemModels = atlas ? add(new BoolSetting("items", "Items, frames and displays", false)) : null;
        enchantment = extended || integratedGlint ? add(new BoolSetting("glint", "Enchantment glint", false)) : null;
        add(new ActionSetting("scene_test", "Compare this scene", this::buttonText, () -> toggleTest(false, false)));
        test = add(new ActionSetting("ab_test", "300 mobs (creative world)", this::buttonText, () -> toggleTest(true, false)));
        add(new ActionSetting("tune_scene", "Use faster mode for this scene",
                () -> testing() ? "Stop" : "Test & apply", () -> toggleTest(false, true)));
    }

    @Override
    public void tick(Platform p) {
        repeatedOnly = batching != null && batching.index == 0;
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
    private static final int PHASES = GpuComparison.PHASES;
    private final GpuComparison comparison = new GpuComparison();

    private int testState;        // 0 off, 1 spawning, 2 measuring
    private boolean testOn, spawnTest;
    private int spawned, phase;
    private long testStart, phaseStart;
    private long[] frames = new long[1024];
    private int frameCount;
    private long lastFrame;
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

    private boolean tuning, capturedView;
    private double startX, startY, startZ;
    private float startYaw, startPitch;
    private int startWidth, startHeight;
    private String phaseText;

    private void toggleTest(boolean spawn, boolean tune) {
        Platform p = platform();
        if (p == null) {
            return;
        }
        if (testState != 0) {
            finishTest(p, "stopped");
            return;
        }
        if (Benchmark.INSTANCE.running()) {
            p.showMessage("Finish the benchmark first.");
            return;
        }
        if (!p.inWorld() || (spawn && (!p.localWorld() || p.gameMode() != 1)) || !broken.isEmpty()) {
            p.showMessage(broken.isEmpty() ? "Use a singleplayer creative world for the crowd test." : summary());
            return;
        }
        testStart = nowMs();
        testWorld = p.worldKey();
        tuning = tune;
        capturedView = false;
        if (tune) {
            startYaw = p.yaw();
            startPitch = p.pitch();
            startX = p.x();
            startY = p.y();
            startZ = p.z();
            startWidth = p.screenWidth();
            startHeight = p.screenHeight();
        }
        spawnTest = spawn;
        testState = 1;
        testOn = false;
        spawned = 0;
        phase = 0;
        comparison.reset();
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
            startPhase(nowMs());
        }
        timing = true;
        p.openScreen(Platform.Screen.NONE);
        if (spawn) phaseStart = nowMs();
    }

    private void testTick(Platform p) {
        if (!p.windowActive() || !p.showing(Platform.Screen.NONE)) {
            finishTest(p, "lost focus");
            return;
        }
        if (!sameWorld(p) || (spawnTest && p.gameMode() != 1) || !broken.isEmpty()) {
            finishTest(p, "interrupted");
            return;
        }
        // Minecraft recentres the cursor when closing the menu. Capture the
        // original view and restore it once, before sampling the scene.
        if (tuning && !capturedView && nowMs() - testStart >= 750) {
            p.afkLook(startYaw - p.yaw(), startPitch - p.pitch());
            capturedView = true;
        }
        if (tuning && (Math.abs(p.x() - startX) > 0.25 || Math.abs(p.y() - startY) > 0.25
                || Math.abs(p.z() - startZ) > 0.25 || (capturedView && (Math.abs(p.yaw() - startYaw) > 1
                || Math.abs(p.pitch() - startPitch) > 1)) || p.screenWidth() != startWidth
                || p.screenHeight() != startHeight)) {
            finishTest(p, "view changed");
            return;
        }
        long now = nowMs();
        if (now - testStart >= GpuComparison.DEADLINE_MS) {
            finishTest(p, "timed out");
            return;
        }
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
            if (now - phaseStart >= GpuComparison.SETTLE_MS + GpuComparison.PHASE_MS) {
                if (spawnTest && !crowd.present()) {
                    finishTest(p, "crowd unloaded");
                    return;
                }
                comparison.record(phase, frames, frameCount, measuring ? solidNanos - solidSnap : 0,
                        measuring ? submitted - submittedSnap : 0);
                phase++;
                if (phase >= PHASES) {
                    finishTest(p, "done");
                } else {
                    startPhase(now);
                }
            }
        }
    }

    private static long nowMs() {
        return java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime());
    }

    private void startPhase(long now) {
        testOn = GpuComparison.enabled(phase);
        phaseText = "GPU mobs " + (phase + 1) + "/" + PHASES + (testOn ? " · On" : " · Off") + " · Keep still";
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
                : phaseText;
        d.text(line, (p.screenWidth() - d.width(line)) / 2, 6, 0xFFFFFFFF, true);
        if (testState != 2) {
            return;
        }
        long t = System.nanoTime();
        if (!measuring && nowMs() - phaseStart >= GpuComparison.SETTLE_MS) {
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

    private void finishTest(Platform p, String how) {
        testState = 0;
        timing = false;
        testOn = false;
        on = enabled() && broken.isEmpty();
        blockEntities = on && chests != null && chests.value;
        items = on && itemModels != null && itemModels.value;
        glint = on && enchantment != null && enchantment.value;
        if (crowd != null) {
            if (spawned > 0 && sameWorld(p) && Math.abs(p.pitch() - CROWD_PITCH) < 0.01f
                    && Math.abs(p.yaw() - crowdYaw) < 0.01f) {
                p.afkLook(0, originalPitch - p.pitch());
            }
            crowd.clear();
            crowd = null;
        }
        StringBuilder b = new StringBuilder("GPU mobs test (" + how + ", " + (spawnTest ? "300 mobs" : "scene") + "):");
        boolean noDraws = true;
        for (int i = 0; i < PHASES; i++) {
            GpuComparison.Sample sample = comparison.phase(i);
            if (sample == null) continue;
            GpuComparison.Stats stats = sample.stats();
            noDraws &= sample.instances() == 0;
            b.append(String.format(java.util.Locale.ROOT,
                    " | %d %s: %.0f FPS, 1%% low %.0f, model pass %.2f ms/frame, %d frames, %d GPU instances",
                    i + 1, GpuComparison.enabled(i) ? "ON" : "off", stats.fps(), stats.low(), stats.modelMs(),
                    sample.times().length, sample.instances()));
        }
        if (comparison.complete() && broken.isEmpty() && "done".equals(how)) {
            GpuComparison.Stats off = comparison.summarize(false);
            GpuComparison.Stats gpu = comparison.summarize(true);
            p.showMessage(String.format(java.util.Locale.ROOT, "GPU mobs  •  Off %.0f FPS  /  On %.0f FPS",
                    off.fps(), gpu.fps()));
            p.showMessage(String.format(java.util.Locale.ROOT, "1%% lows  •  Off %.0f FPS  /  On %.0f FPS",
                    off.low(), gpu.low()));
            if (tuning) {
                GpuComparison.Decision decision = comparison.choose(off, gpu);
                if (decision == GpuComparison.Decision.KEEP) {
                    p.showMessage("No clear winner. Kept your setting.");
                } else {
                    boolean useGpu = decision == GpuComparison.Decision.GPU;
                    setEnabled(useGpu);
                    on = useGpu;
                    Peregrine.get().markDirty();
                    p.showMessage("GPU mobs " + (useGpu ? "enabled" : "disabled") + " after testing this scene.");
                }
                b.append(" | Selection ").append(decision);
            }
            b.append(String.format(java.util.Locale.ROOT,
                    " || AVERAGE off: %.1f FPS, 1%% low %.1f, model pass %.3f ms | ON: %.1f FPS, 1%% low %.1f, model pass %.3f ms",
                    off.fps(), off.low(), off.modelMs(), gpu.fps(), gpu.low(), gpu.modelMs()));
        } else {
            String message = "GPU test incomplete. See the game log for phase results.";
            if ("view changed".equals(how)) {
                message = "View changed. Keep still during the test. Settings unchanged.";
            } else if ("lost focus".equals(how)) {
                message = "GPU test stopped. Stay in the game with menus closed.";
            } else if ("timed out".equals(how)) {
                message = "Test stopped before the idle FPS limit. Keep the game in focus and try again.";
            } else if (noDraws && "done".equals(how)) {
                message = repeatedOnly ? "No GPU batches. Try a crowd or set Batch size to All sizes."
                        : "No compatible models were drawn. Check the view and shader settings.";
            }
            if (sameWorld(p)) p.showMessage(broken.isEmpty() ? message : summary());
            b.append(" | Inconclusive. ").append(message);
        }
        comparison.reset();
        if (!broken.isEmpty()) b.append(" | ").append(summary());
        Peregrine.get().log(b.toString());
    }
}
