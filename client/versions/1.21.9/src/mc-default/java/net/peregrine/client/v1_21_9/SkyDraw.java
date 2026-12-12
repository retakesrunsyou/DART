package net.peregrine.client.v1_21_9;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.peregrine.client.core.Skies;

/**
 * Draws DART Client's custom sky right after Minecraft's sun, moon and stars (1.21.9 and 1.21.10).
 * Its own buffer, its own textures (never a resource pack's). If anything about it ever fails,
 * it turns itself off for the rest of the session and the game carries on with the normal sky.
 */
public final class SkyDraw {

    private static final Map<String, RenderType> TYPES = new HashMap<String, RenderType>();
    private static Method create;
    private static MultiBufferSource.BufferSource buffers;
    private static boolean broken;
    private static final long START = System.currentTimeMillis();

    private SkyDraw() {
    }

    private static RenderType type(String id) throws Exception {
        RenderType t = TYPES.get(id);
        if (t != null) {
            return t;
        }
        RenderType.CompositeState state = RenderType.CompositeState.builder()
                .setTextureState(new RenderStateShard.TextureStateShard(ResourceLocation.parse(id), false))
                .createCompositeState(false);
        if (create == null) {
            // found by its shape, not its name: in a normal game the names are obfuscated
            for (Method m : RenderType.class.getDeclaredMethods()) {
                Class<?>[] a = m.getParameterTypes();
                if (java.lang.reflect.Modifier.isStatic(m.getModifiers()) && a.length == 4 && a[0] == String.class && a[1] == int.class
                        && a[2] == com.mojang.blaze3d.pipeline.RenderPipeline.class && a[3] == RenderType.CompositeState.class
                        && RenderType.class.isAssignableFrom(m.getReturnType())) {
                    create = m;
                    break;
                }
            }
            if (create == null) {
                throw new NoSuchMethodException("RenderType.create(String, int, RenderPipeline, CompositeState)");
            }
            create.setAccessible(true);
        }
        t = (RenderType) create.invoke(null, "peregrine_sky", 1536, RenderPipelines.GUI_TEXTURED, state);
        TYPES.put(id, t);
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
                // both sides: the pipeline hides back faces, and the sky is seen from inside
                for (int i = 0; i < 4; i++) {
                    vc.addVertex(pose, q.xyz[i * 3], q.xyz[i * 3 + 1], q.xyz[i * 3 + 2]).setUv(q.uv[i * 2], q.uv[i * 2 + 1]).setColor(q.argb);
                }
                for (int i = 3; i >= 0; i--) {
                    vc.addVertex(pose, q.xyz[i * 3], q.xyz[i * 3 + 1], q.xyz[i * 3 + 2]).setUv(q.uv[i * 2], q.uv[i * 2 + 1]).setColor(q.argb);
                }
            }
            if (current != null) {
                buffers.endBatch(current);
            }
        } catch (Throwable e) {
            broken = true;
            System.err.println("[DART Client] custom sky turned off: " + e);
        }
    }
}
