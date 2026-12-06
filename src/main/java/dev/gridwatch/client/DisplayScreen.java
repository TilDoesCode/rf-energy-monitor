package dev.gridwatch.client;

import dev.gridwatch.block.entity.DisplayBlockEntity;
import dev.gridwatch.client.view.DisplayModes;
import dev.gridwatch.client.view.TransformCanvas;
import dev.gridwatch.client.view.Widgets;
import dev.gridwatch.data.DisplayMetric;
import dev.gridwatch.data.DisplaySettings;
import dev.gridwatch.data.DisplayView;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.logic.HistoryRange;
import dev.gridwatch.net.Payloads;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Locale;

/** Display configuration: mode tiles on the left, live preview at the real aspect ratio and the mode's options on the right. */
public class DisplayScreen extends BaseGridScreen {
    private static final int TILE_W = 82, GAP = 3, COLS = 2;
    private static final String[] HEADER_KEYS = {"gridwatch.display.header.auto", "gridwatch.display.header.on", "gridwatch.display.header.off"};
    private DisplaySettings cfg = DisplaySettings.DEFAULT;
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

    private int blocksW() {
        DisplayBlockEntity m = master();
        return m == null ? 1 : m.width();
    }

    private int blocksH() {
        DisplayBlockEntity m = master();
        return m == null ? 1 : m.height();
    }

    public void selectView(DisplayView v) {
        apply(cfg.withView(v.ordinal()));
    }

    // ---------------------------------------------------------------- layout

    private float tilesX() {
        return left + 8;
    }

    private float tilesY() {
        return contentTop() + 13;
    }

    private float tileH() {
        int rows = (DisplayView.values().length + COLS - 1) / COLS;
        return Math.min(20, (top + h - 6 - tilesY()) / rows - GAP);
    }

    private int chipCols() {
        return top + h - 6 - chipsY() < 6 * 11 ? 4 : 3;
    }

    private float rightX() {
        return tilesX() + COLS * TILE_W + (COLS - 1) * GAP + 8;
    }

    private float rightW() {
        return left + w - 8 - rightX();
    }

    /** Preview rectangle {x, y, w, h} at the display's real aspect ratio. */
    private float[] previewRect() {
        float maxW = rightW(), maxH = Math.min(104, (h - 24) * 0.42f);
        float aw = blocksW() - 2 * DisplayRenderer.BEZEL, ah = blocksH() - 2 * DisplayRenderer.BEZEL;
        float k = Math.min((maxW - 6) / aw, (maxH - 6) / ah);
        float pw = aw * k, ph = ah * k;
        return new float[]{rightX() + (maxW - pw) / 2, tilesY() + 3 + (maxH - 6 - ph) / 2, pw, ph, tilesY() + maxH + 12};
    }

    // ---------------------------------------------------------------- widgets

    @Override
    protected void initWidgets() {
        DisplayBlockEntity m = master();
        if (m != null && !loaded) {
            cfg = m.settings();
            loaded = true;
        }
        focus = cfg.focus();
        range = cfg.range();
        DisplayView v = cfg.displayView();
        int x = (int) rightX(), bw = (int) rightW(), half = (bw - 4) / 2;
        int y = (int) previewRect()[4];
        if (v.usesMetric()) {
            addRenderableWidget(Button.builder(Component.translatable("gridwatch.display.metric", Component.translatable(cfg.displayMetric().key())),
                    b -> apply(cfg.withMetric((cfg.metric() + 1) % DisplayMetric.values().length))).bounds(x, y, v.usesRange() ? half : bw, 16).build());
        }
        if (v.usesRange()) {
            boolean alone = !v.usesMetric();
            addRenderableWidget(Button.builder(Component.translatable("gridwatch.range." + HistoryRange.byId(cfg.range()).name().toLowerCase(Locale.ROOT)),
                    b -> apply(cfg.withRange((cfg.range() + 1) % HistoryRange.values().length))).bounds(alone ? x : x + half + 4, y, alone ? bw : half, 16).build());
        }
        if (v.usesMetric() || v.usesRange()) y += 19;
        if (v.usesFocus()) {
            addRenderableWidget(Button.builder(Component.literal("<"), b -> cycleFocus(-1)).bounds(x, y, 16, 16).build());
            addRenderableWidget(Button.builder(Component.literal(">"), b -> cycleFocus(1)).bounds(x + bw - 16, y, 16, 16).build());
            y += 19;
        }
        addRenderableWidget(Button.builder(Component.translatable(HEADER_KEYS[cfg.header()]), b -> apply(cfg.withHeader((cfg.header() + 1) % 3)))
                .bounds(x, y, v == DisplayView.CAROUSEL ? half : bw, 16).build());
        if (v == DisplayView.CAROUSEL) {
            addRenderableWidget(Button.builder(Component.translatable("gridwatch.display.interval", cfg.interval()), b -> {
                int i = 0;
                while (DisplaySettings.INTERVALS[i] != cfg.interval()) i++;
                apply(cfg.withInterval(DisplaySettings.INTERVALS[(i + 1) % DisplaySettings.INTERVALS.length]));
            }).bounds(x + half + 4, y, half, 16).build());
        }
    }

    private float chipsY() {
        float y = previewRect()[4];
        DisplayView v = cfg.displayView();
        if (v.usesMetric() || v.usesRange()) y += 19;
        if (v.usesFocus()) y += 19;
        return y + 19 + 12;
    }

    private void cycleFocus(int dir) {
        GridSnapshot snap = previewSnapshot();
        if (snap == null || snap.segments.isEmpty()) return;
        java.util.List<Long> ids = new java.util.ArrayList<>();
        ids.add(SegmentStat.ALL_ID);
        for (SegmentStat s : snap.segments) ids.add(s.id);
        int i = Math.max(0, ids.indexOf(cfg.focus()));
        apply(cfg.withFocus(ids.get(Math.floorMod(i + dir, ids.size()))));
    }

    private void apply(DisplaySettings next) {
        cfg = next;
        PacketDistributor.sendToServer(new Payloads.DisplayConfig(pos, cfg));
        rebuildWidgets();
        subscribe();
    }

    private GridSnapshot previewSnapshot() {
        DisplayBlockEntity m = master();
        GridSnapshot own = m == null ? null : m.snapshot();
        return own != null && own.root() != null ? own : snapshot();
    }

    // ---------------------------------------------------------------- rendering

    @Override
    protected void renderContent(GuiCanvas c, int mx, int my, float pt) {
        DisplayBlockEntity m = master();
        float ty = contentTop() + 1;
        String linkText = m == null || m.link() == null ? GridViews.t("gridwatch.display.unlinked")
                : GridViews.t("gridwatch.display.linked", m.link().pos().toShortString()) + (m.linkValid() ? "" : " · " + GridViews.t("gridwatch.display.link_invalid"));
        c.text(GridViews.t("gridwatch.display.modes"), tilesX(), ty, Theme.MUTED, 0.7f);
        String size = GridViews.t("gridwatch.display.size", blocksW(), blocksH());
        c.textRight(size, left + w - 8, ty, Theme.TEXT, 0.7f);
        float lw = left + w - 8 - c.textWidth(size, 0.7f) - 8 - rightX();
        c.text(c.fit(linkText, lw, 0.7f), rightX(), ty, m != null && m.linkValid() ? Theme.PRODUCTION : Theme.WARN, 0.7f);
        tiles(c, mx, my);
        preview(c, m);
        options(c, mx, my);
    }

    private void tiles(GuiCanvas c, int mx, int my) {
        DisplayView[] views = DisplayView.values();
        int bw = blocksW(), bh = blocksH();
        for (int i = 0; i < views.length; i++) {
            DisplayView v = views[i];
            float x = tilesX() + (i % COLS) * (TILE_W + GAP), y = tilesY() + (i / COLS) * (tileH() + GAP);
            boolean sel = v == cfg.displayView(), hover = mx >= x && mx < x + TILE_W && my >= y && my < y + tileH();
            c.rect(x, y, x + TILE_W, y + tileH(), sel ? 0xFF26303B : hover ? Theme.PANEL_HI : Theme.PANEL, Canvas.L_PANEL);
            c.frame(x, y, x + TILE_W, y + tileH(), 1, sel ? Theme.ACCENT : Theme.BORDER, Canvas.L_FILL);
            if (sel) c.rect(x, y, x + 2, y + tileH(), Theme.ACCENT, Canvas.L_LINE);
            boolean fits = v.fits(bw, bh);
            Widgets.Fitted n = Widgets.fitName(c, GridViews.t(v.key()), TILE_W - 8, 0.68f, 0.55f);
            float th = tileH();
            c.text(n.text(), x + 5, y + th * 0.17f, sel ? Theme.TEXT : fits ? 0xFFC9D0DA : Theme.MUTED, n.scale());
            String rec = v == DisplayView.DASHBOARD || v == DisplayView.CAROUSEL ? GridViews.t("gridwatch.display.any_size") : GridViews.t("gridwatch.display.from_size", v.recW, v.recH);
            c.text(rec, x + 5, y + th * 0.6f, fits ? Theme.alpha(Theme.PRODUCTION, 0xC0) : Theme.alpha(Theme.MUTED, 0xA0), 0.5f);
        }
    }

    private void preview(GuiCanvas c, DisplayBlockEntity m) {
        float[] r = previewRect();
        float px = r[0], py = r[1], pw = r[2], ph = r[3];
        float bz = 3;
        c.rect(px - bz, py - bz, px + pw + bz, py + ph + bz, 0xFF2A2F36, Canvas.L_PANEL);
        c.frame(px - bz, py - bz, px + pw + bz, py + ph + bz, 1, 0xFF3A414A, Canvas.L_FILL);
        GridSnapshot snap = previewSnapshot();
        DisplayView v = cfg.displayView();
        String cap = GridViews.t("gridwatch.display.preview", blocksW(), blocksH()) + " · " + GridViews.t(v.key());
        c.textCentered(c.fit(cap, rightW(), 0.6f), rightX() + rightW() / 2, py + ph + bz + 2, Theme.MUTED, 0.6f);
        if (snap == null || snap.root() == null) {
            c.rect(px, py, px + pw, py + ph, DisplayModes.BG, Canvas.L_FILL);
            String t = GridViews.t(m != null && m.link() == null ? "gridwatch.display.howto" : "gridwatch.screen.loading");
            float y0 = py + ph / 2 - 8;
            for (String line : Widgets.wrap(c, t, pw - 10, 0.6f)) {
                c.textCentered(line, px + pw / 2, y0, Theme.MUTED, 0.6f);
                y0 += 7;
            }
            return;
        }
        float units = (blocksW() - 2 * DisplayRenderer.BEZEL) * DisplayRenderer.UNITS_PER_BLOCK;
        float uh = (blocksH() - 2 * DisplayRenderer.BEZEL) * DisplayRenderer.UNITS_PER_BLOCK;
        TransformCanvas t = new TransformCanvas(c, px, py, pw / units);
        c.graphics().flush();
        c.graphics().enableScissor((int) px, (int) py, (int) Math.ceil(px + pw), (int) Math.ceil(py + ph));
        c.graphics().pose().pushPose();
        c.graphics().pose().translate(0, 0, 1);
        DisplayModes.draw(t, snap, cfg, units, uh, blocksW(), blocksH(), time);
        c.graphics().pose().popPose();
        c.graphics().flush();
        c.graphics().disableScissor();
    }

    private void options(GuiCanvas c, int mx, int my) {
        DisplayView v = cfg.displayView();
        float x = rightX(), bw = rightW();
        float y = previewRect()[4];
        if (v.usesMetric() || v.usesRange()) y += 19;
        if (v.usesFocus()) {
            GridSnapshot snap = previewSnapshot();
            SegmentStat s = snap == null ? null : snap.segment(cfg.focus());
            c.rect(x + 18, y, x + bw - 18, y + 16, Theme.PANEL, Canvas.L_PANEL);
            c.frame(x + 18, y, x + bw - 18, y + 16, 1, Theme.BORDER, Canvas.L_FILL);
            if (s != null) {
                c.rect(x + 21, y + 4, x + 25, y + 12, s.isAll() ? Theme.TEXT : s.isRoot() ? Theme.ACCENT : s.color, Canvas.L_LINE);
                String label = GridViews.t("gridwatch.display.focus") + ": " + GridViews.name(s);
                c.text(c.fit(label, bw - 50, 0.7f), x + 29, y + 5, Theme.TEXT, 0.7f);
            }
            y += 19;
        }
        if (v != DisplayView.CAROUSEL) return;
        float cy = chipsY();
        c.text(GridViews.t("gridwatch.display.carousel_set"), x, cy - 9, Theme.MUTED, 0.6f);
        DisplayView[] views = DisplayView.values();
        int cols = chipCols();
        float cw = (bw - (cols - 1) * 2) / cols;
        int idx = 0;
        for (DisplayView cv : views) {
            if (cv == DisplayView.CAROUSEL) continue;
            float chx = x + (idx % cols) * (cw + 2), chy = cy + (idx / cols) * 11;
            boolean on = cfg.inCarousel(cv), hover = mx >= chx && mx < chx + cw && my >= chy && my < chy + 10;
            c.rect(chx, chy, chx + cw, chy + 10, on ? Theme.alpha(Theme.ACCENT, 0x50) : hover ? Theme.PANEL_HI : Theme.PANEL, Canvas.L_PANEL);
            c.frame(chx, chy, chx + cw, chy + 10, 0.6f, on ? Theme.ACCENT : Theme.BORDER, Canvas.L_FILL);
            c.rect(chx + 2.5f, chy + 2.5f, chx + 7.5f, chy + 7.5f, on ? Theme.ACCENT : Theme.PANEL_HI, Canvas.L_LINE);
            if (on) Widgets.check(c, chx + 5, chy + 5, 4.2f, 0xFF1A1206);
            c.text(c.fit(GridViews.t(cv.key()), cw - 12, 0.52f), chx + 10, chy + 3, on ? Theme.TEXT : Theme.MUTED, 0.52f);
            idx++;
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        DisplayView[] views = DisplayView.values();
        for (int i = 0; i < views.length; i++) {
            float x = tilesX() + (i % COLS) * (TILE_W + GAP), y = tilesY() + (i / COLS) * (tileH() + GAP);
            if (mx >= x && mx < x + TILE_W && my >= y && my < y + tileH()) {
                if (views[i] != cfg.displayView()) apply(cfg.withView(i));
                return true;
            }
        }
        if (cfg.displayView() == DisplayView.CAROUSEL) {
            float x = rightX(), bw = rightW(), cy = chipsY();
            int cols = chipCols();
            float cw = (bw - (cols - 1) * 2) / cols;
            int idx = 0;
            for (DisplayView cv : views) {
                if (cv == DisplayView.CAROUSEL) continue;
                float chx = x + (idx % cols) * (cw + 2), chy = cy + (idx / cols) * 11;
                if (mx >= chx && mx < chx + cw && my >= chy && my < chy + 10) {
                    apply(cfg.toggleCarousel(cv));
                    return true;
                }
                idx++;
            }
        }
        return false;
    }
}
