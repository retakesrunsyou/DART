package net.peregrine.client.v1_21_1;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.peregrine.client.core.Draw;
import net.peregrine.client.render.GuiCache;
import net.peregrine.client.render.GuiText;

public final class GuiDraw implements Draw {
    private static final GuiText TEXT = new GuiText(s -> WorldTextDraw.seq(s, 1));
    private static final GuiCache<ResourceLocation> TEXTURES = new GuiCache<>(ResourceLocation::parse);

    private final GuiGraphics g;
    private final Font font = Minecraft.getInstance().font;

    public GuiDraw(GuiGraphics g) {
        this.g = g;
    }

    @Override
    public void rect(int x, int y, int w, int h, int argb) {
        g.fill(x, y, x + w, y + h, argb);
    }

    @Override
    public void text(String s, int x, int y, int argb, boolean shadow) {
        g.drawString(font, s, x, y, argb, shadow);
    }

    @Override
    public void label(String text, int x, int y, int color) {
        g.drawString(font, TEXT.label(text), x, y - 1, color, false);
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

    @Override
    public void item(Object stack, int x, int y) {
        g.renderItem((ItemStack) stack, x, y);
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
        g.pose().pushPose();
        g.pose().translate((float) x, (float) y, 0f);
        g.pose().scale(s, s, 1f);
    }

    @Override
    public void popScale() {
        g.pose().popPose();
    }

    @Override
    public void texture(String id, int x, int y, int w, int h, float u0, float v0, float u1, float v1, int argb) {
        if (w <= 0 || h <= 0 || id == null) {
            return;
        }
        final int N = 4096;  // UVs as fractions of this size
        ResourceLocation loc = TEXTURES.get(id);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(((argb >> 16) & 0xFF) / 255f, ((argb >> 8) & 0xFF) / 255f,
                (argb & 0xFF) / 255f, ((argb >>> 24) & 0xFF) / 255f);
        g.blit(loc, x, y, w, h, u0 * N, v0 * N, Math.round((u1 - u0) * N), Math.round((v1 - v0) * N), N, N);
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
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
        g.pose().pushPose();
        g.pose().last().pose().mul(new org.joml.Matrix4f(ax / S, ay / S, 0f, 0f, bx / S, by / S, 0f, 0f, 0f, 0f, 1f, 0f, x, y, 0f, 1f));
        texture(id, 0, 0, S, S, u0, v0, u1, v1, argb);
        g.pose().popPose();
    }

    @Override
    public boolean hasTextures() {
        return true;
    }
}
