package dev.gridwatch.client.view;

import dev.gridwatch.client.Canvas;
import dev.gridwatch.client.GridViews;
import dev.gridwatch.client.Theme;
import dev.gridwatch.data.DisplayMetric;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.logic.HistoryRange;
import dev.gridwatch.logic.Units;

import java.util.Locale;

/** Number-centred modes for small displays: big value, value + trend, tank, balance, runtime. */
public final class ValueModes {
    private ValueModes() {
    }

    private static float pad(float w, float h) {
        return Math.min(w, h) * 0.07f;
    }

    // ---------------------------------------------------------------- big value

    public static void bigValue(Canvas c, ModeContext m, float x, float y, float w, float h) {
        DisplayMetric metric = m.metric();
        SegmentStat s = m.focus();
        double v = Metrics.value(s, metric);
        int col = Metrics.color(metric, v);
        float[] series = Metrics.series(m.snap(), s, metric);
        valueBlock(c, GridViews.t(metric.key()) + m.focusSuffix(), Metrics.number(metric, v), Metrics.unit(metric), col, Metrics.trend(series), x, y, w, h);
    }

    /** Label on top, huge number, unit below, trend marker in the corner. */
    public static void valueBlock(Canvas c, String label, String number, String unit, int col, int trend, float x, float y, float w, float h) {
        float p = pad(w, h);
        c.rect(x, y + h - Math.max(1, h * 0.025f), x + w, y + h, Theme.alpha(col, 0xB0), Canvas.L_FILL);
        float arrow = Math.min(h * 0.12f, w * 0.12f);
        float ls = Math.min(h * 0.11f / 8f, Widgets.fitScale(c, label, w - 2 * p - arrow * 1.6f, h, 4));
        Widgets.Fitted lab = Widgets.fitName(c, label, w - 2 * p - arrow * 1.6f, ls, ls * 0.75f);
        c.text(lab.text(), x + p, y + p, Theme.MUTED, lab.scale());
        if (trend != 0 || arrow > 0) Widgets.trendArrow(c, x + w - p - arrow / 2, y + p + 4 * ls, arrow, trend, trend == 0 ? Theme.alpha(Theme.MUTED, 0x80) : col, Canvas.L_MARK);
        float us = ls * 1.15f;
        boolean side = w / h > 2.3f;
        float top = y + p + 9 * ls + p * 0.4f;
        float bottom = side ? y + h - p : y + h - p - 9 * us - p * 0.3f;
        float unitW = side ? c.textWidth(" " + unit, us) : 0;
        float ns = Widgets.fitScale(c, number, w - 2 * p - unitW, bottom - top, 40);
        float nw = c.textWidth(number, ns);
        float ny = top + (bottom - top - 8 * ns) / 2;
        float nx = x + (w - nw - unitW) / 2;
        c.text(number, nx, ny, col, ns);
        if (side) c.text(" " + unit, nx + nw, ny + 8 * ns - 8 * us, Theme.MUTED, us);
        else c.textCentered(unit, x + w / 2, y + h - p - 8 * us, Theme.MUTED, us);
    }

    // ---------------------------------------------------------------- value + trend

    public static void valueTrend(Canvas c, ModeContext m, float x, float y, float w, float h) {
        DisplayMetric metric = m.metric();
        SegmentStat s = m.focus();
        double v = Metrics.value(s, metric);
        int col = Metrics.color(metric, v);
        float[] series = Metrics.series(m.snap(), s, metric);
        String label = GridViews.t(metric.key()) + m.focusSuffix();
        boolean wide = w / h >= 1.5f;
        float vw = wide ? w * 0.42f : w, vh = wide ? h : h * 0.48f;
        valueBlock(c, label, Metrics.number(metric, v), Metrics.unit(metric), col, Metrics.trend(series), x, y, vw, vh);
        float gx = wide ? x + vw : x, gy = wide ? y : y + vh, gw = wide ? w - vw : w, gh = wide ? h : h - vh;
        trendChart(c, m, series, metric, col, gx, gy, gw, gh);
    }

    public static void trendChart(Canvas c, ModeContext m, float[] series, DisplayMetric metric, int col, float x, float y, float w, float h) {
        float p = pad(w, h);
        Widgets.panel(c, x + p * 0.5f, y + p * 0.5f, w - p, h - p, 0);
        float ts = Math.max(0.4f, Math.min(h * 0.08f / 8f, w * 0.05f / 8f));
        float[] mm = Metrics.minMax(series);
        String max = "max " + Metrics.number(metric, mm[1]), min = "min " + Metrics.number(metric, mm[0]);
        float labelW = Math.max(c.textWidth(max, ts), c.textWidth(min, ts)) + p * 0.6f;
        float cx = x + p, cy = y + p + 2, cw = w - 2 * p - labelW, chh = h - 2 * p - 9 * ts - 3;
        float lo = metric == DisplayMetric.FILL ? 0 : Math.min(0, mm[0]), hi = metric == DisplayMetric.FILL ? 100 : Math.max(Math.max(0, mm[1]), lo + 1);
        if (hi > 0 && lo < 0) {
            float zy = cy + chh * hi / (hi - lo);
            c.rect(cx, zy - 0.3f * ts, cx + cw, zy + 0.3f * ts, Theme.alpha(Theme.MUTED, 0x70), Canvas.L_FILL);
        }
        if (series.length < 2) c.textCentered("…", cx + cw / 2, cy + chh / 2 - 4 * ts, Theme.MUTED, ts);
        else Widgets.sparkline(c, series, cx, cy, cw, chh, col, lo, hi + (hi - lo) * 0.05f, Math.max(0.8f, ts * 1.4f));
        c.text(max, cx + cw + p * 0.5f, cy, Theme.MUTED, ts);
        c.text(min, cx + cw + p * 0.5f, cy + chh - 8 * ts, Theme.MUTED, ts);
        HistoryRange r = HistoryRange.byId(m.snap().range);
        c.text(GridViews.t("gridwatch.range.ago." + r.name().toLowerCase(Locale.ROOT)), cx, y + h - p - 8 * ts, Theme.MUTED, ts);
        c.textRight(GridViews.t("gridwatch.range.now"), cx + cw, y + h - p - 8 * ts, Theme.MUTED, ts);
    }

    // ---------------------------------------------------------------- tank

    public static void tank(Canvas c, ModeContext m, float x, float y, float w, float h) {
        SegmentStat s = m.focus();
        float p = pad(w, h);
        float fill = s.fill();
        boolean none = Float.isNaN(fill);
        int col = Metrics.fillColor(fill);
        String pct = none ? "—" : String.format(Locale.ROOT, fill >= 99.95f || fill < 10 ? "%.1f%%" : "%.0f%%", fill);
        String amount = none ? GridViews.t("gridwatch.stat.no_storage") : Units.compact(s.stored) + " / " + Units.energy(s.capacity);
        Metrics.Runtime rt = Metrics.runtime(m.snap(), s);
        String eta = switch (rt.kind()) {
            case EMPTY -> GridViews.t("gridwatch.tank.empty_in", Widgets.duration(rt.seconds()));
            case FULL -> GridViews.t("gridwatch.tank.full_in", Widgets.duration(rt.seconds()));
            case IS_FULL -> GridViews.t("gridwatch.runtime.full");
            case IS_EMPTY -> GridViews.t("gridwatch.runtime.empty");
            case STABLE -> GridViews.t("gridwatch.runtime.stable");
            case NONE -> "";
        };
        int etaCol = rt.kind() == Metrics.RunKind.EMPTY ? Theme.CONSUMPTION : rt.kind() == Metrics.RunKind.FULL || rt.kind() == Metrics.RunKind.IS_FULL ? Theme.PRODUCTION : Theme.MUTED;
        float a = w / h;
        float frac = none ? 0 : fill / 100f;
        if (a >= 1.6f) {
            float th = h * 0.36f;
            tankBody(c, x + p, y + p, w - 2 * p, th, frac, col, false, m.time());
            float ty = y + p + th + p * 0.6f, rest = y + h - p - ty;
            float ps = Widgets.fitScale(c, pct, w * 0.38f, rest, 20);
            c.text(pct, x + p, ty + (rest - 8 * ps) / 2, none ? Theme.MUTED : col, ps);
            float ss = Math.min(rest * 0.36f / 8f, Widgets.fitScale(c, amount, w * 0.55f, rest, 6));
            c.textRight(c.fit(amount, w * 0.58f, ss), x + w - p, ty + rest * 0.12f, Theme.TEXT, ss);
            c.textRight(c.fit(eta, w * 0.58f, ss), x + w - p, ty + rest * 0.88f - 8 * ss, etaCol, ss);
        } else if (a <= 0.75f) {
            float th = h * 0.62f, tw = Math.min(w - 2 * p, th * 0.6f);
            tankBody(c, x + (w - tw) / 2, y + p, tw, th, frac, col, true, m.time());
            float ty = y + p + th + p * 0.5f, rest = y + h - p - ty;
            float ps = Widgets.fitScale(c, pct, w - 2 * p, rest * 0.5f, 20);
            c.textCentered(pct, x + w / 2, ty, none ? Theme.MUTED : col, ps);
            float ss = Math.min(rest * 0.2f / 8f, Widgets.fitScale(c, amount, w - 2 * p, rest, 6));
            c.textCentered(c.fit(amount, w - 2 * p, ss), x + w / 2, ty + 9 * ps + rest * 0.06f, Theme.TEXT, ss);
            c.textCentered(c.fit(eta, w - 2 * p, ss), x + w / 2, y + h - p - 8 * ss, etaCol, ss);
        } else {
            float tw = w * 0.34f;
            tankBody(c, x + p, y + p, tw, h - 2 * p, frac, col, true, m.time());
            float tx = x + p * 1.8f + tw, cw = x + w - p - tx;
            float ps = Widgets.fitScale(c, pct, cw, h * 0.3f, 20);
            c.text(pct, tx, y + p + h * 0.12f, none ? Theme.MUTED : col, ps);
            float ss = Math.min(h * 0.08f / 8f, Widgets.fitScale(c, amount, cw, h, 6));
            c.text(c.fit(GridViews.t("gridwatch.stat.stored"), cw, ss), tx, y + p, Theme.MUTED, ss);
            float ly = y + p + h * 0.12f + 9 * ps + h * 0.04f;
            java.util.List<String> lines = Widgets.wrap(c, amount, cw, ss);
            for (int i = 0; i < Math.min(2, lines.size()); i++) c.text(c.fit(lines.get(i), cw, ss), tx, ly + i * 9 * ss, Theme.TEXT, ss);
            c.text(c.fit(eta, cw, ss), tx, y + h - p - 8 * ss, etaCol, ss);
        }
    }

    public static void tankBody(Canvas c, float x, float y, float w, float h, float frac, int col, boolean vertical, float time) {
        float b = Math.max(0.8f, Math.min(w, h) * 0.04f);
        c.rect(x, y, x + w, y + h, 0xFF0A0F14, Canvas.L_PANEL);
        c.frame(x, y, x + w, y + h, b, Theme.BORDER, Canvas.L_FILL);
        float ix = x + b * 1.5f, iy = y + b * 1.5f, iw = w - b * 3, ih = h - b * 3;
        frac = Math.max(0, Math.min(1, frac));
        int deep = Theme.mix(col, 0xFF000000, 0.35f);
        if (frac > 0) {
            if (vertical) {
                float top = iy + ih * (1 - frac);
                c.rect(ix, top, ix + iw, iy + ih, deep, Canvas.L_FILL);
                int n = 12;
                float amp = frac < 0.995f ? Math.min(ih * 0.025f, iw * 0.05f) : 0;
                for (int i = 0; i < n; i++) {
                    float x0 = ix + iw * i / n, x1 = ix + iw * (i + 1) / n;
                    float w0 = (float) Math.sin(time * 2.2 + i * 0.7) * amp, w1 = (float) Math.sin(time * 2.2 + (i + 1) * 0.7) * amp;
                    c.quad(x0, Math.max(iy, top + w0), x0, Math.min(iy + ih, top + amp * 2 + ih * 0.04f), x1, Math.min(iy + ih, top + amp * 2 + ih * 0.04f), x1, Math.max(iy, top + w1), col, Canvas.L_LINE);
                }
            } else {
                float right = ix + iw * frac;
                c.rect(ix, iy, right, iy + ih, deep, Canvas.L_FILL);
                c.rect(Math.max(ix, right - iw * 0.03f), iy, right, iy + ih, col, Canvas.L_LINE);
                c.rect(ix, iy, right, iy + ih * 0.3f, Theme.alpha(col, 0x90), Canvas.L_LINE);
            }
        }
        for (int i = 1; i < 4; i++) {
            if (vertical) {
                float ty = iy + ih * i / 4f;
                c.rect(ix, ty - b * 0.3f, ix + iw * 0.18f, ty + b * 0.3f, Theme.alpha(Theme.TEXT, 0x50), Canvas.L_MARK);
            } else {
                float tx = ix + iw * i / 4f;
                c.rect(tx - b * 0.3f, iy + ih * 0.78f, tx + b * 0.3f, iy + ih, Theme.alpha(Theme.TEXT, 0x50), Canvas.L_MARK);
            }
        }
        if (vertical) c.rect(ix + iw * 0.72f, iy + ih * 0.04f, ix + iw * 0.8f, iy + ih * 0.96f, 0x18FFFFFF, Canvas.L_MARK);
    }

    // ---------------------------------------------------------------- balance

    public static void balance(Canvas c, ModeContext m, float x, float y, float w, float h) {
        SegmentStat s = m.focus();
        float p = pad(w, h);
        float prod = s.production + s.flowIn, cons = s.consumption + s.flowOut, net = prod - cons;
        float max = Math.max(1, Math.max(prod, cons));
        String netText = (net > 0 ? "+" : "") + Units.compact(net);
        int netCol = Math.abs(net) < 0.5f ? Theme.TEXT : net > 0 ? Theme.PRODUCTION : Theme.CONSUMPTION;
        String lp = GridViews.t(s.flowIn >= 0.05f ? "gridwatch.stat.supply" : "gridwatch.stat.production"), lc = GridViews.t(s.flowOut >= 0.05f ? "gridwatch.stat.demand" : "gridwatch.stat.consumption"), ln = GridViews.t("gridwatch.metric.net") + m.focusSuffix();
        if (w / h >= 1.4f) {
            float bw = w * 0.62f - 2 * p;
            float rowH = (h - 2 * p) / 2;
            float maxVal = Math.max(c.textWidth(Units.rate(prod), 1), c.textWidth(Units.rate(cons), 1));
            float ls = Math.min(rowH * 0.62f / 17f, bw / (maxVal * 1.02f));
            float barH = rowH * 0.18f;
            for (int i = 0; i < 2; i++) {
                float ry = y + p + i * rowH;
                float v = i == 0 ? prod : cons;
                int col = i == 0 ? Theme.PRODUCTION : Theme.CONSUMPTION;
                Widgets.Fitted lab = Widgets.fitName(c, i == 0 ? lp : lc, bw, ls * 0.8f, ls * 0.5f);
                c.text(lab.text(), x + p, ry, Theme.MUTED, lab.scale());
                c.text(Units.rate(v), x + p, ry + 8.5f * ls * 0.8f, col, ls);
                Widgets.bar(c, x + p, ry + 8.5f * ls * 0.8f + 9 * ls, bw, barH, v / max, col);
            }
            float nx = x + w * 0.62f, nw = w - (nx - x) - p;
            c.rect(nx - p * 0.5f, y + p, nx - p * 0.5f + Math.max(0.6f, p * 0.08f), y + h - p, Theme.BORDER, Canvas.L_FILL);
            float ns = Math.min(h * 0.09f / 8f, Widgets.fitScale(c, ln, nw, h, 4));
            Widgets.Fitted lab = Widgets.fitName(c, ln, nw, ns, ns * 0.5f);
            c.textCentered(lab.text(), nx + nw / 2, y + p + h * 0.06f, Theme.MUTED, lab.scale());
            float vs = Widgets.fitScale(c, netText, nw, h * 0.36f, 30);
            c.textCentered(netText, nx + nw / 2, y + h / 2 - 4 * vs + h * 0.04f, netCol, vs);
            c.textCentered("FE/t", nx + nw / 2, y + h - p - 8 * ns, Theme.MUTED, ns);
        } else {
            float ns = Math.min(h * 0.07f / 8f, Widgets.fitScale(c, ln, w - 2 * p, h, 4));
            Widgets.Fitted lab = Widgets.fitName(c, ln, w - 2 * p, ns, ns * 0.7f);
            c.textCentered(lab.text(), x + w / 2, y + p, Theme.MUTED, lab.scale());
            float vs = Widgets.fitScale(c, netText + " FE/t", w - 2 * p, h * 0.16f, 20);
            c.textCentered(netText + " FE/t", x + w / 2, y + p + 10 * ns, netCol, vs);
            float top = y + p + 10 * ns + 9 * vs + p * 0.6f, bottom = y + h - p - 20 * ns;
            float colW = (w - 3 * p) / 2;
            for (int i = 0; i < 2; i++) {
                float bx = x + p + i * (colW + p);
                float v = i == 0 ? prod : cons;
                int col = i == 0 ? Theme.PRODUCTION : Theme.CONSUMPTION;
                float bh = (bottom - top) * v / max;
                c.rect(bx + colW * 0.15f, top, bx + colW * 0.85f, bottom, Theme.PANEL_HI, Canvas.L_FILL);
                c.rect(bx + colW * 0.15f, bottom - Math.max(0.8f, bh), bx + colW * 0.85f, bottom, col, Canvas.L_LINE);
                String lab2 = i == 0 ? lp : lc;
                float s2 = Math.min(ns, Widgets.fitScale(c, lab2, colW, h, 4));
                c.textCentered(c.fit(lab2, colW, s2), bx + colW / 2, bottom + 2 * ns, Theme.MUTED, s2);
                String val = Units.compact(v);
                c.textCentered(val, bx + colW / 2, bottom + 11 * ns, col, Math.min(ns, Widgets.fitScale(c, val, colW, h, 4)));
            }
        }
    }

    // ---------------------------------------------------------------- runtime

    public static void runtime(Canvas c, ModeContext m, float x, float y, float w, float h) {
        SegmentStat s = m.focus();
        Metrics.Runtime rt = Metrics.runtime(m.snap(), s);
        String big, label;
        int col;
        switch (rt.kind()) {
            case EMPTY -> {
                big = Widgets.duration(rt.seconds());
                label = GridViews.t("gridwatch.runtime.until_empty");
                col = rt.seconds() < 600 ? Theme.CONSUMPTION : rt.seconds() < 3600 ? Theme.WARN : Theme.TEXT;
            }
            case FULL -> {
                big = Widgets.duration(rt.seconds());
                label = GridViews.t("gridwatch.runtime.until_full");
                col = Theme.PRODUCTION;
            }
            case IS_FULL -> {
                big = GridViews.t("gridwatch.runtime.full");
                label = GridViews.t("gridwatch.runtime.storage_full");
                col = Theme.PRODUCTION;
            }
            case IS_EMPTY -> {
                big = GridViews.t("gridwatch.runtime.empty");
                label = GridViews.t("gridwatch.runtime.storage_empty");
                col = Theme.CONSUMPTION;
            }
            case STABLE -> {
                big = GridViews.t("gridwatch.runtime.stable");
                label = GridViews.t("gridwatch.runtime.no_trend");
                col = Theme.STORAGE;
            }
            default -> {
                big = "—";
                label = GridViews.t("gridwatch.stat.no_storage");
                col = Theme.MUTED;
            }
        }
        float p = pad(w, h);
        String title = GridViews.t("gridwatch.view.runtime") + m.focusSuffix();
        float ls = Math.min(h * 0.105f / 8f, Widgets.fitScale(c, title, w - 2 * p, h, 4));
        Widgets.Fitted t = Widgets.fitName(c, title, w - 2 * p - 8 * ls * 1.4f, ls, ls * 0.7f);
        hourglass(c, x + p, y + p, 8 * ls, Theme.MUTED);
        c.text(t.text(), x + p + 8 * ls * 1.4f, y + p, Theme.MUTED, t.scale());
        float barH = Math.max(1, h * 0.035f);
        float fill = s.fill();
        float sub = ls * 1.05f;
        float top = y + p + 9 * ls + p * 0.4f, bottom = y + h - p - barH - p * 0.5f - 9 * sub - p * 0.3f;
        float bs = Widgets.fitScale(c, big, w - 2 * p, (bottom - top) * 0.78f, 40);
        float by = top + ((bottom - top) - 8 * bs - 10 * sub) / 2;
        c.textCentered(big, x + w / 2, by, col, bs);
        c.textCentered(c.fit(label, w - 2 * p, sub), x + w / 2, by + 8 * bs + 2 * sub, Theme.TEXT, sub);
        String net = (rt.net() > 0 ? "+" : "") + Units.rate(rt.net());
        float fy = y + h - p - barH;
        c.text(net, x + p, fy - p * 0.4f - 8 * sub, rt.net() >= 0 ? Theme.PRODUCTION : Theme.CONSUMPTION, sub);
        if (!Float.isNaN(fill)) c.textRight(String.format(Locale.ROOT, "%.0f%%", fill), x + w - p, fy - p * 0.4f - 8 * sub, Theme.MUTED, sub);
        Widgets.bar(c, x + p, fy, w - 2 * p, barH, Float.isNaN(fill) ? 0 : fill / 100f, Metrics.fillColor(fill));
    }

    private static void hourglass(Canvas c, float x, float y, float s, int col) {
        c.rect(x, y, x + s * 0.8f, y + s * 0.12f, col, Canvas.L_MARK);
        c.rect(x, y + s * 0.88f, x + s * 0.8f, y + s, col, Canvas.L_MARK);
        Widgets.triangle(c, x + s * 0.08f, y + s * 0.12f, x + s * 0.72f, y + s * 0.12f, x + s * 0.4f, y + s * 0.5f, col, Canvas.L_MARK);
        Widgets.triangle(c, x + s * 0.4f, y + s * 0.5f, x + s * 0.72f, y + s * 0.88f, x + s * 0.08f, y + s * 0.88f, col, Canvas.L_MARK);
    }
}
