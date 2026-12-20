package net.peregrine.client.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/** A deterministic render clock, separate from ticks and any generated frames. */
public final class SessionStatsTest {
    private final Thread game = Thread.currentThread();
    private Object level = new Object();
    private boolean focused = true, playing = true;
    private long now;
    private int snapshots;
    private final SessionStats stats = new SessionStats();
    private final Path folder;
    private final Platform platform;

    private SessionStatsTest(Path folder) {
        this.folder = folder;
        platform = (Platform) Proxy.newProxyInstance(Platform.class.getClassLoader(),
                new Class<?>[]{Platform.class}, (o, method, args) -> {
                    assert Thread.currentThread() == game : "game access from the writer";
                    return switch (method.getName()) {
                        case "inWorld" -> level != null;
                        case "worldIdentity" -> level;
                        case "windowActive" -> focused;
                        case "showing" -> playing && args[0] == Platform.Screen.NONE;
                        case "gameDir" -> this.folder;
                        case "minecraftVersion" -> { snapshots++; yield "test"; }
                        default -> throw new AssertionError(method);
                    };
                });
    }

    private void frames(int count, int ms) {
        for (int i = 0; i < count; i++) stats.frame(platform, now += TimeUnit.MILLISECONDS.toNanos(ms), false);
    }

    private void enter() {
        frames(1, 0);
        frames(3000, 10);
    }

    private void exercise() throws Exception {
        enter();
        frames(3000, 5);
        assert snapshots == 0;
        // Neither side of an interruption belongs in the slowest frames.
        playing = false;
        frames(1, 4000);
        playing = true;
        frames(1, 4000);
        focused = false;
        frames(1, 5000);
        focused = true;
        frames(1, 5000);
        stats.frame(platform, now += TimeUnit.SECONDS.toNanos(10), true);
        frames(1, 900);
        frames(1000, 5);
        assert snapshots == 1;
        Path file = folder.resolve("peregrine-stats.json");
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (!Files.exists(file) && System.nanoTime() < until) Thread.sleep(5);
        assert JsonParser.parseString(Files.readString(file)).getAsJsonObject().get("low_fps").getAsLong() == 200;

        // A dimension change and reconnect both restart the warmup.
        level = new Object();
        enter();
        level = null;
        frames(1, 1000);
        level = new Object();
        enter();
        frames(7880, 5);
        frames(60, 10);
        frames(60, 30);
        assert snapshots == 1;
        stats.close(platform);
        stats.close(platform);
        frames(5, 20000);
        assert snapshots == 2;
        JsonObject record = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        assert record.get("mc").getAsString().equals("test") && record.get("at").getAsLong() > 0;
        assert record.get("minutes").getAsLong() == 1;
        assert record.get("measured_ms").getAsLong() == 61800;
        assert record.get("frames").getAsLong() == 12000;
        assert record.get("frames_25ms").getAsLong() == 60;
        assert record.get("frames_50ms").getAsLong() == 0;
        assert record.get("avg_fps").getAsLong() == 194 : record; // 12,000 frames in 61.8 seconds
        assert record.get("low_fps").getAsLong() == 50 : record;  // 120 frames in 2.4 seconds
        // A short session should leave the last full report untouched.
        SessionStats shortSession = new SessionStats();
        shortSession.frame(platform, now, false);
        shortSession.frame(platform, now += TimeUnit.SECONDS.toNanos(30), false);
        shortSession.frame(platform, now += TimeUnit.SECONDS.toNanos(10), false);
        shortSession.close(platform);
        assert snapshots == 2;
        assert JsonParser.parseString(Files.readString(file)).getAsJsonObject().equals(record);
        Files.delete(file);
    }

    private void consecutiveSnapshots() throws Exception {
        enter();
        frames(19999, 10);
        assert snapshots == 3; // at 20, 80 and 140 measured seconds
        frames(1, 10);
        assert snapshots == 4;
        frames(497, 40);
        frames(1, 24);
        frames(1, 25);
        frames(1, 50);
        stats.close(platform);
        Path file = folder.resolve("peregrine-stats.json");
        JsonObject record = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        assert record.get("frames_25ms").getAsLong() == 499;
        assert record.get("frames_50ms").getAsLong() == 1;
        // The cutoff runs through the bin of 497 equal 40 ms intervals.
        assert record.get("low_fps").getAsLong() == 25 : record;
        assert record.get("avg_fps").getAsLong() == 93 : record;
        assert record.get("minutes").getAsLong() == 3;
        Files.delete(file);
    }

    public static void main(String[] args) throws Exception {
        Path folder = Files.createTempDirectory("dart-session-");
        try {
            new SessionStatsTest(folder).exercise();
            new SessionStatsTest(folder).consecutiveSnapshots();
        } finally {
            Files.deleteIfExists(folder.resolve("peregrine-stats.json"));
            Files.delete(folder);  // also catches leftover temporary files
        }
        System.out.println("Passed session frame pacing, boundaries and report checks");
    }
}
