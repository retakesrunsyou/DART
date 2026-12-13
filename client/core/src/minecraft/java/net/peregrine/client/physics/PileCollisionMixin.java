package net.peregrine.client.physics;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.peregrine.client.core.modules.PileCollisions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Minecraft resolves Y first. If the bottom face is blocked by a support,
 * Y clips to zero regardless of other obstacles. Leave sliding, entity contact,
 * world borders and the rest of Entity.move to the installed collision engine.
 */
@Mixin(Entity.class)
abstract class PileCollisionMixin {
    @Shadow private Vec3 collide(Vec3 movement) { throw new AssertionError(); }

    @Unique private static final boolean DART_VERIFY = Boolean.getBoolean("dart.verifyCollisions");
    @Unique private boolean dart$checking;

    @Inject(method = "collide(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void dart$clipFloor(Vec3 motion, CallbackInfoReturnable<Vec3> result) {
        if (!PileCollisions.active || motion.y > -1e-6 || motion.y < -1 || dart$checking) return;
        // Re-running the solver for the horizontal component costs more on some
        // engines. Only answer a purely vertical query here.
        if (motion.x != 0.0 || motion.z != 0.0) return;
        Entity self = (Entity) (Object) this;
        Class<?> kind = self.getClass();
        if (kind != ItemEntity.class && kind != ExperienceOrb.class && kind != PrimedTnt.class) return;
        long start = DART_VERIFY ? System.nanoTime() : 0;
        AABB box = self.getBoundingBox();
        // Ignore entities well above a surface. Most supporting faces lie on a sixteenth.
        if (!self.onGround() && box.minY * 16 != Math.floor(box.minY * 16)) return;
        if (self.maxUpStep() != 0 || self.isPassenger() || self.isVehicle()) return;

        // A supporting slab may be in the block containing the feet. nextDown
        // also chooses the correct block at zero and at negative coordinates.
        BlockPos below = BlockPos.containing((box.minX + box.maxX) * 0.5, Math.nextDown(box.minY),
                (box.minZ + box.maxZ) * 0.5);
        LevelChunk chunk = self.level().getChunkSource().getChunkNow(below.getX() >> 4, below.getZ() >> 4);
        if (chunk == null) return;
        VoxelShape floor = chunk.getBlockState(below).getCollisionShape(self.level(), below, CollisionContext.of(self));
        boolean full = floor == Shapes.block();
        if (full) {
            if (box.minY != below.getY() + 1.0) return;
        } else {
            // Verify actual contact in local coordinates. A shape's bounding box alone
            // cannot distinguish standing on a stair from standing in its empty half.
            if (floor.isEmpty() || floor.collide(Direction.Axis.Y,
                    box.move(-below.getX(), -below.getY(), -below.getZ()), motion.y) != 0.0) return;
        }
        if (DART_VERIFY) {
            long middle = System.nanoTime();
            Vec3 expected = dart$original(motion);
            long end = System.nanoTime();
            if (expected.x != 0.0 || expected.y != 0.0 || expected.z != 0.0) {
                PileCollisions.fail();
                System.err.println("[DART Client] Collision mismatch " + expected + " vs " + Vec3.ZERO);
                result.setReturnValue(expected);
                return;
            }
            PileCollisions.verified(kind == ItemEntity.class ? 0 : kind == ExperienceOrb.class ? 1 : 2, middle - start, end - middle, !full);
        }
        result.setReturnValue(Vec3.ZERO);
    }

    @Unique private Vec3 dart$original(Vec3 motion) {
        dart$checking = true;
        try {
            return collide(motion);
        } finally {
            dart$checking = false;
        }
    }
}
