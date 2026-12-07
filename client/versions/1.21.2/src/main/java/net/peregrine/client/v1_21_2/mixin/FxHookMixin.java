package net.peregrine.client.v1_21_2.mixin;

import net.peregrine.client.v1_21_2.FxWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * World effects: drawn every frame from a step of the world's drawing that always runs (the
 * block-breaking cracks), whatever you're looking at.
 */
@Mixin(net.minecraft.client.renderer.LevelRenderer.class)
public abstract class FxHookMixin {

    @Inject(method = "renderBlockDestroyAnimation", at = @At("RETURN"), require = 0)
    private void peregrine$worldEffects(com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.Camera camera, net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers, CallbackInfo ci) {
        net.minecraft.world.phys.Vec3 c = camera.getPosition();
        FxWorld.drawInto(pose, buffers, c.x, c.y, c.z);
    }
}
