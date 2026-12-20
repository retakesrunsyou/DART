package net.peregrine.client.v1_21_2.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.LightTexture;
import net.peregrine.client.core.modules.Fullbright;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LightTexture.class)
public abstract class FullbrightMixin {
    // The first double is the darkness effect scale. The second is the user's brightness.
    @ModifyExpressionValue(method = "updateLightTexture", at = @At(value = "INVOKE",
            target = "Ljava/lang/Double;floatValue()F", ordinal = 1, remap = false))
    private float dart$gamma(float original) {
        return Fullbright.gamma(original);
    }

    @ModifyExpressionValue(method = "updateLightTexture", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/dimension/DimensionType;ambientLight()F"))
    private float dart$ambient(float original) {
        float t = Fullbright.amount();
        return original + (1f - original) * t;
    }
}
