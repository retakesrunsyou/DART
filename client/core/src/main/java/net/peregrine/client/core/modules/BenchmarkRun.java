package net.peregrine.client.core.modules;

import net.peregrine.client.core.Benchmark;
import net.peregrine.client.core.Draw;
import net.peregrine.client.core.Module;
import net.peregrine.client.core.Peregrine;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.settings.ActionSetting;

/** Benchmark: a one-minute flight round where you stand that measures your FPS, lows and stutters. */
public final class BenchmarkRun extends Module {

    public final ActionSetting run = add(new ActionSetting("run", "Run 1-minute test",
            () -> Benchmark.INSTANCE.running() ? "Stop" : "Start", () -> {
                Benchmark b = Benchmark.INSTANCE;
                if (b.running()) {
                    b.stop();
                } else {
                    b.start(Peregrine.get().platform());
                    if (b.running()) Peregrine.get().platform().openScreen(Platform.Screen.NONE);
                }
            }));

    public BenchmarkRun() {
        super("benchmark", "Benchmark", "Repeatable FPS test flight",
                Category.PERFORMANCE, true);
    }

    @Override
    public void renderWorld(Draw d, Platform p) {
        Benchmark.INSTANCE.render(d, p);
    }

    @Override
    protected void onDisable() {
        Benchmark.INSTANCE.stop();
    }
}
