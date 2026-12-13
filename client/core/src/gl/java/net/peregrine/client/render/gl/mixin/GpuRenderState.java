package net.peregrine.client.render.gl.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import net.minecraft.client.renderer.rendertype.RenderType;

@Mixin(RenderType.class)
public interface GpuRenderState {
    @Accessor("state") net.minecraft.client.renderer.rendertype.RenderSetup dart$state();
}
