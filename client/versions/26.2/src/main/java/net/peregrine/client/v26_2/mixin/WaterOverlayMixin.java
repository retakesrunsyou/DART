package net.peregrine.client.v26_2.mixin;

import net.peregrine.client.core.Hooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Clear water: no blue overlay on your screen under water. */
@Mixin(targets = {"net.minecraft.client.renderer.ScreenEffectRenderer"})
public abstract class WaterOverlayMixin {

    @Inject(method = {"renderWater", "submitWater"}, at = @At("HEAD"), cancellable = true, require = 0)   // submitWater in 26.3
    private static void peregrine$clear(CallbackInfo ci) {
        if (Hooks.clearWater) {
            ci.cancel();
        }
    }
}
