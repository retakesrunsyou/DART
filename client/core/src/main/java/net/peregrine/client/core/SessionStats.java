package net.peregrine.client.core;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Frame times for the launcher's last-session report. All game state stays on the render thread. */
final class SessionStats {
    private static final long WARMUP = TimeUnit.SECONDS.toNanos(30);
    private static final long MIN_PLAY = TimeUnit.SECONDS.toNanos(20);
    private static final long MINUTE = TimeUnit.MINUTES.toNanos(1);

    // Group durations by their leading eight bits. Each bin retains its exact
    // total. Only a bin crossing the slowest 1% boundary needs an estimate.
    private static final int BITS = 7;
    private final long[] counts = new long[(Long.SIZE - BITS) << BITS];
    private final long[] times = new long[counts.length];
    private long frames, elapsed, slow25, slow50, nextSave = MIN_PLAY;
    private Object world;
    private long warmup, last;
    private boolean active, closed;

    // A slow disk can leave one save in progress and one pending. A newer
    // cumulative snapshot supersedes an older pending one, including at exit.
    private final ThreadPoolExecutor writer = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(1), job -> {
                Thread thread = new Thread(job, "DART session stats");
                thread.setDaemon(true);
                return thread;
            }, new ThreadPoolExecutor.DiscardOldestPolicy());

    void frame(Platform p, long now, boolean benchmarking) {
        if (closed) return;
        if (benchmarking) {
            active = false;
            return;
        }
        Object current;
        boolean playing;
        try {
            current = p.inWorld() ? p.worldIdentity() : null;
            playing = current != null && p.windowActive() && p.showing(Platform.Screen.NONE);
        } catch (RuntimeException unavailable) {
            // An adapter can lose the window or level during a transition.
            active = false;
            return;
        }
        if (current != world) {
            world = current;
            warmup = WARMUP;
            active = false;
        }
        if (!playing) {
            active = false;
            return;
        }
        long delta = now - last;
        last = now;
        if (!active) {
            active = true;
            return;
        }
        if (delta <= 0) return;
        if (warmup > 0) {
            warmup -= delta;
            return;
        }

        int shift = Math.max(0, Long.SIZE - 1 - Long.numberOfLeadingZeros(delta) - BITS);
        int bin = (shift << BITS) + (int) (delta >>> shift);
        counts[bin]++;
        times[bin] += delta;
        frames++;
        if (delta >= 25_000_000L) {
            slow25++;
            if (delta >= 50_000_000L) slow50++;
        }
        elapsed += delta;
        if (elapsed >= nextSave) {
            nextSave = elapsed + MINUTE;
            publish(p);
        }
    }

    private long lowFps() {
        long slow = Math.max(1, frames / 100);
        long remaining = slow;
        double duration = 0;
        for (int i = counts.length - 1; remaining > 0; i--) {
            long n = counts[i];
            if (n == 0) continue;
            long take = Math.min(n, remaining);
            duration += take == n ? times[i] : times[i] * ((double) take / n);
            remaining -= take;
        }
        return Math.round(slow * 1e9 / duration);
    }

    private void publish(Platform p) {
        try {
            writer.execute(new Snapshot(p.gameDir(), p.minecraftVersion(),
                    Math.round(frames * 1e9 / elapsed), lowFps(), elapsed, frames, slow25, slow50,
                    System.currentTimeMillis() / 1000));
        } catch (RuntimeException ignored) {
            // A game directory may be unavailable while the client is shutting down.
        }
    }

    void close(Platform p) {
        if (closed) return;
        closed = true;
        world = null;
        if (elapsed >= MIN_PLAY) publish(p);
        writer.shutdown();
        try {
            if (!writer.awaitTermination(1, TimeUnit.SECONDS)) writer.shutdownNow();
        } catch (InterruptedException e) {
            writer.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private record Snapshot(Path dir, String version, long average, long low, long elapsed,
                            long frames, long slow25, long slow50, long at) implements Runnable {
        @Override
        public void run() {
            try {
                JsonObject data = new JsonObject();
                data.addProperty("avg_fps", average);
                data.addProperty("low_fps", low);
                data.addProperty("minutes", elapsed / MINUTE);
                data.addProperty("measured_ms", TimeUnit.NANOSECONDS.toMillis(elapsed));
                data.addProperty("frames", frames);
                data.addProperty("frames_25ms", slow25);
                data.addProperty("frames_50ms", slow50);
                data.addProperty("mc", version);
                data.addProperty("at", at);
                Path file = dir.resolve("peregrine-stats.json");
                Path tmp = Files.createTempFile(dir, ".peregrine-stats-", ".tmp");
                try {
                    Files.writeString(tmp, data + "\n");
                    if (Thread.currentThread().isInterrupted()) return;
                    try {
                        Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    } catch (AtomicMoveNotSupportedException e) {
                        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
                    }
                } finally {
                    Files.deleteIfExists(tmp);
                }
            } catch (IOException | RuntimeException ignored) {
                // Keep the previous report and allow the next snapshot to retry.
            }
        }
    }
}
