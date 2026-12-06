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
            case SegmentStat.MANUAL_OFF, SegmentStat.RULE_OFF, SegmentStat.REDSTONE_OFF, SegmentStat.BYPASSED -> Theme.OFF;
            case SegmentStat.SHED, SegmentStat.PEER_OFF, SegmentStat.UNFED -> Theme.WARN;
            case SegmentStat.LIMITED -> Theme.ACCENT;
            default -> Theme.PRODUCTION;
        };
    }

    public static boolean isOff(SegmentStat s) {
        return s.state == SegmentStat.MANUAL_OFF || s.state == SegmentStat.RULE_OFF || s.state == SegmentStat.SHED || s.state == SegmentStat.REDSTONE_OFF;
    }

    // ---------------------------------------------------------------- overview

    public static void overview(Canvas c, GridSnapshot snap, SegmentStat seg, float x, float y, float w, float h, float ts) {
        if (seg == null) return;
        float lh = 10 * ts;
        float pad = 4 * ts;
        int cols = w > 300 * ts ? 4 : 2;
        float tileW = (w - pad * (cols - 1)) / cols, tileH = lh * 2.6f;
        String[][] tiles = {
                {t("gridwatch.stat.production"), Units.rate(seg.subProduction)},
                {t("gridwatch.stat.consumption"), Units.rate(seg.subConsumption)},
                {t("gridwatch.stat.balance"), (seg.subProduction - seg.subConsumption >= 0 ? "+" : "") + Units.rate(seg.subProduction - seg.subConsumption)},
                {t("gridwatch.stat.stored"), seg.subCapacity > 0 ? Units.energy(seg.subStored) : "—"},
                {t("gridwatch.stat.producers"), String.valueOf(seg.subProducers)},
                {t("gridwatch.stat.consumers"), String.valueOf(seg.subConsumers)},
                {t("gridwatch.stat.storages"), String.valueOf(seg.subStorages)},
                {t("gridwatch.stat.capacity"), seg.subCapacity > 0 ? Units.energy(seg.subCapacity) : "—"},
        };
        int[] colors = {Theme.PRODUCTION, Theme.CONSUMPTION, seg.subProduction >= seg.subConsumption ? Theme.PRODUCTION : Theme.CONSUMPTION,
                Theme.STORAGE, Theme.PRODUCTION, Theme.CONSUMPTION, Theme.STORAGE, Theme.STORAGE};
        int rows = (int) Math.ceil(tiles.length / (float) cols);
        for (int i = 0; i < tiles.length; i++) {
            int col = i % cols, row = i / cols;
            float tx = x + col * (tileW + pad), ty = y + row * (tileH + pad);
            c.rect(tx, ty, tx + tileW, ty + tileH, Theme.PANEL_HI, Canvas.L_PANEL);
            c.rect(tx, ty, tx + 2 * ts, ty + tileH, colors[i], Canvas.L_FILL);
            c.text(c.fit(tiles[i][0], tileW - 8 * ts, ts * 0.85f), tx + 6 * ts, ty + 4 * ts, Theme.MUTED, ts * 0.85f);
            c.text(c.fit(tiles[i][1], tileW - 8 * ts, ts * 1.25f), tx + 6 * ts, ty + 4 * ts + lh, Theme.TEXT, ts * 1.25f);
        }
        float by = y + rows * (tileH + pad);
        float fill = seg.subFill();
        if (by + lh * 1.6f < y + h) {
            String label = t("gridwatch.stat.fill") + ": " + (Float.isNaN(fill) ? t("gridwatch.stat.no_storage") : String.format("%.1f %%", fill));
            c.text(label, x, by, Theme.MUTED, ts * 0.85f);
            float barY = by + lh;
            c.rect(x, barY, x + w, barY + 5 * ts, Theme.PANEL_HI, Canvas.L_PANEL);
            if (!Float.isNaN(fill)) c.rect(x, barY, x + w * Math.min(1, fill / 100f), barY + 5 * ts, Theme.STORAGE, Canvas.L_FILL);
            if (snap.hasController && snap.shedFrom < 5) {
                c.textRight(t("gridwatch.stat.shedding", snap.shedFrom), x + w, by, Theme.WARN, ts * 0.85f);
            }
            by = barY + 9 * ts;
        }
        if (y + h - by > 40 * ts) {
            powerGraph(c, snap, x, by, w, y + h - by, ts);
        }
    }

    // ---------------------------------------------------------------- graphs

    public static void powerGraph(Canvas c, GridSnapshot snap, float x, float y, float w, float h, float ts) {
        graph(c, x, y, w, h, ts, new float[][]{snap.production, snap.consumption}, new int[]{Theme.PRODUCTION, Theme.CONSUMPTION},
                new String[]{t("gridwatch.stat.production"), t("gridwatch.stat.consumption")}, -1, false, HistoryRange.byId(snap.range));
    }

    public static void storageGraph(Canvas c, GridSnapshot snap, float x, float y, float w, float h, float ts) {
        float[] f = snap.fill.clone();
        for (int i = 0; i < f.length; i++) f[i] = Math.max(0, f[i]);
        graph(c, x, y, w, h, ts, new float[][]{f}, new int[]{Theme.STORAGE}, new String[]{t("gridwatch.stat.fill")}, 100, true, HistoryRange.byId(snap.range));
    }

    public static void flowGraph(Canvas c, GridSnapshot snap, float x, float y, float w, float h, float ts) {
        graph(c, x, y, w, h, ts, new float[][]{snap.flow}, new int[]{Theme.FLOW}, new String[]{t("gridwatch.stat.flow")}, -1, false, HistoryRange.byId(snap.range));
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
        for (int i = 0; i <= 4; i++) {
            float gy = py + ph * i / 4f;
            c.rect(px, gy - 0.5f * ts, px + pw, gy + 0.5f * ts, Theme.GRID, Canvas.L_FILL);
            float v = max - span * i / 4f;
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
        float lx = x + 4 * ts;
        for (int si = 0; si < names.length; si++) {
            c.rect(lx, y + 3 * ts, lx + 6 * ts, y + 3 * ts + 6 * ts, colors[si], Canvas.L_MARK);
            float[] s = series[si];
            String val = s.length == 0 ? "—" : percent ? String.format("%.1f%%", s[s.length - 1]) : Units.rate(s[s.length - 1]);
            String label = names[si] + " " + val;
            c.text(label, lx + 9 * ts, y + 2.5f * ts, Theme.TEXT, ts * 0.8f);
            lx += c.textWidth(label, ts * 0.8f) + 18 * ts;
        }
        String left = t("gridwatch.range.ago." + range.name().toLowerCase(java.util.Locale.ROOT));
        c.text(left, px, py + ph + 3 * ts, Theme.MUTED, ts * 0.75f);
        c.textRight(t("gridwatch.range.now"), px + pw, py + ph + 3 * ts, Theme.MUTED, ts * 0.75f);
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
        list.sort((a, b) -> Float.compare(byProduction ? b.subProduction : b.subConsumption, byProduction ? a.subProduction : a.subConsumption));
        float rowH = 14 * ts;
        float max = 1;
        for (SegmentStat s : list) max = Math.max(max, byProduction ? s.subProduction : s.subConsumption);
        int rows = (int) ((h - 4 * ts) / rowH);
        float nameW = Math.min(110 * ts, w * 0.35f);
        for (int i = 0; i < Math.min(rows, list.size()); i++) {
            SegmentStat s = list.get(i);
            float ry = y + 3 * ts + i * rowH;
            if (s.id == selected) c.rect(x + 1, ry - 1 * ts, x + w - 1, ry + rowH - 2 * ts, Theme.PANEL_HI, Canvas.L_FILL);
            int col = s.isRoot() ? Theme.ACCENT : s.color;
            c.rect(x + 4 * ts, ry + 2 * ts, x + 8 * ts, ry + 8 * ts, col, Canvas.L_MARK);
            c.text(c.fit(name(s), nameW - 14 * ts, ts * 0.8f), x + 12 * ts, ry + 2 * ts, isOff(s) ? Theme.MUTED : Theme.TEXT, ts * 0.8f);
            float v = byProduction ? s.subProduction : s.subConsumption;
            float bx = x + nameW, bw = w - nameW - 60 * ts;
            c.rect(bx, ry + 2 * ts, bx + bw, ry + 8 * ts, Theme.PANEL_HI, Canvas.L_FILL);
            c.rect(bx, ry + 2 * ts, bx + bw * (v / max), ry + 8 * ts, byProduction ? Theme.PRODUCTION : Theme.CONSUMPTION, Canvas.L_LINE);
            c.textRight(Units.rate(v), x + w - 4 * ts, ry + 2 * ts, Theme.TEXT, ts * 0.8f);
        }
    }

    /** Row index for clicks in {@link #ranking}. */
    public static SegmentStat rankingAt(GridSnapshot snap, float y0, float mouseY, float ts, boolean byProduction) {
        List<SegmentStat> list = new ArrayList<>(snap.segments);
        list.sort((a, b) -> Float.compare(byProduction ? b.subProduction : b.subConsumption, byProduction ? a.subProduction : a.subConsumption));
        int i = (int) ((mouseY - y0 - 3 * ts) / (14 * ts));
        return i >= 0 && i < list.size() ? list.get(i) : null;
    }

    // ---------------------------------------------------------------- subnet card

    public static void subnetHeader(Canvas c, SegmentStat s, float x, float y, float w, float ts) {
        int col = s.isRoot() ? Theme.ACCENT : s.color;
        c.rect(x, y, x + 3 * ts, y + 20 * ts, col, Canvas.L_MARK);
        c.text(c.fit(name(s), w - 120 * ts, ts * 1.2f), x + 7 * ts, y + 1 * ts, Theme.TEXT, ts * 1.2f);
        String info = s.isRoot() ? stateLabel(s) : t("gridwatch.priority.short", s.priority) + " · " + stateLabel(s);
        c.text(info, x + 7 * ts, y + 13 * ts, s.isRoot() ? Theme.MUTED : stateColor(s), ts * 0.75f);
        if (!s.isRoot()) {
            String flow = "↓ " + Units.rate(s.flowIn) + "  ↑ " + Units.rate(s.flowOut);
            c.textRight(flow, x + w, y + 3 * ts, Theme.FLOW, ts * 0.8f);
            if (s.maxRate > 0) c.textRight(t("gridwatch.limit.short", Units.rate(s.maxRate)), x + w, y + 13 * ts, Theme.MUTED, ts * 0.7f);
        }
    }
}
