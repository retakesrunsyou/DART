package net.peregrine.client.core.modules;

import java.util.Arrays;

/** Each phase owns its measured frame durations, excluding the settling period. */
final class GpuComparison {
    // ABBA twice. Each adjacent pair contains both modes and both run equally early and late.
    private static final boolean[] ORDER = {false, true, true, false, false, true, true, false};
    static final int PHASES = ORDER.length;
    // Minecraft caps idle players at 30 FPS after a minute. Allow time for crowd creation and slow ticks.
    static final long SETTLE_MS = 1_500, PHASE_MS = 5_000, DEADLINE_MS = 59_000;
    private final Sample[] phases = new Sample[PHASES];

    record Sample(long[] times, long modelNanos, long instances) {
        boolean valid(boolean enabled) {
            if (times.length < 10 || (enabled ? instances <= 0 : instances != 0)) return false;
            for (long t : times) if (t <= 0) return false;
            return true;
        }

        Stats stats() {
            if (times.length == 0) return new Stats(0, 0, 0);
            long sum = 0;
            for (long time : times) sum += time;
            Arrays.sort(times);
            int slowest = Math.max(1, times.length / 100);
            long slow = 0;
            for (int i = times.length - slowest; i < times.length; i++) slow += times[i];
            return new Stats(1e9 * times.length / sum, 1e9 * slowest / slow, modelNanos / 1e6 / times.length);
        }
    }

    record Stats(double fps, double low, double modelMs) {}

    static boolean enabled(int phase) { return ORDER[phase]; }
    Sample phase(int index) { return phases[index]; }
    void reset() { Arrays.fill(phases, null); }

    void record(int phase, long[] times, int count, long modelNanos, long instances) {
        phases[phase] = new Sample(Arrays.copyOf(times, count), modelNanos, instances);
    }

    boolean complete() {
        for (int i = 0; i < phases.length; i++) {
            if (phases[i] == null || !phases[i].valid(enabled(i))) return false;
        }
        return true;
    }

    enum Decision { GPU, STANDARD, KEEP }

    // Use real frames from this machine. A single noisy phase, a frame cap, or
    // better throughput at the expense of stutters should not change a setting.
    Decision choose(Stats off, Stats gpu) {
        if (!complete()) return Decision.KEEP;
        int wins = 0, losses = 0;
        for (int i = 0; i < PHASES; i += 2) {
            Sample a = phases[ORDER[i] ? i + 1 : i];
            Sample b = phases[ORDER[i] ? i : i + 1];
            if (a.times.length < 60 || b.times.length < 60) return Decision.KEEP;
            double base = rate(a.times), boosted = rate(b.times);
            if (boosted > base * 1.02) wins++;
            if (base > boosted * 1.02) losses++;
        }
        if (wins >= 3 && gpu.fps >= off.fps * 1.05 && gpu.low >= off.low
                && hitches(true) <= hitches(false)) return Decision.GPU;
        if (losses >= 3 && off.fps >= gpu.fps * 1.05 && off.low >= gpu.low
                && hitches(false) <= hitches(true)) return Decision.STANDARD;
        return Decision.KEEP;
    }

    private int hitches(boolean enabled) {
        int count = 0;
        for (int i = 0; i < PHASES; i++) {
            if (ORDER[i] == enabled) for (long t : phases[i].times) if (t > 50_000_000L) count++;
        }
        return count;
    }

    private static double rate(long[] times) {
        long total = 0;
        for (long t : times) total += t;
        return 1e9 * times.length / total;
    }

    /** Pool individual frames to measure the slowest 1% over the full run. */
    Stats summarize(boolean enabled) {
        if (!complete()) throw new IllegalStateException("No complete GPU comparison");
        int frames = 0;
        long modelNanos = 0;
        for (int i = 0; i < phases.length; i++) {
            if (ORDER[i] != enabled) continue;
            frames += phases[i].times.length;
            modelNanos += phases[i].modelNanos;
        }
        long[] times = new long[frames];
        int at = 0;
        for (int i = 0; i < phases.length; i++) {
            if (ORDER[i] != enabled) continue;
            long[] source = phases[i].times;
            System.arraycopy(source, 0, times, at, source.length);
            at += source.length;
        }
        return new Sample(times, modelNanos, 0).stats();
    }
}
