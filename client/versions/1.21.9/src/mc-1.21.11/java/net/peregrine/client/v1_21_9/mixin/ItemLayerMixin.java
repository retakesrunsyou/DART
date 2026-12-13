package net.peregrine.client.v1_21_9.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState.LayerRenderState;
import net.peregrine.client.core.modules.GpuMobs;
import net.peregrine.client.render.gl.GpuEntities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Each living entity gets fresh item states, including empty head and hand slots.
 * A layer can own a mesh even when empty. Defer just the first layer until needed.
 */
@Mixin(ItemStackRenderState.class)
abstract class ItemLayerMixin {
    @Shadow private LayerRenderState[] layers;

    @WrapOperation(method = "<init>", require = 0, at = @At(value = "NEW",
            target = "net/minecraft/client/renderer/item/ItemStackRenderState$LayerRenderState"))
    private LayerRenderState dart$initialLayer(ItemStackRenderState owner, Operation<LayerRenderState> create) {
        return GpuMobs.on && GpuEntities.inLevel ? null : create.call(owner);
    }

    @Unique
    private void dart$materialize() {
        if (layers[0] == null) {
            ItemStackRenderState owner = (ItemStackRenderState) (Object) this;
            layers[0] = owner.new LayerRenderState();
        }
    }

    // newLayer always reserves capacity before making a layer active. Existing
    // states must work even if GPU mobs has been turned off in the meantime.
    @Inject(method = "ensureCapacity", at = @At("HEAD"))
    private void dart$reserve(int count, CallbackInfo ci) {
        if (count > 0) dart$materialize();
    }

    // usesBlockLight can also query layer zero on an empty state.
    @Inject(method = "firstLayer", at = @At("HEAD"))
    private void dart$firstLayer(CallbackInfoReturnable<LayerRenderState> ci) {
        dart$materialize();
    }
}
