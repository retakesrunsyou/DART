package net.peregrine.client.render;

import java.util.Arrays;
import java.util.function.Function;

/** Render-thread storage for small, immutable GUI values. A miss replaces one slot. */
public final class GuiCache<T> {
    private static final int SLOTS = 256;
    private final String[] keys = new String[SLOTS];
    private final Object[] values = new Object[SLOTS];
    private final Function<String, T> resolve;

    public GuiCache(Function<String, T> resolve) {
        this.resolve = resolve;
    }

    @SuppressWarnings("unchecked")
    public T get(String key) {
        // Long, potentially server-supplied strings can retain large styled character lists.
        if (key.length() > 128) return resolve.apply(key);
        int hash = key.hashCode();
        int slot = (hash ^ (hash >>> 16)) & (SLOTS - 1);
        if (key.equals(keys[slot])) return (T) values[slot];

        T value = resolve.apply(key);
        keys[slot] = key;
        values[slot] = value;
        return value;
    }

    void clear() {
        Arrays.fill(keys, null);
        Arrays.fill(values, null);
    }
}
