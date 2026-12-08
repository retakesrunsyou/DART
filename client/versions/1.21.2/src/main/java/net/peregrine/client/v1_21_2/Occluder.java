package net.peregrine.client.v1_21_2;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.peregrine.client.core.fx.Occlusion;

/** Entity culling's view of the blocks: solid, full, see-through-proof ones hide what's behind them. */
public final class Occluder {

    private static final ThreadLocal<BlockPos.MutableBlockPos> POS = ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);

    private Occluder() {
    }

    public static void install() {
        if (Occlusion.world != null) {
            return;
        }
        Occlusion.world = (x, y, z) -> {
            ClientLevel level = Minecraft.getInstance().level;
            if (level == null) {
                return false;
            }
            BlockPos.MutableBlockPos pos = POS.get();
            pos.set(x, y, z);
            BlockState s = level.getBlockState(pos);
            return s.canOcclude() && s.isCollisionShapeFullBlock(level, pos);
        };
    }
}
