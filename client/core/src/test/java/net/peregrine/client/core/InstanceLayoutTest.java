package net.peregrine.client.core;

import java.util.Random;

/** Run with java -ea. Compare the compact layout with a record-by-record packing reference. */
public final class InstanceLayoutTest {
    public static void main(String[] args) {
        Random random = new Random(0xdab7);
        InstanceLayout layout = new InstanceLayout();
        int blockBytes = 16384;
        int[] alignments = {16, 64, 128, 256, 512, 1024};
        for (int alignment : alignments) {
            for (int slots = 1; slots <= 170; slots++) {
                int stride = 32 + 96 * slots;
                int perBlock = blockBytes / stride;
                int cursor = 0;
                for (int copies : new int[]{1, perBlock, perBlock + 1, 2 * perBlock, 1 + random.nextInt(2000)}) {
                    int end = layout.place(cursor, alignment, blockBytes, stride, copies);
                    int next = 0;
                    for (int block = 0; block < layout.blocks(); block++) {
                        cursor = ((cursor + alignment - 1) / alignment) * alignment;
                        int size = Math.min(perBlock, copies - next);
                        assert layout.first(block) == next;
                        assert layout.size(block) == size;
                        assert layout.offset(block) == cursor;
                        assert size * stride <= blockBytes;
                        next += size;
                        cursor += size * stride;
                    }
                    assert next == copies && end == cursor;
                }
            }
        }
        try {
            layout.place(0, 256, 16384, 16385, 1);
            throw new AssertionError("An oversized shape must fall back");
        } catch (IllegalArgumentException expected) {
            System.out.println("Passed 5100 packing cases and oversized shape rejection");
        }
    }
}
