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
        return s.subProduction - s.subConsumption;
    }

    public static double value(SegmentStat s, DisplayMetric m) {
        return switch (m) {
            case NET -> net(s);
            case PRODUCTION -> s.subProduction;
            case CONSUMPTION -> s.subConsumption;
            case STORED -> s.subStored;
            case FILL -> s.subCapacity > 0 ? s.subFill() : Double.NaN;
            case FLOW -> s.isRoot() ? net(s) : s.flowIn - s.flowOut;
        };
    }

    /** History of the focused segment for that metric (oldest first). */
    public static float[] series(GridSnapshot snap, SegmentStat s, DisplayMetric m) {
        return switch (m) {
            case NET -> diff(snap.production, snap.consumption);
            case PRODUCTION -> snap.production;
            case CONSUMPTION -> snap.consumption;
            case FILL -> clampFill(snap.fill);
            case STORED -> {
                float[] f = clampFill(snap.fill);
                for (int i = 0; i < f.length; i++) f[i] = (float) (f[i] / 100.0 * s.subCapacity);
                yield f;
            }
            case FLOW -> s.isRoot() ? diff(snap.production, snap.consumption) : snap.flow;
        };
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
        if (s.subCapacity <= 0) return new Runtime(RunKind.NONE, 0, 0);
        float net = net(s);
        float[] hist = diff(snap.production, snap.consumption);
        if (hist.length >= 3 && snap.focusId == s.id) net = avg(hist, Math.max(0, hist.length - 10), hist.length);
        double fe = net * 20.0;
        double fill = s.subStored / (double) s.subCapacity;
        if (Math.abs(net) < Math.max(0.5, s.subCapacity * 1e-7)) {
            if (fill >= 0.999) return new Runtime(RunKind.IS_FULL, 0, net);
            return new Runtime(RunKind.STABLE, 0, net);
        }
        if (net > 0) {
            if (fill >= 0.999) return new Runtime(RunKind.IS_FULL, 0, net);
            return new Runtime(RunKind.FULL, (s.subCapacity - s.subStored) / fe, net);
        }
        if (s.subStored <= 0) return new Runtime(RunKind.IS_EMPTY, 0, net);
        return new Runtime(RunKind.EMPTY, s.subStored / -fe, net);
    }
}
