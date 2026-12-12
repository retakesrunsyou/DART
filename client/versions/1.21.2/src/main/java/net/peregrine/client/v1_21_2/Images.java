package net.peregrine.client.v1_21_2;

import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Supplier;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;

/** Pictures from files (your skin, your main menu picture) turned into textures the menus can draw. */
final class Images {

    private Images() {
    }

    /** Lets go of a picture loaded with load() (frees its memory on the graphics card). */
    static void unload(String id) {
        try {
            Minecraft.getInstance().getTextureManager().release(net.minecraft.resources.ResourceLocation.parse(id));
        } catch (Throwable ignored) {
            // already gone
        }
    }

    static String load(Path png) {
        try (InputStream in = Files.newInputStream(png)) {
            NativeImage img = NativeImage.read(in);
            Object tex = newTexture(img);
            try {  // smooth when stretched (where this version allows choosing)
                net.peregrine.client.core.Reflect.setFilter(tex);
            } catch (Throwable ignored) {
                // keep the default
            }
            String path = "dynamic/" + Integer.toHexString(png.toAbsolutePath().toString().hashCode());
            Object id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("peregrine-client", path);
            Minecraft.getInstance().getTextureManager().register((net.minecraft.resources.ResourceLocation) id, (net.minecraft.client.renderer.texture.AbstractTexture) tex);
            return id.toString();
        } catch (Throwable t) {
            System.err.println("[DART Client] couldn't load " + png.getFileName() + ": " + t);
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    static Object newTexture(NativeImage img) throws Exception {
        for (Constructor<?> c : DynamicTexture.class.getConstructors()) {
            Class<?>[] p = c.getParameterTypes();
            if (p.length == 1 && p[0] == NativeImage.class) {
                return c.newInstance(img);
            }
            if (p.length == 2 && p[0] == Supplier.class && p[1] == NativeImage.class) {
                return c.newInstance((Supplier<String>) () -> "peregrine-picture", img);
            }
        }
        throw new IllegalStateException("no way to make a texture here");
    }
}
