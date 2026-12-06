package dev.gridwatch.client.view;

import dev.gridwatch.client.Theme;
import dev.gridwatch.data.DisplayMetric;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.logic.Units;

import java.util.Locale;

/** Derived numbers for the display modes: metric values, history series, trends and runtime. */
public final class Metrics {
    public enum RunKind { EMPTY, FULL, STABLE, NONE, IS_FULL, IS_EMPTY }

    public record Runtime(RunKind kind, double seconds, float net) {
    }

    private Metrics() {
    }

    public static float net(SegmentStat s) {
        return s.net();
    }

    public static double value(SegmentStat s, DisplayMetric m) {
        return switch (m) {
            case NET -> net(s);
            case PRODUCTION -> s.production;
            case CONSUMPTION -> s.consumption;
            case STORED -> s.stored;
            case FILL -> s.capacity > 0 ? s.fill() : Double.NaN;
            case FLOW -> s.flowIn - s.flowOut;
            case INFLOW -> s.flowIn;
            case OUTFLOW -> s.flowOut;
        };
    }

    /** History of the focused segment for that metric (oldest first). */
    public static float[] series(GridSnapshot snap, SegmentStat s, DisplayMetric m) {
        return switch (m) {
            case NET -> net(snap);
            case PRODUCTION -> snap.production;
            case CONSUMPTION -> snap.consumption;
            case FILL -> clampFill(snap.fill);
            case STORED -> {
                float[] f = clampFill(snap.fill);
                for (int i = 0; i < f.length; i++) f[i] = (float) (f[i] / 100.0 * s.capacity);
                yield f;
            }
            case FLOW -> snap.flow;
            case INFLOW -> snap.inflow;
            case OUTFLOW -> snap.outflow;
        };
    }

    /** production + inflow - consumption - outflow per history point. */
    private static float[] net(GridSnapshot snap) {
        float[] r = diff(snap.production, snap.consumption);
        int n = Math.min(r.length, snap.flow.length);
        for (int i = 0; i < n; i++) r[r.length - n + i] += snap.flow[snap.flow.length - n + i];
        return r;
    }

    private static float[] diff(float[] a, float[] b) {
        int n = Math.min(a.length, b.length);
        float[] r = new float[n];
        for (int i = 0; i < n; i++) r[i] = a[a.length - n + i] - b[b.length - n + i];
        return r;
    }

    private static float[] clampFill(float[] f) {
        float[] r = f.clone();
        for (int i = 0; i < r.length; i++) r[i] = Math.max(0, r[i]);
        return r;
    }

    public static String number(DisplayMetric m, double v) {
        if (Double.isNaN(v)) return "—";
        if (m == DisplayMetric.FILL) return String.format(Locale.ROOT, v >= 99.95 || v < 10 ? "%.1f" : "%.0f", v);
        String n = Units.compact(v);
        return m == DisplayMetric.NET || m == DisplayMetric.FLOW ? (v > 0 ? "+" : "") + n : n;
    }

    public static String unit(DisplayMetric m) {
        return switch (m) {
            case STORED -> "FE";
            case FILL -> "%";
            default -> "FE/t";
        };
    }

    public static int color(DisplayMetric m, double v) {
        return switch (m) {
            case NET, FLOW -> Math.abs(v) < 0.5 ? Theme.TEXT : v > 0 ? Theme.PRODUCTION : Theme.CONSUMPTION;
            case PRODUCTION -> Theme.PRODUCTION;
            case CONSUMPTION -> Theme.CONSUMPTION;
            case STORED, FILL -> fillColor(m == DisplayMetric.FILL ? (float) v : Float.NaN);
            case INFLOW -> Theme.INFLOW;
            case OUTFLOW -> Theme.OUTFLOW;
        };
    }

    public static int fillColor(float pct) {
        if (Float.isNaN(pct)) return Theme.STORAGE;
        return pct < 10 ? Theme.CONSUMPTION : pct < 25 ? Theme.WARN : Theme.STORAGE;
    }

    /** 1 rising, -1 falling, 0 flat — recent average against the one before it. */
    public static int trend(float[] s) {
        int n = s.length;
        if (n < 6) return 0;
        int k = Math.max(3, Math.min(30, n / 6));
        float a = avg(s, n - k, n), b = avg(s, Math.max(0, n - 2 * k), n - k);
        float scale = 0;
        for (float v : s) scale = Math.max(scale, Math.abs(v));
        if (scale <= 0 || Math.abs(a - b) < scale * 0.03f) return 0;
        return a > b ? 1 : -1;
    }

    private static float avg(float[] s, int from, int to) {
        float sum = 0;
        for (int i = from; i < to; i++) sum += s[i];
        return to > from ? sum / (to - from) : 0;
    }

    public static float[] minMax(float[] s) {
        float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
        for (float v : s) {
            min = Math.min(min, v);
            max = Math.max(max, v);
        }
        return s.length == 0 ? new float[]{0, 0} : new float[]{min, max};
    }

    /** Time until the storage of s runs empty or full, from the smoothed net power. */
    public static Runtime runtime(GridSnapshot snap, SegmentStat s) {
        if (s.capacity <= 0) return new Runtime(RunKind.NONE, 0, 0);
        float net = net(s);
        float[] hist = diff(snap.production, snap.consumption);
        if (hist.length >= 3 && snap.focusId == s.id) net = avg(hist, Math.max(0, hist.length - 10), hist.length);
        double fe = net * 20.0;
        double fill = s.stored / (double) s.capacity;
        if (Math.abs(net) < Math.max(0.5, s.capacity * 1e-7)) {
            if (fill >= 0.999) return new Runtime(RunKind.IS_FULL, 0, net);
            return new Runtime(RunKind.STABLE, 0, net);
        }
        if (net > 0) {
            if (fill >= 0.999) return new Runtime(RunKind.IS_FULL, 0, net);
            return new Runtime(RunKind.FULL, (s.capacity - s.stored) / fe, net);
        }
        if (s.stored <= 0) return new Runtime(RunKind.IS_EMPTY, 0, net);
        return new Runtime(RunKind.EMPTY, s.stored / -fe, net);
    }
}
