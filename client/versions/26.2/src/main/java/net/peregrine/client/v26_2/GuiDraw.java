package net.peregrine.client.v26_2;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.peregrine.client.core.Draw;
import net.peregrine.client.render.GuiCache;
import net.peregrine.client.render.GuiText;

public final class GuiDraw implements Draw {
    private static final GuiText TEXT = new GuiText(s -> WorldTextDraw.seq(s, 1));
    private static final GuiCache<Identifier> TEXTURES = new GuiCache<>(Identifier::parse);

    private final GuiGraphicsExtractor g;
    private final Font font = Minecraft.getInstance().font;

    public GuiDraw(GuiGraphicsExtractor g) {
        this.g = g;
    }

    @Override
    public void rect(int x, int y, int w, int h, int argb) {
        g.fill(x, y, x + w, y + h, argb);
    }

    @Override
    public void text(String s, int x, int y, int argb, boolean shadow) {
        if (s != null) g.text(font, TEXT.plain(s), x, y, argb, shadow);
    }

    @Override
    public void label(String text, int x, int y, int color) {
        g.text(font, TEXT.label(text), x, y - 1, color, false);
    }

    @Override
    public int labelWidth(String text) {
        return font.width(TEXT.label(text));
    }

    @Override
    public int width(String s) {
        return font.width(s);
    }

    @Override
    public int lineHeight() {
        return font.lineHeight;
    }

    private static java.lang.reflect.Method itemMethod;
    private static boolean itemLookedUp;

    @Override
    public void item(Object stack, int x, int y) {
        if (!itemLookedUp) {
            itemLookedUp = true;
            for (String name : new String[] {"item", "renderItem", "fakeItem"}) {
                try {
                    itemMethod = GuiGraphicsExtractor.class.getMethod(name, ItemStack.class, int.class, int.class);
                    break;
                } catch (NoSuchMethodException ignored) {
                    // try the next name
                }
            }
        }
        if (itemMethod != null) {
            try {
                itemMethod.invoke(g, stack, x, y);
            } catch (ReflectiveOperationException ignored) {
                // skip the icon
            }
        }
    }

    @Override
    public void clip(int x, int y, int w, int h) {
        g.enableScissor(x, y, x + w, y + h);
    }

    @Override
    public void unclip() {
        g.disableScissor();
    }

    @Override
    public void textScaled(String s, int x, int y, int argb, float scale, boolean shadow) {
        pushScale(x, y, scale);
        try {
            text(s, 0, 0, argb, shadow);
        } finally {
            popScale();
        }
    }

    @Override
    public void pushScale(int x, int y, float s) {
        g.pose().pushMatrix();
        g.pose().translate((float) x, (float) y);
        g.pose().scale(s, s);
    }

    @Override
    public void popScale() {
        g.pose().popMatrix();
    }

    @Override
    public void texture(String id, int x, int y, int w, int h, float u0, float v0, float u1, float v1, int argb) {
        if (w <= 0 || h <= 0 || id == null) {
            return;
        }
        final int N = 4096;  // UVs as fractions of this size
        g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, TEXTURES.get(id), x, y, u0 * N, v0 * N, w, h,
                Math.round((u1 - u0) * N), Math.round((v1 - v0) * N), N, N, argb);
    }

    @Override
    public boolean supportsQuads() {
        return true;
    }

    @Override
    public void textureQuad(String id, float x, float y, float ax, float ay, float bx, float by,
                            float u0, float v0, float u1, float v1, int argb) {
        if (id == null) {
            return;
        }
        final int S = 64;  // a S x S square, stretched onto the shape by the pose
        g.pose().pushMatrix();
        g.pose().mul(new org.joml.Matrix3x2f(ax / S, ay / S, bx / S, by / S, x, y));
        texture(id, 0, 0, S, S, u0, v0, u1, v1, argb);
        g.pose().popMatrix();
    }

    @Override
    public boolean hasTextures() {
        return true;
    }
}
