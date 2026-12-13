package net.peregrine.client.v1_21_9.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import net.minecraft.client.renderer.rendertype.RenderSetup;

@Mixin(RenderSetup.class)
public interface GpuRenderSetup {
    @Accessor("layeringTransform") net.minecraft.client.renderer.rendertype.LayeringTransform dart$layeringTransform();
    @Accessor("outputTarget") net.minecraft.client.renderer.rendertype.OutputTarget dart$outputTarget();
    @Accessor("textureTransform") net.minecraft.client.renderer.rendertype.TextureTransform dart$textureTransform();
}
