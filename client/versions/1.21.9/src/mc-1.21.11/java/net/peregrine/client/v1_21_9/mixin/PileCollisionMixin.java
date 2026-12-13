package net.peregrine.client.v1_21_9.mixin;

import net.minecraft.core.BlockPos;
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
 * Minecraft resolves Y first. If the bottom face already touches a full cube,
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
        // The floor shape makes both collision engines zero components below their epsilon.
        if (Math.abs(motion.x) >= 1e-7 || Math.abs(motion.z) >= 1e-7) return;
        Entity self = (Entity) (Object) this;
        Class<?> kind = self.getClass();
        if (kind != ItemEntity.class && kind != ExperienceOrb.class && kind != PrimedTnt.class) return;
        long start = DART_VERIFY ? System.nanoTime() : 0;
        AABB box = self.getBoundingBox();
        if (box.minY != Math.floor(box.minY) || self.maxUpStep() != 0 || self.isPassenger() || self.isVehicle()) return;

        BlockPos below = BlockPos.containing((box.minX + box.maxX) * 0.5, box.minY - 1, (box.minZ + box.maxZ) * 0.5);
        LevelChunk chunk = self.level().getChunkSource().getChunkNow(below.getX() >> 4, below.getZ() >> 4);
        if (chunk == null || chunk.getBlockState(below).getCollisionShape(self.level(), below,
                CollisionContext.of(self)) != Shapes.block()) return;

        if (DART_VERIFY) {
            long middle = System.nanoTime();
            dart$checking = true;
            try {
                Vec3 expected = collide(motion);
                long end = System.nanoTime();
                if (expected.x != 0 || expected.y != 0 || expected.z != 0) {
                    PileCollisions.fail();
                    System.err.println("[DART Client] Collision mismatch " + expected + " vs zero");
                    result.setReturnValue(expected);
                    return;
                }
                PileCollisions.verified(kind == ItemEntity.class ? 0 : kind == ExperienceOrb.class ? 1 : 2, middle - start, end - middle);
            } finally {
                dart$checking = false;
            }
        }
        result.setReturnValue(Vec3.ZERO);
    }
}
