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
            return times.length >= 10 && (enabled ? instances > 0 : instances == 0);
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
