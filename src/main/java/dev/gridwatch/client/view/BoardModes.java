package dev.gridwatch.client.view;

import dev.gridwatch.client.Canvas;
import dev.gridwatch.client.GridViews;
import dev.gridwatch.client.MonitorScreen;
import dev.gridwatch.client.Theme;
import dev.gridwatch.data.DeviceStat;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.logic.Units;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** List-style modes: status board, alerts, device counts, top consumers. */
public final class BoardModes {
    public record Alert(int severity, String text) {
    }

    private BoardModes() {
    }

    // ---------------------------------------------------------------- status board

    public static void statusBoard(Canvas c, ModeContext m, float x, float y, float w, float h) {
        List<SegmentStat> list = new ArrayList<>();
        for (SegmentStat s : m.snap().segments) if (!s.isRoot()) list.add(s);
        float p = Math.min(w, h) * 0.05f;
        if (list.isEmpty()) {
            SegmentStat r = m.snap().root();
            if (r == null) return;
            String t = GridViews.t("gridwatch.status.none");
            float s = Widgets.fitScale(c, t, w - 2 * p, h * 0.12f, 3);
            c.textCentered(t, x + w / 2, y + h / 2 - 4 * s, Theme.MUTED, s);
            return;
        }
        float maxName = 0, maxVal = 0;
        for (SegmentStat s : list) {
            maxName = Math.max(maxName, c.textWidth(GridViews.name(s), 1));
            maxVal = Math.max(maxVal, c.textWidth(netText(s), 1));
        }
        float nameW = Math.min(maxName, 80);
        float W = w - 2 * p, H = h - 2 * p;
        int cols = 1;
        float ts = 0;
        boolean twoLine = false;
        for (int cc = 1; cc <= 4; cc++) {
            int rows = (int) Math.ceil(list.size() / (float) cc);
            float rowH = H / rows, colW = W / cc;
            float s1 = Math.min(4f, Math.min(rowH * 0.62f / 8f, colW / (14 + nameW + 6 + maxVal)));
            float s2 = Math.min(4f, Math.min(rowH * 0.36f / 8f, colW / (14 + Math.max(nameW, maxVal))));
            if (s1 > ts * 1.08f) {
                ts = s1;
                cols = cc;
                twoLine = false;
            }
            if (s2 > ts * 1.15f) {
                ts = s2;
                cols = cc;
                twoLine = true;
            }
        }
        int rows = (int) Math.ceil(list.size() / (float) cols);
        float colW = W / cols, rowH = Math.min(H / rows, (twoLine ? 40 : 24) * ts);
        float gap = p * 0.6f;
        for (int i = 0; i < list.size(); i++) {
            SegmentStat s = list.get(i);
            int col = i / rows, row = i % rows;
            float rx = x + p + col * colW, ry = y + p + row * rowH;
            float rw = colW - (col < cols - 1 ? gap : 0);
            if (row % 2 == 0) c.rect(rx, ry, rx + rw, ry + rowH, 0x0FFFFFFF, Canvas.L_PANEL);
            boolean off = GridViews.isOff(s);
            float cy = ry + rowH / 2;
            float indent = Math.min(2, s.depth - 1) * 3 * ts;
            float lr = Math.min(rowH * 0.2f, 3 * ts);
            float lx = rx + indent + 3 * ts + lr * 0.3f;
            Widgets.lamp(c, lx, cy, lr, GridViews.stateColor(s), !off);
            if (off) c.disc(lx, cy, lr * 0.5f, Theme.PANEL, Canvas.L_TEXT);
            c.rect(rx, ry + rowH * 0.15f, rx + Math.max(0.6f, ts * 0.8f), ry + rowH * 0.85f, s.color, Canvas.L_FILL);
            String v = netText(s);
            float nx = rx + indent + 8 * ts + lr;
            int nameCol = off ? Theme.MUTED : Theme.TEXT, valCol = off ? Theme.MUTED : netColor(s);
            if (twoLine) {
                Widgets.Fitted n = Widgets.fitName(c, GridViews.name(s), rx + rw - 2 * ts - nx, ts, ts * 0.7f);
                c.text(n.text(), nx, cy - 9.5f * ts + (ts - n.scale()) * 8, nameCol, n.scale());
                c.text(v + " FE/t", nx, cy + 1.5f * ts, valCol, ts * 0.9f);
            } else {
                float vw = c.textWidth(v, ts);
                c.textRight(v, rx + rw - 2 * ts, cy - 4 * ts, valCol, ts);
                Widgets.Fitted n = Widgets.fitName(c, GridViews.name(s), rx + rw - 2 * ts - vw - 4 * ts - nx, ts, ts * 0.75f);
                c.text(n.text(), nx, cy - 4 * n.scale(), nameCol, n.scale());
            }
        }
    }

    private static String netText(SegmentStat s) {
        float n = Metrics.net(s);
        return (n > 0 ? "+" : "") + Units.compact(n);
    }

    private static int netColor(SegmentStat s) {
        float n = Metrics.net(s);
        return Math.abs(n) < 0.5f ? Theme.TEXT : n > 0 ? Theme.PRODUCTION : Theme.CONSUMPTION;
    }

    // ---------------------------------------------------------------- alerts

    public static List<Alert> alerts(GridSnapshot snap) {
        List<Alert> out = new ArrayList<>();
        SegmentStat root = snap.root();
        if (root == null) return out;
        if (snap.hasController && snap.shedFrom < 5) out.add(new Alert(2, GridViews.t("gridwatch.alert.shedding", snap.shedFrom)));
        float fill = root.fill();
        if (!Float.isNaN(fill) && fill < 10) out.add(new Alert(2, GridViews.t("gridwatch.alert.storage_low", String.format(Locale.ROOT, "%.0f%%", fill))));
        Metrics.Runtime rt = Metrics.runtime(snap, root);
        if (rt.kind() == Metrics.RunKind.EMPTY && rt.seconds() < 1800) out.add(new Alert(1, GridViews.t("gridwatch.alert.empty_soon", Widgets.duration(rt.seconds()))));
        for (SegmentStat s : snap.segments) {
            if (s.isRoot()) continue;
            String n = GridViews.name(s);
            switch (s.state) {
                case SegmentStat.SHED -> out.add(new Alert(1, GridViews.t("gridwatch.alert.shed", n)));
                case SegmentStat.LIMITED -> out.add(new Alert(1, GridViews.t("gridwatch.alert.limited", n)));
                case SegmentStat.RULE_OFF -> out.add(new Alert(0, GridViews.t("gridwatch.alert.rule_off", n)));
                case SegmentStat.REDSTONE_OFF -> out.add(new Alert(0, GridViews.t("gridwatch.alert.redstone_off", n)));
                case SegmentStat.MANUAL_OFF -> out.add(new Alert(0, GridViews.t("gridwatch.alert.manual_off", n)));
                case SegmentStat.FORCED_OFF -> out.add(new Alert(0, GridViews.t("gridwatch.alert.forced_off", n)));
                default -> {
                }
            }
        }
        for (String wv : snap.warnings) {
            out.add(new Alert(wv.startsWith("gridwatch.warning.bypassed") ? 2 : 1, GridViews.warning(wv)));
        }
        if (snap.truncated) out.add(new Alert(0, GridViews.t("gridwatch.warning.truncated")));
        out.sort((a, b) -> b.severity - a.severity);
        return out;
    }

    public static int severityColor(int s) {
        return s >= 2 ? Theme.CONSUMPTION : s == 1 ? Theme.WARN : Theme.STORAGE;
    }

    public static void alerts(Canvas c, ModeContext m, float x, float y, float w, float h) {
        List<Alert> list = alerts(m.snap());
        float p = Math.min(w, h) * 0.06f;
        if (list.isEmpty()) {
            String ok = GridViews.t("gridwatch.alert.ok");
            int active = 0;
            for (SegmentStat s : m.snap().segments) if (!s.isRoot() && !GridViews.isOff(s)) active++;
            String sub = GridViews.t("gridwatch.alert.ok_sub", active);
            boolean wide = w / h > 1.8f;
            float icon = Math.min(h * 0.5f, wide ? w * 0.25f : w * 0.4f);
            float tx, ty, tw;
            if (wide) {
                Widgets.lamp(c, x + p + icon / 2, y + h / 2, icon / 2, Theme.alpha(Theme.PRODUCTION, 0x40), false);
                Widgets.check(c, x + p + icon / 2, y + h / 2, icon * 0.6f, Theme.PRODUCTION);
                tx = x + p * 2 + icon;
                tw = x + w - p - tx;
                float s = Widgets.fitScale(c, ok, tw, h * 0.25f, 6);
                float ss = Math.min(s * 0.55f, Widgets.fitScale(c, sub, tw, h, 3));
                ty = y + h / 2 - (8 * s + 10 * ss) / 2;
                c.text(ok, tx, ty, Theme.PRODUCTION, s);
                c.text(c.fit(sub, tw, ss), tx, ty + 10 * s, Theme.MUTED, ss);
            } else {
                float cy = y + p + icon / 2;
                Widgets.lamp(c, x + w / 2, cy, icon / 2, Theme.alpha(Theme.PRODUCTION, 0x40), false);
                Widgets.check(c, x + w / 2, cy, icon * 0.6f, Theme.PRODUCTION);
                float s = Widgets.fitScale(c, ok, w - 2 * p, h * 0.14f, 6);
                c.textCentered(ok, x + w / 2, cy + icon / 2 + p * 0.6f, Theme.PRODUCTION, s);
                float ss = Math.min(s * 0.6f, Widgets.fitScale(c, sub, w - 2 * p, h, 3));
                c.textCentered(c.fit(sub, w - 2 * p, ss), x + w / 2, cy + icon / 2 + p * 0.6f + 10 * s, Theme.MUTED, ss);
            }
            return;
        }
        float maxW = 0;
        for (Alert a : list) maxW = Math.max(maxW, c.textWidth(a.text, 1));
        float ts = Math.min(3.2f, Math.min((w - 2 * p) / (Math.min(maxW, 150) + 14), (h - 2 * p) / (Math.max(2, list.size()) * 13f)));
        ts = Math.max(ts, Math.min(3.2f, (h - 2 * p) / (6 * 13f)));
        float rowH = 13 * ts;
        int fit = (int) ((h - 2 * p) / rowH + 0.01f);
        int shown = list.size() > fit ? Math.max(1, fit - 1) : list.size();
        for (int i = 0; i < shown; i++) {
            Alert a = list.get(i);
            float ry = y + p + i * rowH;
            int col = severityColor(a.severity);
            c.rect(x + p, ry, x + w - p, ry + rowH - 2 * ts, Theme.alpha(col, 0x22), Canvas.L_PANEL);
            c.rect(x + p, ry, x + p + 1.2f * ts, ry + rowH - 2 * ts, col, Canvas.L_FILL);
            float icy = ry + (rowH - 2 * ts) / 2;
            if (a.severity > 0) Widgets.warnSign(c, x + p + 7 * ts, icy, 8 * ts, col);
            else Widgets.lamp(c, x + p + 7 * ts, icy, 2.6f * ts, col, false);
            c.text(c.fit(a.text, w - 2 * p - 16 * ts, ts), x + p + 13 * ts, icy - 4 * ts, Theme.TEXT, ts);
        }
        if (shown < list.size()) c.text(GridViews.t("gridwatch.alert.more", list.size() - shown), x + p + 13 * ts, y + p + shown * rowH + 2 * ts, Theme.MUTED, ts * 0.85f);
    }

    // ---------------------------------------------------------------- devices

    public static void devices(Canvas c, ModeContext m, float x, float y, float w, float h) {
        SegmentStat f = m.focus();
        int cables = 0;
        for (SegmentStat s : m.snap().segments) if (isInSubtree(m.snap(), s, f)) cables += s.cables;
        int[] n = {f.subProducers, f.subConsumers, f.subStorages, cables};
        String[] labels = {GridViews.t("gridwatch.stat.producers"), GridViews.t("gridwatch.stat.consumers"), GridViews.t("gridwatch.stat.storages"), GridViews.t("gridwatch.devices.cables")};
        int[] cols = {Theme.PRODUCTION, Theme.CONSUMPTION, Theme.STORAGE, Theme.MUTED};
        float a = w / h;
        int gc = a >= 2.4f ? 4 : a >= 0.8f ? 2 : 1;
        int gr = 4 / gc;
        float p = Math.min(w, h) * 0.04f;
        float tw = (w - p * (gc + 1)) / gc, th = (h - p * (gr + 1)) / gr;
        for (int i = 0; i < 4; i++) {
            float tx = x + p + (i % gc) * (tw + p), ty = y + p + (i / gc) * (th + p);
            c.rect(tx, ty, tx + tw, ty + th, Theme.PANEL_HI, Canvas.L_PANEL);
            c.rect(tx, ty + th - Math.max(0.8f, th * 0.05f), tx + tw, ty + th, Theme.alpha(cols[i], 0xA0), Canvas.L_FILL);
            boolean horizontal = tw / th > 1.5f;
            float icon = horizontal ? Math.min(th * 0.55f, tw * 0.3f) : Math.min(th * 0.34f, tw * 0.45f);
            String num = String.valueOf(n[i]);
            if (horizontal) {
                float ix = tx + th * 0.22f, iy = ty + (th - icon) / 2;
                icon(c, i, ix, iy, icon, cols[i]);
                float rx = ix + icon + th * 0.2f, rw = tx + tw - rx - th * 0.15f;
                float ns = Widgets.fitScale(c, num, rw, th * 0.45f, 20);
                float ls = Math.min(ns * 0.4f, Widgets.fitScale(c, labels[i], rw, th, 4));
                float by = ty + (th - 8 * ns - 10 * ls) / 2;
                c.text(num, rx, by, Theme.TEXT, ns);
                c.text(c.fit(labels[i], rw, ls), rx, by + 9 * ns + ls, Theme.MUTED, ls);
            } else {
                float iy = ty + th * 0.1f;
                icon(c, i, tx + (tw - icon) / 2, iy, icon, cols[i]);
                float ns = Widgets.fitScale(c, num, tw * 0.85f, th * 0.3f, 20);
                float ls = Math.min(ns * 0.45f, Widgets.fitScale(c, labels[i], tw * 0.9f, th, 4));
                c.textCentered(num, tx + tw / 2, iy + icon + th * 0.06f, Theme.TEXT, ns);
                c.textCentered(c.fit(labels[i], tw * 0.92f, ls), tx + tw / 2, ty + th - th * 0.08f - 9 * ls, Theme.MUTED, ls);
            }
        }
    }

    private static void icon(Canvas c, int kind, float x, float y, float s, int col) {
        if (kind == 3) Widgets.cable(c, x, y, s, col);
        else MapView.glyph(c, kind, x, y, s, col);
    }

    private static boolean isInSubtree(GridSnapshot snap, SegmentStat s, SegmentStat top) {
        for (int guard = 0; s != null && guard < 64; guard++) {
            if (s.id == top.id) return true;
            if (s.isRoot()) return false;
            s = snap.segment(s.parentId);
        }
        return false;
    }

    // ---------------------------------------------------------------- top consumers

    public static void topConsumers(Canvas c, ModeContext m, float x, float y, float w, float h) {
        List<DeviceStat> list = m.snap().devices.stream().filter(d -> d.in() > 0).toList();
        float p = Math.min(w, h) * 0.05f;
        if (list.isEmpty()) {
            String t = GridViews.t("gridwatch.top.none");
            float s = Widgets.fitScale(c, t, w - 2 * p, h * 0.12f, 3);
            c.textCentered(t, x + w / 2, y + h / 2 - 4 * s, Theme.MUTED, s);
            return;
        }
        float minRow = Math.max(12, h / 9);
        int n = Math.max(1, Math.min(list.size(), (int) ((h - 2 * p) / minRow)));
        float rowH = (h - 2 * p) / Math.max(n, 3);
        float ts = Math.min(rowH * 0.42f / 8f, (w - 2 * p) / 150f * 1.6f);
        float max = list.get(0).in();
        for (int i = 0; i < n; i++) {
            DeviceStat d = list.get(i);
            float ry = y + p + i * rowH;
            String rank = (i + 1) + ".";
            String val = Units.rate(d.in());
            float vw = c.textWidth(val, ts);
            c.text(rank, x + p, ry + 1 * ts, i == 0 ? Theme.ACCENT : Theme.MUTED, ts);
            float nx = x + p + c.textWidth("8.", ts) + 4 * ts;
            c.text(c.fit(MonitorScreen.blockName(d.blockId()), x + w - p - vw - 4 * ts - nx, ts), nx, ry + 1 * ts, Theme.TEXT, ts);
            c.textRight(val, x + w - p, ry + 1 * ts, Theme.CONSUMPTION, ts);
            Widgets.bar(c, nx, ry + 10.5f * ts, x + w - p - nx, Math.max(0.8f, rowH * 0.14f), d.in() / max, Theme.alpha(Theme.CONSUMPTION, 0xC0));
        }
    }
}
