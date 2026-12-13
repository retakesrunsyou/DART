package net.peregrine.client.v26_2.mixin;

import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.peregrine.client.v26_2.GpuEntities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemFeatureRenderer.class)
abstract class GpuItemsMixin {
    @Inject(method = "prepareMainSubmit", at = @At("HEAD"), cancellable = true, require = 0)
    private void dart$item(ItemFeatureRenderer.Submit item, CallbackInfo info) {
        if (GpuEntities.takeItem(item)) info.cancel();
    }
}
