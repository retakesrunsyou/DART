package net.peregrine.client.v26_1.mixin;

import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import net.peregrine.client.core.modules.Fullbright;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lift the ambient floor of this frame without modifying shared dimension colors. */
@Mixin(LightmapRenderStateExtractor.class)
public abstract class FullbrightMixin {
    @Inject(method = "extract", at = @At("TAIL"))
    private void dart$lightmap(LightmapRenderState state, float partial, CallbackInfo ci) {
        if (!state.needsUpdate) return;
        state.brightness = Fullbright.gamma(state.brightness);
        float t = Fullbright.amount();
        if (t == 0f) return;
        Vector3fc color = state.ambientColor;
        state.ambientColor = new Vector3f(color).mul(1f - t).add(t, t, t);
    }
}
