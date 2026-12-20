package net.peregrine.client.core.fx;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Exercise the real culling queue with a solid wall, without Minecraft or a graphics context. */
public final class OcclusionTest {
    private static boolean hidden(double x) {
        Occlusion.camera(0.5, 1.5, 0.5);
        return Occlusion.hiddenEntity(7, x, 1, 0, x + 1, 2, 1);
    }

    private static void awaitHidden() throws InterruptedException {
        long start = System.nanoTime();
        while (!hidden(9)) {
            assert System.nanoTime() - start < 3_000_000_000L : "wall never occluded entity";
            Thread.sleep(5);
        }
    }

    public static void main(String[] args) throws Exception {
        Occlusion.on = true;
        Occlusion.world = (x, y, z) -> x == 5;
        assert !hidden(1) && !hidden(120);
        assert !hidden(9);
        awaitHidden();
        assert !Occlusion.hiddenEntity(7, 9, 1, 0, 10, 4, 1) : "reused result after hitbox changed";
        assert !hidden(-9) : "reused result after entity moved";
        Occlusion.reset();
        assert !Occlusion.cameraFresh();
        assert !hidden(9);
        awaitHidden();
        Occlusion.camera(6.5, 1.5, 0.5);
        assert !Occlusion.hiddenEntity(7, 9, 1, 0, 10, 2, 1);

        Occlusion.reset();
        // A high corner peeks over a low wall. After the gap closes, the
        // worker must retest that corner and all other rays before hiding.
        CountDownLatch opening = new CountDownLatch(1);
        Occlusion.world = (x, y, z) -> {
            if (x == 5 && y >= 2) opening.countDown();
            return x == 5 && y < 2;
        };
        Occlusion.camera(0.5, 1.5, 0.5);
        assert !Occlusion.hiddenEntity(9, 9, 1, 0, 10, 3.5, 1);
        assert opening.await(3, TimeUnit.SECONDS);
        Occlusion.world = (x, y, z) -> x == 5;
        long start = System.nanoTime();
        while (true) {
            Occlusion.camera(0.5, 1.5, 0.5);
            if (Occlusion.hiddenEntity(9, 9, 1, 0, 10, 3.5, 1)) break;
            assert System.nanoTime() - start < 3_000_000_000L : "reused a stale open corner";
            Thread.sleep(5);
        }
        Occlusion.reset();

        var started = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var reads = new AtomicInteger();
        Occlusion.world = (x, y, z) -> {
            reads.incrementAndGet();
            started.countDown();
            try {
                resume.await(3, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return false;
        };
        assert !hidden(9);
        assert started.await(3, TimeUnit.SECONDS);
        for (int i = 0; i < 10000; i++) assert !hidden(9);
        Occlusion.reset();
        resume.countDown();
        Occlusion.world = (x, y, z) -> false;
        assert !hidden(9);
        assert reads.get() <= 9;
        assert !hidden(9);
        Occlusion.on = false;
        Occlusion.reset();
        System.out.println("Passed culling proximity, visibility, teleport and busy-worker checks");
    }
}
