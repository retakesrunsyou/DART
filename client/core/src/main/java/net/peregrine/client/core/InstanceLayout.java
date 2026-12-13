package net.peregrine.client.core;

/** Reusable layout for equal-sized instance records in aligned uniform-buffer ranges. */
public final class InstanceLayout {
    private int start, pitch, capacity, count;

    /** Returns the end of the populated bytes. The last binding still needs a full block of backing storage. */
    public int place(int cursor, int alignment, int blockBytes, int stride, int copies) {
        if (copies <= 0 || alignment <= 0 || stride <= 0 || stride > blockBytes || cursor < 0) {
            throw new IllegalArgumentException("Invalid instance layout");
        }
        start = align(cursor, alignment);
        capacity = blockBytes / stride;
        pitch = align(capacity * stride, alignment);
        count = copies;
        int last = (copies - 1) / capacity;
        return Math.addExact(offset(last), size(last) * stride);
    }

    /** Also used for Vulkan firstInstance, whose alignment is the current model stride. */
    public static int align(int value, int alignment) {
        if (value < 0 || alignment <= 0) throw new IllegalArgumentException("Invalid alignment");
        int remainder = value % alignment;
        return remainder == 0 ? value : Math.addExact(value, alignment - remainder);
    }

    public int blocks() { return 1 + (count - 1) / capacity; }
    public int offset(int block) { return Math.addExact(start, Math.multiplyExact(pitch, block)); }
    public int first(int block) { return capacity * block; }
    public int size(int block) { return Math.min(capacity, count - first(block)); }
}
