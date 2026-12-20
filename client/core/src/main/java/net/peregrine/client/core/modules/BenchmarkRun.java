package net.peregrine.client.core.modules;

import net.peregrine.client.core.Benchmark;
import net.peregrine.client.core.Draw;
import net.peregrine.client.core.Module;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.settings.ActionSetting;
import net.peregrine.client.core.settings.ChoiceSetting;

/** Compare a repeatable camera path or measure the player's own movement. */
public final class BenchmarkRun extends Module implements Module.WorldOverlay {
    private final ChoiceSetting mode = add(new ChoiceSetting("mode", "Test", 0, "Camera flight", "Play normally"));

    public BenchmarkRun() {
        super("benchmark", "Benchmark", "Measure FPS and stutters in flight or as you play",
                Category.PERFORMANCE, true);
        add(new ActionSetting("run", "Run " + Benchmark.LENGTH + "-second test",
                () -> Benchmark.INSTANCE.running() ? "Stop" : "Start", this::toggle));
    }

    private void toggle() {
        Benchmark b = Benchmark.INSTANCE;
        if (b.running()) {
            b.stop();
            return;
        }
        Platform p = platform();
        if (!p.inWorld() || GpuMobs.timing) {
            p.showMessage(GpuMobs.timing ? "Finish the GPU test first." : "Join a world to run a test.");
            return;
        }
        if (!enabled()) setEnabled(true);
        b.start(p, mode.index == 1);
        if (b.running()) p.openScreen(Platform.Screen.NONE);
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
