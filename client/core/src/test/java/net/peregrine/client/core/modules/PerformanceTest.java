package net.peregrine.client.core.modules;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.peregrine.client.core.Benchmark;
import net.peregrine.client.core.Peregrine;
import net.peregrine.client.core.Platform;

/** Exercises transitions with real modules against an isolated, in-memory set of video options. */
public final class PerformanceTest {
    private static Path dir;
    private static String instance = "config";
    private static boolean active = true, ready = true, playing = true;
    private static int shown;
    private static int fps = 20, render = 12, particles = 1;
    private static double entity = 1;
    private static final Map<String, Integer> video = new HashMap<>(Map.of("max_fps", 60, "vsync", 1));
    private static final Platform p = (Platform) Proxy.newProxyInstance(Platform.class.getClassLoader(),
            new Class<?>[]{Platform.class}, (o, method, a) -> switch (method.getName()) {
                case "configFile" -> dir.resolve(instance).resolve("client.json");
                case "minecraftVersion" -> "1.21.11";
                case "dimension" -> "minecraft:overworld";
                case "gameDir" -> dir;
                case "windowActive" -> active;
                case "showing" -> playing;
                case "terrainReady" -> ready;
                case "supports", "inWorld" -> true;
                case "isModLoaded" -> false;
                case "video" -> video.getOrDefault(a[0], 0);
                case "setVideo" -> video.put((String) a[0], (Integer) a[1]);
                case "fps" -> fps;
                case "shownFps" -> shown;
                case "entityDistance" -> entity;
                case "particleLevel" -> particles;
                case "renderDistance" -> render;
                case "setRenderDistance" -> render = (int) a[0];
                case "setParticleLevel" -> particles = (int) a[0];
                case "setEntityDistance" -> entity = (double) a[0];
                case "saveOptions", "reloadChunks" -> null;
                default -> throw new AssertionError(method);
            });

    private static void ticks(StableFps stable, int n) {
        for (int i = 0; i < n; ++i) stable.tick(p);
    }

    private static void stableFps() {
        StableFps stable = new StableFps();
        stable.settings().getFirst().load("5"); // 240 FPS target with a 60 FPS cap
        active = false;
        ticks(stable, 500);
        active = true;
        GpuMobs.timing = true;
        ticks(stable, 500);
        GpuMobs.timing = false;
        fps = 60;
        ticks(stable, 500);
        assert stable.level() == 0 && render == 12 && particles == 1;
        video.put("max_fps", 260);
        video.put("refresh", 60);
        ticks(stable, 500);
        assert stable.level() == 0;
        video.put("max_fps", 60);
        fps = 20;
        ready = false;
        ticks(stable, 600);
        assert stable.level() == 2 && render == 12 && entity == 0.6;
        ready = true;
        ticks(stable, 100);
        assert render == 10;
        ready = false;
        fps = 59;
        ticks(stable, 600);
        assert render == 10;
        ready = true;
        ticks(stable, 1200);
        assert stable.level() == 0 && render == 12 && particles == 1 && entity == 1;
        fps = 20;
        ticks(stable, 600);
        assert render == 10;
        entity = 1.5;
        ticks(stable, 1);
        assert entity == 1.5 && render == 12 && particles == 1;
        ticks(stable, 600);
        assert render == 10 && particles == 2;
        render = 14; // launcher edit after a crash
        new StableFps().recover(p);
        assert render == 14 && particles == 1 && entity == 1.5;
        assert !Files.exists(dir.resolve("config/peregrine-stable-fps.txt"));
    }

    private static void presets() {
        Peregrine pc = Peregrine.init(p);
        PerformancePresets presets = (PerformancePresets) pc.module("light_engine");
        StableFps stable = (StableFps) pc.module("stable_fps");
        stable.settings().getFirst().load("3");
        pc.module("boost").setEnabled(false);
        pc.module("smooth_join").setEnabled(false);
        ticks(stable, 500);
        assert stable.level() == 3;
        presets.setEnabled(true);
        presets.apply(p, 0);
        assert render == 6 && entity == 0.5 && stable.level() == 0;
        assert pc.module("hide_plants").enabled() && pc.module("boost").enabled();
        presets.apply(p, 3);
        assert !pc.module("hide_plants").enabled() && !pc.module("boost").enabled();
        assert video.get("max_fps") == 60 && video.get("vsync") == 1;
        presets.setEnabled(false);
        assert render == 14 && entity == 1.5 && particles == 1;
        assert !pc.module("smooth_join").enabled() && stable.settings().getFirst().save().equals(3);
        stable.setEnabled(false);
        presets.setEnabled(true);
        presets.apply(p, 2);
        presets.setEnabled(false);
        assert !stable.enabled() && !pc.module("fewer_particles").enabled();
    }

    private static void separateInstances() throws Exception {
        Peregrine first = Peregrine.init(p);
        PerformancePresets a = (PerformancePresets) first.module("light_engine");
        a.setEnabled(true);
        a.apply(p, 0);
        assert render == 6;
        instance = "another-instance";
        render = 18;
        entity = 2;
        particles = 0;
        Peregrine second = Peregrine.init(p);
        PerformancePresets b = (PerformancePresets) second.module("light_engine");
        b.setEnabled(true);
        b.apply(p, 1);
        assert render == 10;
        b.setEnabled(false);
        assert render == 18 && entity == 2 && particles == 0;
        instance = "config";
        render = 6;
        entity = 0.5;
        particles = 2;
        var rejoined = Peregrine.init(p);
        var recovered = (PerformancePresets) rejoined.module("light_engine");
        recovered.recover(p);
        assert render == 14 && entity == 1.5 && particles == 1;
        assert !Files.exists(dir.resolve("config/dart-preset-video.properties"));
        // Recover an existing snapshot from the previous launcher.
        Path old = dir.resolve("shared/light-engine-yours.txt");
        Files.writeString(old, "render=9\nentity=0.75\nparticles=2\nboost.block_entities=72\n");
        recovered.setEnabled(true);
        recovered.setEnabled(false);
        assert render == 9 && entity == 0.75 && particles == 2;
        assert ((Boost) rejoined.module("boost")).blockEntities.value == 72;
        assert !Files.exists(old);
    }

    private static void hud() {
        FpsHud hud = new FpsHud();
        fps = 90;
        String text = hud.value(p);
        assert text.equals("90") && text == hud.value(p);
        shown = 180;
        assert hud.value(p).equals("180  (90 drawn)");
        hud.settings().stream().filter(s -> s.id.equals("plain")).findFirst().orElseThrow().load("true");
        assert hud.value(p).equals("180");
        StringBuilder line = new StringBuilder();
        var type = net.peregrine.client.core.Draw.class;
        var draw = (net.peregrine.client.core.Draw) Proxy.newProxyInstance(type.getClassLoader(),
                new Class<?>[]{type}, (o, method, a) -> {
                    assert method.getName().equals("width");
                    line.setLength(0);
                    line.append(a[0]);
                    return line.length();
                });
        hud.width(draw, p);
        assert line.toString().equals("FPS 180");
        hud.settings().stream().filter(s -> s.id.equals("style")).findFirst().orElseThrow().load("3");
        hud.settings().stream().filter(s -> s.id.equals("case")).findFirst().orElseThrow().load("2");
        hud.width(draw, p);
        assert line.toString().equals("[fps: 180]");
        shown = 0;
        fps = 20;
        hud.width(draw, p);
        assert line.toString().equals("[fps: 20]");
        ParticleControl particles = new ParticleControl();
        particles.setEnabled(true);
        float[] keep = net.peregrine.client.core.Hooks.particleKeep;
        particles.tick(p);
        assert keep == net.peregrine.client.core.Hooks.particleKeep;
        particles.settings().getFirst().load("3");
        particles.tick(p);
        assert keep[0] > 0 && net.peregrine.client.core.Hooks.particleKeep[0] == 0;
        particles.setEnabled(false);
    }

    private static void benchmark() throws Exception {
        Benchmark b = Benchmark.INSTANCE;
        b.start(p, true);
        assert b.running() && b.camera(1, 2, 3) == null;
        StableFps stable = new StableFps();
        ticks(stable, 500);
        assert stable.level() == 0;
        active = false;
        b.frame(System.nanoTime());
        assert !b.running() && b.result().get(1).contains("stopped");
        active = true;
        b.start(p, false);
        assert b.camera(1, 2, 3) != null;
        playing = false;
        b.frame(System.nanoTime());
        assert !b.running();
        playing = true;
        b.start(p, true);
        long start = System.nanoTime() + 5_000_000_000L;
        for (int i = 0; i <= 5000; ++i) b.frame(start + i * 10_000_000L);
        assert !b.running() && b.result().get(1).equals("100 FPS average");
        String report = Files.readString(dir.resolve("config/peregrine-benchmarks.txt"));
        assert report.contains("Gameplay") && !report.contains("Camera flight");
        assert report.contains("0 over 50 ms");
    }

    public static void main(String[] args) throws Exception {
        dir = Files.createTempDirectory("dart-options-");
        System.setProperty("peregrine.config", dir.resolve("shared/settings.json").toString());
        try {
            stableFps();
            presets();
            separateInstances();
            hud();
            benchmark();
        } finally {
            try (var entries = Files.walk(dir)) {
                for (var path : entries.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        System.out.println("Passed Stable FPS, profile recovery, HUD and benchmark checks");
    }
}
