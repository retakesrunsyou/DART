package net.peregrine.client.core;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/** Temporary rendering fixtures. Server entities, commands and the saved world are untouched. */
public final class LocalCrowd implements Platform.TestCrowd {
    private static final List<EntityType<?>> TYPES = List.of(
            type("cow"), type("pig"), type("sheep"), type("chicken"), type("villager"), type("goat"));

    // The registry supplies the Minecraft namespace and the right key type on each version.
    private static EntityType<?> type(String path) {
        var registry = BuiltInRegistries.ENTITY_TYPE;
        return registry.getValue(registry.getDefaultKey().withPath(path));
    }

    private final ClientLevel level = Minecraft.getInstance().level;
    private final Vec3 origin = Minecraft.getInstance().player.position();
    private final List<Mob> created = new ArrayList<>(300);

    @Override
    public boolean add(int index, double offsetX, double offsetZ) {
        if (Minecraft.getInstance().level != level) return false;
        EntityType<?> type = TYPES.get(index % TYPES.size());
        if (!(type.create(level, EntitySpawnReason.COMMAND) instanceof Mob mob)
                || level.getEntity(mob.getId()) != null) return false;
        mob.snapTo(origin.x + offsetX, origin.y, origin.z + offsetZ, 0, 0);
        mob.setNoAi(true);
        mob.setSilent(true);
        mob.setNoGravity(true);
        created.add(mob);
        level.addEntity(mob);
        return level.getEntity(mob.getId()) == mob;
    }

    @Override
    public boolean present() {
        if (Minecraft.getInstance().level != level) return false;
        for (Mob mob : created) {
            if (mob.isRemoved() || level.getEntity(mob.getId()) != mob) return false;
        }
        return true;
    }

    @Override
    public void clear() {
        for (Mob mob : created) {
            if (level.getEntity(mob.getId()) == mob) {
                level.removeEntity(mob.getId(), Entity.RemovalReason.DISCARDED);
            }
        }
        created.clear();
    }
}
