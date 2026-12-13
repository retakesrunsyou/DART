package net.peregrine.client.v26_2;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.Locale;
import java.util.function.Consumer;
import net.peregrine.client.core.InstanceLayout;
import org.lwjgl.system.MemoryUtil;

/**
 * Streams DART model instances through the device owning Minecraft's current
 * framebuffer. Keep submission inside the game's pass so depth, sync, resize
 * and presentation stay under the same driver context.
 */
abstract sealed class DartModelRenderer implements AutoCloseable {
    private final GpuBuffer[] buffers = new GpuBuffer[3];
    private int cursor;
    private ByteBuffer scratch;

    static DartModelRenderer create() {
        var info = RenderSystem.getDevice().getDeviceInfo();
        String api = info.backendName().toLowerCase(Locale.ROOT);
        DartModelRenderer result;
        if (api.contains("vulkan")) result = new Vulkan();
        else if (api.contains("opengl")) result = new OpenGL();
        else return null;
        System.out.println("[DART Client] Model renderer " + info.backendName() + " / " + info.name());
        return result;
    }

    abstract int place(int words, int stride);
    abstract int transformIndex(int batch);
    abstract boolean baseInstance();
    abstract int usage();

    final GpuBuffer upload(int words, Consumer<IntBuffer> write) {
        int bytes = Math.multiplyExact(words, Integer.BYTES);
        cursor = (cursor + 1) % buffers.length;
        var table = buffers[cursor];
        if (table == null || table.isClosed() || table.size() < bytes) {
            if (table != null && !table.isClosed()) table.close();
            long size = Math.max(65536, Long.highestOneBit(bytes - 1L) << 1);
            table = RenderSystem.getDevice().createBuffer(() -> "DART model transforms",
                    GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER | GpuBuffer.USAGE_COPY_DST | usage(), size);
            buffers[cursor] = table;
        }
        stream(table, bytes, write);
        return table;
    }

    void stream(GpuBuffer table, int bytes, Consumer<IntBuffer> write) {
        if (scratch == null || scratch.capacity() < bytes) {
            ByteBuffer old = scratch;
            scratch = MemoryUtil.memAlloc(Math.toIntExact(table.size())).order(ByteOrder.nativeOrder());
            if (old != null) MemoryUtil.memFree(old);
        }
        scratch.clear().limit(bytes);
        write.accept(scratch.asIntBuffer());
        RenderSystem.getDevice().createCommandEncoder().writeToBuffer(table.slice(0, bytes), scratch);
    }

    abstract void draw(RenderPass pass, int indices, int count, int wordOffset, int stride);

    @Override public final void close() {
        for (GpuBuffer table : buffers) if (table != null && !table.isClosed()) table.close();
        if (scratch != null) MemoryUtil.memFree(scratch);
        scratch = null;
    }

    // A mapped write avoids copying through a second host buffer on integrated graphics.
    // Use explicit per-draw offsets, since gl_InstanceID starts at zero on OpenGL.
    static final class OpenGL extends DartModelRenderer {
        private boolean mapped = true;
        @Override int usage() { return mapped ? GpuBuffer.USAGE_MAP_WRITE : 0; }
        @Override int place(int words, int stride) { return words; }
        @Override boolean baseInstance() { return false; }
        @Override int transformIndex(int batch) { return batch; }

        @Override void stream(GpuBuffer table, int bytes, Consumer<IntBuffer> write) {
            if (mapped) {
                try (var view = table.slice(0, bytes).map(false, true)) {
                    write.accept(view.data().order(ByteOrder.nativeOrder()).asIntBuffer());
                    return;
                } catch (IllegalStateException | UnsupportedOperationException unavailable) {
                    mapped = false;
                }
            }
            super.stream(table, bytes, write);
        }

        @Override void draw(RenderPass pass, int indices, int count, int wordOffset, int stride) {
            pass.drawIndexed(indices, count, 0, 0, 0);
        }
    }

    // Vulkan includes firstInstance in gl_InstanceIndex. Align the first record
    // to its own stride so all model types in a material share a transform set.
    static final class Vulkan extends DartModelRenderer {
        @Override int usage() { return 0; }
        @Override int place(int words, int stride) {
            return InstanceLayout.align(words, stride);
        }
        @Override boolean baseInstance() { return true; }
        @Override int transformIndex(int batch) { return 0; }
        @Override void draw(RenderPass pass, int indices, int count, int wordOffset, int stride) {
            pass.drawIndexed(indices, count, 0, 0, wordOffset / stride);
        }
    }
}
