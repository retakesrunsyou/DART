package net.peregrine.client.v1_21_9.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.LightTexture;
import net.peregrine.client.core.modules.Fullbright;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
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

    @Unique private float dart$white;

    @ModifyExpressionValue(method = "updateLightTexture", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/dimension/DimensionType;ambientLight()F"))
    private float dart$ambient(float original) {
        float t = Fullbright.amount();
        // The shader mixes block and ambient colors. Keep the native tint at partial strength.
        float factor = original * (1f - t) + t;
        dart$white = t == 0f ? 0f : t / factor;
        return factor;
    }

    @ModifyArg(method = "updateLightTexture", index = 0, at = @At(value = "INVOKE", ordinal = 1,
            target = "Lcom/mojang/blaze3d/buffers/Std140Builder;putVec3(Lorg/joml/Vector3fc;)Lcom/mojang/blaze3d/buffers/Std140Builder;"))
    private Vector3fc dart$ambientColor(Vector3fc original) {
        float t = dart$white;
        return t == 0f ? original : new Vector3f(original).mul(1f - t).add(t, t, t);
    }
}
