package net.peregrine.client.v1_21_9.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.entity.layers.VillagerProfessionLayer;
import net.minecraft.resources.Identifier;
import net.peregrine.client.core.modules.GpuMobs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Texture paths depend on the layer, category and full registry ID. No texture handles are retained. */
@Mixin(VillagerProfessionLayer.class)
abstract class VillagerTextureMixin {
    @Unique private final Map<String, Map<Identifier, Identifier>> dart$paths = new HashMap<>();

    @WrapMethod(method = "getIdentifier(Ljava/lang/String;Lnet/minecraft/resources/Identifier;)Lnet/minecraft/resources/Identifier;",
            require = 0)
    private Identifier dart$texture(String category, Identifier id, Operation<Identifier> build) {
        if (!GpuMobs.on) return build.call(category, id);
        Map<Identifier, Identifier> paths = dart$paths.get(category);
        if (paths == null) {
            if (dart$paths.size() >= 8) return build.call(category, id);
            paths = new HashMap<>();
            dart$paths.put(category, paths);
        }
        Identifier texture = paths.get(id);
        if (texture != null) return texture;
        texture = build.call(category, id);
        if (paths.size() < 256) paths.put(id, texture);
        return texture;
    }
}
