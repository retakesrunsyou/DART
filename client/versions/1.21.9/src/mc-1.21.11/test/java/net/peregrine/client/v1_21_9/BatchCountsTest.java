package net.peregrine.client.v1_21_9;

import net.peregrine.client.render.gl.BatchCounts;

public final class BatchCountsTest {
    public static void main(String[] args) {
        BatchCounts counts = new BatchCounts();
        String a = new String("equal"), b = new String("equal");
        for (int i = 0; i < 3; i++) {
            counts.add(a);
            counts.add(b);
        }
        assert !counts.repeated(a) && !counts.repeated(b);
        counts.add(b);
        assert !counts.repeated(a) && counts.repeated(b);
        counts.add(a);
        assert counts.repeated(a);
        counts.clear();
        counts.add(null);
        assert !counts.repeated(a) && !counts.repeated(b) && !counts.repeated(null);
        for (int i = 0; i < 400; i++) counts.add(a);
        assert counts.repeated(a);
        counts.clear();
        assert !counts.repeated(a);
        System.out.println("Passed distinct geometry, threshold and batch reset checks");
    }
}
