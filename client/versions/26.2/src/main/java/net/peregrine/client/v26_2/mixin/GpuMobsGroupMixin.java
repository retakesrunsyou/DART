package net.peregrine.client.v26_2.mixin;

import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import net.peregrine.client.core.modules.GpuMobs;
import net.peregrine.client.v26_2.GpuEntities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * GPU mobs: times how long the game spends preparing its models (for the before / after test),
 * and draws the taken mobs just before the game draws its own models.
 */
@Mixin(RenderTypeFeatureRenderer.class)
public abstract class GpuMobsGroupMixin {

    private static long peregrine$prepareStart;

    @Inject(method = "prepareGroup", at = @At("HEAD"), require = 0)
    private void peregrine$prepareStart(CallbackInfo ci) {
        if (GpuMobs.timing && (Object) this instanceof ModelFeatureRenderer) {
            peregrine$prepareStart = System.nanoTime();
        }
    }

    @Inject(method = "prepareGroup", at = @At("RETURN"), require = 0)
    private void peregrine$prepareEnd(CallbackInfo ci) {
        if (GpuMobs.timing && (Object) this instanceof ModelFeatureRenderer) {
            GpuMobs.solidNanos += System.nanoTime() - peregrine$prepareStart;
        }
    }

    @Inject(method = "executeGroup", at = @At("HEAD"), require = 0)
    private void peregrine$drawFirst(CallbackInfo ci) {
        // The frame can contain only items. In that case a model group
        // never executes and its deferred uploads would leak into the next frame.
        if ((Object) this instanceof ModelFeatureRenderer || (Object) this instanceof ItemFeatureRenderer) {
            long t = GpuMobs.timing ? System.nanoTime() : 0;
            GpuEntities.flush();
            if (t != 0) GpuMobs.solidNanos += System.nanoTime() - t;
        }
    }
}
