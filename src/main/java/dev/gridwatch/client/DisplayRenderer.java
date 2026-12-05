package dev.gridwatch.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.gridwatch.block.GridDisplayBlock;
import dev.gridwatch.block.entity.DisplayBlockEntity;
import dev.gridwatch.client.view.DisplayModes;
import dev.gridwatch.data.GridSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

/** Draws the live screen of a display multiblock from its top-left (master) block. */
public class DisplayRenderer implements BlockEntityRenderer<DisplayBlockEntity> {
    public static final float UNITS_PER_BLOCK = 128f, BEZEL = 1 / 16f;

    public DisplayRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    @Override
    public void render(DisplayBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!be.isMaster()) return;
        Direction facing = be.facing();
        Direction right = GridDisplayBlock.right(facing);
        float bezel = BEZEL;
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
            DisplayModes.draw(c, snap, be.settings(), w, h, be.width(), be.height(), time);
        }
        pose.popPose();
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
