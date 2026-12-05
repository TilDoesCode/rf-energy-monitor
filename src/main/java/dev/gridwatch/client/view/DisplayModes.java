package dev.gridwatch.client.view;

import dev.gridwatch.client.Canvas;
import dev.gridwatch.client.GridViews;
import dev.gridwatch.client.Theme;
import dev.gridwatch.data.DisplaySettings;
import dev.gridwatch.data.DisplayView;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;

import java.util.List;

/** Renders a whole display face: optional header plus the selected mode, laid out for the real block size. */
public final class DisplayModes {
    public static final int BG = 0xFF06090D;

    private DisplayModes() {
    }

    public static float baseScale(float w, float h) {
        return Math.max(0.35f, Math.min(w / 220f, h / 140f));
    }

    public static boolean showHeader(DisplaySettings cfg, DisplayView v, int wb, int hb) {
        if (cfg.header() == DisplaySettings.HEADER_ON) return true;
        if (cfg.header() == DisplaySettings.HEADER_OFF) return false;
        if (v == DisplayView.CAROUSEL || v == DisplayView.DASHBOARD) return false;
        return v.compact() ? wb >= 3 && hb >= 3 : wb >= 2 && hb >= 2;
    }

    public static void draw(Canvas c, GridSnapshot snap, DisplaySettings cfg, float w, float h, int wb, int hb, float time) {
        c.rect(0, 0, w, h, BG, Canvas.L_BG);
        ModeContext m = ModeContext.of(snap, cfg, time, wb, hb);
        DisplayView view = cfg.displayView();
        DisplayView[] cycle = cfg.carouselViews();
        if (view == DisplayView.CAROUSEL && cycle.length > 0) {
            int idx = (int) (time / cfg.interval()) % cycle.length;
            view = cycle[idx];
            float phase = (time % cfg.interval()) / cfg.interval();
            carouselDots(c, w, h, cycle.length, idx, phase);
        }
        float y = 0;
        if (showHeader(cfg, view, wb, hb)) y = header(c, m, view, w, h);
        float inset = Math.min(w, h) * 0.02f;
        mode(c, m, view, inset, y + inset, w - 2 * inset, h - y - 2 * inset);
    }

    private static float header(Canvas c, ModeContext m, DisplayView v, float w, float h) {
        GridSnapshot snap = m.snap();
        float ts = Math.min(baseScale(w, h), Math.min(2.2f, Math.max(0.6f, h * 0.055f / 9f)));
        String name = v.usesFocus() ? GridViews.name(m.focus()) : snap.gridName.isEmpty() ? GridViews.t("gridwatch.segment.root") : snap.gridName;
        String title = name + " · " + GridViews.t(v.key());
        String status = "";
        if (snap.hasController) status = snap.shedFrom < 5 ? GridViews.t("gridwatch.stat.shedding", snap.shedFrom) : GridViews.t("gridwatch.display.controlled");
        float statusW = status.isEmpty() ? 0 : c.textWidth(status, ts * 0.8f) + 10 * ts;
        c.text(c.fit(title, w - 12 * ts - statusW, ts), 6 * ts, 5 * ts, Theme.ACCENT, ts);
        if (!status.isEmpty()) c.textRight(status, w - 6 * ts, 5.5f * ts, snap.shedFrom < 5 ? Theme.WARN : Theme.MUTED, ts * 0.8f);
        c.rect(6 * ts, 16 * ts, w - 6 * ts, 16.6f * ts, Theme.BORDER, Canvas.L_PANEL);
        return 18 * ts;
    }

    public static void mode(Canvas c, ModeContext m, DisplayView view, float x, float y, float w, float h) {
        GridSnapshot snap = m.snap();
        float ts = baseScale(w, h);
        switch (view) {
            case OVERVIEW -> GridViews.overview(c, snap, snap.root(), x + 4 * ts, y + 2 * ts, w - 8 * ts, h - 4 * ts, ts);
            case POWER_GRAPH -> GridViews.powerGraph(c, snap, x + 2 * ts, y + 2 * ts, w - 4 * ts, h - 4 * ts, ts);
            case STORAGE_GRAPH -> GridViews.storageGraph(c, snap, x + 2 * ts, y + 2 * ts, w - 4 * ts, h - 4 * ts, ts);
            case MAP -> MapView.draw(c, snap, x, y, w, h, m.time(), MapView.Options.display());
            case RANKING -> GridViews.ranking(c, snap, x + 2 * ts, y + 2 * ts, w - 4 * ts, h - 4 * ts, ts, false, Long.MIN_VALUE);
            case SUBNET -> {
                SegmentStat f = m.focus();
                GridViews.subnetHeader(c, f, x + 4 * ts, y + 2 * ts, w - 8 * ts, ts);
                GridViews.overview(c, snap, f, x + 4 * ts, y + 28 * ts, w - 8 * ts, h - 30 * ts, ts);
            }
            case BIG_VALUE -> ValueModes.bigValue(c, m, x, y, w, h);
            case VALUE_TREND -> ValueModes.valueTrend(c, m, x, y, w, h);
            case TANK -> ValueModes.tank(c, m, x, y, w, h);
            case BALANCE -> ValueModes.balance(c, m, x, y, w, h);
            case RUNTIME -> ValueModes.runtime(c, m, x, y, w, h);
            case STATUS_BOARD -> BoardModes.statusBoard(c, m, x, y, w, h);
            case ALERTS -> BoardModes.alerts(c, m, x, y, w, h);
            case DEVICES -> BoardModes.devices(c, m, x, y, w, h);
            case TOP_CONSUMERS -> BoardModes.topConsumers(c, m, x, y, w, h);
            case DASHBOARD, CAROUSEL -> dashboard(c, m, x, y, w, h);
        }
    }

    // ---------------------------------------------------------------- dashboard

    /** Tiles chosen by the display's block area, packed into the grid whose cells are closest to 3:2. */
    public static List<DisplayView> dashboardTiles(int wb, int hb) {
        int area = wb * hb;
        if (area <= 1) return List.of(DisplayView.BIG_VALUE);
        if (area <= 4) return List.of(DisplayView.BIG_VALUE, DisplayView.TANK);
        if (area <= 8) return List.of(DisplayView.BIG_VALUE, DisplayView.TANK, DisplayView.POWER_GRAPH, DisplayView.STATUS_BOARD);
        return List.of(DisplayView.BIG_VALUE, DisplayView.TANK, DisplayView.RUNTIME, DisplayView.ALERTS, DisplayView.POWER_GRAPH, DisplayView.STATUS_BOARD);
    }

    private static boolean withMap(int wb, int hb) {
        return wb >= 5 && hb >= 3 && wb * hb >= 16;
    }

    private static void dashboard(Canvas c, ModeContext m, float x, float y, float w, float h) {
        float g = Math.min(w, h) * 0.025f;
        if (withMap(m.wb(), m.hb())) {
            float stripH = h * 0.24f;
            DisplayView[] kpi = {DisplayView.BIG_VALUE, DisplayView.TANK, DisplayView.RUNTIME, DisplayView.ALERTS};
            float kw = (w - g * 3) / 4;
            for (int i = 0; i < 4; i++) tile(c, m, kpi[i], x + i * (kw + g), y, kw, stripH);
            float by = y + stripH + g, bh = h - stripH - g;
            float lw = w * 0.34f;
            tile(c, m, DisplayView.POWER_GRAPH, x, by, lw, (bh - g) / 2);
            tile(c, m, DisplayView.STATUS_BOARD, x, by + (bh + g) / 2, lw, (bh - g) / 2);
            tile(c, m, DisplayView.MAP, x + lw + g, by, w - lw - g, bh);
            return;
        }
        List<DisplayView> tiles = dashboardTiles(m.wb(), m.hb());
        int k = tiles.size();
        int bestCols = 1;
        double best = Double.MAX_VALUE;
        for (int cols = 1; cols <= k; cols++) {
            int rows = (int) Math.ceil(k / (double) cols);
            if (cols * rows - k >= cols) continue;
            double aspect = ((w - g * (cols - 1)) / cols) / ((h - g * (rows - 1)) / rows);
            double d = Math.abs(Math.log(aspect / 1.5));
            if (d < best) {
                best = d;
                bestCols = cols;
            }
        }
        int rows = (int) Math.ceil(k / (double) bestCols);
        float tw = (w - g * (bestCols - 1)) / bestCols, th = (h - g * (rows - 1)) / rows;
        for (int i = 0; i < k; i++) tile(c, m, tiles.get(i), x + (i % bestCols) * (tw + g), y + (i / bestCols) * (th + g), tw, th);
    }

    private static void tile(Canvas c, ModeContext m, DisplayView v, float x, float y, float w, float h) {
        c.rect(x, y, x + w, y + h, 0xFF0B1016, Canvas.L_BG);
        c.frame(x, y, x + w, y + h, Math.max(0.5f, Math.min(w, h) * 0.006f), 0xFF1A222B, Canvas.L_PANEL);
        mode(c, m, v, x, y, w, h);
    }

    private static void carouselDots(Canvas c, float w, float h, int n, int idx, float phase) {
        float r = Math.max(0.8f, Math.min(w, h) * 0.012f);
        float gap = r * 3.2f;
        float x0 = w / 2 - (n - 1) * gap / 2, y = h - r * 2.2f;
        for (int i = 0; i < n; i++) {
            c.disc(x0 + i * gap, y, r, i == idx ? Theme.alpha(Theme.ACCENT, 0xE0) : Theme.alpha(Theme.MUTED, 0x60), Canvas.L_TEXT);
        }
        c.rect(0, h - Math.max(0.6f, r * 0.35f), w * phase, h, Theme.alpha(Theme.ACCENT, 0x70), Canvas.L_TEXT);
    }
}
