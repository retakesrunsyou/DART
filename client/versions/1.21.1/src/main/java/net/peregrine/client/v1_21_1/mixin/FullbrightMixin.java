package net.peregrine.client.v1_21_1.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.LightTexture;
import net.peregrine.client.core.modules.Fullbright;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(LightTexture.class)
public abstract class FullbrightMixin {
    // The first double is the darkness effect scale. The second is the user's brightness.
    @ModifyExpressionValue(method = "updateLightTexture", at = @At(value = "INVOKE",
            target = "Ljava/lang/Double;floatValue()F", ordinal = 1, remap = false))
    private float dart$gamma(float original) {
        return Fullbright.gamma(original);
    }

    @ModifyArg(method = "updateLightTexture", index = 2, at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/platform/NativeImage;setPixelRGBA(III)V"))
    private int dart$pixel(int color) {
        return Fullbright.pixel(color);
    }
}
