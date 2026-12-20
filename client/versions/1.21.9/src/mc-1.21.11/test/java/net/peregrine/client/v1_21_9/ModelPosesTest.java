package net.peregrine.client.v1_21_9;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import net.peregrine.client.render.ModelPoses;
import net.peregrine.client.render.ModelPoses.Node;
import org.joml.Quaternionf;

/** Exercise the real Minecraft pose stack with reused, deliberately dirty instance data. */
public final class ModelPosesTest {
    private static final int BASE = 11;
    private static final int STRIDE = ModelPoses.WORDS;

    private static ModelPart part() {
        return new ModelPart(List.of(), Map.of());
    }

    public static void main(String[] args) {
        ModelPoses writer = new ModelPoses();
        ModelPart root = part(), joint = part(), tip = part(), sibling = part();
        Node tree = new Node(root, 0, 0, 3, false, new Node[] {
                new Node(joint, 1, 0, 2, true, new Node[] { new Node(tip, 2, 1, 2, true, new Node[0]) }),
                new Node(sibling, 3, 2, 3, true, new Node[0])
        });
        PoseStack stack = new PoseStack();
        stack.translate(7.2f, -11f, 0.5f);
        stack.mulPose(new Quaternionf().rotationYXZ(-0.15f, 0.71f, 0.38f));
        stack.scale(0.25f, -1.2f, 1.5f);
        tip.x = 4.5f;
        tip.y = -4;
        tip.z = 1;
        joint.y = 7;
        int[] actual = new int[BASE + 3 * STRIDE + 4];
        int[] expected = new int[actual.length];
        for (int mode = 0; mode < 128; mode++) {
            root.visible = (mode & 1) == 0;
            joint.visible = (mode & 2) == 0;
            joint.skipDraw = (mode & 4) != 0;
            joint.zRot = (mode & 8) == 0 ? 0 : 0.37f;
            tip.xScale = (mode & 16) == 0 ? 1 : 1.25f;
            sibling.skipDraw = (mode & 32) != 0;
            boolean[] skin = (mode & 64) == 0 ? null : new boolean[]{false, false, true, false};
            Arrays.fill(actual, -1);
            Arrays.fill(expected, -1);
            Arrays.fill(expected, BASE, BASE + 3 * STRIDE, 0);
            if (root.visible) {
                stack.pushPose();
                root.translateAndRotate(stack);
                if (joint.visible) {
                    stack.pushPose();
                    joint.translateAndRotate(stack);
                    if (!joint.skipDraw) ModelPoses.put(stack.last(), expected, BASE);
                    tip.translateAndRotate(stack);
                    if (skin == null) ModelPoses.put(stack.last(), expected, BASE + STRIDE);
                    stack.popPose();
                }
                sibling.translateAndRotate(stack);
                if (!sibling.skipDraw) ModelPoses.put(stack.last(), expected, BASE + 2 * STRIDE);
                stack.popPose();
            }
            writer.write(stack.last(), tree, actual, BASE, skin);
            assert Arrays.equals(actual, expected) : "mode " + mode + ", word " + Arrays.mismatch(actual, expected);
        }
        System.out.println("Model transforms, normals, hidden branches, skin overrides and adjacent records match");
    }
}
