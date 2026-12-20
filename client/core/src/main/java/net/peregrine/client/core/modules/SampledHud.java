package net.peregrine.client.core.modules;

import net.peregrine.client.core.HudModule;
import net.peregrine.client.core.Platform;

/** Take one sample per HUD draw. The settings editor can also request a measurement on its own. */
abstract class SampledHud<T> extends HudModule {
    private T snapshot;
    private boolean prepared;

    SampledHud(String id, String name, String description, boolean enabled, float x, float y) {
        super(id, name, description, enabled, x, y);
    }

    protected abstract T sample(Platform p);

    protected final T current(Platform p) {
        return prepared ? snapshot : sample(p);
    }

    @Override
    protected final void prepare(Platform p) {
        snapshot = sample(p);
        prepared = true;
    }

    @Override
    protected final void finish() {
        prepared = false;
        snapshot = null;
    }
}
