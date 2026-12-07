package net.peregrine.client.core.fx;

import net.peregrine.client.core.Module;

/** A feature that draws world effects: on in the menu, it's drawn by Fx each frame. */
public abstract class FxModule extends Module implements Fx.Effect {

    protected FxModule(String id, String name, String description) {
        super(id, name, description, Category.VISUALS, false);
        Fx.register(this);
    }

    @Override
    public boolean active() {
        return enabled();
    }
}
