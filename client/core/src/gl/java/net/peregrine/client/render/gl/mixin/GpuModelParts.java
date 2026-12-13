package net.peregrine.client.render.gl.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import net.minecraft.client.model.geom.ModelPart;

@Mixin(ModelPart.class)
public interface GpuModelParts {
    @Accessor("cubes") java.util.List<ModelPart.Cube> dart$cubes();
    @Accessor("children") java.util.Map<String, ModelPart> dart$children();
}
