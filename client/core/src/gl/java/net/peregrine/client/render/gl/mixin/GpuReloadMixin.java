package net.peregrine.client.render.gl.mixin;

import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.peregrine.client.render.gl.GpuEntities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderDispatcher.class)
abstract class GpuReloadMixin {
    @Inject(method = "onResourceManagerReload", at = @At("HEAD"))
    private void dart$releaseModels(CallbackInfo ci) {
        GpuEntities.clear();
    }
}
