package dev.gridwatch.client;

import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.item.GridAnalyzerItem;
import dev.gridwatch.logic.Role;
import dev.gridwatch.logic.Units;
import dev.gridwatch.net.Payloads;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

public final class AnalyzerHud {
    private static BlockPos lastQueried;
    private static int ticks;

    private AnalyzerHud() {
    }

    static boolean holding(Minecraft mc) {
        return mc.player != null && (mc.player.getMainHandItem().getItem() instanceof GridAnalyzerItem
                || mc.player.getOffhandItem().getItem() instanceof GridAnalyzerItem);
    }

    static BlockPos target(Minecraft mc) {
        BlockPos x = XrayView.target();
        if (x != null) return x;
        HitResult hit = mc.hitResult;
        return hit instanceof BlockHitResult bh && hit.getType() == HitResult.Type.BLOCK ? bh.getBlockPos() : null;
    }

    public static void clientTick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !holding(mc)) return;
        BlockPos pos = target(mc);
        if (pos == null) return;
        ticks++;
        if (!pos.equals(lastQueried) || ticks % 10 == 0) {
            lastQueried = pos;
            PacketDistributor.sendToServer(new Payloads.AnalyzerQuery(pos));
        }
    }

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || !holding(mc) || mc.screen != null) return;
        XrayView.renderLegend(g);
        BlockPos pos = target(mc);
        Payloads.AnalyzerInfo info = ClientData.analyzer;
        if (pos == null || info == null || !info.pos().equals(pos) || !info.energy()) return;
        Role role = Role.byId(info.role());
        List<String[]> lines = new ArrayList<>();
        lines.add(new String[]{MonitorScreen.blockName(info.blockId()), hex(Theme.TEXT)});
        lines.add(new String[]{GridViews.t("gridwatch.role." + role.key()), hex(MonitorScreen.roleColor(role))});
        if (info.capacity() > 0) lines.add(new String[]{GridViews.t("gridwatch.stat.stored") + ": " + Units.energy(info.stored()) + " / " + Units.energy(info.capacity()), hex(Theme.STORAGE)});
        if (info.in() > 0 || info.out() > 0) lines.add(new String[]{"▼ " + Units.rate(info.in()) + "   ▲ " + Units.rate(info.out()), hex(Theme.FLOW)});
        if (info.inGrid()) {
            String seg = info.root() ? (info.segment().isEmpty() ? GridViews.t("gridwatch.segment.root") : info.segment()) : info.segment();
            SegmentStat fake = new SegmentStat();
            fake.state = (byte) info.state();
            if (info.priority() < 0) {
                lines.add(new String[]{GridViews.t("gridwatch.partition.status") + ": " + GridViews.stateLabel(fake), hex(GridViews.stateColor(fake))});
            } else {
                lines.add(new String[]{GridViews.t("gridwatch.analyzer.part_of", seg), hex(info.root() ? Theme.ACCENT : info.color())});
                if (!info.root()) lines.add(new String[]{GridViews.t("gridwatch.priority.short", info.priority()) + " · " + GridViews.stateLabel(fake), hex(GridViews.stateColor(fake))});
            }
            for (String note : info.notes()) {
                String[] parts = note.split("\\|");
                Object[] args = java.util.Arrays.copyOfRange(parts, 1, parts.length);
                lines.add(new String[]{GridViews.t(parts[0], args), hex(noteColor(parts[0]))});
            }
            lines.add(new String[]{GridViews.t("gridwatch.analyzer.grid_size", info.devices(), info.subnets()), hex(Theme.MUTED)});
        }
        if (info.channel() > 0) lines.add(new String[]{GridViews.t("gridwatch.analyzer.on_channel", info.channel()), hex(Theme.FLOW)});
        int x = g.guiWidth() / 2 + 12, y = g.guiHeight() / 2 + 8;
        int w = 0;
        for (String[] l : lines) w = Math.max(w, mc.font.width(l[0]));
        GuiCanvas c = new GuiCanvas(g);
        c.rect(x, y, x + w + 12, y + lines.size() * 10 + 6, 0xD00C1015, Canvas.L_BG);
        c.rect(x, y, x + 2, y + lines.size() * 10 + 6, info.inGrid() && !info.root() ? info.color() : Theme.ACCENT, Canvas.L_FILL);
        for (int i = 0; i < lines.size(); i++) c.text(lines.get(i)[0], x + 7, y + 4 + i * 10, Integer.parseUnsignedInt(lines.get(i)[1], 16), 1f);
    }

    private static int noteColor(String key) {
        if (key.startsWith("gridwatch.analyzer.capacity.")) return Theme.PRODUCTION;
        if (key.equals("gridwatch.analyzer.capacity_hint")) return Theme.MUTED;
        if (key.endsWith("bypassed") || key.endsWith("on_bypass")) return Theme.OFF;
        if (key.endsWith("cross") || key.endsWith("unfed")) return Theme.WARN;
        if (key.endsWith("feed_group")) return Theme.ACCENT;
        return Theme.MUTED;
    }

    private static String hex(int c) {
        return Integer.toHexString(c);
    }
}
