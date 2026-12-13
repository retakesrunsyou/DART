package net.peregrine.client.v1_21_9.mixin;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OutlineBufferSource;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.peregrine.client.v1_21_9.GpuEntities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Armor foil is submitted in the translucent pass. Keep the two passes separate.
 */
@Mixin(ModelFeatureRenderer.class)
public abstract class GpuMobsMixin {

    @Inject(method = "renderModel", at = @At("HEAD"), cancellable = true, require = 0)
    private void peregrine$gpuMob(SubmitNodeStorage.ModelSubmit<?> submit, RenderType type, VertexConsumer buffer,
                                  OutlineBufferSource outlines, MultiBufferSource.BufferSource crumbling, CallbackInfo ci) {
        if (dart$passStart != 0L && GpuEntities.take(submit, type, buffer)) {
            ci.cancel();
        }
    }

    @org.spongepowered.asm.mixin.Unique private long dart$passStart;

    @Inject(method = {"renderBatch", "renderTranslucents"}, at = @At("HEAD"), require = 0)
    private void dart$beginPass(CallbackInfo ci) {
        dart$passStart = System.nanoTime();
    }

    @Inject(method = {"renderBatch", "renderTranslucents"}, at = @At("RETURN"), require = 0)
    private void peregrine$gpuMobsDraw(CallbackInfo ci) {
        GpuEntities.flush();
        net.peregrine.client.core.modules.GpuMobs.solidNanos += System.nanoTime() - dart$passStart;
        dart$passStart = 0L;
    }
}
