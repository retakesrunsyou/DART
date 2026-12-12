package net.peregrine.client.core;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import javax.imageio.ImageIO;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/** Applies the bundled app icon to the standalone Minecraft window. */
public final class WindowBrand {
    private WindowBrand() {}

    public static void apply(long window) {
        if (window == 0L || org.lwjgl.system.Platform.get() == org.lwjgl.system.Platform.MACOSX
                || System.getenv("WAYLAND_DISPLAY") != null) {
            return;
        }
        try (InputStream stream = WindowBrand.class.getResourceAsStream("/assets/peregrine-client/icon.png");
                MemoryStack stack = MemoryStack.stackPush()) {
            BufferedImage image = stream == null ? null : ImageIO.read(stream);
            if (image == null) {
                return;
            }
            int width = image.getWidth(), height = image.getHeight();
            int[] colors = image.getRGB(0, 0, width, height, null, 0, width);
            ByteBuffer pixels = MemoryUtil.memAlloc(colors.length * 4);
            try {
                for (int argb : colors) {
                    pixels.put((byte) (argb >>> 16));
                    pixels.put((byte) (argb >>> 8));
                    pixels.put((byte) argb);
                    pixels.put((byte) (argb >>> 24));
                }
                pixels.flip();
                GLFWImage.Buffer icon = GLFWImage.malloc(1, stack);
                icon.get(0).set(width, height, pixels);
                GLFW.glfwSetWindowIcon(window, icon);
            } finally {
                MemoryUtil.memFree(pixels);
            }
        } catch (IOException e) {
            System.out.println("[DART Client] Couldn't read the window icon: " + e.getMessage());
        }
    }
}
