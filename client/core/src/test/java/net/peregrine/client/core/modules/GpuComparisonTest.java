package net.peregrine.client.core.modules;

import java.util.Arrays;

public final class GpuComparisonTest {
    public static void main(String[] args) {
        long duration = GpuComparison.PHASES * (GpuComparison.PHASE_MS + GpuComparison.SETTLE_MS);
        assert duration + 5_000 <= GpuComparison.DEADLINE_MS && GpuComparison.DEADLINE_MS < 60_000;
        var run = new GpuComparison();
        long[] frames = new long[200];
        for (int phase = 0; phase < GpuComparison.PHASES; phase++) {
            assert !run.complete();
            boolean on = GpuComparison.enabled(phase);
            int n = on ? 200 : 100;
            Arrays.fill(frames, on ? 5_000_000 : 10_000_000);
            if (phase == 0) frames[0] = 50_000_000;
            run.record(phase, frames, n, n * 500_000L, on ? 500 : 0);
        }
        assert run.complete();
        var normal = run.summarize(false);
        assert Math.abs(normal.fps() - 400.0 / 4.04) < 1e-6;
        assert normal.low() == 50.0;
        assert normal.modelMs() == 0.5;
        assert run.summarize(true).fps() == 200;
        assert run.summarize(true).low() == 200;
        assert run.choose(normal, run.summarize(true)) == GpuComparison.Decision.GPU;
        assert run.choose(normal, normal) == GpuComparison.Decision.KEEP;
        assert run.choose(normal, new GpuComparison.Stats(180, 35, 0)) == GpuComparison.Decision.KEEP;

        // An interrupted or slower phase contributes only its own measured frames.
        Arrays.fill(frames, 10_000_000);
        run.record(1, frames, 100, 200_000_000, 50);
        var uneven = run.summarize(true);
        assert uneven.fps() == 175.0;
        assert uneven.low() == 100.0;
        assert Math.abs(uneven.modelMs() - 500.0 / 700.0) < 1e-6;
        assert run.summarize(false).equals(normal);

        run.record(1, frames, 200, 0, 0);
        assert !run.complete() : "No GPU draw during ON";
        run.record(1, frames, 9, 0, 100);
        assert !run.complete() : "Too few frames";
        run.record(1, frames, 200, 0, 100);
        assert run.complete();
        run.record(0, frames, 100, 0, 1);
        assert !run.complete() : "GPU draw during OFF";
        run.reset();
        assert run.phase(0) == null && !run.complete();
        assert run.choose(normal, normal) == GpuComparison.Decision.KEEP;
        for (int i = 0; i < GpuComparison.PHASES; i++) {
            boolean on = GpuComparison.enabled(i);
            Arrays.fill(frames, on ? 11_000_000 : 8_000_000);
            run.record(i, frames, 100, 0, on ? 100 : 0);
        }
        assert run.choose(run.summarize(false), run.summarize(true)) == GpuComparison.Decision.STANDARD;
        frames[4] = 0;
        run.record(3, frames, 100, 0, 0);
        assert !run.complete();
        System.out.println("Passed pooled GPU timing and phase validation checks");
    }
}
