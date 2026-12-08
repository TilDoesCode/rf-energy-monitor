package dev.gridwatch.client.view;

import dev.gridwatch.client.Canvas;
import dev.gridwatch.client.GridViews;
import dev.gridwatch.client.GuiCanvas;
import dev.gridwatch.client.Theme;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.logic.HistoryRange;
import dev.gridwatch.logic.Units;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Interactive map tab: hover, selection with detail panel, wheel zoom, drag to pan, double-click to fit. */
public final class MapPanel {
    public interface Listener {
        void select(long id);

        void focus(long id);
    }

    private static final float PANEL_W = 150, BTN_H = 14;
    private final Listener listener;
    private MapView.Result result;
    private float x, y, w, h;
    private float zoom = 1, panX, panY;
    private long selected = Long.MIN_VALUE;
    private boolean pressed, dragged;
    private double pressX, pressY;
    private long lastClick;
    private float[] focusBtn, closeBtn, closeAlt;

    public MapPanel(Listener listener) {
        this.listener = listener;
    }

    public void select(long id) {
        selected = id;
        listener.select(id);
    }

    /** Screen centre of a card, for scripted demos. */
    public float[] cardCenter(long id) {
        MapLayout.Rect r = result == null ? null : result.screenRect(id);
        return r == null ? null : new float[]{r.cx(), r.cy()};
    }

    public long selected() {
        return selected;
    }

    public void clearSelection() {
        selected = Long.MIN_VALUE;
    }

    public void fit() {
        zoom = 1;
        panX = panY = 0;
    }

    public boolean isFitted() {
        return zoom == 1 && panX == 0 && panY == 0;
    }

    public void render(GuiCanvas c, GridSnapshot snap, float x, float y, float w, float h, int mx, int my, float time) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        if (selected != Long.MIN_VALUE && snap.segments.stream().noneMatch(s -> s.id == selected)) selected = Long.MIN_VALUE;
        long hover = inside(mx, my) && !overPanel(mx, my) && result != null ? result.hit(mx, my) : Long.MIN_VALUE;
        c.graphics().flush();
        c.graphics().enableScissor((int) x, (int) y, (int) Math.ceil(x + w), (int) Math.ceil(y + h));
        result = MapView.draw(c, snap, x, y, w, h, time, new MapView.Options(hover, selected, zoom, panX, panY, 0.72f, 0.56f, 1.35f, true, true));
        c.graphics().flush();
        c.graphics().disableScissor();
        focusBtn = closeBtn = closeAlt = null;
        if (selected != Long.MIN_VALUE) {
            c.graphics().pose().pushPose();
            c.graphics().pose().translate(0, 0, 8);
            detail(c, snap, snap.segment(selected), mx, my);
            c.graphics().pose().popPose();
        }
    }

    private boolean inside(double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h - MapView.legendHeight(h);
    }

    private float[] panelRect() {
        Integer side = result == null || result.layout() == null ? null : result.layout().sides.get(selected);
        float pw = Math.min(PANEL_W, w * 0.42f);
        float px = side != null && side > 0 ? x + 4 : x + w - pw - 4;
        return new float[]{px, y + 4, pw, h - MapView.legendHeight(h) - 8};
    }

    private boolean overPanel(double mx, double my) {
        if (selected == Long.MIN_VALUE) return false;
        float[] r = panelRect();
        return mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }

    // ---------------------------------------------------------------- detail panel

    private void detail(GuiCanvas c, GridSnapshot snap, SegmentStat s, int mx, int my) {
        float[] r = panelRect();
        float px = r[0], py = r[1], pw = r[2], ph = r[3];
        c.rect(px, py, px + pw, py + ph, 0xFF111820, Canvas.L_BG);
        c.frame(px, py, px + pw, py + ph, 1, Theme.BORDER, Canvas.L_PANEL);
        int col = s.isRoot() ? Theme.ACCENT : s.color;
        c.rect(px, py, px + 3, py + ph, col, Canvas.L_MARK);
        float ix = px + 8, iw = pw - 14, ly = py + 6;
        String name = s.isRoot() && snap.gridName.isEmpty() ? GridViews.t("gridwatch.segment.root") : s.isRoot() ? snap.gridName : GridViews.name(s);
        Widgets.Fitted n = Widgets.fitName(c, name, iw - 10, 0.9f, 0.65f);
        c.text(n.text(), ix, ly, Theme.TEXT, n.scale());
        closeBtn = new float[]{px + pw - 13, py + 3, 10, 10};
        boolean hc = hit(closeBtn, mx, my);
        c.rect(closeBtn[0], closeBtn[1], closeBtn[0] + 10, closeBtn[1] + 10, hc ? Theme.PANEL_HI : 0, Canvas.L_MARK);
        c.line(closeBtn[0] + 2.5f, closeBtn[1] + 2.5f, closeBtn[0] + 7.5f, closeBtn[1] + 7.5f, 1.1f, hc ? Theme.TEXT : Theme.MUTED, Canvas.L_TEXT);
        c.line(closeBtn[0] + 7.5f, closeBtn[1] + 2.5f, closeBtn[0] + 2.5f, closeBtn[1] + 7.5f, 1.1f, hc ? Theme.TEXT : Theme.MUTED, Canvas.L_TEXT);
        ly += 11;
        float pwid = Widgets.pill(c, GridViews.stateLabel(s), ix, ly, 0.667f, s.isRoot() ? Theme.ACCENT : GridViews.stateColor(s));
        if (!s.isRoot()) c.text(GridViews.t("gridwatch.priority.short", s.priority), ix + pwid + 5, ly + 1, Theme.MUTED, 0.6f);
        ly += 12;
        float net = Metrics.net(s);
        String netText = (net > 0 ? "+" : "") + Units.rate(net);
        c.text(GridViews.t("gridwatch.metric.net"), ix, ly, Theme.MUTED, 0.6f);
        c.textRight(netText, ix + iw, ly - 1, Math.abs(net) < 0.5f ? Theme.TEXT : net > 0 ? Theme.PRODUCTION : Theme.CONSUMPTION, 0.85f);
        ly += 10;
        List<String[]> rows = new ArrayList<>();
        List<Integer> cols = new ArrayList<>();
        rows.add(new String[]{GridViews.t("gridwatch.stat.production"), Units.rate(s.production)});
        cols.add(Theme.PRODUCTION);
        rows.add(new String[]{GridViews.t("gridwatch.stat.consumption"), Units.rate(s.consumption)});
        cols.add(Theme.CONSUMPTION);
        if (s.consumers + s.others > 0) {
            rows.add(new String[]{GridViews.t("gridwatch.stat.demand_short"), Units.compact(s.demandAvg) + " / " + Units.rate(s.demandPeak)});
            cols.add(Theme.MUTED);
        }
        rows.add(new String[]{GridViews.t("gridwatch.stat.flow_in"), Units.rate(s.flowIn)});
        cols.add(Theme.INFLOW);
        rows.add(new String[]{GridViews.t("gridwatch.stat.flow_out"), Units.rate(s.flowOut)});
        cols.add(Theme.OUTFLOW);
        if (!s.isRoot()) {
            if (s.maxRate > 0) {
                rows.add(new String[]{GridViews.t("gridwatch.rules.max_rate"), Units.rate(s.maxRate)});
                cols.add(Theme.ACCENT);
            }
        }
        rows.add(new String[]{GridViews.t("gridwatch.stat.stored"), s.capacity > 0 ? Units.compact(s.stored) + " / " + Units.energy(s.capacity) : "—"});
        cols.add(Theme.STORAGE);
        float bottom = py + ph - BTN_H - 8;
        float sparkMin = 30;
        for (int i = 0; i < rows.size() && ly + 8 < bottom - sparkMin; i++) {
            c.text(c.fit(rows.get(i)[0], iw * 0.5f, 0.6f), ix, ly, Theme.MUTED, 0.6f);
            c.textRight(c.fit(rows.get(i)[1], iw * 0.55f, 0.6f), ix + iw, ly, cols.get(i), 0.6f);
            ly += 8.5f;
        }
        if (ly + 14 < bottom - sparkMin) {
            ly += 2;
            float countsY = ly;
            float gx = ix;
            int[] counts = {s.subProducers, s.subConsumers, s.subStorages};
            int[] cc = {Theme.PRODUCTION, Theme.CONSUMPTION, Theme.STORAGE};
            for (int i = 0; i < 3; i++) {
                MapView.glyph(c, i, gx, countsY, 6, cc[i]);
                c.text(String.valueOf(counts[i]), gx + 8, countsY, Theme.TEXT, 0.6f);
                gx += 10 + c.textWidth(String.valueOf(counts[i]), 0.6f) + 8;
            }
            ly += 10;
        }
        float sy = ly + 3, sh = bottom - sy - 2;
        if (sh >= 18) {
            c.rect(ix, sy, ix + iw, sy + sh, Theme.PANEL, Canvas.L_PANEL);
            HistoryRange hr = HistoryRange.byId(snap.range);
            String lab = GridViews.t("gridwatch.metric.net") + " · " + GridViews.t("gridwatch.range.ago." + hr.name().toLowerCase(Locale.ROOT));
            c.text(c.fit(lab, iw - 4, 0.5f), ix + 2, sy + 2, Theme.MUTED, 0.5f);
            if (snap.focusId == s.id && snap.production.length > 1) {
                float[] series = Metrics.series(snap, s, dev.gridwatch.data.DisplayMetric.NET);
                float[] mm = Metrics.minMax(series);
                float lo = Math.min(0, mm[0]), hi = Math.max(0, mm[1]);
                float padV = Math.max(1, hi - lo) * 0.08f;
                float smin = lo - (lo < 0 ? padV : 0), smax = hi + (hi > 0 ? padV : 0) + (hi == lo ? 1 : 0);
                int scol = net >= 0 ? Theme.PRODUCTION : Theme.CONSUMPTION;
                Widgets.sparkline(c, series, ix + 2, sy + 9, iw - 4, sh - 12, scol, smin, smax, 0.9f);
                Widgets.sparklineHover(c, series, ix + 2, sy + 9, iw - 4, sh - 12, smin, smax, GridViews.t("gridwatch.metric.net"), scol, hr);
            } else {
                c.textCentered("…", ix + iw / 2, sy + sh / 2 - 3, Theme.MUTED, 0.7f);
            }
        }
        float bw = (iw - 4) / 2;
        focusBtn = new float[]{ix, py + ph - BTN_H - 5, bw, BTN_H};
        float[] close2 = {ix + bw + 4, py + ph - BTN_H - 5, bw, BTN_H};
        button(c, focusBtn, GridViews.t("gridwatch.map.focus"), mx, my, true);
        button(c, close2, GridViews.t("gridwatch.map.close"), mx, my, false);
        closeAlt = close2;
    }

    private static void button(GuiCanvas c, float[] r, String label, int mx, int my, boolean primary) {
        boolean hv = hit(r, mx, my);
        int bg = primary ? (hv ? Theme.mix(Theme.ACCENT, 0xFFFFFFFF, 0.15f) : Theme.ACCENT) : (hv ? 0xFF2A3440 : Theme.PANEL_HI);
        c.rect(r[0], r[1], r[0] + r[2], r[1] + r[3], bg, Canvas.L_MARK);
        c.frame(r[0], r[1], r[0] + r[2], r[1] + r[3], 0.6f, primary ? Theme.alpha(0xFF000000, 0x60) : Theme.BORDER, Canvas.L_MARK);
        float s = Math.min(0.7f, (r[2] - 6) / Math.max(1, c.textWidth(label, 1)));
        c.textCentered(label, r[0] + r[2] / 2, r[1] + (r[3] - 8 * s) / 2 + 0.5f, primary ? 0xFF1A1206 : Theme.TEXT, s);
    }

    private static boolean hit(float[] r, double mx, double my) {
        return r != null && mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }

    // ---------------------------------------------------------------- tooltip

    public String[] tooltip(GridSnapshot snap, int mx, int my) {
        if (result == null || pressed && dragged || !inside(mx, my) || overPanel(mx, my)) return null;
        long id = result.hit(mx, my);
        if (id == Long.MIN_VALUE || id == selected) return null;
        SegmentStat s = snap.segment(id);
        float net = Metrics.net(s);
        String name = s.isRoot() && !snap.gridName.isEmpty() ? snap.gridName : GridViews.name(s);
        List<String> l = new ArrayList<>();
        l.add(name);
        l.add((s.isRoot() ? GridViews.stateLabel(s) : GridViews.t("gridwatch.priority.short", s.priority) + " · " + GridViews.stateLabel(s)));
        l.add(GridViews.t("gridwatch.metric.net") + ": " + (net > 0 ? "+" : "") + Units.rate(net));
        l.add(GridViews.t("gridwatch.stat.production") + ": " + Units.rate(s.production) + " · " + GridViews.t("gridwatch.stat.consumption") + ": " + Units.rate(s.consumption));
        if (s.flowIn >= 0.05f || s.flowOut >= 0.05f) l.add(GridViews.t("gridwatch.stat.flow_in") + ": " + Units.rate(s.flowIn) + " · " + GridViews.t("gridwatch.stat.flow_out") + ": " + Units.rate(s.flowOut));
        l.add(GridViews.t("gridwatch.map.click_hint"));
        return l.toArray(String[]::new);
    }

    // ---------------------------------------------------------------- input

    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return false;
        if (hit(closeBtn, mx, my) || hit(closeAlt, mx, my)) {
            selected = Long.MIN_VALUE;
            listener.select(Long.MIN_VALUE);
            return true;
        }
        if (hit(focusBtn, mx, my)) {
            listener.focus(selected);
            return true;
        }
        if (overPanel(mx, my)) return true;
        if (!inside(mx, my)) return false;
        pressed = true;
        dragged = false;
        pressX = mx;
        pressY = my;
        return true;
    }

    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (!pressed || button != 0) return false;
        if (!dragged && Math.hypot(mx - pressX, my - pressY) < 3) return true;
        dragged = true;
        panX += (float) dx;
        panY += (float) dy;
        return true;
    }

    public boolean mouseReleased(double mx, double my, int button) {
        if (!pressed || button != 0) return false;
        pressed = false;
        if (dragged) return true;
        long id = result == null ? Long.MIN_VALUE : result.hit(mx, my);
        long now = System.currentTimeMillis();
        if (id == Long.MIN_VALUE) {
            if (now - lastClick < 350) fit();
            lastClick = now;
            return true;
        }
        lastClick = now;
        selected = id == selected ? Long.MIN_VALUE : id;
        listener.select(selected);
        return true;
    }

    public boolean mouseScrolled(double mx, double my, double sy) {
        if (!inside(mx, my) || overPanel(mx, my) || result == null || result.layout() == null || sy == 0) return false;
        float nz = Math.max(0.5f, Math.min(4f, zoom * (float) Math.pow(1.15, Math.signum(sy))));
        float k = result.k(), k2 = k / zoom * nz;
        float lx = (float) ((mx - result.ox()) / k), ly = (float) ((my - result.oy()) / k);
        panX = (float) mx - lx * k2 - result.anchorX() + result.midX() * k2;
        panY = (float) my - ly * k2 - result.anchorY() + result.midY() * k2;
        zoom = nz;
        return true;
    }
}
