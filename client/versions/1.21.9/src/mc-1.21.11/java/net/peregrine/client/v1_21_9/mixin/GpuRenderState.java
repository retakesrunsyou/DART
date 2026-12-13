package net.peregrine.client.v1_21_9.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import net.minecraft.client.renderer.rendertype.RenderType;

@Mixin(RenderType.class)
public interface GpuRenderState {
    @Accessor("state") net.minecraft.client.renderer.rendertype.RenderSetup dart$state();
}
