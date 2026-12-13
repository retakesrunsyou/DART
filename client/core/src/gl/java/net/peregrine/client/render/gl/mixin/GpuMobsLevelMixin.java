package net.peregrine.client.render.gl.mixin;

import net.minecraft.client.renderer.LevelRenderer;
import net.peregrine.client.render.gl.GpuEntities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** GPU mobs only take mobs while the world itself is being drawn. */
@Mixin(LevelRenderer.class)
public abstract class GpuMobsLevelMixin {

    @Inject(method = "renderLevel", at = @At("HEAD"), require = 0)
    private void peregrine$levelStart(CallbackInfo ci) {
        GpuEntities.inLevel = net.peregrine.client.render.ShaderCompatibility.allowWorld();
    }

    @Inject(method = "renderLevel", at = @At("RETURN"), require = 0)
    private void peregrine$levelEnd(CallbackInfo ci) {
        GpuEntities.inLevel = false;
    }
}
