package net.peregrine.client.render;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import net.fabricmc.loader.api.FabricLoader;
import net.peregrine.client.core.modules.GpuMobs;

/** Sample Iris at the world boundary. Never substitute a vanilla pipeline in an active pack. */
public final class ShaderCompatibility {
    private static final MethodHandle ACTIVE = lookup();

    private ShaderCompatibility() {}

    private static MethodHandle lookup() {
        if (!FabricLoader.getInstance().isModLoaded("iris")) return null;
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object instance = api.getMethod("getInstance").invoke(null);
            return MethodHandles.publicLookup()
                    .findVirtual(api, "isShaderPackInUse", MethodType.methodType(boolean.class)).bindTo(instance);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return MethodHandles.constant(boolean.class, true);
        }
    }

    public static boolean allowWorld() {
        if (!GpuMobs.on || !GpuMobs.broken.isEmpty()) return false;
        if (ACTIVE == null) return true;
        try {
            return !(boolean) ACTIVE.invokeExact();
        } catch (Throwable failure) {
            // Iris may be rebuilding the pipeline during a resource reload.
            return false;
        }
    }
}
