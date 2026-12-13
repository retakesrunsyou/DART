package net.peregrine.client.v26_2;

/** What differs between the Minecraft versions this adapter covers (this copy: 26.3). */
public final class Compat {

    private Compat() {
    }

    static int refreshRate(com.mojang.blaze3d.platform.Window window) {
        var mode = window.getActiveVideoMode();
        return mode == null ? -1 : Math.round(mode.getRefreshRate());
    }

    /** How far through its swing the player's arm is (0 to 1). */
    public static float attackAnim(net.minecraft.world.entity.player.Player player, float partial) {
        return 0.0F;  // 26.3: OldAnimationsMixin takes the swing from submitArmWithItem instead
    }

    /** Swings the main hand (anti-AFK). */
    public static void swing(net.minecraft.client.player.LocalPlayer player) {
        player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
    }

    /** Turns a pose around the up axis (26.3 takes a matrix instead of a rotation). */
    public static void rotateY(com.mojang.blaze3d.vertex.PoseStack pose, float degrees) {
        pose.mulPose(new org.joml.Matrix4f().rotationY((float) Math.toRadians(degrees)));
    }

    public static void rotateX(com.mojang.blaze3d.vertex.PoseStack pose, float degrees) {
        pose.mulPose(new org.joml.Matrix4f().rotationX((float) Math.toRadians(degrees)));
    }

    public static void rotateZ(com.mojang.blaze3d.vertex.PoseStack pose, float degrees) {
        pose.mulPose(new org.joml.Matrix4f().rotationZ((float) Math.toRadians(degrees)));
    }

    /** Modules that need more work on this version (26.3 draws hands, the sky and the frame differently). */
    public static boolean notYet(String moduleId) {
        if (!true) {
            return false;
        }
        switch (moduleId) {
            case "frame_gen":
                return true;
            default:
                return false;
        }
    }

    /** Whether GPU mobs work on this version. */
    public static final boolean GPU_MOBS = true;
}
