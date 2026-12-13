package net.peregrine.client.render.gl.mixin;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OutlineBufferSource;
import net.minecraft.client.renderer.SubmitNodeStorage.ModelSubmit;
import net.minecraft.client.renderer.SubmitNodeStorage.TranslucentModelSubmit;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.peregrine.client.core.modules.GpuMobs;
import net.peregrine.client.render.gl.BatchCounts;
import net.peregrine.client.render.gl.GpuEntities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Preserve Minecraft's ordering and let its normal path handle small groups. */
@Mixin(ModelFeatureRenderer.class)
public abstract class GpuMobsMixin {
    @Unique private final BatchCounts dart$counts = new BatchCounts();
    @Unique private Map<RenderType, List<ModelSubmit<?>>> dart$opaque;
    @Unique private RenderType dart$lastType;
    @Unique private boolean dart$collect;
    @Unique private long dart$start;

    @Inject(method = "renderBatch", at = @At("HEAD"), require = 0)
    private void dart$beginOpaque(MultiBufferSource.BufferSource source, OutlineBufferSource outlines,
            Map<RenderType, List<ModelSubmit<?>>> batches, MultiBufferSource.BufferSource crumbling, CallbackInfo ci) {
        dart$start = GpuMobs.timing ? System.nanoTime() : 0;
        dart$collect = !batches.isEmpty() && GpuEntities.canBatch();
        dart$opaque = dart$collect ? batches : null;
    }

    @Inject(method = "renderTranslucents", at = @At("HEAD"), require = 0)
    private void dart$beginFoil(MultiBufferSource.BufferSource source, OutlineBufferSource outlines,
            List<TranslucentModelSubmit<?>> submits, MultiBufferSource.BufferSource crumbling, CallbackInfo ci) {
        dart$start = GpuMobs.timing ? System.nanoTime() : 0;
        dart$collect = GpuMobs.glint && !submits.isEmpty() && GpuEntities.canBatch();
        if (dart$collect && GpuMobs.repeatedOnly) {
            if (submits.size() < BatchCounts.MIN_COPIES) {
                dart$collect = false;
                return;
            }
            for (TranslucentModelSubmit<?> submit : submits) {
                if (GpuEntities.armorGlint(submit.renderType())) dart$counts.add(submit.modelSubmit().model());
            }
        }
    }

    @Inject(method = "renderModel", at = @At("HEAD"), cancellable = true, require = 0)
    private void dart$model(ModelSubmit<?> submit, RenderType type, VertexConsumer buffer,
            OutlineBufferSource outlines, MultiBufferSource.BufferSource crumbling, CallbackInfo ci) {
        if (!dart$collect) return;
        if (GpuMobs.repeatedOnly) {
            if (dart$opaque != null && type != dart$lastType) {
                dart$lastType = type;
                dart$counts.clear();
                List<ModelSubmit<?>> batch = dart$opaque.get(type);
                if (batch != null && batch.size() >= BatchCounts.MIN_COPIES) {
                    for (ModelSubmit<?> entry : batch) {
                        if (entry.outlineColor() == 0 && entry.crumblingOverlay() == null) dart$counts.add(entry.model());
                    }
                }
            }
            if (!dart$counts.repeated(submit.model())) return;
        }
        if (GpuEntities.take(submit, type, buffer)) ci.cancel();
    }

    @Inject(method = {"renderBatch", "renderTranslucents"}, at = @At("RETURN"), require = 0)
    private void dart$endPass(CallbackInfo ci) {
        if (dart$collect) {
            dart$collect = false;
            dart$counts.clear();
            dart$lastType = null;
            dart$opaque = null;
            GpuEntities.flush();
        }
        if (dart$start != 0) GpuMobs.solidNanos += System.nanoTime() - dart$start;
    }
}
