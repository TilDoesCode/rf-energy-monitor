package dev.gridwatch.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.gridwatch.block.GridDisplayBlock;
import dev.gridwatch.block.entity.DisplayBlockEntity;
import dev.gridwatch.data.DisplayView;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

/** Draws the live screen of a display multiblock from its top-left (master) block. */
public class DisplayRenderer implements BlockEntityRenderer<DisplayBlockEntity> {
    private static final float UNITS_PER_BLOCK = 128f;

    public DisplayRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    @Override
    public void render(DisplayBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!be.isMaster()) return;
        Direction facing = be.facing();
        Direction right = GridDisplayBlock.right(facing);
        float bezel = 1 / 16f;
        float depth = 0.5f - 13 / 16f - 0.004f;
        float ox = 0.5f + right.getStepX() * (-0.5f + bezel) + facing.getStepX() * -depth;
        float oz = 0.5f + right.getStepZ() * (-0.5f + bezel) + facing.getStepZ() * -depth;
        float oy = 1 - bezel;
        float s = 1 / UNITS_PER_BLOCK;
        pose.pushPose();
        pose.translate(ox, oy, oz);
        Matrix4f basis = new Matrix4f(
                right.getStepX() * s, 0, right.getStepZ() * s, 0,
                0, -s, 0, 0,
                -facing.getStepX() * s, 0, -facing.getStepZ() * s, 0,
                0, 0, 0, 1);
        pose.mulPose(basis);
        float w = (be.width() - 2 * bezel) * UNITS_PER_BLOCK, h = (be.height() - 2 * bezel) * UNITS_PER_BLOCK;
        WorldCanvas c = new WorldCanvas(Minecraft.getInstance().font, pose, buffers, 0.12f);
        GridSnapshot snap = be.snapshot();
        float ts = Math.max(0.35f, Math.min(w / 220f, h / 140f));
        float time = (Minecraft.getInstance().level.getGameTime() + partialTick) / 20f;
        if (snap == null || snap.root() == null) {
            c.rect(0, 0, w, h, 0xFF06090D, Canvas.L_BG);
            c.textCentered(GridViews.t(be.link() == null ? "gridwatch.display.unlinked" : "gridwatch.display.no_signal"), w / 2, h / 2 - 5 * ts, Theme.MUTED, ts);
            if (be.link() == null) c.textCentered(GridViews.t("gridwatch.display.howto"), w / 2, h / 2 + 7 * ts, Theme.alpha(Theme.MUTED, 0xA0), ts * 0.6f);
        } else {
            drawView(c, snap, be.view(), w, h, ts, time);
        }
        pose.popPose();
    }

    public static void drawView(Canvas c, GridSnapshot snap, DisplayView view, float w, float h, float ts, float time) {
        SegmentStat focus = snap.focus();
        String title = switch (view) {
            case SUBNET, POWER_GRAPH, STORAGE_GRAPH -> GridViews.name(focus);
            default -> snap.gridName.isEmpty() ? GridViews.t("gridwatch.segment.root") : snap.gridName;
        };
        GridViews.displayFrame(c, w, h, ts, title + " · " + GridViews.t(view.key()), snap);
        float x = 6 * ts, y = 20 * ts, cw = w - 12 * ts, ch = h - 26 * ts;
        switch (view) {
            case OVERVIEW -> GridViews.overview(c, snap, snap.root(), x, y, cw, ch, ts);
            case POWER_GRAPH -> GridViews.powerGraph(c, snap, x, y, cw, ch, ts);
            case STORAGE_GRAPH -> GridViews.storageGraph(c, snap, x, y, cw, ch, ts);
            case MAP -> GridViews.map(c, snap, x, y, cw, ch, ts, Long.MIN_VALUE, Long.MIN_VALUE, time);
            case RANKING -> GridViews.ranking(c, snap, x, y, cw, ch, ts, false, Long.MIN_VALUE);
            case SUBNET -> {
                GridViews.subnetHeader(c, focus, x, y, cw, ts);
                GridViews.overview(c, snap, focus, x, y + 26 * ts, cw, ch - 26 * ts, ts);
            }
        }
    }

    @Override
    public AABB getRenderBoundingBox(DisplayBlockEntity be) {
        return be.renderBox();
    }

    @Override
    public int getViewDistance() {
        return 96;
    }

    @Override
    public boolean shouldRenderOffScreen(DisplayBlockEntity be) {
        return true;
    }
}
