package net.peregrine.client.v1_21_9.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SpriteContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SpriteContents.class)
public interface GpuSpritePixels {
    @Accessor("originalImage") NativeImage dart$image();
}
