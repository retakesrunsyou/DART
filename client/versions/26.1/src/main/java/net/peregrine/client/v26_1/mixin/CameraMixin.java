package net.peregrine.client.v26_1.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Camera;
import net.peregrine.client.core.Peregrine;
import net.peregrine.client.v26_1.Proj;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Camera.class)
public abstract class CameraMixin {
    // Only the world branch reads Options.fov. Leave panorama and hand projections alone.
    @ModifyExpressionValue(method = "calculateFov", require = 1, at = @At(value = "INVOKE",
            target = "Ljava/lang/Integer;intValue()I", remap = false))
    private int dart$baseFov(int original) {
        Peregrine pc = Peregrine.get();
        return pc == null ? original : pc.customFov.base(original);
    }

    @ModifyReturnValue(method = "calculateFov", at = @At("RETURN"), require = 1)
    private float dart$finishFov(float angle) {
        Peregrine pc = Peregrine.get();
        if (pc != null) angle = (float) pc.customFov.finish(angle, pc.zoomDivisor());
        Proj.fov = angle;
        return angle;
    }
}
