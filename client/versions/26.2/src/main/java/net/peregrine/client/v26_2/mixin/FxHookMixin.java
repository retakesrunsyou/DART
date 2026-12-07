package net.peregrine.client.v26_2.mixin;

import net.peregrine.client.v26_2.FxWorld;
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

    @Inject(method = "submitBlockDestroyAnimation", at = @At("RETURN"), require = 0)
    private void peregrine$worldEffects(com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.SubmitNodeCollector collector, net.minecraft.client.renderer.state.level.LevelRenderState state, CallbackInfo ci) {
        net.minecraft.world.phys.Vec3 c = state.cameraRenderState.pos;
        FxWorld.submitTo(pose, collector, c.x, c.y, c.z);
    }
}
