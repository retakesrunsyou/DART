package net.peregrine.client.v26_2.mixin;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.peregrine.client.v26_2.HdPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The hand aura's glow: drawn right after your hands, before the HUD. */
@Mixin(GameRenderer.class)
public abstract class HandGlowMixin {

    @Inject(method = "renderItemInHand", at = @At("TAIL"), require = 0)
    private void peregrine$afterHands(CameraRenderState camera, PlayerRenderState player,
                                       GpuTextureView handDepth, CallbackInfo ci) {
        // The hand pass can use a separate HUD depth attachment.
        HdPass.handGlow(handDepth);
    }
}
