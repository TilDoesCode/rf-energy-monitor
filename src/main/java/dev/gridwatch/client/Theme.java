package dev.gridwatch.client;

public final class Theme {
    public static final int BG = 0xF00C1015;
    public static final int PANEL = 0xFF141A21;
    public static final int PANEL_HI = 0xFF1B232C;
    public static final int BORDER = 0xFF2B3540;
    public static final int GRID = 0x332B3540;
    public static final int TEXT = 0xFFE6EAF0;
    public static final int MUTED = 0xFF8A94A3;
    public static final int ACCENT = 0xFFE8892B;
    public static final int PRODUCTION = 0xFF59C26B;
    public static final int CONSUMPTION = 0xFFE0645A;
    public static final int STORAGE = 0xFF3FA7D6;
    public static final int FLOW = 0xFFC9A0F0;
    public static final int INFLOW = 0xFF4FD6C2;
    public static final int OUTFLOW = 0xFFC9A0F0;
    public static final int WARN = 0xFFE8C14A;
    public static final int OFF = 0xFFB04848;

    private Theme() {
    }

    public static int alpha(int argb, int a) {
        return (argb & 0x00FFFFFF) | (a << 24);
    }

    public static int mix(int a, int b, float t) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }
}
