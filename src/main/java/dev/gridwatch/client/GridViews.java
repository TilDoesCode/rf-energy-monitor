package dev.gridwatch.client;

import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.logic.HistoryRange;
import dev.gridwatch.logic.Units;
import net.minecraft.client.resources.language.I18n;

import java.util.ArrayList;
import java.util.List;

/** Drawing of all grid views; used by the screens and the wall displays. */
public final class GridViews {
    private GridViews() {
    }

    public static String t(String key, Object... args) {
        return I18n.get(key, args);
    }

    public static String name(SegmentStat s) {
        if (s == null) return "";
        if (s.isAll()) return t("gridwatch.segment.all");
        if (!s.name.isEmpty()) return s.name;
        if (s.isRoot()) return t("gridwatch.segment.root");
        return t("gridwatch.segment.unnamed", s.partitionPos.getX() + ", " + s.partitionPos.getY() + ", " + s.partitionPos.getZ());
    }

    public static String stateLabel(SegmentStat s) {
        return t("gridwatch.state." + switch (s.state) {
            case SegmentStat.MANUAL_OFF -> "manual_off";
            case SegmentStat.RULE_OFF -> "rule_off";
            case SegmentStat.SHED -> "shed";
            case SegmentStat.ROOT -> "root";
            case SegmentStat.REDSTONE_OFF -> "redstone_off";
            case SegmentStat.LIMITED -> "limited";
            case SegmentStat.BYPASSED -> "bypassed";
            case SegmentStat.PEER_OFF -> "peer_off";
            case SegmentStat.UNFED -> "unfed";
            case SegmentStat.FORCED_ON -> "forced_on";
            case SegmentStat.FORCED_OFF -> "forced_off";
            default -> "on";
        });
    }

    /** Translates an encoded warning ("key|arg|arg"). */
    public static String warning(String encoded) {
        String[] parts = encoded.split("\\|");
        return t(parts[0], (Object[]) java.util.Arrays.copyOfRange(parts, 1, parts.length));
    }

    public static int stateColor(SegmentStat s) {
        return switch (s.state) {
            case SegmentStat.MANUAL_OFF, SegmentStat.RULE_OFF, SegmentStat.REDSTONE_OFF, SegmentStat.BYPASSED, SegmentStat.FORCED_OFF -> Theme.OFF;
            case SegmentStat.FORCED_ON -> Theme.ACCENT;
            case SegmentStat.SHED, SegmentStat.PEER_OFF, SegmentStat.UNFED -> Theme.WARN;
            case SegmentStat.LIMITED -> Theme.ACCENT;
            default -> Theme.PRODUCTION;
        };
    }

    public static boolean isOff(SegmentStat s) {
        return s.state == SegmentStat.MANUAL_OFF || s.state == SegmentStat.RULE_OFF || s.state == SegmentStat.SHED || s.state == SegmentStat.REDSTONE_OFF
                || s.state == SegmentStat.FORCED_OFF;
    }

    // ---------------------------------------------------------------- overview

    /** Second header line for the whole-grid pseudo segment; set by the screen before drawing. */
    public static String allInfo = "";

    public static void wholeInfo(GridSnapshot snap) {
        int[] n = snap.subnetCounts();
        allInfo = n[1] == 0 ? t("gridwatch.whole.info_none") : t("gridwatch.whole.info", n[1], n[1] - n[0], n[0]);
    }

    public static void overview(Canvas c, GridSnapshot snap, SegmentStat seg, float x, float y, float w, float h, float ts) {
        if (seg == null) return;
        if (seg.isAll()) {
            wholeOverview(c, snap, seg, x, y, w, h, ts);
            return;
        }
        float lh = 10 * ts;
        float pad = 4 * ts;
        int cols = w > 300 * ts ? 4 : 2;
        float tileW = (w - pad * (cols - 1)) / cols, tileH = lh * 2.6f;
        float net = seg.net();
        String devices = seg.producers + " ▲  " + seg.consumers + " ▼  " + seg.storages + " ■";
        String[][] tiles = {
                {t("gridwatch.stat.production"), Units.rate(seg.production)},
                {t("gridwatch.stat.consumption"), Units.rate(seg.consumption)},
                {t("gridwatch.stat.flow_in"), Units.rate(seg.flowIn)},
                {t("gridwatch.stat.flow_out"), Units.rate(seg.flowOut)},
                {t("gridwatch.stat.balance"), (net >= 0 ? "+" : "") + Units.rate(net)},
                {t("gridwatch.stat.stored"), seg.capacity > 0 ? Units.energy(seg.stored) : "—"},
                {t("gridwatch.stat.capacity"), seg.capacity > 0 ? Units.energy(seg.capacity) : "—"},
                {t("gridwatch.stat.devices"), devices},
        };
        int[] colors = {Theme.PRODUCTION, Theme.CONSUMPTION, Theme.INFLOW, Theme.OUTFLOW, Math.abs(net) < 0.5f ? Theme.MUTED : net > 0 ? Theme.PRODUCTION : Theme.CONSUMPTION,
                Theme.STORAGE, Theme.STORAGE, Theme.MUTED};
        int rows = (int) Math.ceil(tiles.length / (float) cols);
        for (int i = 0; i < tiles.length; i++) {
            int col = i % cols, row = i / cols;
            float tx = x + col * (tileW + pad), ty = y + row * (tileH + pad);
            c.rect(tx, ty, tx + tileW, ty + tileH, Theme.PANEL_HI, Canvas.L_PANEL);
            c.rect(tx, ty, tx + 2 * ts, ty + tileH, colors[i], Canvas.L_FILL);
            String sub = i < 2 ? (i == 0 ? genSub(seg) : useSub(seg)) : null;
            float subW = sub == null ? 0 : Math.min(c.textWidth(sub, ts * 0.65f), tileW * 0.55f) + 4 * ts;
            c.text(c.fit(tiles[i][0], tileW - 8 * ts - subW, ts * 0.85f), tx + 6 * ts, ty + 4 * ts, Theme.MUTED, ts * 0.85f);
            if (sub != null) c.textRight(c.fit(sub, tileW * 0.55f, ts * 0.65f), tx + tileW - 4 * ts, ty + 4.8f * ts, Theme.MUTED, ts * 0.65f);
            c.text(c.fit(tiles[i][1], tileW - 8 * ts, ts * 1.25f), tx + 6 * ts, ty + 4 * ts + lh, Theme.TEXT, ts * 1.25f);
        }
        float by = y + rows * (tileH + pad);
        float fill = seg.fill();
        if (by + lh * 1.6f < y + h) {
            String label = t("gridwatch.stat.fill") + ": " + (Float.isNaN(fill) ? t("gridwatch.stat.no_storage") : String.format("%.1f %%", fill));
            c.text(label, x, by, Theme.MUTED, ts * 0.85f);
            String parts = bufferBreakdown(seg);
            if (!parts.isEmpty()) c.textRight(c.fit(parts, w - c.textWidth(label, ts * 0.85f) - 10 * ts, ts * 0.75f), x + w, by + ts, Theme.MUTED, ts * 0.75f);
            float barY = by + lh;
            c.rect(x, barY, x + w, barY + 5 * ts, Theme.PANEL_HI, Canvas.L_PANEL);
            if (!Float.isNaN(fill)) c.rect(x, barY, x + w * Math.min(1, fill / 100f), barY + 5 * ts, Theme.STORAGE, Canvas.L_FILL);
            by = barY + 9 * ts;
        }
        if (seg.producers > 0 && by + lh * 1.6f < y + h) by = utilisationRow(c, seg, x, by, w, ts);
        String exchange = exchangeLine(snap, seg);
        if (!exchange.isEmpty() && by + lh < y + h) {
            c.text(c.fit(exchange, w, ts * 0.8f), x, by, Theme.FLOW, ts * 0.8f);
            by += lh;
        }
        boolean hasSubtree = seg.subProducers != seg.producers || seg.subConsumers != seg.consumers || seg.subStorages != seg.storages;
        if (hasSubtree && by + lh < y + h) {
            String total = t("gridwatch.stat.whole_grid", Units.rate(seg.subProduction), Units.rate(seg.subConsumption),
                    seg.subCapacity > 0 ? Units.energy(seg.subStored) : "—");
            c.text(c.fit(total, w, ts * 0.75f), x, by, Theme.MUTED, ts * 0.75f);
            by += lh;
        }
        if (snap.hasController && snap.shedFrom < 5 && by + lh < y + h) {
            c.text(t("gridwatch.stat.shedding", snap.shedFrom), x, by, Theme.WARN, ts * 0.8f);
            by += lh;
        }
        if (y + h - by > 40 * ts) {
            powerGraph(c, snap, x, by + 2 * ts, w, y + h - by - 2 * ts, ts);
        }
    }

    /** Overview of the whole grid: summed tiles, energy moved between the networks and the share of each network. */
    private static void wholeOverview(Canvas c, GridSnapshot snap, SegmentStat seg, float x, float y, float w, float h, float ts) {
        float lh = 10 * ts;
        float pad = 4 * ts;
        int cols = w > 300 * ts ? 4 : 2;
        float tileW = (w - pad * (cols - 1)) / cols, tileH = lh * 2.6f;
        float net = seg.production - seg.consumption;
        int[] n = snap.subnetCounts();
        String devices = seg.producers + " ▲  " + seg.consumers + " ▼  " + seg.storages + " ■";
        String[][] tiles = {
                {t("gridwatch.stat.production"), Units.rate(seg.production)},
                {t("gridwatch.stat.consumption"), Units.rate(seg.consumption)},
                {t("gridwatch.stat.internal"), Units.rate(seg.flowIn)},
                {t("gridwatch.stat.subnets"), n[1] == 0 ? "—" : t("gridwatch.stat.subnets_value", n[1] - n[0], n[0])},
                {t("gridwatch.stat.balance"), (net >= 0 ? "+" : "") + Units.rate(net)},
                {t("gridwatch.stat.stored"), seg.capacity > 0 ? Units.energy(seg.stored) : "—"},
                {t("gridwatch.stat.capacity"), seg.capacity > 0 ? Units.energy(seg.capacity) : "—"},
                {t("gridwatch.stat.devices"), devices},
        };
        int[] colors = {Theme.PRODUCTION, Theme.CONSUMPTION, Theme.FLOW, n[0] > 0 ? Theme.WARN : Theme.MUTED,
                Math.abs(net) < 0.5f ? Theme.MUTED : net > 0 ? Theme.PRODUCTION : Theme.CONSUMPTION, Theme.STORAGE, Theme.STORAGE, Theme.MUTED};
        int rows = (int) Math.ceil(tiles.length / (float) cols);
        for (int i = 0; i < tiles.length; i++) {
            int col = i % cols, row = i / cols;
            float tx = x + col * (tileW + pad), ty = y + row * (tileH + pad);
            c.rect(tx, ty, tx + tileW, ty + tileH, Theme.PANEL_HI, Canvas.L_PANEL);
            c.rect(tx, ty, tx + 2 * ts, ty + tileH, colors[i], Canvas.L_FILL);
            String sub = i < 2 ? (i == 0 ? genSub(seg) : useSub(seg)) : null;
            float subW = sub == null ? 0 : Math.min(c.textWidth(sub, ts * 0.65f), tileW * 0.55f) + 4 * ts;
            c.text(c.fit(tiles[i][0], tileW - 8 * ts - subW, ts * 0.85f), tx + 6 * ts, ty + 4 * ts, Theme.MUTED, ts * 0.85f);
            if (sub != null) c.textRight(c.fit(sub, tileW * 0.55f, ts * 0.65f), tx + tileW - 4 * ts, ty + 4.8f * ts, Theme.MUTED, ts * 0.65f);
            c.text(c.fit(tiles[i][1], tileW - 8 * ts, ts * 1.25f), tx + 6 * ts, ty + 4 * ts + lh, Theme.TEXT, ts * 1.25f);
        }
        float by = y + rows * (tileH + pad);
        float fill = seg.fill();
        if (by + lh * 1.6f < y + h) {
            String label = t("gridwatch.stat.fill") + ": " + (Float.isNaN(fill) ? t("gridwatch.stat.no_storage") : String.format("%.1f %%", fill));
            c.text(label, x, by, Theme.MUTED, ts * 0.85f);
            String parts = bufferBreakdown(seg);
            if (!parts.isEmpty()) c.textRight(c.fit(parts, w - c.textWidth(label, ts * 0.85f) - 10 * ts, ts * 0.75f), x + w, by + ts, Theme.MUTED, ts * 0.75f);
            float barY = by + lh;
            c.rect(x, barY, x + w, barY + 5 * ts, Theme.PANEL_HI, Canvas.L_PANEL);
            if (!Float.isNaN(fill)) c.rect(x, barY, x + w * Math.min(1, fill / 100f), barY + 5 * ts, Theme.STORAGE, Canvas.L_FILL);
            by = barY + 9 * ts;
        }
        if (seg.producers > 0 && by + lh * 1.6f < y + h) by = utilisationRow(c, seg, x, by, w, ts);
        if (snap.segments.size() > 1 && by + lh * 2.4f < y + h) {
            by = shareBar(c, snap, x, by, w, ts) + 2 * ts;
        }
        if (snap.hasController && snap.shedFrom < 5 && by + lh < y + h) {
            c.text(t("gridwatch.stat.shedding", snap.shedFrom), x, by, Theme.WARN, ts * 0.8f);
            by += lh;
        }
        if (y + h - by > 40 * ts) powerGraph(c, snap, x, by + 2 * ts, w, y + h - by - 2 * ts, ts);
    }

    /** "Generator load: 41 % · 340 of 820 FE/t" with a bar and the capacity sources; returns the y below it. */
    private static float utilisationRow(Canvas c, SegmentStat seg, float x, float by, float w, float ts) {
        float lh = 10 * ts;
        String label = CapacityViews.utilisationLabel(seg);
        c.text(c.fit(label, w * 0.6f, ts * 0.85f), x, by, Theme.MUTED, ts * 0.85f);
        String src = CapacityViews.sources(seg);
        c.textRight(c.fit(src, w - Math.min(c.textWidth(label, ts * 0.85f), w * 0.6f) - 10 * ts, ts * 0.75f), x + w, by + ts, Theme.MUTED, ts * 0.75f);
        float barY = by + lh, u = seg.utilisation();
        c.rect(x, barY, x + w, barY + 5 * ts, Theme.PANEL_HI, Canvas.L_PANEL);
        if (!Float.isNaN(u)) c.rect(x, barY, x + w * Math.min(1, u / 100f), barY + 5 * ts, u > 95 ? Theme.WARN : Theme.PRODUCTION, Canvas.L_FILL);
        return barY + 9 * ts;
    }

    /** Stacked bar "consumption by network" with a legend of the biggest shares; returns the y below it. */
    private static float shareBar(Canvas c, GridSnapshot snap, float x, float y, float w, float ts) {
        List<SegmentStat> list = new ArrayList<>(snap.segments);
        list.removeIf(s -> s.consumption < 0.05f);
        list.sort((a, b) -> Float.compare(b.consumption, a.consumption));
        float total = 0;
        for (SegmentStat s : list) total += s.consumption;
        c.text(t("gridwatch.stat.consumption_by_net"), x, y, Theme.MUTED, ts * 0.8f);
        float barY = y + 9 * ts, barH = 6 * ts;
        c.rect(x, barY, x + w, barY + barH, Theme.PANEL_HI, Canvas.L_PANEL);
        float bx = x;
        for (SegmentStat s : list) {
            float bw = total <= 0 ? 0 : w * s.consumption / total;
            c.rect(bx, barY, bx + Math.max(0, bw - 0.6f * ts), barY + barH, s.isRoot() ? Theme.ACCENT : s.color, Canvas.L_FILL);
            bx += bw;
        }
        float ly = barY + barH + 2.5f * ts, lx = x;
        for (SegmentStat s : list) {
            String label = name(s) + " " + Math.round(total <= 0 ? 0 : s.consumption * 100 / total) + "%";
            float lw = c.textWidth(label, ts * 0.7f) + 9 * ts;
            if (lx + lw > x + w) break;
            c.rect(lx, ly + 1.5f * ts, lx + 4 * ts, ly + 5.5f * ts, s.isRoot() ? Theme.ACCENT : s.color, Canvas.L_MARK);
            c.text(label, lx + 6 * ts, ly, Theme.TEXT, ts * 0.7f);
            lx += lw + 4 * ts;
        }
        return ly + 8 * ts;
    }

    /** "Ø 340 · ▲ 820" for the consumption tile: Ø and peak (all at once) over the last 24 h of operation. */
    public static String useSub(SegmentStat s) {
        if (s.consumers + s.others == 0 && s.demandAvg <= 0) return null;
        return "Ø " + Units.compact(s.demandAvg) + " · ▲ " + Units.compact(s.demandPeak);
    }

    public static String genSub(SegmentStat s) {
        return s.producers == 0 ? null : "Ø " + Units.compact(s.genAvg);
    }

    /** "storage blocks X · generators Y · cables Z" for the buffers that are present. */
    public static String bufferBreakdown(SegmentStat s) {
        List<String> parts = new ArrayList<>();
        if (s.storageCapacity > 0) parts.add(t("gridwatch.buffer.storage", Units.compact(s.storageStored)));
        if (s.genCapacity > 0) parts.add(t("gridwatch.buffer.generators", Units.compact(s.genStored)));
        if (s.cableCapacity > 0) parts.add(t("gridwatch.buffer.cables", Units.compact(s.cableStored)));
        return parts.size() <= 1 && s.storageCapacity > 0 ? "" : String.join(" · ", parts);
    }

    /** "↓ from Main grid 120 FE/t · ↑ to Workshop 30 FE/t" for every counterpart with measurable flow. */
    public static String exchangeLine(GridSnapshot snap, SegmentStat seg) {
        List<String> parts = new ArrayList<>();
        List<SegmentStat.Exchange> ex = new ArrayList<>(seg.exchanges);
        ex.sort((a, b) -> Float.compare(b.in() + b.out(), a.in() + a.out()));
        for (SegmentStat.Exchange e : ex) {
            SegmentStat o = snap.segment(e.other());
            String other = o == null ? "?" : o.isRoot() && !snap.gridName.isEmpty() ? snap.gridName : name(o);
            if (e.in() >= 0.05f) parts.add(t("gridwatch.exchange.from", other, Units.rate(e.in())));
            if (e.out() >= 0.05f) parts.add(t("gridwatch.exchange.to", other, Units.rate(e.out())));
        }
        return String.join("  ·  ", parts);
    }

    // ---------------------------------------------------------------- graphs

    public static void powerGraph(Canvas c, GridSnapshot snap, float x, float y, float w, float h, float ts) {
        if (snap.focusId == SegmentStat.ALL_ID && snap.segments.size() > 1) {
            graph(c, x, y, w, h, ts, new float[][]{snap.production, snap.consumption, snap.inflow},
                    new int[]{Theme.PRODUCTION, Theme.CONSUMPTION, Theme.FLOW},
                    new String[]{t("gridwatch.stat.production"), t("gridwatch.stat.consumption"), t("gridwatch.stat.internal")},
                    -1, false, HistoryRange.byId(snap.range));
            return;
        }
        if (snap.segments.size() > 1) {
            graph(c, x, y, w, h, ts, new float[][]{snap.production, snap.consumption, snap.inflow, snap.outflow},
                    new int[]{Theme.PRODUCTION, Theme.CONSUMPTION, Theme.INFLOW, Theme.OUTFLOW},
                    new String[]{t("gridwatch.stat.production"), t("gridwatch.stat.consumption"), t("gridwatch.stat.flow_in"), t("gridwatch.stat.flow_out")},
                    -1, false, HistoryRange.byId(snap.range));
            return;
        }
        graph(c, x, y, w, h, ts, new float[][]{snap.production, snap.consumption}, new int[]{Theme.PRODUCTION, Theme.CONSUMPTION},
                new String[]{t("gridwatch.stat.production"), t("gridwatch.stat.consumption")}, -1, false, HistoryRange.byId(snap.range));
    }

    public static void storageGraph(Canvas c, GridSnapshot snap, float x, float y, float w, float h, float ts) {
        float[] f = snap.fill.clone();
        for (int i = 0; i < f.length; i++) f[i] = Math.max(0, f[i]);
        graph(c, x, y, w, h, ts, new float[][]{f}, new int[]{Theme.STORAGE}, new String[]{t("gridwatch.stat.fill")}, 100, true, HistoryRange.byId(snap.range));
    }

    public static void flowGraph(Canvas c, GridSnapshot snap, float x, float y, float w, float h, float ts) {
        if (snap.focusId == SegmentStat.ALL_ID) {
            graph(c, x, y, w, h, ts, new float[][]{snap.inflow}, new int[]{Theme.FLOW}, new String[]{t("gridwatch.stat.internal")}, -1, false,
                    HistoryRange.byId(snap.range));
            return;
        }
        graph(c, x, y, w, h, ts, new float[][]{snap.inflow, snap.outflow}, new int[]{Theme.INFLOW, Theme.OUTFLOW},
                new String[]{t("gridwatch.stat.flow_in"), t("gridwatch.stat.flow_out")}, -1, false, HistoryRange.byId(snap.range));
    }

    public static void graph(Canvas c, float x, float y, float w, float h, float ts, float[][] series, int[] colors, String[] names,
                             float fixedMax, boolean percent, HistoryRange range) {
        c.rect(x, y, x + w, y + h, Theme.PANEL, Canvas.L_PANEL);
        float lh = 9 * ts;
        float labelW = 34 * ts;
        float px = x + labelW, py = y + lh * 1.9f + 3 * ts, pw = w - labelW - 4 * ts, ph = h - lh * 2.9f - 6 * ts;
        if (pw <= 4 || ph <= 4) return;
        float max = fixedMax;
        float min = 0;
        if (max <= 0) {
            max = 0;
            for (float[] s : series) for (float v : s) {
                max = Math.max(max, v);
                min = Math.min(min, v);
            }
            max = niceCeil(Math.max(max * 1.1f, 1));
            if (min < 0) min = -niceCeil(-min * 1.1f);
        }
        float span = max - min;
        int steps = Math.max(1, Math.min(4, (int) (ph / (lh * 1.1f))));
        for (int i = 0; i <= steps; i++) {
            float gy = py + ph * i / steps;
            c.rect(px, gy - 0.5f * ts, px + pw, gy + 0.5f * ts, Theme.GRID, Canvas.L_FILL);
            float v = max - span * i / steps;
            String lab = percent ? Math.round(v) + "%" : Units.compact(v);
            c.textRight(lab, px - 3 * ts, gy - lh * 0.4f, Theme.MUTED, ts * 0.75f);
        }
        if (min < 0) {
            float zy = py + ph * (max / span);
            c.rect(px, zy - 0.5f * ts, px + pw, zy + 0.5f * ts, Theme.alpha(Theme.MUTED, 0x90), Canvas.L_FILL);
        }
        float zeroY = py + ph * (max / span);
        int cap = range.points;
        for (int si = 0; si < series.length; si++) {
            float[] s = series[si];
            int n = s.length;
            if (n < 2) continue;
            int col = colors[si];
            float step = pw / (cap - 1f);
            float lastX = 0, lastY = 0;
            for (int i = 0; i < n; i++) {
                float vx = px + (cap - n + i) * step;
                float vy = py + ph * ((max - Math.max(min, Math.min(max, s[i]))) / span);
                if (i > 0) {
                    c.quad(lastX, zeroY, lastX, lastY, vx, vy, vx, zeroY, Theme.alpha(col, series.length == 1 ? 0x50 : 0x30), Canvas.L_FILL);
                    c.line(lastX, lastY, vx, vy, 1.3f * ts, col, Canvas.L_LINE + si % 2);
                }
                lastX = vx;
                lastY = vy;
            }
            c.disc(lastX, lastY, 2f * ts, col, Canvas.L_MARK);
        }
        String[] labels = new String[names.length];
        float legendW = 0;
        for (int si = 0; si < names.length; si++) {
            float[] s = series[si];
            String val = s.length == 0 ? "—" : percent ? String.format("%.1f%%", s[s.length - 1]) : Units.rate(s[s.length - 1]);
            labels[si] = names[si] + " " + val;
            legendW += c.textWidth(labels[si], ts * 0.8f) + 18 * ts;
        }
        if (legendW > w - 8 * ts) {
            legendW = 0;
            for (int si = 0; si < names.length; si++) {
                labels[si] = names[si];
                legendW += c.textWidth(labels[si], ts * 0.8f) + 18 * ts;
            }
        }
        float ls = ts * 0.8f * Math.min(1, (w - 8 * ts) / Math.max(1, legendW));
        float lx = x + 4 * ts;
        for (int si = 0; si < names.length; si++) {
            c.rect(lx, y + 3 * ts, lx + 6 * ts, y + 3 * ts + 6 * ts, colors[si], Canvas.L_MARK);
            c.text(labels[si], lx + 9 * ts, y + 2.5f * ts, Theme.TEXT, ls);
            lx += c.textWidth(labels[si], ls) + 9 * ts + 9 * ts * ls / (ts * 0.8f);
        }
        String left = t("gridwatch.range.ago." + range.name().toLowerCase(java.util.Locale.ROOT));
        c.text(left, px, py + ph + 3 * ts, Theme.MUTED, ts * 0.75f);
        c.textRight(t("gridwatch.range.now"), px + pw, py + ph + 3 * ts, Theme.MUTED, ts * 0.75f);
        graphHover(c, px, py, pw, ph, ts, series, colors, names, max, min, percent, range);
    }

    /** Mouse position for graph tooltips, set by screens while rendering; NaN in the world. */
    public static float hoverX = Float.NaN, hoverY = Float.NaN;

    private static void graphHover(Canvas c, float px, float py, float pw, float ph, float ts, float[][] series, int[] colors, String[] names,
                                   float max, float min, boolean percent, HistoryRange range) {
        if (Float.isNaN(hoverX) || hoverX < px - 2 || hoverX > px + pw + 2 || hoverY < py - 2 || hoverY > py + ph + 2) return;
        int cap = range.points;
        float step = pw / (cap - 1f);
        int slot = Math.round((hoverX - px) / step);
        int longest = 0;
        for (float[] s : series) longest = Math.max(longest, s.length);
        if (longest == 0 || slot < cap - longest) return;
        float vx = px + slot * step;
        float span = max - min;
        c.rect(vx - 0.5f * ts, py, vx + 0.5f * ts, py + ph, Theme.alpha(Theme.TEXT, 0x90), Canvas.L_MARK);
        List<String> lines = new ArrayList<>();
        List<Integer> lineCols = new ArrayList<>();
        int ago = (cap - 1 - slot) * range.secondsPerPoint;
        lines.add(ago == 0 ? t("gridwatch.range.now") : t("gridwatch.graph.ago", duration(ago)));
        lineCols.add(Theme.TEXT);
        for (int si = 0; si < series.length; si++) {
            float[] s = series[si];
            int i = slot - (cap - s.length);
            if (i < 0 || i >= s.length) continue;
            float v = s[i];
            float vy = py + ph * ((max - Math.max(min, Math.min(max, v))) / span);
            c.disc(vx, vy, 2.2f * ts, colors[si], Canvas.L_TEXT);
            lines.add(names[si] + ": " + (percent ? String.format("%.1f %%", v) : Units.rate(v)));
            lineCols.add(colors[si]);
        }
        float tw = 0;
        for (String l : lines) tw = Math.max(tw, c.textWidth(l, 0.8f * ts));
        float bw = tw + 10 * ts, bh = lines.size() * 9 * ts + 6 * ts;
        float bx = vx + 6 * ts + bw > px + pw ? vx - 6 * ts - bw : vx + 6 * ts;
        float by = Math.max(py, Math.min(hoverY - bh / 2, py + ph - bh));
        c.rect(bx, by, bx + bw, by + bh, 0xF0101418, Canvas.L_TEXT);
        c.frame(bx, by, bx + bw, by + bh, 1, Theme.BORDER, Canvas.L_TEXT);
        for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), bx + 5 * ts, by + 4 * ts + i * 9 * ts, lineCols.get(i), 0.8f * ts);
    }

    public static String duration(int seconds) {
        int h = seconds / 3600, m = seconds % 3600 / 60, s = seconds % 60;
        if (h > 0) return h + " h " + (m > 0 ? m + " min" : "");
        if (m > 0) return m + " min" + (s > 0 ? " " + s + " s" : "");
        return s + " s";
    }

    private static float niceCeil(float v) {
        double exp = Math.pow(10, Math.floor(Math.log10(v)));
        double f = v / exp;
        double nice = f <= 1 ? 1 : f <= 2 ? 2 : f <= 2.5 ? 2.5 : f <= 5 ? 5 : 10;
        return (float) (nice * exp);
    }

    // ---------------------------------------------------------------- ranking

    public static void ranking(Canvas c, GridSnapshot snap, float x, float y, float w, float h, float ts, boolean byProduction, long selected) {
        c.rect(x, y, x + w, y + h, Theme.PANEL, Canvas.L_PANEL);
        List<SegmentStat> list = new ArrayList<>(snap.segments);
        list.sort((a, b) -> Float.compare(byProduction ? b.production : b.consumption, byProduction ? a.production : a.consumption));
        float rowH = 14 * ts;
        SegmentStat whole = snap.whole();
        if (whole != null) {
            float ry = y + 3 * ts;
            if (selected == SegmentStat.ALL_ID) c.rect(x + 1, ry - 1 * ts, x + w - 1, ry + rowH - 2 * ts, Theme.PANEL_HI, Canvas.L_FILL);
            c.rect(x + 4 * ts, ry + 2 * ts, x + 8 * ts, ry + 8 * ts, Theme.TEXT, Canvas.L_MARK);
            c.text(c.fit(name(whole), w * 0.5f, ts * 0.8f), x + 12 * ts, ry + 2 * ts, Theme.TEXT, ts * 0.8f);
            float v = byProduction ? whole.production : whole.consumption;
            c.textRight(Units.rate(v), x + w - 4 * ts, ry + 2 * ts, Theme.TEXT, ts * 0.8f);
            c.rect(x + 4 * ts, ry + rowH - 2.5f * ts, x + w - 4 * ts, ry + rowH - 2 * ts, Theme.BORDER, Canvas.L_FILL);
            y += rowH;
            h -= rowH;
        }
        float max = 1;
        for (SegmentStat s : list) max = Math.max(max, byProduction ? s.production : s.consumption);
        int rows = (int) ((h - 4 * ts) / rowH);
        float nameW = Math.min(110 * ts, w * 0.35f);
        for (int i = 0; i < Math.min(rows, list.size()); i++) {
            SegmentStat s = list.get(i);
            float ry = y + 3 * ts + i * rowH;
            if (s.id == selected) c.rect(x + 1, ry - 1 * ts, x + w - 1, ry + rowH - 2 * ts, Theme.PANEL_HI, Canvas.L_FILL);
            int col = s.isRoot() ? Theme.ACCENT : s.color;
            c.rect(x + 4 * ts, ry + 2 * ts, x + 8 * ts, ry + 8 * ts, col, Canvas.L_MARK);
            c.text(c.fit(name(s), nameW - 14 * ts, ts * 0.8f), x + 12 * ts, ry + 2 * ts, isOff(s) ? Theme.MUTED : Theme.TEXT, ts * 0.8f);
            float v = byProduction ? s.production : s.consumption;
            float bx = x + nameW, bw = w - nameW - 118 * ts;
            String flows = (s.flowIn >= 0.05f ? "↓" + Units.compact(s.flowIn) + " " : "") + (s.flowOut >= 0.05f ? "↑" + Units.compact(s.flowOut) : "");
            if (!flows.isEmpty()) c.textRight(c.fit(flows.trim(), 54 * ts, ts * 0.7f), x + w - 60 * ts, ry + 2.5f * ts, Theme.FLOW, ts * 0.7f);
            c.rect(bx, ry + 2 * ts, bx + bw, ry + 8 * ts, Theme.PANEL_HI, Canvas.L_FILL);
            c.rect(bx, ry + 2 * ts, bx + bw * (v / max), ry + 8 * ts, byProduction ? Theme.PRODUCTION : Theme.CONSUMPTION, Canvas.L_LINE);
            c.textRight(Units.rate(v), x + w - 4 * ts, ry + 2 * ts, Theme.TEXT, ts * 0.8f);
        }
    }

    /** Row index for clicks in {@link #ranking}. */
    public static SegmentStat rankingAt(GridSnapshot snap, float y0, float mouseY, float ts, boolean byProduction) {
        if (snap.whole() != null) {
            if (mouseY >= y0 + 3 * ts && mouseY < y0 + 17 * ts) return snap.whole();
            y0 += 14 * ts;
        }
        List<SegmentStat> list = new ArrayList<>(snap.segments);
        list.sort((a, b) -> Float.compare(byProduction ? b.production : b.consumption, byProduction ? a.production : a.consumption));
        int i = (int) ((mouseY - y0 - 3 * ts) / (14 * ts));
        return i >= 0 && i < list.size() ? list.get(i) : null;
    }

    // ---------------------------------------------------------------- subnet card

    public static void subnetHeader(Canvas c, SegmentStat s, float x, float y, float w, float ts) {
        subnetHeader(c, s, x, y, w, ts, 0);
    }

    /** Header of a segment; {@code reserve} keeps space free at the right edge (e.g. for the override switch). */
    public static void subnetHeader(Canvas c, SegmentStat s, float x, float y, float w, float ts, float reserve) {
        int col = s.isRoot() ? Theme.ACCENT : s.color;
        c.rect(x, y, x + 3 * ts, y + 20 * ts, col, Canvas.L_MARK);
        w -= reserve;
        String flow = "↓ " + Units.rate(s.flowIn) + "  ↑ " + Units.rate(s.flowOut);
        boolean showFlow = !s.isRoot() && w - c.textWidth(flow, ts * 0.8f) > 110 * ts;
        float nameW = showFlow ? w - c.textWidth(flow, ts * 0.8f) - 16 * ts : w - 10 * ts;
        c.text(c.fit(name(s), nameW, ts * 1.2f), x + 7 * ts, y + 1 * ts, Theme.TEXT, ts * 1.2f);
        String info = s.isAll() ? allInfo : s.isRoot() ? stateLabel(s) : t("gridwatch.priority.short", s.priority) + " · " + stateLabel(s);
        c.text(c.fit(info, w - 10 * ts, ts * 0.75f), x + 7 * ts, y + 13 * ts, s.isRoot() ? Theme.MUTED : stateColor(s), ts * 0.75f);
        if (showFlow) {
            c.textRight(flow, x + w, y + 3 * ts, Theme.FLOW, ts * 0.8f);
            if (s.maxRate > 0) c.textRight(t("gridwatch.limit.short", Units.rate(s.maxRate)), x + w, y + 13 * ts, Theme.MUTED, ts * 0.7f);
        }
    }
}
