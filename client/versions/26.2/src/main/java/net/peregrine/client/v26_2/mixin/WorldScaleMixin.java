package net.peregrine.client.v26_2.mixin;

import net.minecraft.client.renderer.GameRenderer;
import net.peregrine.client.v26_2.WorldScale;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** World resolution: the world (not the hand or HUD) is drawn smaller and scaled up. */
@Mixin(GameRenderer.class)
public abstract class WorldScaleMixin {

    @Inject(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;render(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/renderer/state/level/CameraRenderState;Lorg/joml/Matrix4fc;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V"),
            require = 0)
    private void peregrine$smaller(CallbackInfo ci) {
        WorldScale.before();
    }

    @Inject(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;render(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/renderer/state/level/CameraRenderState;Lorg/joml/Matrix4fc;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V",
            shift = At.Shift.AFTER), require = 0)
    private void peregrine$scaleUp(CallbackInfo ci) {
        WorldScale.after();
    }

    // 26.3 draws the world with a different call (no DeltaTracker, renderpearl buffers)
    @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;render(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;ZLnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;Lorg/joml/Vector4f;ZZ)V"), require = 0)
    private void peregrine$smaller263(CallbackInfo ci) {
        WorldScale.before();
    }

    @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;render(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;ZLnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;Lorg/joml/Vector4f;ZZ)V", shift = At.Shift.AFTER), require = 0)
    private void peregrine$scaleUp263(CallbackInfo ci) {
        WorldScale.after();
    }

    @Inject(method = "renderLevel", at = @At("RETURN"), require = 0)
    private void peregrine$safety(CallbackInfo ci) {
        WorldScale.after();   // in case the world drawing returned early
    }
}
