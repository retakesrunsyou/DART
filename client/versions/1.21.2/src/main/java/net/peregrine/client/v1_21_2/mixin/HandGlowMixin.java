package net.peregrine.client.v1_21_2.mixin;

import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The hand aura's glow: drawn right after your hands, before the HUD. */
@Mixin(GameRenderer.class)
public abstract class HandGlowMixin {

    @Inject(method = "renderItemInHand", at = @At("TAIL"), require = 0)
    private void peregrine$afterHands(CallbackInfo ci) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        net.peregrine.client.core.fx.HandGlow.runOnBound(mc.getWindow().getWidth(), mc.getWindow().getHeight());
    }
}
