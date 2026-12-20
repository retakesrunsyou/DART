package net.peregrine.client.core;

import java.util.Random;

/** Run with java -ea. Compare the compact layout with a record-by-record packing reference. */
public final class InstanceLayoutTest {
    public static void main(String[] args) {
        Random random = new Random(0xdab7);
        InstanceLayout layout = new InstanceLayout();
        for (int blockBytes : new int[]{16384, 32768, 65536}) {
            checkBlocks(layout, random, blockBytes);
        }
        // Interleave different part counts in one Vulkan table. firstInstance
        // and the per-vertex stride must address the same rows as the CPU.
        int words = 0;
        for (int i = 0; i < 10000; i++) {
            int stride = 8 + 24 * (1 + random.nextInt(128));
            int start = InstanceLayout.align(words, stride);
            assert start >= words && start - words < stride;
            int firstInstance = start / stride;
            int copies = 1 + random.nextInt(40);
            for (int index = 0; index < copies; index++) {
                assert (firstInstance + index) * (stride / 4) == (start + index * stride) / 4;
            }
            words = Math.addExact(start, copies * stride);
        }
        try {
            InstanceLayout.align(Integer.MAX_VALUE, 32);
            throw new AssertionError("An overflowing table must be rejected");
        } catch (ArithmeticException expected) {
            System.out.println("Passed 10000 mixed Vulkan batches and overflow rejection");
        }
        try {
            layout.place(0, 256, 16384, 16385, 1);
            throw new AssertionError("An oversized shape must fall back");
        } catch (IllegalArgumentException expected) {
            System.out.println("Passed 16, 32 and 64 KiB block layouts and oversized shape rejection");
        }
    }

    private static void checkBlocks(InstanceLayout layout, Random random, int blockBytes) {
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
    }
}
