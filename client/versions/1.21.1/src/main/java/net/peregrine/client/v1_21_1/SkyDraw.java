package net.peregrine.client.v1_21_1;

import java.util.List;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.peregrine.client.core.Skies;
import org.joml.Matrix4f;

/**
 * Draws DART Client's custom sky at the end of Minecraft's sky (1.21 and 1.21.1), the way the game
 * itself draws its sun: one batch per picture, blended over, never writing depth. If anything
 * about it ever fails, it turns itself off for the rest of the session.
 */
public final class SkyDraw {

    private static boolean broken;
    private static final long START = System.currentTimeMillis();

    private SkyDraw() {
    }

    public static boolean active() {
        return !broken && Skies.sky >= 0;
    }

    public static void draw(Matrix4f view) {
        if (broken || Skies.sky < 0) {
            return;
        }
        boolean state = false;
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) {
                return;
            }
            Skies.weather = mc.level.getRainLevel(1f);
            List<Skies.Quad> qs = Skies.build(System.currentTimeMillis() - START, mc.level.getDayTime());
            if (qs.isEmpty()) {
                return;
            }
            PoseStack ps = new PoseStack();
            ps.mulPose(view);
            Matrix4f m = ps.last().pose();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);   // the game leaves its sky colour set here
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            state = true;
            int i = 0;
            while (i < qs.size()) {
                String tex = qs.get(i).texture;
                RenderSystem.setShaderTexture(0, ResourceLocation.parse(tex));
                BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                while (i < qs.size() && qs.get(i).texture.equals(tex)) {
                    Skies.Quad q = qs.get(i++);
                    for (int k = 0; k < 4; k++) {
                        bb.addVertex(m, q.xyz[k * 3], q.xyz[k * 3 + 1], q.xyz[k * 3 + 2]).setUv(q.uv[k * 2], q.uv[k * 2 + 1]).setColor(q.argb);
                    }
                }
                BufferUploader.drawWithShader(bb.buildOrThrow());
            }
        } catch (Throwable e) {
            broken = true;
            System.err.println("[DART Client] custom sky turned off: " + e);
        } finally {
            if (state) {
                RenderSystem.enableCull();
                RenderSystem.depthMask(true);
                RenderSystem.defaultBlendFunc();
                RenderSystem.disableBlend();
            }
        }
    }
}
