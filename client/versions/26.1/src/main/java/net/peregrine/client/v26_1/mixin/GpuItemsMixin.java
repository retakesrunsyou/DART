package net.peregrine.client.v26_1.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeStorage.ItemSubmit;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.peregrine.client.render.gl.GpuEntities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Keep the original submission list intact for outlines and other consumers. */
@Mixin(ItemFeatureRenderer.class)
abstract class GpuItemsMixin {
    @ModifyExpressionValue(method = "renderSolid", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/SubmitNodeCollection;getItemSubmits()Ljava/util/List;"))
    private List<ItemSubmit> dart$drawItems(List<ItemSubmit> items) {
        return GpuEntities.renderItems(items);
    }
}
