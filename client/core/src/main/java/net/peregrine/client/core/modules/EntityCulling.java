package net.peregrine.client.core.modules;

import net.peregrine.client.core.Module;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.fx.Occlusion;
import net.peregrine.client.core.settings.BoolSetting;

/** Skips drawing mobs, items and block entities hidden behind solid blocks (see Occlusion).
 * Uses the standalone Entity Culling mod when it is installed, avoiding duplicate checks. */
public final class EntityCulling extends Module {

    public final BoolSetting blocks = add(new BoolSetting("block_entities", "Chests, signs and banners too", true));
    public final BoolSetting players = add(new BoolSetting("players", "Players too (hides their name tags behind walls)", false));

    public EntityCulling() {
        super("entity_culling", "Entity culling", "Doesn't draw mobs, items and chests hidden behind walls", Category.PERFORMANCE, true);
    }

    @Override
    public void tick(Platform p) {
        apply(p);
    }

    @Override
    protected void onEnable() {
        apply(platform());
    }

    @Override
    protected void onDisable() {
        Occlusion.on = false;
        Occlusion.reset();
    }

    @Override
    public void onDisconnect() {
        onDisable();
    }

    private void apply(Platform p) {
        Occlusion.blockEntities = blocks.value;
        Occlusion.players = players.value;
        Occlusion.on = enabled() && !p.isModLoaded("entityculling");
    }
}
