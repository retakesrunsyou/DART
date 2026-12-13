package net.peregrine.client.render.gl;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.SubmitNodeStorage.ItemSubmit;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.SpriteContents;

/** The item material moved from the submission to each quad in 26.1. */
final class GlAdapter {
    static final String SHADER = "core/rendertype_item_entity_translucent_cull";

    static boolean blended(RenderType type) { return type.pipeline().getBlendFunction().isPresent(); }

    static void copyState(RenderPipeline.Builder b, RenderPipeline v) {
        b.withDepthTestFunction(v.getDepthTestFunction())
                .withDepthWrite(v.isWriteDepth())
                .withDepthBias(v.getDepthBiasScaleFactor(), v.getDepthBiasConstant())
                .withColorLogic(v.getColorLogic())
                .withColorWrite(v.isWriteColor(), v.isWriteAlpha());
        v.getBlendFunction().ifPresent(b::withBlend);
    }

    static RenderType type(ItemSubmit item) { return item.renderType(); }
    static boolean rejectSheet(RenderType type) { return net.minecraft.client.Minecraft.useShaderTransparency(); }
    static int tint(BakedQuad quad) { return quad.tintIndex(); }
    static SpriteContents contents(BakedQuad quad) { return quad.sprite().contents(); }

    static boolean compatible(BakedQuad key, BakedQuad quad) {
        return quad.lightEmission() == 0;
    }
}
