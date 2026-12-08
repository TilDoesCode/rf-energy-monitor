package dev.gridwatch.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.gridwatch.grid.XrayScanner;
import dev.gridwatch.net.Payloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;

/** Analyzer X-ray: while sneaking with the analyzer, outlines every FE block around the player, coloured by network. */
public final class XrayView {
    private record Item(BlockPos pos, byte kind, byte flags, int net, VoxelShape shape, float[] edges, List<AABB> boxes) {
    }

    private static final int MAX_DRAWN = 2000;
    private static List<Item> items = List.of();
    private static List<XrayScanner.Net> nets = List.of();
    private static int radius = 24;
    private static BlockPos lastCenter;
    private static int sinceRequest = 1000;
    private static boolean active;
    @Nullable
    private static Item target;

    private XrayView() {
    }

    private abstract static class Types extends RenderType {
        static final RenderType THIN_X = lines("gridwatch_xray_thin_x", 1.6, false);
        static final RenderType THICK_X = lines("gridwatch_xray_thick_x", 2.8, false);
        static final RenderType THIN_D = lines("gridwatch_xray_thin_d", 1.6, true);
        static final RenderType THICK_D = lines("gridwatch_xray_thick_d", 2.8, true);
        static final RenderType TARGET = lines("gridwatch_xray_target", 4.0, false);
        static final RenderType FILL = create("gridwatch_xray_fill", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 4096, false, true,
                CompositeState.builder()
                        .setShaderState(POSITION_COLOR_SHADER)
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setDepthTestState(NO_DEPTH_TEST)
                        .setWriteMaskState(COLOR_WRITE)
                        .createCompositeState(false));

        private static RenderType lines(String name, double width, boolean depth) {
            return create(name, DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat.Mode.LINES, 4096, false, true,
                    CompositeState.builder()
                            .setShaderState(RENDERTYPE_LINES_SHADER)
                            .setLineState(new LineStateShard(OptionalDouble.of(width)))
                            .setLayeringState(VIEW_OFFSET_Z_LAYERING)
                            .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                            .setOutputState(ITEM_ENTITY_TARGET)
                            .setWriteMaskState(COLOR_WRITE)
                            .setCullState(NO_CULL)
                            .setDepthTestState(depth ? LEQUAL_DEPTH_TEST : NO_DEPTH_TEST)
                            .createCompositeState(false));
        }

        private Types(String name, VertexFormat format, VertexFormat.Mode mode, int size, boolean a, boolean b, Runnable s, Runnable c) {
            super(name, format, mode, size, a, b, s, c);
        }
    }

    public static boolean isActive() {
        return active;
    }

    /** Block the analyzer aims at in X-ray mode (through walls), or null. */
    @Nullable
    public static BlockPos target() {
        return active && target != null ? target.pos : null;
    }

    /** Through-wall target that has a block screen (not one of GridWatch's own blocks). */
    @Nullable
    public static BlockPos screenTarget() {
        if (!active || target == null || target.kind == XrayScanner.GRIDWATCH || target.kind == XrayScanner.PARTITION) return null;
        return target.pos;
    }

    public static boolean isMarked(BlockPos pos) {
        for (Item it : items) if (it.pos.equals(pos)) return it.kind != XrayScanner.GRIDWATCH && it.kind != XrayScanner.PARTITION;
        return false;
    }

    public static void clientTick() {
        Minecraft mc = Minecraft.getInstance();
        boolean want = mc.level != null && mc.player != null && mc.screen == null && AnalyzerHud.holding(mc) && mc.options.keyShift.isDown();
        if (!want) {
            if (active) {
                active = false;
                items = List.of();
                nets = List.of();
                target = null;
                lastCenter = null;
            }
            return;
        }
        active = true;
        sinceRequest++;
        BlockPos here = mc.player.blockPosition();
        if (sinceRequest >= 20 || lastCenter == null || here.distManhattan(lastCenter) >= 3) {
            sinceRequest = 0;
            lastCenter = here;
            PacketDistributor.sendToServer(new Payloads.XrayRequest(true));
        }
        target = pick(mc);
    }

    public static void onResult(Payloads.XrayResult p) {
        if (!active) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        List<Item> out = new ArrayList<>();
        for (XrayScanner.Entry e : p.entries()) {
            if (out.size() >= MAX_DRAWN) break;
            BlockState state = mc.level.getBlockState(e.pos());
            VoxelShape shape;
            try {
                shape = state.getShape(mc.level, e.pos(), CollisionContext.empty());
            } catch (RuntimeException ex) {
                shape = Shapes.empty();
            }
            if (shape.isEmpty()) shape = Shapes.box(0.2, 0.2, 0.2, 0.8, 0.8, 0.8);
            List<Float> edges = new ArrayList<>();
            shape.forAllEdges((x1, y1, z1, x2, y2, z2) -> {
                edges.add((float) x1);
                edges.add((float) y1);
                edges.add((float) z1);
                edges.add((float) x2);
                edges.add((float) y2);
                edges.add((float) z2);
            });
            float[] arr = new float[edges.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = edges.get(i);
            out.add(new Item(e.pos(), e.kind(), e.flags(), e.net(), shape, arr, shape.toAabbs()));
        }
        items = out;
        nets = p.nets();
        radius = p.radius();
        target = pick(mc);
    }

    @Nullable
    private static Item pick(Minecraft mc) {
        if (mc.player == null || items.isEmpty()) return null;
        Vec3 from = mc.player.getEyePosition();
        Vec3 to = from.add(mc.player.getLookAngle().scale(radius + 4));
        Item best = null;
        double bestD = Double.MAX_VALUE;
        for (Item it : items) {
            BlockHitResult hit = it.shape.clip(from, to, it.pos);
            if (hit == null) continue;
            double d = hit.getLocation().distanceToSqr(from);
            if (d < bestD) {
                bestD = d;
                best = it;
            }
        }
        return best;
    }

    // ---------------------------------------------------------------- colours

    static int netColor(int net) {
        return net >= 0 && net < nets.size() ? nets.get(net).color() : XrayScanner.UNTRACKED_COLOR;
    }

    static int roleColor(byte kind) {
        return switch (kind) {
            case XrayScanner.PRODUCER -> Theme.PRODUCTION;
            case XrayScanner.CONSUMER -> Theme.CONSUMPTION;
            case XrayScanner.STORAGE -> Theme.STORAGE;
            case XrayScanner.GRIDWATCH -> Theme.ACCENT;
            default -> 0xFFB0B8C4;
        };
    }

    private static int lineColor(Item it) {
        if ((it.flags & XrayScanner.FLAG_BYPASSED) != 0) return 0xFFFF4B4B;
        int c = netColor(it.net);
        return (it.flags & XrayScanner.FLAG_OFF) != 0 ? Theme.mix(c, 0xFF5A606A, 0.65f) : c;
    }

    // ---------------------------------------------------------------- world rendering

    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || !active || items.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        VertexConsumer fill = buffers.getBuffer(Types.FILL);
        for (Item it : items) {
            if (it.kind == XrayScanner.CABLE) continue;
            float f = fade(it, cam);
            int col = it.kind == XrayScanner.PARTITION ? lineColor(it) : roleColor(it.kind);
            for (AABB b : it.boxes) box(pose, fill, b.move(it.pos).inflate(0.004), col, 0.16f * f);
        }
        buffers.endBatch(Types.FILL);
        pass(pose, buffers, cam, Types.THIN_X, Types.THICK_X, 0.5f);
        pass(pose, buffers, cam, Types.THIN_D, Types.THICK_D, 1f);
        if (target != null) {
            float pulse = 0.65f + 0.35f * (float) Math.sin(System.currentTimeMillis() / 160.0);
            VertexConsumer vc = buffers.getBuffer(Types.TARGET);
            edges(pose, vc, target, 0xFFFFFFFF, pulse, 0.02f);
            buffers.endBatch(Types.TARGET);
        }
        pose.popPose();
    }

    private static void pass(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 cam, RenderType thin, RenderType thick, float alpha) {
        VertexConsumer vc = buffers.getBuffer(thin);
        for (Item it : items) if (it.kind == XrayScanner.CABLE) edges(pose, vc, it, lineColor(it), alpha * fade(it, cam), 0.006f);
        buffers.endBatch(thin);
        vc = buffers.getBuffer(thick);
        for (Item it : items) if (it.kind != XrayScanner.CABLE) edges(pose, vc, it, lineColor(it), alpha * fade(it, cam), 0.006f);
        buffers.endBatch(thick);
    }

    private static float fade(Item it, Vec3 cam) {
        double d = Math.sqrt(it.pos.getCenter().distanceToSqr(cam));
        return (float) Math.max(0.25, 1 - 0.65 * d / Math.max(1, radius));
    }

    private static void edges(PoseStack pose, VertexConsumer vc, Item it, int argb, float alpha, float grow) {
        PoseStack.Pose last = pose.last();
        float r = (argb >> 16 & 255) / 255f, g = (argb >> 8 & 255) / 255f, b = (argb & 255) / 255f;
        float ox = it.pos.getX(), oy = it.pos.getY(), oz = it.pos.getZ();
        float[] e = it.edges;
        for (int i = 0; i + 5 < e.length; i += 6) {
            float x1 = ox + grow(e[i], grow), y1 = oy + grow(e[i + 1], grow), z1 = oz + grow(e[i + 2], grow);
            float x2 = ox + grow(e[i + 3], grow), y2 = oy + grow(e[i + 4], grow), z2 = oz + grow(e[i + 5], grow);
            float nx = x2 - x1, ny = y2 - y1, nz = z2 - z1;
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1e-5f) continue;
            nx /= len;
            ny /= len;
            nz /= len;
            vc.addVertex(last, x1, y1, z1).setColor(r, g, b, alpha).setNormal(last, nx, ny, nz);
            vc.addVertex(last, x2, y2, z2).setColor(r, g, b, alpha).setNormal(last, nx, ny, nz);
        }
    }

    /** Pushes an edge coordinate slightly outwards so outlines sit on top of the block faces. */
    private static float grow(float v, float g) {
        return v <= 0.5f ? v - g : v + g;
    }

    private static void box(PoseStack pose, VertexConsumer vc, AABB a, int argb, float alpha) {
        Matrix4f m = pose.last().pose();
        float r = (argb >> 16 & 255) / 255f, g = (argb >> 8 & 255) / 255f, b = (argb & 255) / 255f;
        float x0 = (float) a.minX, y0 = (float) a.minY, z0 = (float) a.minZ, x1 = (float) a.maxX, y1 = (float) a.maxY, z1 = (float) a.maxZ;
        float[][] faces = {
                {x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1}, {x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0},
                {x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0}, {x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1},
                {x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0}, {x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1}};
        for (float[] f : faces) for (int i = 0; i < 12; i += 3) vc.addVertex(m, f[i], f[i + 1], f[i + 2]).setColor(r, g, b, alpha);
    }

    // ---------------------------------------------------------------- legend

    /** Small legend at the left edge: networks in view and the meaning of line/fill. */
    public static void renderLegend(GuiGraphics g) {
        if (!active) return;
        Minecraft mc = Minecraft.getInstance();
        GuiCanvas c = new GuiCanvas(g);
        List<String[]> rows = new ArrayList<>();
        int[] counts = new int[Math.max(1, nets.size())];
        for (Item it : items) if (it.net >= 0 && it.net < counts.length) counts[it.net]++;
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < nets.size(); i++) if (counts[i] > 0) order.add(i);
        order.sort((a, b) -> Integer.compare(counts[b], counts[a]));
        float x = 6, y = 6;
        float roles = 6;
        for (String k : new String[]{"gridwatch.xray.producer", "gridwatch.xray.consumer", "gridwatch.xray.storage"}) roles += 13 + c.textWidth(GridViews.t(k), 0.58f);
        float w = Math.max(128, Math.max(roles + 4, c.textWidth(GridViews.t("gridwatch.xray.legend_lines"), 0.58f) + 12));
        int shown = Math.min(order.size(), 9);
        float h = 30 + shown * 10 + (order.size() > shown ? 9 : 0) + 30;
        c.rect(x, y, x + w, y + h, 0xC80C1015, Canvas.L_BG);
        c.rect(x, y, x + 2, y + h, Theme.ACCENT, Canvas.L_FILL);
        c.text(GridViews.t("gridwatch.xray.title"), x + 6, y + 4, Theme.TEXT, 0.8f);
        c.text(GridViews.t("gridwatch.xray.radius", radius, items.size()), x + 6, y + 13, Theme.MUTED, 0.6f);
        float ly = y + 24;
        for (int k = 0; k < shown; k++) {
            int i = order.get(k);
            XrayScanner.Net n = nets.get(i);
            c.rect(x + 6, ly + 1.5f, x + 13, ly + 5.5f, n.off() ? Theme.mix(n.color(), 0xFF5A606A, 0.65f) : n.color(), Canvas.L_MARK);
            String name = netName(n) + (n.off() ? " · " + GridViews.t("gridwatch.xray.off") : "");
            c.text(c.fit(name, w - 40, 0.65f), x + 17, ly, n.off() ? Theme.MUTED : Theme.TEXT, 0.65f);
            c.textRight(String.valueOf(counts[i]), x + w - 5, ly, Theme.MUTED, 0.6f);
            ly += 10;
        }
        if (order.size() > shown) {
            c.text(GridViews.t("gridwatch.xray.more", order.size() - shown), x + 17, ly, Theme.MUTED, 0.6f);
            ly += 9;
        }
        ly += 3;
        c.rect(x + 5, ly - 2, x + w - 5, ly - 1.5f, Theme.BORDER, Canvas.L_FILL);
        c.text(GridViews.t("gridwatch.xray.legend_lines"), x + 6, ly + 1, Theme.MUTED, 0.58f);
        float lx = x + 6, ry = ly + 11;
        int[] cols = {Theme.PRODUCTION, Theme.CONSUMPTION, Theme.STORAGE};
        String[] keys = {"gridwatch.xray.producer", "gridwatch.xray.consumer", "gridwatch.xray.storage"};
        for (int i = 0; i < 3; i++) {
            c.rect(lx, ry + 1, lx + 5, ry + 6, Theme.alpha(cols[i], 0xC0), Canvas.L_MARK);
            String t = GridViews.t(keys[i]);
            c.text(t, lx + 7, ry, Theme.TEXT, 0.58f);
            lx += 9 + c.textWidth(t, 0.58f) + 4;
        }
    }

    static String netName(XrayScanner.Net n) {
        return switch (n.name()) {
            case "\u0001root" -> GridViews.t("gridwatch.segment.root");
            case "\u0001untracked" -> GridViews.t("gridwatch.xray.untracked");
            case "\u0001cross" -> GridViews.t("gridwatch.xray.coupling");
            default -> n.name();
        };
    }
}
