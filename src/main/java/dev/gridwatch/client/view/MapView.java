package dev.gridwatch.client.view;

import dev.gridwatch.client.Canvas;
import dev.gridwatch.client.GridViews;
import dev.gridwatch.client.Theme;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.logic.Units;

import java.util.ArrayList;
import java.util.List;

/** The "Netzplan": grid core as a chip, subnets as cards, animated PCB traces showing the energy flow. */
public final class MapView {
    public enum Variant {
        FULL(MapLayout.FULL),
        COMPACT(MapLayout.COMPACT),
        TINY(MapLayout.TINY);

        final MapLayout.Dims dims;

        Variant(MapLayout.Dims dims) {
            this.dims = dims;
        }
    }

    public record Options(long hover, long selected, float zoom, float panX, float panY, float minFull, float minCompact, float maxScale, boolean legend, boolean dots) {
        public static Options display() {
            return new Options(Long.MIN_VALUE, Long.MIN_VALUE, 1, 0, 0, 0.8f, 0.6f, 3.2f, true, false);
        }
    }

    /** Where the map ended up on screen, for hit testing and the detail panel. */
    public record Result(MapLayout layout, Variant variant, float ox, float oy, float k, float anchorX, float anchorY, float midX, float midY) {
        public long hit(double mx, double my) {
            if (layout == null) return Long.MIN_VALUE;
            return layout.hit((float) ((mx - ox) / k), (float) ((my - oy) / k));
        }

        public MapLayout.Rect screenRect(long id) {
            MapLayout.Rect r = layout == null ? null : layout.rects.get(id);
            return r == null ? null : new MapLayout.Rect(ox + r.x() * k, oy + r.y() * k, r.w() * k, r.h() * k);
        }
    }

    private static final int BOARD = 0xFF0D1318, CHIP = 0xFF151C24, PAD = 0xFFB8A27A;
    private static final float PAD_X = 10;

    private MapView() {
    }

    public static List<MapLayout.Node> nodes(GridSnapshot snap) {
        List<MapLayout.Node> list = new ArrayList<>();
        for (SegmentStat s : snap.segments) list.add(new MapLayout.Node(s.id, s.isRoot() ? Long.MIN_VALUE : s.parentId));
        return list;
    }

    public static float legendHeight(float h) {
        return h > 90 ? Math.max(12, h * 0.035f) : 0;
    }

    public static Result draw(Canvas c, GridSnapshot snap, float x, float y, float w, float h, float time, Options o) {
        c.rect(x, y, x + w, y + h, BOARD, Canvas.L_PANEL);
        SegmentStat root = snap.root();
        if (root == null) return new Result(null, Variant.FULL, x, y, 1, x, y, 0, 0);
        float legendH = o.legend ? legendHeight(h) : 0;
        float mapH = h - legendH;
        if (o.dots) boardDots(c, x, y, w, mapH);
        List<MapLayout.Node> nodes = nodes(snap);
        Variant variant = Variant.TINY;
        MapLayout layout = null;
        float fit = 0;
        for (Variant v : Variant.values()) {
            MapLayout cols = MapLayout.compute(nodes, v.dims, false);
            MapLayout stack = cols.maxDepth > 1 ? MapLayout.compute(nodes, v.dims, true) : cols;
            float fc = Math.min(o.maxScale, fitScale(cols, w, mapH)), fs = Math.min(o.maxScale, fitScale(stack, w, mapH));
            boolean useCols = fc >= fs * 0.9f;
            layout = useCols ? cols : stack;
            fit = useCols ? fc : fs;
            variant = v;
            float need = v == Variant.FULL ? o.minFull : v == Variant.COMPACT ? o.minCompact : 0;
            if (fit >= need) break;
        }
        float k = Math.min(fit, o.maxScale) * o.zoom;
        float midX = layout.minX + layout.width() / 2, midY = layout.minY + layout.height() / 2;
        float ox = x + w / 2 + o.panX - midX * k;
        float oy = y + mapH / 2 + o.panY - midY * k;
        TransformCanvas t = new TransformCanvas(c, ox, oy, k);
        boolean empty = snap.segments.size() == 1;
        float total = Math.max(1, root.subConsumption);
        float maxFlow = 1;
        for (SegmentStat s : snap.segments) if (!s.isRoot()) maxFlow = Math.max(maxFlow, Math.max(s.flowIn, s.flowOut));
        for (MapLayout.Trace tr : layout.traces) trace(t, snap.segment(tr.child()), tr, maxFlow, time, o);
        crossLinks(t, snap, layout);
        for (SegmentStat s : snap.segments) {
            MapLayout.Rect r = layout.rects.get(s.id);
            if (r == null) continue;
            boolean hl = s.id == o.hover || s.id == o.selected;
            if (s.isRoot()) core(t, snap, s, r, variant, layout, hl, s.id == o.selected);
            else card(t, s, r, variant, total, hl, s.id == o.selected);
        }
        if (empty) emptyHint(c, x, y + mapH * 0.5f + layout.height() * k * 0.5f + 6, w, y + mapH - (y + mapH * 0.5f + layout.height() * k * 0.5f + 6));
        if (legendH > 0) legend(c, x, y + h - legendH, w, legendH);
        return new Result(layout, variant, ox, oy, k, x + w / 2, y + mapH / 2, midX, midY);
    }

    private static float fitScale(MapLayout l, float w, float h) {
        return Math.min((w - 2 * PAD_X) / Math.max(1, l.width()), (h - 2 * PAD_X) / Math.max(1, l.height()));
    }

    private static void boardDots(Canvas c, float x, float y, float w, float h) {
        float step = Math.max(10, Math.min(w, h) / 14);
        int col = 0x1AFFFFFF;
        float r = Math.max(0.5f, step * 0.05f);
        for (float gx = x + step / 2; gx < x + w; gx += step)
            for (float gy = y + step / 2; gy < y + h; gy += step) c.rect(gx - r, gy - r, gx + r, gy + r, col, Canvas.L_FILL);
    }

    // ---------------------------------------------------------------- traces

    private static void trace(Canvas c, SegmentStat s, MapLayout.Trace tr, float maxFlow, float time, Options o) {
        float[] p = tr.pts();
        boolean off = GridViews.isOff(s);
        boolean hl = s.id == o.hover || s.id == o.selected || tr.parent() == o.selected && o.selected != Long.MIN_VALUE;
        float flow = Math.max(s.flowIn, s.flowOut);
        float width = 1.1f + 2.4f * (float) Math.sqrt(flow / maxFlow) + (hl ? 0.6f : 0);
        if (tr.fromBottom()) c.rect(p[0] - 1.6f, p[1] - 0.5f, p[0] + 1.6f, p[1] + 1.7f, PAD, Canvas.L_MARK);
        else c.rect(p[0] - (tr.side() > 0 ? 0.5f : 1.7f), p[1] - 1.6f, p[0] + (tr.side() > 0 ? 1.7f : 0.5f), p[1] + 1.6f, PAD, Canvas.L_MARK);
        if (off) {
            for (int i = 0; i + 3 < p.length; i += 2) Widgets.dashed(c, p[i], p[i + 1], p[i + 2], p[i + 3], 1f, 2.5f, Theme.alpha(Theme.OFF, hl ? 0xF0 : 0x90), Canvas.L_FILL);
            return;
        }
        int col = Theme.alpha(Theme.mix(s.color, 0xFF8A94A3, 0.15f), hl ? 0xFF : 0xA8);
        for (int i = 0; i + 3 < p.length; i += 2) {
            c.line(p[i], p[i + 1], p[i + 2], p[i + 3], width, col, Canvas.L_FILL);
            if (i > 0) c.disc(p[i], p[i + 1], width / 2, col, Canvas.L_FILL);
        }
        if (flow < 0.05f) return;
        float len = 0;
        for (int i = 0; i + 3 < p.length; i += 2) len += (float) Math.hypot(p[i + 2] - p[i], p[i + 3] - p[i + 1]);
        double lg = Math.log10(1 + flow);
        float spacing = (float) Math.max(9, 24 - 4 * lg);
        float speed = (float) (10 + 9 * lg);
        boolean inward = s.flowIn >= s.flowOut;
        float phase = (time * speed) % spacing;
        int dot = Theme.mix(s.color, 0xFFFFFFFF, 0.65f);
        float r = width * 0.42f + 0.7f;
        for (float d = phase; d < len; d += spacing) {
            float[] pt = along(p, inward ? d : len - d);
            c.disc(pt[0], pt[1], r, dot, Canvas.L_LINE);
        }
    }

    /** Dashed links between subnets that are connected by an extra partition besides their tree feed. */
    private static void crossLinks(Canvas c, GridSnapshot snap, MapLayout l) {
        for (SegmentStat s : snap.segments) {
            MapLayout.Rect a = l.rects.get(s.id);
            for (int i = 0; i < s.crossIds.size(); i++) {
                long other = s.crossIds.get(i);
                MapLayout.Rect b = l.rects.get(other);
                if (a == null || b == null || other < s.id) continue;
                boolean open = s.crossOpen.get(i);
                float ax, ay, bx, by;
                if (Math.abs(a.cx() - b.cx()) > (a.w() + b.w()) / 2) {
                    boolean right = b.cx() > a.cx();
                    ax = right ? a.x() + a.w() : a.x();
                    bx = right ? b.x() : b.x() + b.w();
                    ay = a.cy();
                    by = b.cy();
                } else {
                    boolean down = b.cy() > a.cy();
                    ax = a.x() + a.w() * 0.8f;
                    bx = b.x() + b.w() * 0.8f;
                    ay = down ? a.y() + a.h() : a.y();
                    by = down ? b.y() : b.y() + b.h();
                }
                int col = Theme.alpha(open ? Theme.WARN : Theme.OFF, open ? 0xD0 : 0x80);
                Widgets.dashed(c, ax, ay, bx, by, 1.1f, 2.2f, col, Canvas.L_FILL);
                c.disc(ax, ay, 1.4f, col, Canvas.L_MARK);
                c.disc(bx, by, 1.4f, col, Canvas.L_MARK);
            }
        }
    }

    private static float[] along(float[] p, float d) {
        for (int i = 0; i + 3 < p.length; i += 2) {
            float seg = (float) Math.hypot(p[i + 2] - p[i], p[i + 3] - p[i + 1]);
            if (d <= seg || i + 4 >= p.length) {
                float f = seg <= 0 ? 0 : Math.min(1, d / seg);
                return new float[]{p[i] + (p[i + 2] - p[i]) * f, p[i + 1] + (p[i + 3] - p[i + 1]) * f};
            }
            d -= seg;
        }
        return new float[]{p[0], p[1]};
    }

    // ---------------------------------------------------------------- core chip

    private static void core(Canvas c, GridSnapshot snap, SegmentStat s, MapLayout.Rect r, Variant v, MapLayout l, boolean hl, boolean sel) {
        float x = r.x(), y = r.y(), w = r.w(), h = r.h();
        for (float px = x + 8; px < x + w - 6; px += 7) {
            c.rect(px, y - 2.5f, px + 3, y, PAD, Canvas.L_FILL);
            c.rect(px, y + h, px + 3, y + h + 2.5f, PAD, Canvas.L_FILL);
        }
        c.rect(x, y, x + w, y + h, CHIP, Canvas.L_FILL);
        c.frame(x, y, x + w, y + h, sel ? 1.4f : 1f, sel ? Theme.TEXT : hl ? Theme.alpha(Theme.ACCENT, 0xFF) : Theme.alpha(Theme.ACCENT, 0xB0), Canvas.L_LINE);
        c.disc(x + 4.5f, y + 4.5f, 1.6f, Theme.alpha(Theme.ACCENT, 0xC0), Canvas.L_MARK);
        float net = Metrics.net(s);
        int netCol = Math.abs(net) < 0.5f ? Theme.TEXT : net > 0 ? Theme.PRODUCTION : Theme.CONSUMPTION;
        String name = snap.gridName.isEmpty() ? GridViews.t("gridwatch.segment.root") : snap.gridName;
        String netText = (net > 0 ? "+" : "") + Units.compact(net);
        float fill = s.subFill();
        switch (v) {
            case FULL -> {
                Widgets.Fitted n = Widgets.fitName(c, name, w - 16, 0.8f, 0.6f);
                c.textCentered(n.text(), x + w / 2, y + 5, Theme.TEXT, n.scale());
                valueWithUnit(c, netText, "FE/t", x + w / 2, y + 20, Math.min(1.7f, (w - 14) / Math.max(1, c.textWidth(netText + " FE/t", 1))), netCol);
                String prod = Units.compact(s.subProduction), cons = Units.compact(s.subConsumption);
                float pw = c.textWidth(prod, 0.6f) + c.textWidth(cons, 0.6f) + 26;
                float px = x + w / 2 - pw / 2;
                Widgets.trendArrow(c, px + 2.5f, y + 44.2f, 5, 1, Theme.PRODUCTION, Canvas.L_MARK);
                c.text(prod, px + 7, y + 42, Theme.PRODUCTION, 0.6f);
                float qx = px + 7 + c.textWidth(prod, 0.6f) + 9;
                Widgets.trendArrow(c, qx + 2.5f, y + 44.2f, 5, -1, Theme.CONSUMPTION, Canvas.L_MARK);
                c.text(cons, qx + 7, y + 42, Theme.CONSUMPTION, 0.6f);
                storageBar(c, x + 8, y + 56, w - 16, 4, fill, 0.55f, true);
            }
            case COMPACT -> {
                Widgets.Fitted n = Widgets.fitName(c, name, w - 12, 0.65f, 0.5f);
                c.textCentered(n.text(), x + w / 2, y + 4, Theme.TEXT, n.scale());
                valueWithUnit(c, netText, "FE/t", x + w / 2, y + 15, Math.min(1.3f, (w - 10) / Math.max(1, c.textWidth(netText + " FE/t", 1))), netCol);
                storageBar(c, x + 6, y + 40, w - 12, 3, fill, 0.5f, true);
            }
            case TINY -> {
                float sc = Math.min(0.9f, (w - 6) / Math.max(1, c.textWidth(netText, 1)));
                c.textCentered(netText, x + w / 2, y + 7, netCol, sc);
                storageBar(c, x + 5, y + h - 9, w - 10, 3, fill, 0, false);
            }
        }
        if (s.bypassed > 0) {
            String b = "⚠ " + GridViews.t("gridwatch.map.bypassed", s.bypassed);
            float sc = v == Variant.FULL ? 0.6f : 0.5f;
            float bw = c.textWidth(b, sc) + 6 * sc;
            Widgets.pill(c, b, x + w / 2 - bw / 2, y - 13 * sc - 4, sc, Theme.OFF);
        }
    }

    private static void valueWithUnit(Canvas c, String value, String unit, float cx, float y, float scale, int color) {
        float us = scale * 0.5f;
        float total = c.textWidth(value, scale) + c.textWidth(" " + unit, us);
        float x = cx - total / 2;
        c.text(value, x, y, color, scale);
        c.text(" " + unit, x + c.textWidth(value, scale), y + 8 * scale - 8 * us, Theme.MUTED, us);
    }

    private static void storageBar(Canvas c, float x, float y, float w, float h, float fill, float ts, boolean label) {
        if (label && ts > 0) {
            String l = Float.isNaN(fill) ? GridViews.t("gridwatch.stat.no_storage") : GridViews.t("gridwatch.stat.fill") + " " + String.format(java.util.Locale.ROOT, "%.0f%%", fill);
            c.textCentered(c.fit(l, w, ts), x + w / 2, y - 8 * ts - 1.5f, Theme.MUTED, ts);
        }
        c.rect(x, y, x + w, y + h, Theme.PANEL_HI, Canvas.L_LINE);
        if (!Float.isNaN(fill) && fill > 0) c.rect(x, y, x + Math.max(1, w * Math.min(1, fill / 100f)), y + h, Metrics.fillColor(fill), Canvas.L_MARK);
    }

    // ---------------------------------------------------------------- cards

    private static void card(Canvas c, SegmentStat s, MapLayout.Rect r, Variant v, float totalCons, boolean hl, boolean sel) {
        float x = r.x(), y = r.y(), w = r.w(), h = r.h();
        boolean off = GridViews.isOff(s);
        c.rect(x, y, x + w, y + h, hl ? 0xFF222C37 : Theme.PANEL_HI, Canvas.L_FILL);
        c.frame(x, y, x + w, y + h, sel ? 1.2f : 0.6f, sel ? Theme.TEXT : hl ? Theme.alpha(Theme.TEXT, 0x90) : Theme.BORDER, Canvas.L_LINE);
        int stripe = off ? Theme.alpha(s.color, 0x70) : s.color;
        float net = Metrics.net(s);
        String netText = (net > 0 ? "+" : "") + Units.compact(net);
        int netCol = off ? Theme.MUTED : Math.abs(net) < 0.5f ? Theme.TEXT : net > 0 ? Theme.PRODUCTION : Theme.CONSUMPTION;
        int nameCol = off ? Theme.MUTED : Theme.TEXT;
        switch (v) {
            case FULL -> {
                c.rect(x, y, x + 3, y + h, stripe, Canvas.L_MARK);
                String badge = "P" + s.priority;
                float bw = c.textWidth(badge, 0.667f) + 5;
                c.rect(x + w - bw - 3, y + 3, x + w - 3, y + 11.5f, Theme.PANEL, Canvas.L_MARK);
                c.text(badge, x + w - bw - 0.5f, y + 4.5f, Theme.MUTED, 0.667f);
                Widgets.Fitted n = Widgets.fitName(c, GridViews.name(s), w - 12 - bw - 3, 0.8f, 0.58f);
                c.text(n.text(), x + 7, y + 4 + (0.8f - n.scale()) * 4, nameCol, n.scale());
                float pw = Widgets.pill(c, GridViews.stateLabel(s), x + 7, y + 16.5f, 0.667f, GridViews.stateColor(s));
                if (s.bypassed > 0) Widgets.pill(c, GridViews.t("gridwatch.map.bypassed", s.bypassed), x + 9 + pw, y + 16.5f, 0.5f, Theme.OFF);
                else if (s.feeders > 1) Widgets.pill(c, GridViews.t("gridwatch.map.feeds", s.feeders), x + 9 + pw, y + 16.5f, 0.5f, Theme.ACCENT);
                float vs = Math.min(0.95f, (w * 0.5f) / Math.max(1, c.textWidth(netText + " FE/t", 1)));
                float unitW = c.textWidth(" FE/t", vs * 0.6f);
                c.textRight(" FE/t", x + w - 5, y + 15 + 8 * vs - 8 * vs * 0.6f, Theme.MUTED, vs * 0.6f);
                c.textRight(netText, x + w - 5 - unitW, y + 15, netCol, vs);
                float frac;
                String barLabel;
                int barCol;
                if (s.maxRate > 0) {
                    frac = s.subConsumption / s.maxRate;
                    barLabel = GridViews.t("gridwatch.map.of_limit", Math.round(frac * 100) + "%", Units.compact(s.maxRate));
                    barCol = frac >= 0.95f ? Theme.ACCENT : Theme.CONSUMPTION;
                } else {
                    frac = s.subConsumption / totalCons;
                    barLabel = GridViews.t("gridwatch.map.share", Math.round(frac * 100) + "%");
                    barCol = Theme.alpha(s.color, off ? 0x60 : 0xE0);
                }
                Widgets.bar(c, x + 7, y + 30, w - 12, 2.5f, frac, barCol);
                float countsW = counts(c, s, x + w - 5, y + 37.5f, 0.55f, true);
                c.text(c.fit(barLabel, w - 14 - countsW, 0.5f), x + 7, y + 38, Theme.MUTED, 0.5f);
            }
            case COMPACT -> {
                c.rect(x, y, x + 2.5f, y + h, stripe, Canvas.L_MARK);
                Widgets.lamp(c, x + w - 5, y + 6.5f, 2f, GridViews.stateColor(s), false);
                Widgets.Fitted n = Widgets.fitName(c, GridViews.name(s), w - 16, 0.7f, 0.5f);
                c.text(n.text(), x + 6, y + 3 + (0.7f - n.scale()) * 4, nameCol, n.scale());
                float vs = Math.min(0.8f, (w * 0.62f) / Math.max(1, c.textWidth(netText + " FE/t", 1)));
                c.text(netText, x + 6, y + 14, netCol, vs);
                c.text(" FE/t", x + 6 + c.textWidth(netText, vs), y + 14 + 8 * vs * 0.4f, Theme.MUTED, vs * 0.6f);
                c.textRight("P" + s.priority + (s.feeders > 1 ? " ×" + s.feeders : ""), x + w - 3, y + 15, s.bypassed > 0 ? Theme.OFF : Theme.MUTED, 0.667f);
            }
            case TINY -> {
                Widgets.lamp(c, x + 6, y + h / 2, 3f, off ? GridViews.stateColor(s) : s.color, false);
                if (off) c.disc(x + 6, y + h / 2, 1.4f, Theme.PANEL_HI, Canvas.L_TEXT);
                float sc = Math.min(0.62f, (w - 15) / Math.max(1, c.textWidth(netText, 1)));
                c.text(netText, x + 12, y + h / 2 - 4 * sc, netCol, sc);
            }
        }
    }

    /** Device glyphs with counts, right-aligned; returns the used width. */
    private static float counts(Canvas c, SegmentStat s, float right, float y, float ts, boolean draw) {
        int[] n = {s.subProducers, s.subConsumers, s.subStorages};
        int[] col = {Theme.PRODUCTION, Theme.CONSUMPTION, Theme.STORAGE};
        float x = right, g = 8 * ts;
        for (int i = 2; i >= 0; i--) {
            String t = String.valueOf(n[i]);
            x -= c.textWidth(t, ts);
            if (draw) c.text(t, x, y + 0.5f, n[i] == 0 ? Theme.MUTED : Theme.TEXT, ts);
            x -= g + 1;
            if (draw) glyph(c, i, x, y, g, n[i] == 0 ? Theme.alpha(col[i], 0x70) : col[i]);
            x -= 3.5f;
        }
        return right - x;
    }

    public static void glyph(Canvas c, int kind, float x, float y, float s, int col) {
        switch (kind) {
            case 0 -> Widgets.bolt(c, x + s * 0.1f, y, s * 0.8f, s, col);
            case 1 -> Widgets.machine(c, x, y, s, col);
            default -> Widgets.battery(c, x + s * 0.2f, y, s * 0.6f, s, col);
        }
    }

    // ---------------------------------------------------------------- legend & empty state

    private static void legend(Canvas c, float x, float y, float w, float h) {
        c.rect(x, y, x + w, y + h, Theme.PANEL, Canvas.L_FILL);
        float ts = h * 0.052f;
        float cy = y + h / 2, ty = cy - 4 * ts;
        String[] states = {GridViews.t("gridwatch.state.on"), GridViews.t("gridwatch.state.limited"), GridViews.t("gridwatch.state.shed"), GridViews.t("gridwatch.legend.off")};
        int[] cols = {Theme.PRODUCTION, Theme.ACCENT, Theme.WARN, Theme.OFF};
        String flow = GridViews.t("gridwatch.legend.flow");
        String[] dev = {GridViews.t("gridwatch.stat.producers"), GridViews.t("gridwatch.stat.consumers"), GridViews.t("gridwatch.role.storage")};
        int[] devCols = {Theme.PRODUCTION, Theme.CONSUMPTION, Theme.STORAGE};
        float statesW = 0, devW = 0;
        float u = ts / 0.62f;
        for (String st : states) statesW += c.textWidth(st, ts) + 14 * u;
        for (String d : dev) devW += c.textWidth(d, ts) + 8 * ts + 9 * u;
        float flowW = c.textWidth(flow, ts) + 18 * u;
        boolean showFlow = statesW + flowW + 8 * u < w;
        boolean showDev = statesW + flowW + devW + 16 * u < w;
        float lx = x + 6 * u;
        for (int i = 0; i < states.length; i++) {
            float iw = c.textWidth(states[i], ts) + 14 * u;
            if (lx + iw > x + w - 2 * u) break;
            Widgets.lamp(c, lx + 2 * u, cy, 2f * u, cols[i], false);
            c.text(states[i], lx + 6 * u, ty, Theme.MUTED, ts);
            lx += iw;
        }
        if (showFlow) {
            c.line(lx, cy, lx + 11 * u, cy, 1.6f * u, Theme.alpha(Theme.MUTED, 0x90), Canvas.L_LINE);
            c.disc(lx + 3 * u, cy, 1.3f * u, Theme.TEXT, Canvas.L_MARK);
            c.disc(lx + 8 * u, cy, 1.3f * u, Theme.TEXT, Canvas.L_MARK);
            c.text(flow, lx + 14 * u, ty, Theme.MUTED, ts);
        }
        if (!showDev) return;
        float rx = x + w - 6 * u;
        for (int i = 2; i >= 0; i--) {
            rx -= c.textWidth(dev[i], ts);
            c.text(dev[i], rx, ty, Theme.MUTED, ts);
            rx -= 8 * ts + 2 * u;
            glyph(c, i, rx, ty, 8 * ts, devCols[i]);
            rx -= 7 * u;
        }
    }

    private static void emptyHint(Canvas c, float x, float y, float w, float h) {
        if (h < 20) return;
        float bw = Math.min(w - 20, 260);
        float ts = Math.min(0.75f, h / 40f);
        List<String> lines = Widgets.wrap(c, GridViews.t("gridwatch.map.empty.hint"), bw - 12, ts * 0.85f);
        float bh = 14 * ts + lines.size() * 9 * ts * 0.85f + 8;
        float bx = x + (w - bw) / 2;
        c.rect(bx, y, bx + bw, y + bh, Theme.PANEL, Canvas.L_FILL);
        c.frame(bx, y, bx + bw, y + bh, 0.6f, Theme.BORDER, Canvas.L_LINE);
        c.textCentered(GridViews.t("gridwatch.map.empty.title"), x + w / 2, y + 4, Theme.TEXT, ts);
        for (int i = 0; i < lines.size(); i++) c.textCentered(lines.get(i), x + w / 2, y + 6 + 11 * ts + i * 9 * ts * 0.85f, Theme.MUTED, ts * 0.85f);
    }
}
