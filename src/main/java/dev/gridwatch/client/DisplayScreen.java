package dev.gridwatch.client;

import dev.gridwatch.block.entity.DisplayBlockEntity;
import dev.gridwatch.data.DisplayView;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.logic.HistoryRange;
import dev.gridwatch.net.Payloads;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

public class DisplayScreen extends BaseGridScreen {
    private int view;
    private boolean loaded;

    public DisplayScreen(BlockPos pos) {
        super(Component.translatable("block.gridwatch.grid_display"), pos);
    }

    @Override
    protected String[] tabs() {
        return new String[0];
    }

    private DisplayBlockEntity master() {
        if (minecraft == null || minecraft.level == null || !(minecraft.level.getBlockEntity(pos) instanceof DisplayBlockEntity d)) return null;
        return minecraft.level.getBlockEntity(d.masterPos()) instanceof DisplayBlockEntity m ? m : d;
    }

    @Override
    protected void initWidgets() {
        DisplayBlockEntity m = master();
        if (m != null && !loaded) {
            view = m.view().ordinal();
            focus = m.focus();
            range = m.range();
            loaded = true;
        }
        int x = left + 10, y = contentTop() + 12;
        DisplayView[] views = DisplayView.values();
        int bw = 96;
        for (int i = 0; i < views.length; i++) {
            final int v = i;
            Button b = Button.builder(Component.translatable(views[i].key()), btn -> {
                view = v;
                send();
                rebuildWidgets();
            }).bounds(x, y + i * 18, bw, 16).build();
            b.active = i != view;
            addRenderableWidget(b);
        }
        addRenderableWidget(Button.builder(Component.translatable("gridwatch.range." + HistoryRange.byId(range).name().toLowerCase(java.util.Locale.ROOT)), b -> {
            range = (range + 1) % 3;
            send();
            rebuildWidgets();
        }).bounds(x, y + views.length * 18 + 8, bw, 16).build());
    }

    private void send() {
        PacketDistributor.sendToServer(new Payloads.DisplayConfig(pos, view, focus, range));
        subscribe();
    }

    @Override
    protected void renderContent(GuiCanvas c, int mx, int my, float pt) {
        float x = left + 10, y = contentTop();
        c.text(GridViews.t("gridwatch.display.view"), x, y + 2, Theme.MUTED, 0.8f);
        DisplayBlockEntity m = master();
        float px = x + 106, pw = left + w - 10 - px;
        String linkText = m == null || m.link() == null ? GridViews.t("gridwatch.display.unlinked")
                : GridViews.t("gridwatch.display.linked", m.link().pos().toShortString()) + (m.linkValid() ? "" : " · " + GridViews.t("gridwatch.display.link_invalid"));
        c.text(c.fit(linkText, pw, 0.75f), px, y + 2, m != null && m.linkValid() ? Theme.PRODUCTION : Theme.WARN, 0.75f);
        if (m != null) c.textRight(m.width() + "×" + m.height(), left + w - 10, y + 2, Theme.MUTED, 0.75f);
        GridSnapshot snap = snapshot();
        float py = y + 14, ph = top + h - 10 - py;
        DisplayView dv = DisplayView.byId(view);
        boolean needsFocus = dv == DisplayView.SUBNET || dv == DisplayView.POWER_GRAPH || dv == DisplayView.STORAGE_GRAPH;
        if (needsFocus && snap != null) {
            float listH = Math.min(70, 12 + snap.segments.size() * 11);
            c.text(GridViews.t("gridwatch.display.focus"), px, py, Theme.MUTED, 0.75f);
            for (int i = 0; i < snap.segments.size() && 10 + i * 11 < listH; i++) {
                SegmentStat s = snap.segments.get(i);
                float ry = py + 10 + i * 11;
                if (s.id == focus) c.rect(px, ry - 1, px + pw, ry + 10, Theme.PANEL_HI, Canvas.L_FILL);
                c.rect(px + 2, ry + 1, px + 6, ry + 8, s.isRoot() ? Theme.ACCENT : s.color, Canvas.L_MARK);
                c.text(c.fit("  ".repeat(s.depth) + GridViews.name(s), pw - 12, 0.75f), px + 9, ry, Theme.TEXT, 0.75f);
            }
            py += listH + 4;
            ph -= listH + 4;
        }
        if (snap == null || snap.root() == null) {
            c.rect(px, py, px + pw, py + ph, Theme.PANEL, Canvas.L_PANEL);
            c.textCentered(GridViews.t(m != null && m.link() == null ? "gridwatch.display.howto" : "gridwatch.screen.loading"), px + pw / 2, py + ph / 2 - 4, Theme.MUTED, 0.75f);
            return;
        }
        c.graphics().pose().pushPose();
        c.graphics().pose().translate(px, py, 0);
        DisplayRenderer.drawView(c, snap, dv, pw, ph, Math.min(pw / 220f, ph / 140f), time);
        c.graphics().pose().popPose();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        GridSnapshot snap = snapshot();
        DisplayView dv = DisplayView.byId(view);
        boolean needsFocus = dv == DisplayView.SUBNET || dv == DisplayView.POWER_GRAPH || dv == DisplayView.STORAGE_GRAPH;
        float px = left + 10 + 106, py = contentTop() + 14;
        if (needsFocus && snap != null && mx >= px && my >= py + 10) {
            int i = (int) ((my - py - 10) / 11);
            if (i >= 0 && i < snap.segments.size() && 10 + i * 11 < Math.min(70, 12 + snap.segments.size() * 11)) {
                focus = snap.segments.get(i).id;
                send();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }
}
