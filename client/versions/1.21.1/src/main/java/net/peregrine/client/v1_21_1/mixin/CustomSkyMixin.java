package net.peregrine.client.v1_21_1.mixin;

import net.peregrine.client.v1_21_1.SkyDraw;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Custom sky: drawn at the end of Minecraft's sky, over its sun, moon and stars. */
@Mixin(net.minecraft.client.renderer.LevelRenderer.class)
public abstract class CustomSkyMixin {

    @Inject(method = "renderSky", at = @At("TAIL"), require = 0)
    private void peregrine$customSky(org.joml.Matrix4f view, org.joml.Matrix4f projection, float partial, net.minecraft.client.Camera camera,
                                     boolean foggy, Runnable fog, CallbackInfo ci) {
        SkyDraw.draw(view);
    }
}
