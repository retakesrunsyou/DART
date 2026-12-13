package net.peregrine.client.v26_2;

import com.mojang.blaze3d.platform.Transparency;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.peregrine.client.v26_2.GpuEntities.Baked;
import org.lwjgl.system.MemoryUtil;

/** Cache only immutable, single-material item geometry. Tint and pose stay per instance. */
final class GpuItems {
    private record Shape(List<BakedQuad> quads, Baked baked) {
        boolean matches(List<BakedQuad> now) {
            if (quads.size() != now.size()) return false;
            for (int i = 0; i < now.size(); i++) if (quads.get(i) != now.get(i)) return false;
            return true;
        }
    }
    private static final Map<BakedQuad, Shape> CACHE = new IdentityHashMap<>();

    static Baked geometry(List<BakedQuad> quads) {
        BakedQuad key = quads.getFirst();
        Shape shape = CACHE.get(key);
        if (shape != null) return shape.matches(quads) ? shape.baked : null;
        if (quads.size() > 512 || CACHE.size() >= 192) return null;
        for (BakedQuad quad : quads) {
            var material = quad.materialInfo();
            if (material.lightEmission() != 0 || material.tintIndex() != key.materialInfo().tintIndex()
                    || !GpuEntities.sameMaterial(key.materialInfo(), material)) return null;
            var alpha = material.sprite().contents().transparency();
            if (alpha != Transparency.NONE && alpha != Transparency.TRANSPARENT) return null;
        }
        Baked baked = new Baked(null);
        baked.slots = 1;
        baked.quads = quads.size();
        ByteBuffer data = MemoryUtil.memAlloc(baked.quads * 4 * GpuEntities.FORMAT.getVertexSize())
                .order(ByteOrder.LITTLE_ENDIAN);
        try {
            for (BakedQuad quad : quads) {
                var normal = quad.direction().getUnitVec3f();
                for (int i = 0; i < 4; i++) {
                    var pos = quad.position(i);
                    long uv = quad.packedUV(i);
                    data.putFloat(pos.x()).putFloat(pos.y()).putFloat(pos.z());
                    data.putFloat(UVPair.unpackU(uv)).putFloat(UVPair.unpackV(uv));
                    data.putShort((short) 0).putShort((short) (baked.stride() / 4));
                    data.put(GpuEntities.normalByte(normal.x())).put(GpuEntities.normalByte(normal.y()))
                            .put(GpuEntities.normalByte(normal.z())).put((byte) 0);
                }
            }
            GpuEntities.uploadItem(baked, data.flip());
        } finally {
            MemoryUtil.memFree(data);
        }
        CACHE.put(key, new Shape(List.copyOf(quads), baked));
        return baked;
    }

    static void clear() {
        for (Shape shape : CACHE.values()) if (!shape.baked.vertices.isClosed()) shape.baked.vertices.close();
        CACHE.clear();
    }
}
