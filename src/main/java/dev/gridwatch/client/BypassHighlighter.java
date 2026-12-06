package dev.gridwatch.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.List;
import java.util.OptionalDouble;

/** Draws the route around a bypassed partition while the analyzer is held, visible through walls. */
public final class BypassHighlighter {
    private BypassHighlighter() {
    }

    private abstract static class Types extends RenderType {
        static final RenderType XRAY_LINES = create("gridwatch_xray_lines", DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat.Mode.LINES, 1536,
                false, false, CompositeState.builder()
                        .setShaderState(RENDERTYPE_LINES_SHADER)
                        .setLineState(new LineStateShard(OptionalDouble.of(2.0)))
                        .setLayeringState(VIEW_OFFSET_Z_LAYERING)
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setOutputState(ITEM_ENTITY_TARGET)
                        .setWriteMaskState(COLOR_WRITE)
                        .setCullState(NO_CULL)
                        .setDepthTestState(NO_DEPTH_TEST)
                        .createCompositeState(false));

        private Types(String name, VertexFormat format, VertexFormat.Mode mode, int size, boolean a, boolean b, Runnable s, Runnable c) {
            super(name, format, mode, size, a, b, s, c);
        }
    }

    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        List<BlockPos> path = ClientData.bypassPath;
        if (mc.level == null || path.isEmpty() || System.currentTimeMillis() > ClientData.bypassUntil || !AnalyzerHud.holding(mc)) return;
        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        float pulse = 0.65f + 0.35f * (float) Math.sin(System.currentTimeMillis() / 180.0);
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        draw(pose, buffers.getBuffer(Types.XRAY_LINES), path, 0.35f);
        buffers.endBatch(Types.XRAY_LINES);
        draw(pose, buffers.getBuffer(RenderType.lines()), path, pulse);
        buffers.endBatch(RenderType.lines());
        pose.popPose();
    }

    private static void draw(PoseStack pose, VertexConsumer vc, List<BlockPos> path, float alpha) {
        for (BlockPos p : path) LevelRenderer.renderLineBox(pose, vc, new AABB(p).inflate(0.03), 1f, 0.3f, 0.3f, alpha);
        PoseStack.Pose last = pose.last();
        for (int i = 1; i < path.size(); i++) {
            Vec3 a = Vec3.atCenterOf(path.get(i - 1)), b = Vec3.atCenterOf(path.get(i));
            Vec3 n = b.subtract(a).normalize();
            vc.addVertex(last, (float) a.x, (float) a.y, (float) a.z).setColor(1f, 0.85f, 0.2f, alpha).setNormal(last, (float) n.x, (float) n.y, (float) n.z);
            vc.addVertex(last, (float) b.x, (float) b.y, (float) b.z).setColor(1f, 0.85f, 0.2f, alpha).setNormal(last, (float) n.x, (float) n.y, (float) n.z);
        }
    }
}
