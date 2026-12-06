package dev.gridwatch.client;

/** Three-way segmented switch Auto | On | Off with fixed segment widths. */
public final class OverrideSwitch {
    public static final float SEG_W = 30, H = 14;
    private static final String[] KEYS = {"gridwatch.override.auto", "gridwatch.override.on", "gridwatch.override.off"};
    private static final int[] COLORS = {Theme.STORAGE, Theme.PRODUCTION, Theme.OFF};

    private OverrideSwitch() {
    }

    public static float width() {
        return SEG_W * 3;
    }

    /** Draws the switch with its right edge at {@code right}; returns the hit rectangles {x, y, w, h} per mode. */
    public static float[][] draw(Canvas c, float right, float y, int mode, int mx, int my) {
        float x0 = right - width();
        float[][] hits = new float[3][];
        c.rect(x0, y, right, y + H, Theme.PANEL_HI, Canvas.L_FILL);
        c.frame(x0, y, right, y + H, 1, Theme.BORDER, Canvas.L_LINE);
        for (int i = 0; i < 3; i++) {
            float sx = x0 + i * SEG_W;
            hits[i] = new float[]{sx, y, SEG_W, H};
            boolean active = i == mode, hover = mx >= sx && mx < sx + SEG_W && my >= y && my < y + H;
            if (active) c.rect(sx + 1, y + 1, sx + SEG_W - 1, y + H - 1, Theme.alpha(COLORS[i], 0xC0), Canvas.L_LINE);
            else if (hover) c.rect(sx + 1, y + 1, sx + SEG_W - 1, y + H - 1, Theme.alpha(Theme.TEXT, 0x20), Canvas.L_LINE);
            String label = GridViews.t(KEYS[i]);
            float s = Math.min(0.75f, (SEG_W - 4) / Math.max(1, c.textWidth(label, 1)));
            c.textCentered(label, sx + SEG_W / 2, y + (H - 8 * s) / 2, active ? 0xFF0C1015 : hover ? Theme.TEXT : Theme.MUTED, s);
        }
        return hits;
    }

    public static int hit(float[][] hits, double mx, double my) {
        if (hits == null) return -1;
        for (int i = 0; i < hits.length; i++) {
            float[] r = hits[i];
            if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) return i;
        }
        return -1;
    }
}
