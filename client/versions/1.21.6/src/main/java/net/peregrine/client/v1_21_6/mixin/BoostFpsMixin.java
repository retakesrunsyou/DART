package net.peregrine.client.v1_21_6.mixin;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Performance boost: fewer frames while the game isn't the window you're using. */
@Mixin(FramerateLimitTracker.class)
public abstract class BoostFpsMixin {
    @Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true, require = 0)
    private void peregrine$background(CallbackInfoReturnable<Integer> cir) {
        Integer cap = net.peregrine.client.v1_21_6.BoostCap.cap(cir.getReturnValue());
        if (cap != null) {
            cir.setReturnValue(cap);
        }
    }

}
