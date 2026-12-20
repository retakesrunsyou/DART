package net.peregrine.client.v1_21_2.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.peregrine.client.core.Hooks;
import net.peregrine.client.core.Peregrine;
import net.peregrine.client.v1_21_2.Proj;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    // Only the world branch reads Options.fov. Leave panorama and hand projections alone.
    @ModifyExpressionValue(method = "getFov", require = 1, at = @At(value = "INVOKE",
            target = "Ljava/lang/Integer;intValue()I", remap = false))
    private int dart$baseFov(int original) {
        Peregrine pc = Peregrine.get();
        return pc == null ? original : pc.customFov.base(original);
    }

    @ModifyReturnValue(method = "getFov", at = @At("RETURN"), require = 1)
    private float dart$finishFov(float angle, Camera camera, float partial, boolean world) {
        if (!world) return (float) (angle / Hooks.zoomNow);
        Peregrine pc = Peregrine.get();
        if (pc != null) angle = (float) pc.customFov.finish(angle, pc.zoomDivisor());
        Proj.fov = angle;
        return angle;
    }
}
