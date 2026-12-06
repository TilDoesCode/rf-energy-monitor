package dev.gridwatch.client.view;

import dev.gridwatch.client.Canvas;
import dev.gridwatch.client.GridViews;
import dev.gridwatch.client.Theme;
import dev.gridwatch.logic.Units;

/** Small drawing building blocks shared by the map and the display modes. */
public final class Widgets {
    public static final float LINE = 9f;

    private Widgets() {
    }

    public record Fitted(String text, float scale) {
    }

    /** Largest scale (≤ max) at which s fits into maxW × maxH. */
    public static float fitScale(Canvas c, String s, float maxW, float maxH, float max) {
        float tw = Math.max(1, c.textWidth(s, 1));
        return Math.max(0.05f, Math.min(max, Math.min(maxW / tw, maxH / 8f)));
    }

    /** Shrinks down to minScale first, then ellipsises. */
    public static Fitted fitName(Canvas c, String s, float maxW, float scale, float minScale) {
        float tw = c.textWidth(s, 1);
        if (tw * scale <= maxW) return new Fitted(s, scale);
        float k = Math.max(minScale, maxW / Math.max(1, tw));
        return new Fitted(c.fit(s, maxW, k), k);
    }

    public static void triangle(Canvas c, float x1, float y1, float x2, float y2, float x3, float y3, int argb, int layer) {
        c.quad(x1, y1, x2, y2, x3, y3, x3, y3, argb, layer);
    }

    /** Up (dir 1), down (-1) or flat (0) marker centred at cx, cy. */
    public static void trendArrow(Canvas c, float cx, float cy, float size, int dir, int argb, int layer) {
        float h = size / 2;
        if (dir > 0) triangle(c, cx - h, cy + h * 0.6f, cx, cy - h * 0.8f, cx + h, cy + h * 0.6f, argb, layer);
        else if (dir < 0) triangle(c, cx - h, cy - h * 0.6f, cx + h, cy - h * 0.6f, cx, cy + h * 0.8f, argb, layer);
        else c.rect(cx - h, cy - size * 0.1f, cx + h, cy + size * 0.1f, argb, layer);
    }

    public static void panel(Canvas c, float x, float y, float w, float h, float border) {
        c.rect(x, y, x + w, y + h, Theme.PANEL, Canvas.L_PANEL);
        if (border > 0) c.frame(x, y, x + w, y + h, border, Theme.BORDER, Canvas.L_PANEL);
    }

    public static void bar(Canvas c, float x, float y, float w, float h, float frac, int argb) {
        c.rect(x, y, x + w, y + h, Theme.PANEL_HI, Canvas.L_FILL);
        float f = Math.max(0, Math.min(1, frac));
        if (f > 0) c.rect(x, y, x + Math.max(h * 0.3f, w * f), y + h, argb, Canvas.L_LINE);
    }

    public static void lamp(Canvas c, float cx, float cy, float r, int argb, boolean glow) {
        if (glow) c.disc(cx, cy, r * 1.8f, Theme.alpha(argb, 0x38), Canvas.L_LINE);
        c.disc(cx, cy, r, argb, Canvas.L_MARK);
    }

    /** Coloured state pill; returns its width. */
    public static float pill(Canvas c, String text, float x, float y, float scale, int argb) {
        float w = c.textWidth(text, scale) + 6 * scale;
        float h = 9 * scale;
        c.rect(x, y, x + w, y + h, Theme.alpha(argb, 0x40), Canvas.L_LINE);
        c.rect(x, y, x + 1.2f * scale, y + h, argb, Canvas.L_MARK);
        c.text(text, x + 3.5f * scale, y + 1 * scale, argb, scale);
        return w;
    }

    public static void dashed(Canvas c, float x0, float y0, float x1, float y1, float w, float dash, int argb, int layer) {
        float len = (float) Math.hypot(x1 - x0, y1 - y0);
        if (len < 1e-3f) return;
        float dx = (x1 - x0) / len, dy = (y1 - y0) / len;
        for (float d = 0; d < len; d += dash * 2) {
            float e = Math.min(len, d + dash);
            c.line(x0 + dx * d, y0 + dy * d, x0 + dx * e, y0 + dy * e, w, argb, layer);
        }
    }

    /** Line chart with area fill; returns nothing when there is too little data. */
    public static void sparkline(Canvas c, float[] data, float x, float y, float w, float h, int argb, float min, float max, float lineW) {
        int n = data.length;
        if (n < 2 || max <= min) return;
        float span = max - min;
        float zero = y + h * Math.max(0, Math.min(1, max / span));
        float lx = 0, ly = 0;
        for (int i = 0; i < n; i++) {
            float vx = x + w * i / (n - 1f);
            float vy = y + h * (max - Math.max(min, Math.min(max, data[i]))) / span;
            if (i > 0) {
                c.quad(lx, zero, lx, ly, vx, vy, vx, zero, Theme.alpha(argb, 0x40), Canvas.L_FILL);
                c.line(lx, ly, vx, vy, lineW, argb, Canvas.L_LINE);
            }
            lx = vx;
            ly = vy;
        }
        c.disc(lx, ly, lineW * 1.4f, argb, Canvas.L_MARK);
    }

    /** Crosshair and value tooltip over a sparkline drawn with {@link #sparkline} while the mouse is over it. */
    public static void sparklineHover(Canvas c, float[] data, float x, float y, float w, float h, float min, float max, String label, int argb,
                                      dev.gridwatch.logic.HistoryRange range) {
        float mx = GridViews.hoverX, my = GridViews.hoverY;
        int n = data.length;
        if (Float.isNaN(mx) || n < 2 || max <= min || mx < x || mx > x + w || my < y || my > y + h) return;
        int i = Math.round((mx - x) / w * (n - 1));
        float vx = x + w * i / (n - 1f);
        float vy = y + h * (max - Math.max(min, Math.min(max, data[i]))) / (max - min);
        c.rect(vx - 0.4f, y, vx + 0.4f, y + h, Theme.alpha(Theme.TEXT, 0x90), Canvas.L_MARK);
        c.disc(vx, vy, 1.8f, argb, Canvas.L_TEXT);
        int ago = (n - 1 - i) * range.secondsPerPoint;
        String[] lines = {ago == 0 ? GridViews.t("gridwatch.range.now") : GridViews.t("gridwatch.graph.ago", GridViews.duration(ago)),
                label + ": " + Units.rate(data[i])};
        float tw = Math.max(c.textWidth(lines[0], 0.6f), c.textWidth(lines[1], 0.6f));
        float bw = tw + 6, bh = 17;
        float bx = vx + 4 + bw > x + w ? vx - 4 - bw : vx + 4;
        float by = Math.max(y - bh, my - bh - 2);
        c.rect(bx, by, bx + bw, by + bh, 0xF0101418, Canvas.L_TEXT);
        c.frame(bx, by, bx + bw, by + bh, 0.6f, Theme.BORDER, Canvas.L_TEXT);
        c.text(lines[0], bx + 3, by + 2, Theme.MUTED, 0.6f);
        c.text(lines[1], bx + 3, by + 9, argb, 0.6f);
    }

    public static void battery(Canvas c, float x, float y, float w, float h, int argb) {
        float t = Math.max(0.6f, h * 0.12f);
        c.rect(x + w * 0.3f, y, x + w * 0.7f, y + h * 0.12f, argb, Canvas.L_MARK);
        c.frame(x, y + h * 0.12f, x + w, y + h, t, argb, Canvas.L_MARK);
        c.rect(x + t * 2, y + h * 0.5f, x + w - t * 2, y + h - t * 2, argb, Canvas.L_MARK);
    }

    /** Lightning bolt glyph used for producers. */
    public static void bolt(Canvas c, float x, float y, float w, float h, int argb) {
        triangle(c, x + w * 0.62f, y, x + w * 0.1f, y + h * 0.58f, x + w * 0.55f, y + h * 0.58f, argb, Canvas.L_MARK);
        triangle(c, x + w * 0.45f, y + h * 0.42f, x + w * 0.9f, y + h * 0.42f, x + w * 0.38f, y + h, argb, Canvas.L_MARK);
    }

    /** Gear-like glyph used for consumers. */
    public static void machine(Canvas c, float x, float y, float s, int argb) {
        float cx = x + s / 2, cy = y + s / 2;
        for (int i = 0; i < 4; i++) {
            double a = Math.PI / 4 * i;
            float dx = (float) Math.cos(a) * s * 0.5f, dy = (float) Math.sin(a) * s * 0.5f;
            c.line(cx - dx, cy - dy, cx + dx, cy + dy, s * 0.22f, argb, Canvas.L_MARK);
        }
        c.disc(cx, cy, s * 0.34f, argb, Canvas.L_MARK);
        c.disc(cx, cy, s * 0.14f, Theme.PANEL, Canvas.L_TEXT);
    }

    public static void cable(Canvas c, float x, float y, float s, int argb) {
        c.line(x, y + s * 0.75f, x + s, y + s * 0.25f, s * 0.16f, argb, Canvas.L_MARK);
        c.disc(x + s * 0.12f, y + s * 0.7f, s * 0.16f, argb, Canvas.L_MARK);
        c.disc(x + s * 0.88f, y + s * 0.3f, s * 0.16f, argb, Canvas.L_MARK);
    }

    public static void check(Canvas c, float cx, float cy, float s, int argb) {
        float w = s * 0.16f;
        c.line(cx - s * 0.4f, cy, cx - s * 0.1f, cy + s * 0.3f, w, argb, Canvas.L_MARK);
        c.line(cx - s * 0.15f, cy + s * 0.32f, cx + s * 0.42f, cy - s * 0.32f, w, argb, Canvas.L_MARK);
    }

    public static void warnSign(Canvas c, float cx, float cy, float s, int argb) {
        triangle(c, cx, cy - s * 0.5f, cx - s * 0.55f, cy + s * 0.45f, cx + s * 0.55f, cy + s * 0.45f, argb, Canvas.L_MARK);
        c.rect(cx - s * 0.06f, cy - s * 0.18f, cx + s * 0.06f, cy + s * 0.14f, Theme.PANEL, Canvas.L_TEXT);
        c.rect(cx - s * 0.06f, cy + s * 0.22f, cx + s * 0.06f, cy + s * 0.34f, Theme.PANEL, Canvas.L_TEXT);
    }

    public static java.util.List<String> wrap(Canvas c, String text, float maxW, float scale) {
        java.util.List<String> out = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && c.textWidth(next, scale) > maxW) {
                out.add(line.toString());
                line = new StringBuilder(word);
            } else line = new StringBuilder(next);
        }
        if (!line.isEmpty()) out.add(line.toString());
        return out;
    }

    public static String duration(double seconds) {
        long s = Math.max(0, Math.round(seconds));
        if (s < 60) return "<1m";
        long m = s / 60, h = m / 60, d = h / 24;
        if (d >= 100) return ">99d";
        if (d > 0) return d + "d " + (h % 24) + "h";
        if (h > 0) return h + "h " + (m % 60) + "m";
        return m + "m";
    }
}
