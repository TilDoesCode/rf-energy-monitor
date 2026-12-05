package dev.gridwatch.client;

import net.minecraft.client.gui.Font;

/** Minimal 2D drawing surface shared by screens (GUI) and in-world displays. */
public abstract class Canvas {
    public static final int L_BG = 0, L_PANEL = 1, L_FILL = 2, L_LINE = 3, L_MARK = 4, L_TEXT = 5;

    protected final Font font;

    protected Canvas(Font font) {
        this.font = font;
    }

    public Font font() {
        return font;
    }

    /** Four corners in drawing order (any winding). */
    public abstract void quad(float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int argb, int layer);

    public abstract void text(String s, float x, float y, int argb, float scale);

    public void rect(float x0, float y0, float x1, float y1, int argb, int layer) {
        if (x1 <= x0 || y1 <= y0) return;
        quad(x0, y0, x0, y1, x1, y1, x1, y0, argb, layer);
    }

    public void frame(float x0, float y0, float x1, float y1, float w, int argb, int layer) {
        rect(x0, y0, x1, y0 + w, argb, layer);
        rect(x0, y1 - w, x1, y1, argb, layer);
        rect(x0, y0 + w, x0 + w, y1 - w, argb, layer);
        rect(x1 - w, y0 + w, x1, y1 - w, argb, layer);
    }

    public void line(float x0, float y0, float x1, float y1, float w, int argb, int layer) {
        float dx = x1 - x0, dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-4f) return;
        float nx = -dy / len * w / 2, ny = dx / len * w / 2;
        quad(x0 + nx, y0 + ny, x0 - nx, y0 - ny, x1 - nx, y1 - ny, x1 + nx, y1 + ny, argb, layer);
    }

    public void disc(float cx, float cy, float r, int argb, int layer) {
        int seg = Math.max(12, Math.min(48, (int) (r * 1.5f)));
        for (int i = 0; i < seg; i += 2) {
            double a0 = Math.PI * 2 * i / seg, a1 = Math.PI * 2 * (i + 1) / seg, a2 = Math.PI * 2 * (i + 2) / seg;
            quad(cx, cy, cx + (float) Math.cos(a0) * r, cy + (float) Math.sin(a0) * r,
                    cx + (float) Math.cos(a1) * r, cy + (float) Math.sin(a1) * r,
                    cx + (float) Math.cos(a2) * r, cy + (float) Math.sin(a2) * r, argb, layer);
        }
    }

    public void ring(float cx, float cy, float r, float w, int argb, int layer, float fromFrac, float toFrac) {
        int seg = Math.max(16, Math.min(64, (int) (r * 2)));
        float r0 = r - w / 2, r1 = r + w / 2;
        int steps = Math.max(1, (int) Math.ceil(seg * (toFrac - fromFrac)));
        for (int i = 0; i < steps; i++) {
            double a0 = -Math.PI / 2 + Math.PI * 2 * (fromFrac + (toFrac - fromFrac) * i / steps);
            double a1 = -Math.PI / 2 + Math.PI * 2 * (fromFrac + (toFrac - fromFrac) * (i + 1) / steps);
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            quad(cx + c0 * r0, cy + s0 * r0, cx + c0 * r1, cy + s0 * r1, cx + c1 * r1, cy + s1 * r1, cx + c1 * r0, cy + s1 * r0, argb, layer);
        }
    }

    public float textWidth(String s, float scale) {
        return font.width(s) * scale;
    }

    public void textCentered(String s, float cx, float y, int argb, float scale) {
        text(s, cx - textWidth(s, scale) / 2, y, argb, scale);
    }

    public void textRight(String s, float right, float y, int argb, float scale) {
        text(s, right - textWidth(s, scale), y, argb, scale);
    }

    /** Shortens the string with an ellipsis to fit the width. */
    public String fit(String s, float maxWidth, float scale) {
        if (textWidth(s, scale) <= maxWidth) return s;
        String e = "…";
        while (!s.isEmpty() && textWidth(s + e, scale) > maxWidth) s = s.substring(0, s.length() - 1);
        return s + e;
    }
}
