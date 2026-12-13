package net.peregrine.client.v26_2;

/** What differs between the Minecraft versions this adapter covers (this copy: default). */
public final class Compat {

    private Compat() {
    }

    static int refreshRate(com.mojang.blaze3d.platform.Window window) {
        return window.getRefreshRate();
    }

    /** How far through its swing the player's arm is (0 to 1). */
    public static float attackAnim(net.minecraft.world.entity.player.Player player, float partial) {
        return player.getAttackAnim(partial);
    }

    /** Swings the main hand (anti-AFK). */
    public static void swing(net.minecraft.client.player.LocalPlayer player) {
        player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
    }

    /** Turns a pose around the up axis (26.3 takes a matrix instead of a rotation). */
    public static void rotateY(com.mojang.blaze3d.vertex.PoseStack pose, float degrees) {
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(degrees));
    }

    public static void rotateX(com.mojang.blaze3d.vertex.PoseStack pose, float degrees) {
        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(degrees));
    }

    public static void rotateZ(com.mojang.blaze3d.vertex.PoseStack pose, float degrees) {
        pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(degrees));
    }

    /** Modules that need more work on this version (26.3 draws hands, the sky and the frame differently). */
    public static boolean notYet(String moduleId) {
        if (!false) {
            return false;
        }
        switch (moduleId) {
            case "custom_sky": case "boost_world_scale": case "knives": case "viewmodel_fx": case "frame_gen": case "hd_look": case "clips":
                return true;
            default:
                return false;
        }
    }

    /** Whether GPU mobs work on this version. */
    public static final boolean GPU_MOBS = true;
}
