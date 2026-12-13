package net.peregrine.client.core.modules;

import net.peregrine.client.core.Benchmark;
import net.peregrine.client.core.Module;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.settings.BoolSetting;
import net.peregrine.client.core.settings.ChoiceSetting;
import net.peregrine.client.core.settings.SliderSetting;

/**
 * Stable FPS: when a busy server or a big build drags FPS under your target for a
 * few seconds, it eases off the costliest settings one step at a time (particles,
 * then entity distance, then render distance), and puts them back once FPS has
 * room again. Your own choices are what it goes back to; nothing is saved lowered.
 */
public final class StableFps extends Module {

    static final int[] TARGETS = {30, 60, 90, 120, 144, 240};
    static final int SLOW_TICKS = 100;    // 5 s under target before stepping down
    static final int FAST_TICKS = 400;    // 20 s with room to spare before stepping up
    static final int SETTLE_TICKS = 100;  // wait after a change for FPS to settle

    private final ChoiceSetting target = add(new ChoiceSetting("target", "Keep FPS above", 1,
            "30", "60", "90", "120", "144", "240"));
    private final BoolSetting distance = add(new BoolSetting("distance", "Lower render distance", true));
    private final SliderSetting floor = add(new SliderSetting("floor", "Lowest render distance", 2f, 16f, 1f, 6f, "%.0f chunks"));

    private int level;          // 0 = your settings; each step lowers one more thing
    private int origRender = -1;
    private double origEntity;
    private int origParticles;
    private int setRender = -1; // what we last set, to notice changes made by the player
    private int setParticles = -1;
    private double setEntity;
    private int slow, fast, settle;
    private int refresh, refreshCountdown;
    private boolean checkedLeftovers;

    public StableFps() {
        super("stable_fps", "Stable FPS",
                "Lowers settings when FPS drops",
                Category.PERFORMANCE, true);
    }

    /** Applies a policy from the Performance page while retaining the player's base video settings. */
    void applyPreset(int targetIndex, boolean lowerDistance, int minimumChunks) {
        target.index = targetIndex;
        distance.value = lowerDistance;
        floor.value = minimumChunks;
        slow = fast = settle = 0;
        setEnabled(true);
    }

    public int level() {
        return level;
    }

    /**
     * Minecraft can save its options while they're lowered (and a crash skips putting
     * them back), so the originals are kept in a small file while anything is lowered.
     * If it's still there at the next start, those are put back first.
     */
    private java.nio.file.Path leftovers(Platform p) {
        // Video options belong to an instance, even when DART's module config is shared.
        java.nio.file.Path cfg = p.configFile();
        return cfg == null ? null : cfg.resolveSibling("peregrine-stable-fps.txt");
    }

    private void remember(Platform p) {
        java.nio.file.Path f = leftovers(p);
        if (f == null) {
            return;
        }
        try {
            java.nio.file.Files.createDirectories(f.getParent());
            java.nio.file.Files.write(f, (origRender + " " + origEntity + " " + origParticles
                    + " " + setRender + " " + setEntity + " " + setParticles + "\n")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception e) {
            // not fatal: the normal restore still runs
        }
    }

    private void forget(Platform p) {
        java.nio.file.Path f = leftovers(p);
        try {
            if (f != null) {
                java.nio.file.Files.deleteIfExists(f);
            }
        } catch (Exception e) {
            // ignore
        }
    }

    /** Run before presets, including when the module was disabled in another instance. */
    public void recover(Platform p) {
        if (checkedLeftovers) return;
        checkedLeftovers = true;
        java.nio.file.Path f = leftovers(p);
        if (f == null || !java.nio.file.Files.isRegularFile(f)) return;
        try {
            String[] v = java.nio.file.Files.readString(f).trim().split(" ");
            if (v.length != 3 && v.length != 6) return;
            int render = Integer.parseInt(v[0]);
            double entity = Double.parseDouble(v[1]);
            int particles = Integer.parseInt(v[2]);
            if (!Double.isFinite(entity) || entity < 0.5 || entity > 5 || particles < 0 || particles > 2) return;
            // An edit in the launcher after a crash takes precedence over our recovery note.
            boolean legacy = v.length == 3;
            boolean sameRender = legacy || Integer.parseInt(v[3]) == p.renderDistance();
            boolean sameEntity = legacy || Double.compare(Double.parseDouble(v[4]), p.entityDistance()) == 0;
            boolean sameParticles = legacy || Integer.parseInt(v[5]) == p.particleLevel();
            if (sameRender && render > 0 && render != p.renderDistance()) p.setRenderDistance(render);
            if (sameEntity) p.setEntityDistance(entity);
            if (sameParticles) p.setParticleLevel(particles);
            p.saveOptions();
            forget(p);
        } catch (NumberFormatException e) {
            forget(p);
        } catch (java.io.IOException e) {
            // Keep the note if reading failed.
        }
    }

    @Override
    public void tick(Platform p) {
        recover(p);
        if (!p.windowActive() || !p.showing(Platform.Screen.NONE)
                || Benchmark.INSTANCE.running() || GpuMobs.timing) {
            slow = fast = refreshCountdown = 0;
            return;
        }
        if (level > 0 && playerChangedOptions(p)) {
            reset(p);
            settle = SETTLE_TICKS;
            return;
        }
        if (level > 2 && (!distance.value || level > maxLevel()
                || setRender < Math.min(origRender, Math.round(floor.value)))) {
            level = Math.min(level, maxLevel());
            apply(p);
            slow = fast = 0;
            settle = SETTLE_TICKS;
            return;
        }
        if (settle > 0) {
            settle--;
            return;
        }
        int fps = p.fps();
        if (fps <= 0) {
            return;
        }
        // A fixed frame limit can make both the target and the recovery threshold unreachable.
        int limit = p.video("max_fps");
        if (limit >= 260) limit = 0;
        if (p.video("vsync") == 1) {
            // Query the current monitor infrequently, and again after changing windows.
            if (refreshCountdown-- <= 0) {
                refresh = p.video("refresh");
                refreshCountdown = 99;
            }
            if (refresh > 0 && (limit <= 0 || refresh < limit)) limit = refresh;
        } else {
            refreshCountdown = 0;
        }
        boolean capped = limit > 0;
        int want = capped ? Math.min(limit, TARGETS[target.index]) : TARGETS[target.index];
        double recoverAt = capped ? Math.min(limit * 0.95, want * 1.3) : want * 1.3;
        slow = fps < want * 0.85 ? slow + 1 : 0;
        fast = level > 0 && fps >= recoverAt ? fast + 1 : 0;
        if (slow >= SLOW_TICKS) {
            slow = 0;
            if (level == 0) {
                origRender = p.renderDistance();
                origEntity = p.entityDistance();
                origParticles = p.particleLevel();
            }
            // A distance change rebuilds the view. Do not restart a build already in flight.
            if (level < maxLevel() && (level < 2 || p.terrainReady())) {
                level++;
                apply(p);
                settle = SETTLE_TICKS;
            }
        } else if (fast >= FAST_TICKS) {
            fast = 0;
            if (level > 2 && !p.terrainReady()) {
                fast = FAST_TICKS - 20;
                return;
            }
            level--;
            apply(p);
            settle = SETTLE_TICKS;
        }
    }

    private int maxLevel() {
        int steps = 2;
        if (distance.value && origRender > 0) {
            steps += Math.max(0, (origRender - Math.round(floor.value) + 1) / 2);
        }
        return steps;
    }

    private void apply(Platform p) {
        if (level <= 0) {
            reset(p);
            return;
        }
        p.setParticleLevel(Math.max(origParticles, 2));
        p.setEntityDistance(level >= 2 ? Math.min(origEntity, Math.max(0.5, origEntity * 0.6)) : origEntity);
        if (origRender > 0) {
            int r = origRender;
            if (level >= 3) {
                r = Math.max(Math.min(origRender, Math.round(floor.value)), origRender - 2 * (level - 2));
            }
            if (p.renderDistance() != r) {
                p.setRenderDistance(r);
            }
            setRender = p.renderDistance();
        }
        setParticles = p.particleLevel();
        setEntity = p.entityDistance();
        remember(p);
    }

    private boolean playerChangedOptions(Platform p) {
        return (setRender >= 0 && p.renderDistance() != setRender)
                || p.particleLevel() != setParticles || Double.compare(p.entityDistance(), setEntity) != 0;
    }

    /** Release only the options we still own. A manual edit always wins. */
    void reset(Platform p) {
        slow = fast = settle = 0;
        if (setParticles < 0) return;
        if (p.particleLevel() == setParticles) p.setParticleLevel(origParticles);
        if (Double.compare(p.entityDistance(), setEntity) == 0) p.setEntityDistance(origEntity);
        if (origRender > 0 && p.renderDistance() == setRender && setRender != origRender) {
            p.setRenderDistance(origRender);
        }
        level = 0;
        setRender = setParticles = -1;
        origRender = -1;
        forget(p);
    }

    @Override
    protected void onDisable() {
        shutdown(platform());
    }

    @Override
    public void shutdown(Platform p) {
        slow = fast = settle = 0;
        if (setParticles >= 0) {
            reset(p);
            p.saveOptions();
        }
    }
}
