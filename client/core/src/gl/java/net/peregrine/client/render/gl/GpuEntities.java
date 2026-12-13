package net.peregrine.client.render.gl;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.function.Consumer;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.ScissorState;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.client.renderer.SubmitNodeStorage.ItemSubmit;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.item.ItemStackRenderState.FoilType;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.rendertype.TextureTransform;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;

import net.peregrine.client.core.InstanceLayout;
import net.peregrine.client.core.modules.GpuMobs;
import net.peregrine.client.render.gl.mixin.GpuModelParts;
import net.peregrine.client.render.gl.mixin.GpuRenderSetup;
import net.peregrine.client.render.gl.mixin.GpuRenderState;
import net.peregrine.client.render.gl.mixin.GpuSpritePixels;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

/** Instanced geometry for ordinary world passes. Keep ordering-sensitive draws with Minecraft. */
public final class GpuEntities {

    private GpuEntities() {
    }

    static final Identifier VERTEX_SHADER = Identifier.fromNamespaceAndPath("peregrine-client", "core/gpu_entity");
    private static final Identifier GLINT_SHADER = Identifier.fromNamespaceAndPath("peregrine-client", "core/gpu_glint");
    private static final Identifier ITEM_SHADER = Identifier.withDefaultNamespace(GlAdapter.SHADER);
    private static final Identifier VANILLA_GLINT = Identifier.withDefaultNamespace("core/glint");
    static final Identifier ENTITY_VERTEX_SHADER = Identifier.withDefaultNamespace("core/entity");
    /** Each 28-byte vertex carries position, UV, part index, instance stride and normal. */
    static final VertexFormat FORMAT = VertexFormat.builder()
            .add("Position", VertexFormatElement.POSITION)
            .add("UV0", VertexFormatElement.UV0)
            .add("UV1", VertexFormatElement.UV1)
            .add("Normal", VertexFormatElement.NORMAL)
            .padding(1)
            .build();
    /**
     * The table, in 16-byte rows: per mob one row (light, hurt flash, tint), one row with where its
     * texture is in a texture atlas (chests, signs, beds, shulker boxes: 0 0 1 1 for mobs), then per body part six
     * rows (3 for where it is, 3 for which way its faces point). It goes to the graphics card as a
     * uniform buffer, the fastest kind for it to read, in chunks of at most BLOCK_ROWS rows (16 KB,
     * the size every graphics card supports).
     */
    static final int PART_WORDS = 24, HEAD_WORDS = 8, BLOCK_ROWS = 1024, BLOCK_BYTES = BLOCK_ROWS * 16;

    // ------------------------------------------------------------------ baked shapes

    static final class Baked {
        final Model<?> model;
        boolean[] outerLayers, savedVisibility;
        final List<ModelPart> parts = new ArrayList<ModelPart>();   // every part, in drawing order
        final List<int[]> kids = new ArrayList<int[]>();            // children of each part (indexes)
        final List<Integer> slot = new ArrayList<Integer>();         // matrix slot of each part, -1 if it draws nothing
        final List<Integer> firstSlot = new ArrayList<>();
        final List<Integer> endSlot = new ArrayList<>();
        int slots;
        int quads;
        GpuBuffer vertices;

        Baked(Model<?> model) {
            this.model = model;
        }

        int stride() {
            return HEAD_WORDS + PART_WORDS * slots;
        }
    }

    private static final Map<Model<?>, Baked> BAKED = new IdentityHashMap<Model<?>, Baked>();
    private static final Map<Model<?>, Boolean> UNSUPPORTED = new IdentityHashMap<Model<?>, Boolean>();
    private static List<ModelPart.Cube> cubes(ModelPart part) {
        return ((GpuModelParts) (Object) part).dart$cubes();
    }

    private static Map<String, ModelPart> children(ModelPart part) {
        return ((GpuModelParts) (Object) part).dart$children();
    }

    private static int collect(Baked b, ModelPart part) throws Exception {
        int index = b.parts.size();
        b.parts.add(part);
        b.firstSlot.add(b.slots);
        b.endSlot.add(0);
        b.kids.add(null);
        List<ModelPart.Cube> cs = cubes(part);
        int s = -1;
        if (!cs.isEmpty()) {
            s = b.slots++;
            for (ModelPart.Cube c : cs) {
                b.quads += c.polygons.length;
            }
        }
        b.slot.add(s);
        Map<String, ModelPart> ch = children(part);
        int[] k = new int[ch.size()];
        int i = 0;
        for (ModelPart child : ch.values()) {
            k[i++] = collect(b, child);
        }
        b.kids.set(index, k);
        b.endSlot.set(index, b.slots);
        return index;
    }

    private static Baked bake(Model<?> model) throws Exception {
        Baked b = shape(model);
        if (b == null) {
            return null;
        }
        ByteBuffer buf = shapeBytes(b);
        try {
            b.vertices = RenderSystem.getDevice().createBuffer(() -> "DART Client GPU mob shape", GpuBuffer.USAGE_VERTEX, buf);
        } finally {
            MemoryUtil.memFree(buf);
        }
        return b;
    }

    /** The model's parts and slots (no graphics card needed). */
    static Baked shape(Model<?> model) throws Exception {
        Baked b = new Baked(model);
        collect(b, model.root());
        if (b.quads == 0 || b.slots == 0 || HEAD_WORDS / 4 + 6 * b.slots > BLOCK_ROWS) {
            return null;
        }
        return b;
    }

    /** Every corner of the shape in its part's space (free it with MemoryUtil.memFree). */
    static ByteBuffer shapeBytes(Baked b) throws Exception {
        int size = FORMAT.getVertexSize();
        int oPos = FORMAT.getOffset(VertexFormatElement.POSITION), oUv = FORMAT.getOffset(VertexFormatElement.UV0);
        int oPart = FORMAT.getOffset(VertexFormatElement.UV1), oNrm = FORMAT.getOffset(VertexFormatElement.NORMAL);
        ByteBuffer buf = MemoryUtil.memAlloc(b.quads * 4 * size).order(ByteOrder.LITTLE_ENDIAN);
        try {
            int at = 0;
            for (int pi = 0; pi < b.parts.size(); pi++) {
                int s = b.slot.get(pi);
                if (s < 0) {
                    continue;
                }
                for (ModelPart.Cube c : cubes(b.parts.get(pi))) {
                    for (ModelPart.Polygon poly : c.polygons) {
                        org.joml.Vector3fc n = poly.normal();
                        for (ModelPart.Vertex v : poly.vertices()) {
                            buf.putFloat(at + oPos, v.worldX());
                            buf.putFloat(at + oPos + 4, v.worldY());
                            buf.putFloat(at + oPos + 8, v.worldZ());
                            buf.putFloat(at + oUv, v.u());
                            buf.putFloat(at + oUv + 4, v.v());
                            buf.putShort(at + oPart, (short) s);
                            buf.putShort(at + oPart + 2, (short) (b.stride() / 4));
                            buf.put(at + oNrm, normalByte(n.x()));
                            buf.put(at + oNrm + 1, normalByte(n.y()));
                            buf.put(at + oNrm + 2, normalByte(n.z()));
                            buf.put(at + oNrm + 3, (byte) 0);
                            at += size;
                        }
                    }
                }
            }
            buf.limit(at);
            buf.position(0);
            return buf;
        } catch (Exception e) {
            MemoryUtil.memFree(buf);
            throw e;
        }
    }

    private static byte normalByte(float f) {
        return (byte) Math.round(Math.max(-1f, Math.min(1f, f)) * 127f);
    }

    // ------------------------------------------------------------------ this frame's copies

    /** All copies of one model in one look, in the order they came. */
    static final class Group {
        final Batch batch;
        final Baked baked;
        int[] words;
        int len, count;
        final InstanceLayout layout = new InstanceLayout();

        Group(Batch batch, Baked baked) {
            this.batch = batch;
            this.baked = baked;
            words = new int[baked.stride() * 2];
        }

        void ensure(int more) {
            if (len + more > words.length) {
                words = java.util.Arrays.copyOf(words, Math.max(words.length * 2, len + more));
            }
        }
    }

    /** A render type owns reusable storage. Only its populated groups enter a pass. */
    private static final class Batch {
        final RenderType type;
        final Map<Baked, Group> geometry = new IdentityHashMap<>();
        final List<Group> live = new ArrayList<>();
        final boolean foil;
        RenderTarget target;
        RenderPipeline pipeline;
        GpuBufferSlice transform;
        Map<String, RenderSetup.TextureAndSampler> textures;

        Batch(RenderType type) {
            this.type = type;
            foil = VANILLA_GLINT.equals(type.pipeline().getVertexShader());
        }

        void reset() {
            live.clear();
            target = null;
            transform = null;
            textures = null;
        }
    }

    private static final Map<RenderType, Batch> BATCHES = new IdentityHashMap<>();
    private static final List<Batch> ACTIVE = new ArrayList<>(), FOIL = new ArrayList<>();
    private static final List<Group> LIVE = new ArrayList<>();
    private static final PoseStack POSES = new PoseStack();
    private static int groupCount, frameCopies, passedBack;

    private static Group group(RenderType type, Baked baked) {
        Batch batch = BATCHES.get(type);
        if (batch == null) {
            if (groupCount >= 512) return null;
            batch = new Batch(type);
            BATCHES.put(type, batch);
        }
        Group result = batch.geometry.get(baked);
        if (result == null && groupCount < 512) {
            result = new Group(batch, baked);
            batch.geometry.put(baked, result);
            groupCount++;
        }
        return result;
    }

    private static void activate(Group group) {
        if (group.count++ == 0) {
            LIVE.add(group);
            Batch batch = group.batch;
            if (batch.live.isEmpty()) (batch.foil ? FOIL : ACTIVE).add(batch);
            batch.live.add(group);
        }
        frameCopies++;
    }

    /** Whether this pipeline is one we can stand in for: Minecraft's entity shader, solid or cut-out. */
    private static final Map<RenderPipeline, RenderPipeline> OURS = new IdentityHashMap<RenderPipeline, RenderPipeline>();
    private static final Map<RenderPipeline, Boolean> REFUSED = new IdentityHashMap<RenderPipeline, Boolean>();

    private static RenderPipeline ours(RenderPipeline v) {
        RenderPipeline p = OURS.get(v);
        if (p != null || REFUSED.containsKey(v)) {
            return p;
        }
        ShaderDefines defines = v.getShaderDefines();
        boolean foil = VANILLA_GLINT.equals(v.getVertexShader());
        boolean item = ITEM_SHADER.equals(v.getVertexShader());
        boolean ok = (ENTITY_VERTEX_SHADER.equals(v.getVertexShader()) || foil || item)
                && v.getVertexFormatMode() == VertexFormat.Mode.QUADS
                && (foil || !defines.flags().contains("APPLY_TEXTURE_MATRIX"));
        if (ok) {
            try {
                RenderPipeline.Builder b = RenderPipeline.builder()
                        .withLocation(Identifier.fromNamespaceAndPath("peregrine-client",
                                "pipeline/gpu_" + v.getLocation().getPath().replaceAll("[^a-z0-9_./-]", "_")))
                        .withVertexShader(foil ? GLINT_SHADER : VERTEX_SHADER)
                        .withFragmentShader(v.getFragmentShader());
                for (String flag : defines.flags()) {
                    b.withShaderDefine(flag);
                }
                for (Map.Entry<String, String> e : defines.values().entrySet()) {
                    try {
                        b.withShaderDefine(e.getKey(), Integer.parseInt(e.getValue().trim()));
                    } catch (NumberFormatException nfe) {
                        b.withShaderDefine(e.getKey(), Float.parseFloat(e.getValue().trim()));
                    }
                }
                for (String sampler : v.getSamplers()) {
                    b.withSampler(sampler);
                }
                for (RenderPipeline.UniformDescription u : v.getUniforms()) {
                    if (u.textureFormat() != null) {
                        b.withUniform(u.name(), u.type(), u.textureFormat());
                    } else {
                        b.withUniform(u.name(), u.type());
                    }
                }
                b.withUniform("PartBlock", UniformType.UNIFORM_BUFFER);
                b.withShaderDefine("LC_ROWS", BLOCK_ROWS);
                if (item) b.withShaderDefine("DART_ITEM");
                b.withPolygonMode(v.getPolygonMode());
                b.withCull(v.isCull());
                GlAdapter.copyState(b, v);
                b.withVertexFormat(FORMAT, VertexFormat.Mode.QUADS);
                p = b.build();
                if (!RenderSystem.getDevice().precompilePipeline(p).isValid()) {
                    fail("its shader didn't compile on this graphics card", null);
                    return null;
                }
                OURS.put(v, p);
                return p;
            } catch (Throwable t) {
                fail("couldn't set up its shader", t);
                return null;
            }
        }
        REFUSED.put(v, Boolean.TRUE);
        return null;
    }

    public static boolean canBatch() {
        return GpuMobs.on && inLevel && GpuMobs.broken.isEmpty()
                && RenderSystem.outputColorTextureOverride == null;
    }

    public static boolean armorGlint(RenderType type) {
        RenderType base = unwrapType(type);
        return base != null && base.pipeline() == RenderTypes.armorEntityGlint().pipeline();
    }

    /** True while the game draws the world (never for menus, the inventory or the main menu's player). */
    public static volatile boolean inLevel;
    private static Boolean skinLayers;

    private static boolean skinLayers() {
        if (skinLayers == null) {
            skinLayers = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("skinlayers3d");
        }
        return skinLayers;
    }

    private static java.lang.invoke.MethodHandle meshOf;
    private static boolean meshLookupFailed;

    /** 3D Skin Layers puts its 3D outer skin on some of a player's parts this frame: which ones. */
    private static boolean[] layered(Baked b) {
        if (meshLookupFailed) {
            return null;
        }
        try {
            if (meshOf == null) {
                var method = Class.forName("dev.tr7zw.skinlayers.accessor.ModelPartInjector").getMethod("getInjectedMesh");
                meshOf = java.lang.invoke.MethodHandles.publicLookup().unreflect(method)
                        .asType(java.lang.invoke.MethodType.methodType(Object.class, ModelPart.class));
            }
            if (b.outerLayers == null) {
                b.outerLayers = new boolean[b.parts.size()];
                b.savedVisibility = new boolean[b.parts.size()];
            }
            boolean any = false;
            for (int i = 0; i < b.parts.size(); i++) {
                ModelPart part = b.parts.get(i);
                boolean injected = (Object) meshOf.invokeExact(part) != null;
                b.outerLayers[i] = injected;
                any |= injected;
            }
            return any ? b.outerLayers : null;
        } catch (Throwable t) {
            meshLookupFailed = true;
            return null;
        }
    }

    private static final PoseStack LAYER_POSE = new PoseStack();

    /**
     * Just the 3D Skin Layers parts, the usual way (their 3D skin is drawn by that mod): every
     * other part's own cubes are skipped for this one draw (the graphics card has those).
     */
    private static void drawLayers(Model<?> model, Baked b, boolean[] layered, SubmitNodeStorage.ModelSubmit<?> submit,
                                   VertexConsumer buffer) {
        boolean[] was = b.savedVisibility;
        for (int i = 0; i < was.length; i++) {
            ModelPart part = b.parts.get(i);
            was[i] = part.skipDraw;
            if (!layered[i]) {
                part.skipDraw = true;
            }
        }
        try {
            LAYER_POSE.last().set(submit.pose());
            model.root().render(LAYER_POSE, buffer, submit.lightCoords(), submit.overlayCoords(), submit.tintedColor());
        } finally {
            for (int i = 0; i < was.length; i++) {
                b.parts.get(i).skipDraw = was[i];
            }
        }
    }

    public static boolean take(SubmitNodeStorage.ModelSubmit<?> submit, RenderType type, VertexConsumer buffer) {
        if (!GpuMobs.on || !GpuMobs.broken.isEmpty() || !inLevel) {
            return false;
        }
        try {
            type = unwrapType(type);
            Model<?> model = submit.model();
            boolean foil = type.pipeline() == RenderTypes.armorEntityGlint().pipeline();
            if ((submit.sprite() != null && !(GpuMobs.blockEntities && atlasModel(model, submit.sprite()))) || submit.outlineColor() != 0 || submit.crumblingOverlay() != null
                    || (foil ? !GpuMobs.glint : GlAdapter.blended(type) || type.sortOnUpload())
                    || type.isOutline()
                    || (model instanceof net.minecraft.client.model.player.PlayerModel && skinLayers() && (buffer == null || meshLookupFailed))
                    || model instanceof net.minecraft.client.model.player.PlayerCapeModel
                    || UNSUPPORTED.containsKey(model)) {
                passedBack++;
                return false;
            }
            if (ours(type.pipeline()) == null) {
                passedBack++;
                return false;
            }
            Baked b = BAKED.get(model);
            if (b == null) {
                if (BAKED.size() >= 256 || UNSUPPORTED.size() >= 256) return false;
                b = bake(model);
                if (b == null) {
                    UNSUPPORTED.put(model, Boolean.TRUE);
                    passedBack++;
                    return false;
                }
                BAKED.put(model, b);
            }
            @SuppressWarnings({"unchecked", "rawtypes"})
            Model<Object> m = (Model) model;
            m.setupAnim(submit.state());
            // with 3D Skin Layers, its 3D skin parts are drawn the usual way and the rest here
            boolean[] layered = model instanceof net.minecraft.client.model.player.PlayerModel && skinLayers() ? layered(b) : null;
            if (model instanceof net.minecraft.client.model.player.PlayerModel && skinLayers() && meshLookupFailed) return false;
            Group g = group(type, b);
            if (g == null) return false;
            int stride = b.stride();
            g.ensure(stride);
            int base = g.len;
            g.words[base] = submit.lightCoords();
            g.words[base + 1] = submit.overlayCoords();
            g.words[base + 2] = submit.tintedColor();
            // chests, signs, beds and shulker boxes: their texture is a piece of an atlas
            TextureAtlasSprite sprite = submit.sprite();
            g.words[base + 4] = Float.floatToRawIntBits(sprite == null ? 0f : sprite.getU0());
            g.words[base + 5] = Float.floatToRawIntBits(sprite == null ? 0f : sprite.getV0());
            g.words[base + 6] = Float.floatToRawIntBits(sprite == null ? 1f : sprite.getU1());
            g.words[base + 7] = Float.floatToRawIntBits(sprite == null ? 1f : sprite.getV1());
            POSES.last().set(submit.pose());
            skip = layered;
            try {
                pose(b, 0, g.words, base + HEAD_WORDS);
            } finally {
                skip = null;
            }
            if (layered != null) {
                drawLayers(model, b, layered, submit, buffer);
            }
            g.len += stride;
            activate(g);
            if (foil) armorFoilCopies++;
            if (model instanceof net.minecraft.client.model.player.PlayerModel && !foil) playerCopies++;
            if (submit.sprite() != null) atlasCopies++;
            return true;
        } catch (Throwable t) {
            fail("a mob couldn't be posed", t);
            return false;
        }
    }

    static boolean atlasModel(Model<?> model, TextureAtlasSprite sprite) {
        if (model instanceof Model.Simple) {
            String path = sprite.contents().name().getPath();
            return path.startsWith("entity/signs/");
        }
        return model instanceof net.minecraft.client.model.object.chest.ChestModel
                || model.getClass().getEnclosingClass() == net.minecraft.client.renderer.blockentity.ShulkerBoxRenderer.class;
    }

    private static final Map<Class<?>, Field> WRAPPED = new IdentityHashMap<Class<?>, Field>();

    /**
     * The render type underneath another mod's wrapper. Iris wraps chests' and other block
     * entities' types even with no shader pack on; the wrapper carries a stand-in setup with no
     * textures, so drawing from it binds the wrong texture. Unwrapped, it's the game's own type.
     */
    static RenderType unwrapType(RenderType t) {
        for (int depth = 0; depth < 4 && t != null && t.getClass() != RenderType.class; depth++) {
            Class<?> c = t.getClass();
            Field f;
            if (WRAPPED.containsKey(c)) {
                f = WRAPPED.get(c);
            } else {
                f = null;
                for (Class<?> k = c; k != null && k != RenderType.class && f == null; k = k.getSuperclass()) {
                    for (Field d : k.getDeclaredFields()) {
                        if (RenderType.class.isAssignableFrom(d.getType()) && !java.lang.reflect.Modifier.isStatic(d.getModifiers())) {
                            d.setAccessible(true);
                            f = d;
                            break;
                        }
                    }
                }
                WRAPPED.put(c, f);
            }
            if (f == null) {
                return t;
            }
            try {
                RenderType inner = (RenderType) f.get(t);
                if (inner == null || inner == t) {
                    return t;
                }
                t = inner;
            } catch (IllegalAccessException e) {
                return t;
            }
        }
        return t;
    }

    /** One part and its children, exactly as ModelPart.render walks them. */
    static void poseFrom(PoseStack.Pose start, Baked b, int[] out, int at) {
        POSES.last().set(start);
        pose(b, 0, out, at);
    }

    /** Parts left to the usual path for this pose (3D Skin Layers' parts), or null. */
    private static boolean[] skip;

    private static void pose(Baked b, int index, int[] out, int at) {
        ModelPart part = b.parts.get(index);
        int[] kids = b.kids.get(index);
        int s = b.slot.get(index);
        if (!part.visible) {
            // Children are stored contiguously, so stale poses need clearing only for hidden subtrees.
            java.util.Arrays.fill(out, at + b.firstSlot.get(index) * PART_WORDS,
                    at + b.endSlot.get(index) * PART_WORDS, 0);
            return;
        }
        if (s < 0 && kids.length == 0) return;
        POSES.pushPose();
        part.translateAndRotate(POSES);
        if (s >= 0 && !part.skipDraw && (skip == null || !skip[index])) {
            putPose(POSES.last(), out, at + s * PART_WORDS);
        } else if (s >= 0) {
            java.util.Arrays.fill(out, at + s * PART_WORDS, at + (s + 1) * PART_WORDS, 0);
        }
        for (int k : kids) {
            pose(b, k, out, at);
        }
        POSES.popPose();
    }

    private static void putPose(PoseStack.Pose pose, int[] out, int o) {
        Matrix4f m = pose.pose();
        Matrix3f n = pose.normal();
        put(out, o, m.m00(), m.m10(), m.m20(), m.m30());
        put(out, o + 4, m.m01(), m.m11(), m.m21(), m.m31());
        put(out, o + 8, m.m02(), m.m12(), m.m22(), m.m32());
        put(out, o + 12, n.m00(), n.m10(), n.m20(), 0f);
        put(out, o + 16, n.m01(), n.m11(), n.m21(), 0f);
        put(out, o + 20, n.m02(), n.m12(), n.m22(), 0f);
    }

    private static void put(int[] out, int o, float a, float b, float c, float d) {
        out[o] = Float.floatToRawIntBits(a);
        out[o + 1] = Float.floatToRawIntBits(b);
        out[o + 2] = Float.floatToRawIntBits(c);
        out[o + 3] = Float.floatToRawIntBits(d);
    }

    // Quad lists can be reused and mutated between submissions. Verify each identity on a hit.
    private record ItemShape(List<?> quads, Baked geometry, int tint, int palette) {
        boolean matches(List<?> current) {
            if (quads.size() != current.size()) return false;
            for (int i = 0; i < quads.size(); i++) {
                if (quads.get(i) != current.get(i)) return false;
            }
            return true;
        }
    }

    private static final Map<Object, ItemShape> ITEMS = new IdentityHashMap<>();

    private static final Map<SpriteContents, Boolean> CUTOUT = new IdentityHashMap<>();

    /** Vanilla routes all item sprites through the translucent pipeline, even solid swords.
     * Batch only static cutouts. Partially transparent and animated sprites need sort order. */
    private static boolean cutout(SpriteContents contents) {
        var image = ((GpuSpritePixels) (Object) contents).dart$image();
        if (image.getWidth() != contents.width() || image.getHeight() != contents.height()
                || image.getWidth() > 256 || image.getHeight() > 256) return false;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int alpha = image.getPixel(x, y) >>> 24;
                if (alpha != 0 && alpha != 255) return false;
            }
        }
        return true;
    }

    private static ItemShape itemShape(ItemSubmit item) {
        var quads = item.quads();
        if (quads.isEmpty() || quads.size() > 512) return null;
        var key = quads.getFirst();
        ItemShape cached = ITEMS.get(key);
        if (cached != null) return cached.matches(quads) ? cached : null;
        if (ITEMS.size() >= 192) return null;
        int tint = GlAdapter.tint(key);
        int palette = 0;
        boolean mixed = false;
        for (var quad : quads) {
            int index = GlAdapter.tint(quad);
            mixed |= index != tint;
            if (index >= 0 && index < 4) palette |= 1 << index;
            if (!GlAdapter.compatible(key, quad) ||
                    !CUTOUT.computeIfAbsent(GlAdapter.contents(quad), GpuEntities::cutout)) return null;
        }
        // The four atlas words are unused for an item with baked UVs. Store up
        // to four colors there without growing the instance data or draw count.
        if (mixed) {
            for (var quad : quads) if (GlAdapter.tint(quad) >= 4) return null;
            tint = -1;
        } else {
            palette = 0;
        }
        Baked baked = new Baked(null);
        baked.slots = 1;
        baked.quads = quads.size();
        ByteBuffer data = MemoryUtil.memAlloc(quads.size() * 4 * FORMAT.getVertexSize()).order(ByteOrder.LITTLE_ENDIAN);
        try {
            for (var quad : quads) {
                var normal = quad.direction().getUnitVec3f();
                for (int i = 0; i < 4; i++) {
                    var pos = quad.position(i);
                    long uv = quad.packedUV(i);
                    data.putFloat(pos.x()).putFloat(pos.y()).putFloat(pos.z());
                    data.putFloat(UVPair.unpackU(uv)).putFloat(UVPair.unpackV(uv));
                    data.putShort((short) (mixed ? -1 - GlAdapter.tint(quad) : 0)).putShort((short) (baked.stride() / 4));
                    data.put(normalByte(normal.x())).put(normalByte(normal.y())).put(normalByte(normal.z())).put((byte) 0);
                }
            }
            baked.vertices = RenderSystem.getDevice().createBuffer(() -> "DART item geometry", GpuBuffer.USAGE_VERTEX, data.flip());
        } finally {
            MemoryUtil.memFree(data);
        }
        ItemShape shape = new ItemShape(List.copyOf(quads), baked, tint, palette);
        ITEMS.put(key, shape);
        return shape;
    }

    private static boolean takeItem(ItemSubmit item) {
        if (item.outlineColor() != 0 || item.displayContext() == ItemDisplayContext.GUI
                || item.foilType() == FoilType.SPECIAL) return false;
        if (item.quads().isEmpty()) return false;
        RenderType type = unwrapType(GlAdapter.type(item));
        boolean foil = item.foilType() != FoilType.NONE;
        if (type == null || type.isOutline()) return false;
        boolean sheet = ITEM_SHADER.equals(type.pipeline().getVertexShader());
        if ((sheet ? GlAdapter.rejectSheet(type)
                : type.sortOnUpload() || GlAdapter.blended(type))
                || (foil && (!GpuMobs.glint || ours(RenderTypes.glint().pipeline()) == null))
                || ours(type.pipeline()) == null) return false;
        ItemShape shape = itemShape(item);
        if (shape == null) return false;
        Group base = group(type, shape.geometry);
        Group shimmer = foil ? group(RenderTypes.glint(), shape.geometry) : null;
        if (base == null || (foil && shimmer == null)) return false;
        int color = shape.tint >= 0 && shape.tint < item.tintLayers().length ? item.tintLayers()[shape.tint] : -1;
        if ((color >>> 24) != 255) return false;
        int stride = shape.geometry.stride();
        base.ensure(stride);
        int offset = base.len;
        base.words[offset] = item.lightCoords();
        base.words[offset + 1] = item.overlayCoords();
        base.words[offset + 2] = color;
        base.words[offset + 3] = shape.palette;
        if (shape.palette == 0) {
            put(base.words, offset + 4, 0, 0, 1, 1);
        } else {
            for (int i = 0; i < 4; i++) {
                int layer = (shape.palette & (1 << i)) != 0 && i < item.tintLayers().length ? item.tintLayers()[i] : -1;
                if ((layer >>> 24) != 255) return false;
                base.words[offset + 4 + i] = layer;
            }
        }
        putPose(item.pose(), base.words, offset + HEAD_WORDS);
        if (shimmer != null) {
            shimmer.ensure(stride);
            System.arraycopy(base.words, offset, shimmer.words, shimmer.len, stride);
            shimmer.len += stride;
            activate(shimmer);
        }
        base.len += stride;
        activate(base);
        itemCopies++;
        if (item.displayContext() == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                || item.displayContext() == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) heldCopies++;
        return true;
    }

    private static final BatchCounts ITEM_COUNTS = new BatchCounts();

    public static List<ItemSubmit> renderItems(List<ItemSubmit> items) {
        if (!GpuMobs.items || items.isEmpty() || frameCopies != 0 || !canBatch()) return items;
        boolean repeated = GpuMobs.repeatedOnly;
        if (repeated) {
            if (items.size() < BatchCounts.MIN_COPIES) return items;
            for (ItemSubmit item : items) {
                if (!item.quads().isEmpty() && item.outlineColor() == 0 && item.foilType() != FoilType.SPECIAL) {
                    ITEM_COUNTS.add(item.quads().getFirst());
                }
            }
        }
        List<ItemSubmit> remaining = null;
        for (int i = 0; i < items.size(); i++) {
            ItemSubmit item = items.get(i);
            boolean accepted = false;
            try {
                accepted = GpuMobs.on && (!repeated || (!item.quads().isEmpty()
                        && ITEM_COUNTS.repeated(item.quads().getFirst()))) && takeItem(item);
            } catch (RuntimeException failure) {
                fail("item geometry unavailable", failure);
            }
            if (accepted && remaining == null) {
                remaining = new ArrayList<>(items.size());
                remaining.addAll(items.subList(0, i));
            } else if (!accepted && remaining != null) {
                remaining.add(item);
            }
        }
        ITEM_COUNTS.clear();
        if (remaining == null) return items;
        flush();
        return GpuMobs.broken.isEmpty() ? remaining : items;
    }

    // ------------------------------------------------------------------ drawing

    private static final GpuBuffer[] TABLES = new GpuBuffer[3];
    private static ByteBuffer staging;

    /** One reused native buffer for the table (grown when needed, never cleared: gaps are never read). */
    private static ByteBuffer staging(int bytes) {
        if (staging == null || staging.capacity() < bytes) {
            if (staging != null) {
                MemoryUtil.memFree(staging);
            }
            staging = MemoryUtil.memAlloc(Math.max(1 << 18, Integer.highestOneBit(bytes) << 1)).order(ByteOrder.LITTLE_ENDIAN);
        }
        staging.clear();
        return staging;
    }
    private static int tableAt;
    private static long lastLog;

    /** After the game's solid models: draw everything taken this frame. */
    public static void flush() {
        if (frameCopies == 0) return;
        try {
            // lay the copies out in chunks that each fit one uniform block, each starting where the
            // graphics card allows a block to start
            int align = Math.max(16, RenderSystem.getDevice().getUniformOffsetAlignment());
            int at = 0;
            for (Group g : LIVE) {
                at = g.layout.place(at, align, BLOCK_BYTES, g.baked.stride() * 4, g.count);
            }
            long bytes = (long) at + BLOCK_BYTES;   // so the last block can be bound whole
            int slot = tableAt = (tableAt + 1) % TABLES.length;
            GpuBuffer table = TABLES[slot];
            if (table == null || table.isClosed() || table.size() < bytes) {
                if (table != null && !table.isClosed()) {
                    table.close();
                }
                long size = Math.max(1 << 17, Long.highestOneBit(bytes) << 1);
                table = RenderSystem.getDevice().createBuffer(() -> "DART Client GPU mob table",
                        GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, size);
                TABLES[slot] = table;
            }
            ByteBuffer data = staging(at);
            java.nio.IntBuffer upload = data.asIntBuffer();
            for (Group g : LIVE) {
                int stride = g.baked.stride();
                InstanceLayout layout = g.layout;
                for (int i = 0; i < layout.blocks(); i++) {
                    upload.position(layout.offset(i) / 4);
                    upload.put(g.words, layout.first(i) * stride, layout.size(i) * stride);
                }
            }
            data.limit(at);
            CommandEncoder enc = RenderSystem.getDevice().createCommandEncoder();
            enc.writeToBuffer(table.slice(0, at), data);
            // Foil requires a matching depth value from the base geometry.
            if (!FOIL.isEmpty()) ACTIVE.addAll(FOIL);
            int draws = draw(enc, table);
            report(frameCopies, draws);
        } catch (Throwable t) {
            fail("drawing went wrong", t);
        } finally {
            for (Group g : LIVE) {
                g.len = 0;
                g.count = 0;
            }
            for (Batch batch : ACTIVE) batch.reset();
            // An upload failure can happen before the foil groups reach ACTIVE.
            for (Batch batch : FOIL) if (!batch.live.isEmpty()) batch.reset();
            LIVE.clear();
            ACTIVE.clear();
            FOIL.clear();
            frameCopies = 0;
        }
    }

    /** Model instances and atlas UVs change when resources reload. */
    public static void clear() {
        for (Baked baked : BAKED.values()) baked.vertices.close();
        BAKED.clear();
        for (ItemShape item : ITEMS.values()) item.geometry.vertices.close();
        ITEMS.clear();
        ITEM_COUNTS.clear();
        CUTOUT.clear();
        groupCount = 0;
        UNSUPPORTED.clear();
        BATCHES.clear();
        FOIL.clear();
        LIVE.clear();
        ACTIVE.clear();
        OURS.clear();
        REFUSED.clear();
        for (int i = 0; i < TABLES.length; i++) {
            if (TABLES[i] != null) TABLES[i].close();
            TABLES[i] = null;
        }
        if (staging != null) {
            MemoryUtil.memFree(staging);
            staging = null;
        }
        frameCopies = passedBack = 0;
        renderPasses = flushes = peakCopies = peakDraws = foilDraws = playerCopies = atlasCopies = itemCopies = heldCopies = armorFoilCopies = 0;
        GpuMobs.instances = GpuMobs.draws = GpuMobs.models = GpuMobs.passedBack = 0;
    }

    private static final Vector4f WHITE = new Vector4f(1f);
    private static final Vector3f ZERO = new Vector3f();

    // UV1 carries the record stride. Every ordinary model can use the same transform binding.
    private static GpuBufferSlice transform(LayeringTransform layer, TextureTransform texture) {
        Matrix4fStack mv = RenderSystem.getModelViewStack();
        Consumer<Matrix4fStack> modifier = layer == null ? null : layer.getModifier();
        if (modifier != null) mv.pushMatrix();
        try {
            if (modifier != null) modifier.accept(mv);
            return RenderSystem.getDynamicUniforms().writeTransform(
                    new Matrix4f(RenderSystem.getModelViewMatrix()), WHITE, ZERO, texture.getMatrix());
        } finally {
            if (modifier != null) mv.popMatrix();
        }
    }

    private static int draw(CommandEncoder enc, GpuBuffer table) {
        // Resolve textures, transforms and shared indices before opening the first pass.
        GpuBufferSlice plain = null;
        for (Batch batch : ACTIVE) {
            RenderSetup setup = ((GpuRenderState) batch.type).dart$state();
            GpuRenderSetup state = (GpuRenderSetup) (Object) setup;
            batch.pipeline = ours(batch.type.pipeline());
            batch.target = state.dart$outputTarget().getRenderTarget();
            batch.textures = setup.getTextures();
            LayeringTransform layer = state.dart$layeringTransform();
            TextureTransform texture = state.dart$textureTransform();
            if (layer == LayeringTransform.NO_LAYERING && texture == TextureTransform.DEFAULT_TEXTURING) {
                if (plain == null) plain = transform(layer, texture);
                batch.transform = plain;
            } else {
                batch.transform = transform(layer, texture);
            }
        }
        int most = 0;
        for (Group g : LIVE) most = Math.max(most, g.baked.quads * 6);
        RenderSystem.AutoStorageIndexBuffer quads = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
        GpuBuffer indices = quads.getBuffer(most);
        int drawn = 0;
        int next = 0;
        while (next < ACTIVE.size()) {
            RenderTarget target = ACTIVE.get(next).target;
            GpuTextureView color = target.getColorTextureView();
            GpuTextureView depth = target.useDepth ? target.getDepthTextureView() : null;
            try (RenderPass pass = enc.createRenderPass(() -> "DART world models", color, OptionalInt.empty(), depth, OptionalDouble.empty())) {
                ScissorState sc = RenderSystem.getScissorStateForRenderTypeDraws();
                if (sc.enabled()) pass.enableScissor(sc.x(), sc.y(), sc.width(), sc.height());
                RenderPipeline bound = null;
                GpuBufferSlice previous = null;
                do {
                    Batch batch = ACTIVE.get(next++);
                    if (bound != batch.pipeline) {
                        bound = batch.pipeline;
                        pass.setPipeline(bound);
                        RenderSystem.bindDefaultUniforms(pass);
                        pass.setIndexBuffer(indices, quads.type());
                        previous = null;
                    }
                    if (previous != batch.transform) {
                        pass.setUniform("DynamicTransforms", batch.transform);
                        previous = batch.transform;
                    }
                    for (var binding : batch.textures.entrySet()) {
                        var value = binding.getValue();
                        pass.bindTexture(binding.getKey(), value.textureView(), value.sampler());
                    }
                    for (Group g : batch.live) {
                        pass.setVertexBuffer(0, g.baked.vertices);
                        for (int block = 0; block < g.layout.blocks(); block++) {
                            pass.setUniform("PartBlock", table.slice(g.layout.offset(block), BLOCK_BYTES));
                            pass.drawIndexed(0, 0, g.baked.quads * 6, g.layout.size(block));
                            if (batch.foil) foilDraws++;
                            drawn++;
                        }
                    }
                } while (next < ACTIVE.size() && ACTIVE.get(next).target == target);
            }
            renderPasses++;
        }
        return drawn;
    }

    private static int renderPasses, flushes;
    private static int peakCopies, peakDraws, foilDraws, playerCopies, atlasCopies, itemCopies, heldCopies, armorFoilCopies;

    private static void report(int copies, int draws) {
        // the solid pass can run more than once a frame: keep the biggest of the last few seconds
        flushes++;
        if (copies > peakCopies || (copies == peakCopies && draws > peakDraws)) {
            peakCopies = copies;
            peakDraws = draws;
        }
        if (copies > 0) {
            if (draws > 0) GpuMobs.submitted += copies;
            GpuMobs.instances = copies;
            GpuMobs.draws = draws;
        }
        GpuMobs.models = BAKED.size() + ITEMS.size();
        GpuMobs.passedBack = passedBack;
        passedBack = 0;
        long now = System.currentTimeMillis();
        if (now - lastLog > 10_000 && GpuMobs.on) {
            lastLog = now;
            System.out.println("[DART Client] GPU mobs: up to " + peakCopies + " instances in " + peakDraws
                    + (peakDraws == 1 ? " draw; " : " draws; ")
                    + BAKED.size() + " models, " + ITEMS.size() + " item shapes. Interval totals: "
                    + playerCopies + " players, " + atlasCopies + " block models, "
                    + itemCopies + " items (" + heldCopies + " held), " + foilDraws + " glint draws ("
                    + armorFoilCopies + " armor layers), "
                    + renderPasses + " passes for " + flushes + " uploads");
            renderPasses = flushes = peakCopies = peakDraws = foilDraws = playerCopies = atlasCopies = itemCopies = heldCopies = armorFoilCopies = 0;
        }
    }

    private static void fail(String why, Throwable t) {
        if (!GpuMobs.broken.isEmpty()) {
            return;
        }
        GpuMobs.broken = why;
        GpuMobs.on = false;
        System.out.println("[DART Client] GPU mobs switched off: " + why + (t == null ? "" : " (" + t + ")"));
        if (t != null) {
            t.printStackTrace();
        }
    }
}
