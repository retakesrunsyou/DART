package net.peregrine.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Arrays;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** The model tree is fixed until reload. Animation, visibility and skin overrides vary per draw. */
public final class ModelPoses {
    public static final int WORDS = 24;
    private final PoseStack stack = new PoseStack();
    private final Matrix4f translated = new Matrix4f();

    /** Slots are assigned in pre-order, so a hidden branch owns one contiguous range. */
    public static final class Node {
        final ModelPart part;
        final int index, first, end;
        final boolean draws, vanilla;
        final Node[] children;

        public Node(ModelPart part, int index, int firstSlot, int endSlot, boolean draws, Node[] children) {
            this.part = part;
            this.index = index;
            first = firstSlot * WORDS;
            end = endSlot * WORDS;
            this.draws = draws;
            vanilla = part.getClass() == ModelPart.class;
            this.children = children;
        }
    }

    public void write(PoseStack.Pose start, Node root, int[] out, int base, boolean[] skin) {
        stack.last().set(start);
        visit(root, out, base, skin);
    }

    private void visit(Node node, int[] out, int base, boolean[] skin) {
        ModelPart part = node.part;
        int offset = base + node.first;
        boolean draw = node.draws && !part.skipDraw && (skin == null || !skin[node.index]);
        if (!part.visible || (!draw && node.children.length == 0)) {
            Arrays.fill(out, offset, base + node.end, 0);
            return;
        }
        if (!draw && node.draws) Arrays.fill(out, offset, offset + WORDS, 0);

        // A translation leaves normals intact. Plain roots need no stack entry at all.
        if (node.vanilla && part.xRot == 0 && part.yRot == 0 && part.zRot == 0
                && part.xScale == 1 && part.yScale == 1 && part.zScale == 1) {
            if (part.x == 0 && part.y == 0 && part.z == 0) {
                if (draw) put(stack.last(), out, offset);
                for (Node child : node.children) visit(child, out, base, skin);
                return;
            }
            if (node.children.length == 0) {
                PoseStack.Pose parent = stack.last();
                parent.pose().translate(part.x / 16f, part.y / 16f, part.z / 16f, translated);
                put(translated, parent.normal(), out, offset);
                return;
            }
        }

        stack.pushPose();
        try {
            part.translateAndRotate(stack);
            if (draw) put(stack.last(), out, offset);
            for (Node child : node.children) visit(child, out, base, skin);
        } finally {
            stack.popPose();
        }
    }

    public static void put(PoseStack.Pose pose, int[] out, int offset) {
        put(pose.pose(), pose.normal(), out, offset);
    }

    private static void put(Matrix4f m, Matrix3f n, int[] out, int o) {
        row(out, o, m.m00(), m.m10(), m.m20(), m.m30());
        row(out, o + 4, m.m01(), m.m11(), m.m21(), m.m31());
        row(out, o + 8, m.m02(), m.m12(), m.m22(), m.m32());
        row(out, o + 12, n.m00(), n.m10(), n.m20(), 0f);
        row(out, o + 16, n.m01(), n.m11(), n.m21(), 0f);
        row(out, o + 20, n.m02(), n.m12(), n.m22(), 0f);
    }

    private static void row(int[] out, int o, float a, float b, float c, float d) {
        out[o] = Float.floatToRawIntBits(a);
        out[o + 1] = Float.floatToRawIntBits(b);
        out[o + 2] = Float.floatToRawIntBits(c);
        out[o + 3] = Float.floatToRawIntBits(d);
    }
}
