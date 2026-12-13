package net.peregrine.client.core.modules;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Properties;

import net.peregrine.client.core.Module;
import net.peregrine.client.core.Peregrine;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.settings.ChoiceSetting;
import net.peregrine.client.core.settings.Setting;

/**
 * DART presets: one switch that takes over the game's render settings and DART Client's FPS
 * features, set for a preset (Potato, Balanced, Max FPS, Quality). Your own settings are kept
 * aside while it's on and put back when it's switched off.
 */
public final class PerformancePresets extends Module {

    public static final String[] PRESETS = {"Potato", "Balanced", "Max FPS", "Quality"};
    public static final String[] ABOUT = {
        "Short view with fewer effects",
        "Moderate distance and effects",
        "As many frames as possible",
        "Longer view and full detail"
    };

    public final ChoiceSetting preset = add(new ChoiceSetting("preset", "Preset", 1, PRESETS));

    /** {render distance, simulation, entity distance x100, particles, clouds, smooth lighting, biome blend, mipmaps, entity shadows} */
    private static final int[][] VIDEO = {
        {6, 5, 50, 2, 0, 0, 0, 0, 0},
        {10, 8, 75, 1, 1, 1, 2, 2, 0},
        {8, 6, 60, 2, 0, 1, 0, 1, 0},
        {16, 12, 100, 0, 2, 1, 5, 4, 1},
    };
    private static final String[] KEYS = {"simulation", "clouds", "smooth_lighting", "biome_blend", "mipmaps", "entity_shadows"};
    private static final String[] MANAGED = {"boost", "fewer_particles", "hide_plants", "smooth_join", "entity_culling", "stable_fps"};
    /** Performance boost per preset: {particle cap, chests and signs distance, items and frames distance, world resolution choice}. 16000 / 128 = no limit. */
    private static final int[][] BOOST = {
        {1000, 16, 16, 3},
        {4000, 48, 48, 0},
        {1500, 24, 24, 1},
        {16000, 128, 128, 0},
    };
    private static final String[][] FEATURES = {
        {"boost", "fewer_particles", "hide_plants", "smooth_join", "entity_culling"},
        {"boost", "fewer_particles", "smooth_join", "entity_culling"},
        {"boost", "fewer_particles", "hide_plants", "smooth_join", "entity_culling"},
        {"smooth_join", "entity_culling"},
    };

    private int applied = -1;
    private boolean checked;

    public PerformancePresets() {
        super("light_engine", "DART presets",
                "One-click FPS presets",
                Category.PERFORMANCE, false);
    }

    @Override
    protected void onEnable() {
        applied = -1;
    }

    @Override
    public void tick(Platform p) {
        if (applied != preset.index) {
            apply(p, preset.index);
        }
    }

    @Override
    protected void onDisable() {
        Platform p = platform();
        if (p != null) {
            restore(p);
        }
        applied = -1;
    }

    /** Sets everything for preset i now (keeping your own settings aside the first time). */
    public void apply(Platform p, int i) {
        i = Math.max(0, Math.min(PRESETS.length - 1, i));
        preset.index = i;
        Peregrine pc = Peregrine.get();
        StableFps stable = (StableFps) pc.module("stable_fps");
        stable.recover(p);
        stable.reset(p);
        Properties original;
        try {
            original = keep(pc, p);
        } catch (Exception e) {
            pc.log("Unable to back up video settings: " + e);
            p.showMessage("Could not save your current settings. Preset skipped.");
            applied = i;
            return;
        }
        int[] v = VIDEO[i];
        p.setRenderDistance(v[0]);
        p.setVideo("simulation", v[1]);
        p.setEntityDistance(v[2] / 100.0);
        p.setParticleLevel(v[3]);
        p.setVideo("clouds", v[4]);
        p.setVideo("smooth_lighting", v[5]);
        p.setVideo("biome_blend", v[6]);
        p.setVideo("mipmaps", v[7]);
        p.setVideo("entity_shadows", v[8]);
        // Respect the user's FPS limit and VSync on every preset.
        Module bm = pc.module("boost");
        if (bm instanceof Boost) {
            Boost b = (Boost) bm;
            int[] k = BOOST[i];
            b.particles.value = k[0];
            b.blockEntities.value = k[1];
            b.smallEntities.value = k[2];
            if (p.supports("boost_world_scale")) {
                b.resolution.index = k[3];
            }
        }
        for (String id : MANAGED) {
            if (id.equals("stable_fps")) continue;
            Module m = pc.module(id);
            if (m != null && p.supports(id)) {
                boolean initial = Boolean.parseBoolean(original.getProperty("enabled." + id, String.valueOf(m.enabled())));
                m.setEnabled(initial || Arrays.asList(FEATURES[i]).contains(id));
            }
        }
        switch (i) {
            case 0: stable.applyPreset(1, true, 6); break;
            case 1: stable.applyPreset(2, true, 10); break;
            case 2: stable.applyPreset(4, false, 8); break;
            default: stable.applyPreset(2, false, 12);
        }
        p.saveOptions();
        applied = i;
        pc.markDirty();
    }

    // Video options are local to a Minecraft instance. Module settings can be shared by the launcher.
    private static Path videoFile(Platform p) {
        return p.configFile().resolveSibling("dart-preset-video.properties");
    }

    private static Path moduleFile(Peregrine pc) {
        return pc.configPath().resolveSibling("dart-preset-modules.properties");
    }

    private static Properties read(Path file) throws java.io.IOException {
        Properties values = new Properties();
        try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            values.load(reader);
        }
        return values;
    }

    private static void write(Path file, Properties values) throws java.io.IOException {
        Files.createDirectories(file.getParent());
        Path tmp = Files.createTempFile(file.getParent(), "preset-", ".tmp");
        try {
            try (var writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                values.store(writer, "DART settings before enabling a performance preset");
            }
            Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static boolean managedSetting(String id, String key) {
        return id.equals("boost") && (key.equals("particles") || key.equals("block_entities")
                || key.equals("small_entities") || key.equals("world_scale"))
                || id.equals("stable_fps") && (key.equals("target") || key.equals("distance") || key.equals("floor"));
    }

    private static Properties keep(Peregrine pc, Platform p) throws java.io.IOException {
        Path video = videoFile(p);
        if (!Files.exists(video)) {
            Properties v = new Properties();
            v.setProperty("render", String.valueOf(p.renderDistance()));
            v.setProperty("entity", String.valueOf(p.entityDistance()));
            v.setProperty("particles", String.valueOf(p.particleLevel()));
            for (String key : KEYS) v.setProperty(key, String.valueOf(p.video(key)));
            write(video, v);
        }
        Path file = moduleFile(pc);
        if (Files.exists(file)) return read(file);
        Properties original = new Properties();
        for (String id : MANAGED) {
            Module m = pc.module(id);
            if (m == null) continue;
            original.setProperty("enabled." + id, String.valueOf(m.enabled()));
            for (Setting setting : m.settings()) {
                if (managedSetting(id, setting.id)) original.setProperty(id + "." + setting.id, String.valueOf(setting.save()));
            }
        }
        write(file, original);
        return original;
    }

    /** The player might have switched the preset off while using another instance. */
    public void recover(Platform p) {
        if (checked) return;
        checked = true;
        if (!enabled() && Files.isRegularFile(videoFile(p))) restore(p);
    }

    private void restore(Platform p) {
        Peregrine pc = Peregrine.get();
        Path video = videoFile(p), modules = moduleFile(pc);
        Path legacy = pc.configPath().resolveSibling("light-engine-yours.txt");
        try {
            if (!Files.exists(video) && !Files.exists(modules) && !Files.exists(legacy)) return;
            ((StableFps) pc.module("stable_fps")).reset(p);
            Properties v = Files.exists(video) ? read(video) : new Properties();
            Properties saved = Files.exists(modules) ? read(modules) : new Properties();
            // The older combined snapshot contains only video and boost values.
            if (Files.isRegularFile(legacy)) {
                Properties previous = read(legacy);
                v.putAll(previous);
                saved.putAll(previous);
            }
            for (String id : MANAGED) {
                Module m = pc.module(id);
                if (m == null) continue;
                for (Setting setting : m.settings()) {
                    String value = saved.getProperty(id + "." + setting.id);
                    if (value != null && managedSetting(id, setting.id)) setting.load(value);
                }
                String enabled = saved.getProperty("enabled." + id);
                if (enabled != null) m.setEnabled(Boolean.parseBoolean(enabled));
            }
            if (v.containsKey("render")) {
                int r = Integer.parseInt(v.getProperty("render"));
                if (r > 0 && r != p.renderDistance()) p.setRenderDistance(r);
                p.setEntityDistance(Double.parseDouble(v.getProperty("entity")));
                p.setParticleLevel(Integer.parseInt(v.getProperty("particles")));
                for (String key : KEYS) restoreVideo(p, v, key);
                restoreVideo(p, v, "max_fps");
                restoreVideo(p, v, "vsync");
                p.saveOptions();
            }
            Files.deleteIfExists(video);
            Files.deleteIfExists(modules);
            Files.deleteIfExists(legacy);
            pc.markDirty();
        } catch (Exception e) {
            pc.log("Could not restore preset settings: " + e);
            p.showMessage("Unable to restore the full preset. Your backup was kept.");
        }
    }

    private static void restoreVideo(Platform p, Properties values, String key) {
        int value = Integer.parseInt(values.getProperty(key, "-1"));
        if (value >= 0 && value != p.video(key)) p.setVideo(key, value);
    }
}
