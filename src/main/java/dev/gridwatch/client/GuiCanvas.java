package dev.gridwatch.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

public final class GuiCanvas extends Canvas {
    private final GuiGraphics g;

    public GuiCanvas(GuiGraphics g) {
        super(net.minecraft.client.Minecraft.getInstance().font);
        this.g = g;
    }

    public GuiGraphics graphics() {
        return g;
    }

    @Override
    public void quad(float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int argb, int layer) {
        float area = (x2 - x1) * (y3 - y1) - (x3 - x1) * (y2 - y1);
        Matrix4f m = g.pose().last().pose();
        VertexConsumer vc = g.bufferSource().getBuffer(RenderType.gui());
        float z = layer * 0.5f;
        if (area >= 0) {
            vc.addVertex(m, x1, y1, z).setColor(argb);
            vc.addVertex(m, x2, y2, z).setColor(argb);
            vc.addVertex(m, x3, y3, z).setColor(argb);
            vc.addVertex(m, x4, y4, z).setColor(argb);
        } else {
            vc.addVertex(m, x4, y4, z).setColor(argb);
            vc.addVertex(m, x3, y3, z).setColor(argb);
            vc.addVertex(m, x2, y2, z).setColor(argb);
            vc.addVertex(m, x1, y1, z).setColor(argb);
        }
    }

    @Override
    public void text(String s, float x, float y, int argb, float scale) {
        g.pose().pushPose();
        g.pose().translate(x, y, L_TEXT * 0.5f + 0.1f);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, s, 0, 0, argb, false);
        g.pose().popPose();
    }
}
