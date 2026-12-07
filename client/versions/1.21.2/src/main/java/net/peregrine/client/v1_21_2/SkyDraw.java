package net.peregrine.client.v1_21_2;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.peregrine.client.core.Skies;

/**
 * Draws Peregrine's custom sky right after Minecraft's sun, moon and stars (1.21.2 to 1.21.5),
 * with the sun's own way of drawing: added as light, so it suits the night skies best. If
 * anything about it ever fails, it turns itself off for the session.
 */
public final class SkyDraw {

    private static final Map<String, RenderType> TYPES = new HashMap<String, RenderType>();
    private static MultiBufferSource.BufferSource buffers;
    private static boolean broken;
    private static final long START = System.currentTimeMillis();

    private SkyDraw() {
    }

    private static RenderType type(String id) {
        RenderType t = TYPES.get(id);
        if (t == null) {
            t = RenderType.celestial(ResourceLocation.parse(id));
            TYPES.put(id, t);
        }
        return t;
    }

    /** Whether the custom sky is drawing (so Minecraft's own sun, moon and stars can be skipped). */
    public static boolean active() {
        return !broken && Skies.sky >= 0;
    }

    public static void draw() {
        if (broken || Skies.sky < 0) {
            return;
        }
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
            if (buffers == null) {
                buffers = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 20));
            }
            PoseStack.Pose pose = new PoseStack().last();
            RenderType current = null;
            VertexConsumer vc = null;
            for (Skies.Quad q : qs) {
                RenderType t = type(q.texture);
                if (t != current) {
                    if (current != null) {
                        buffers.endBatch(current);
                    }
                    current = t;
                    vc = buffers.getBuffer(t);
                }
                // added as light: the strength goes into the colour
                int c = q.argb;
                float a = (c >>> 24) / 255f;
                int col = 0xFF000000 | Math.round(((c >> 16) & 255) * a) << 16 | Math.round(((c >> 8) & 255) * a) << 8 | Math.round((c & 255) * a);
                for (int i = 0; i < 4; i++) {
                    vc.addVertex(pose, q.xyz[i * 3], q.xyz[i * 3 + 1], q.xyz[i * 3 + 2]).setUv(q.uv[i * 2], q.uv[i * 2 + 1]).setColor(col);
                }
                for (int i = 3; i >= 0; i--) {
                    vc.addVertex(pose, q.xyz[i * 3], q.xyz[i * 3 + 1], q.xyz[i * 3 + 2]).setUv(q.uv[i * 2], q.uv[i * 2 + 1]).setColor(col);
                }
            }
            if (current != null) {
                buffers.endBatch(current);
            }
        } catch (Throwable e) {
            broken = true;
            System.err.println("[Peregrine] custom sky turned off: " + e);
        }
    }
}
