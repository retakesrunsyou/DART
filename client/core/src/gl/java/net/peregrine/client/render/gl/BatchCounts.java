package net.peregrine.client.render.gl;

import java.util.IdentityHashMap;

/**
 * Count shared geometry within one render type. Most model batches are homogeneous,
 * so keep the first key inline and use the map only for mixed batches.
 */
public final class BatchCounts {
    public static final int MIN_COPIES = 4;
    private Object first;
    private int copies;
    private final IdentityHashMap<Object, Integer> others = new IdentityHashMap<>();

    public void add(Object key) {
        if (key == null) return;
        if (first == null) first = key;
        if (first == key) {
            copies++;
        } else {
            int n = others.getOrDefault(key, 0);
            if (n < MIN_COPIES) others.put(key, n + 1);
        }
    }

    public boolean repeated(Object key) {
        return key != null && (key == first ? copies : others.getOrDefault(key, 0)) >= MIN_COPIES;
    }

    public void clear() {
        first = null;
        copies = 0;
        if (!others.isEmpty()) others.clear();
    }
}
