package dev.gridwatch.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

/** Canvas in block-entity space: x right, y down, layers stacked towards the viewer. */
public final class WorldCanvas extends Canvas {
    private final PoseStack pose;
    private final MultiBufferSource buffers;
    private final float layerStep;

    public WorldCanvas(Font font, PoseStack pose, MultiBufferSource buffers, float layerStep) {
        super(font);
        this.pose = pose;
        this.buffers = buffers;
        this.layerStep = layerStep;
    }

    @Override
    public void quad(float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int argb, int layer) {
        Matrix4f m = pose.last().pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.debugQuads());
        float z = -layer * layerStep;
        vc.addVertex(m, x1, y1, z).setColor(argb);
        vc.addVertex(m, x2, y2, z).setColor(argb);
        vc.addVertex(m, x3, y3, z).setColor(argb);
        vc.addVertex(m, x4, y4, z).setColor(argb);
    }

    @Override
    public void text(String s, float x, float y, int argb, float scale) {
        pose.pushPose();
        pose.translate(x, y, -L_TEXT * layerStep);
        pose.scale(scale, scale, scale);
        font.drawInBatch(s, 0, 0, argb, false, pose.last().pose(), buffers, Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }
}
