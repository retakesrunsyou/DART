package net.peregrine.client.render.gl;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.renderer.SubmitNodeStorage.ItemSubmit;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.SpriteContents;

/** The item material moved from the submission to each quad in 26.1. */
final class GlAdapter {
    static final String SHADER = "core/item";

    static boolean blended(RenderType type) { return type.hasBlending(); }

    static void copyState(RenderPipeline.Builder b, RenderPipeline v) {
        b.withColorTargetState(v.getColorTargetState());
        b.withDepthStencilState(java.util.Optional.ofNullable(v.getDepthStencilState()));
    }

    static RenderType type(ItemSubmit item) { return item.quads().getFirst().materialInfo().itemRenderType(); }
    static boolean rejectSheet(RenderType type) { return type.hasBlending(); }
    static int tint(BakedQuad quad) { return quad.materialInfo().tintIndex(); }
    static SpriteContents contents(BakedQuad quad) { return quad.materialInfo().sprite().contents(); }

    static boolean compatible(BakedQuad key, BakedQuad quad) {
        return quad.materialInfo().lightEmission() == 0
                && quad.materialInfo().itemRenderType() == key.materialInfo().itemRenderType();
    }
}
