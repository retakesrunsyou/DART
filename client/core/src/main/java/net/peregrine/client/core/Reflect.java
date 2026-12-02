package net.peregrine.client.core;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Small reflection helpers that find game methods by their shape instead of their name. In a
 * normal (obfuscated) game, names like "setFilter" don't exist at run time, so a lookup by
 * name quietly fails there even though it works in a development build.
 */
public final class Reflect {
    private static final Map<Class<?>, Method> FILTER = new ConcurrentHashMap<>();
    private static final Method NONE;

    static {
        try {
            NONE = Reflect.class.getDeclaredMethod("none");
        } catch (NoSuchMethodException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private Reflect() {
    }

    @SuppressWarnings("unused")
    private static void none() {
    }

    /** Turns on smooth scaling for a texture (setFilter(true, false)) where the version has it. */
    public static void setFilter(Object texture) {
        if (texture == null) {
            return;
        }
        Method m = FILTER.computeIfAbsent(texture.getClass(), Reflect::findFilter);
        if (m == NONE) {
            return;
        }
        try {
            m.invoke(texture, true, false);
        } catch (Throwable ignored) {
            // keep the default
        }
    }

    /** The one instance method taking (boolean, boolean) and returning nothing, if there is exactly one. */
    private static Method findFilter(Class<?> c) {
        List<Method> found = new ArrayList<>();
        for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
            for (Method m : k.getDeclaredMethods()) {
                Class<?>[] a = m.getParameterTypes();
                if (!Modifier.isStatic(m.getModifiers()) && m.getReturnType() == void.class && a.length == 2
                        && a[0] == boolean.class && a[1] == boolean.class && !m.isBridge() && !m.isSynthetic()) {
                    boolean overridden = false;
                    for (Method f : found) {
                        overridden |= f.getName().equals(m.getName());
                    }
                    if (!overridden) {
                        found.add(m);
                    }
                }
            }
        }
        if (found.size() != 1) {
            return NONE;
        }
        try {
            found.get(0).setAccessible(true);
        } catch (RuntimeException e) {
            return NONE;
        }
        return found.get(0);
    }
}
