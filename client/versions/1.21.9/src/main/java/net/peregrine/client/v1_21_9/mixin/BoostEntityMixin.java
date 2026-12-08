package net.peregrine.client.v1_21_9.mixin;

import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.peregrine.client.core.modules.Boost;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Performance boost: dropped items, XP orbs, item frames (with their maps) and display entities
 * are left out past the chosen distance. Mobs and players are never touched (Minecraft's own
 * entity distance setting handles those). Each version has one of these two forms.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class BoostEntityMixin {

    /** Entity culling: hidden behind solid blocks (players only when asked, never what glows or what you are). */
    private static boolean peregrine$culled(Entity e, double camX, double camY, double camZ) {
        net.peregrine.client.core.fx.Occlusion.camera(camX, camY, camZ);
        net.peregrine.client.v1_21_9.Occluder.install();
        if ((e instanceof net.minecraft.world.entity.player.Player && !net.peregrine.client.core.fx.Occlusion.players)
                || e.isCurrentlyGlowing() || e == net.minecraft.client.Minecraft.getInstance().getCameraEntity()) {
            return false;
        }
        net.minecraft.world.phys.AABB b = e.getBoundingBox().inflate(0.5);   // a little extra: some models reach outside their box
        return net.peregrine.client.core.fx.Occlusion.hiddenEntity(e.getId(), b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ);
    }

    private static boolean peregrine$far(Entity e, double camX, double camY, double camZ) {
        if (net.peregrine.client.core.fx.Occlusion.on && peregrine$culled(e, camX, camY, camZ)) {
            return true;
        }
        int d = Boost.smallEntityDistance;
        if (d <= 0 || !(e instanceof ItemEntity || e instanceof ExperienceOrb || e instanceof ItemFrame || e instanceof Display)) {
            return false;
        }
        double dx = e.getX() - camX, dy = e.getY() - camY, dz = e.getZ() - camZ;
        return dx * dx + dy * dy + dz * dz > (double) d * d;
    }

    @Inject(method = "shouldRender(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void peregrine$farEntity(Entity e, Frustum frustum, double camX, double camY, double camZ, CallbackInfoReturnable<Boolean> cir) {
        if (peregrine$far(e, camX, camY, camZ)) {
            cir.setReturnValue(false);
        }
    }

    // 26.3+: one more value (the frame's partial tick)
    @Inject(method = "shouldRender(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDDF)Z",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void peregrine$farEntity2(Entity e, Frustum frustum, double camX, double camY, double camZ, float partial, CallbackInfoReturnable<Boolean> cir) {
        if (peregrine$far(e, camX, camY, camZ)) {
            cir.setReturnValue(false);
        }
    }
}
