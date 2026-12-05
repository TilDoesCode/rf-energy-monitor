package dev.gridwatch.logic;

import java.util.Locale;

public final class Units {
    private Units() {
    }

    public static String energy(double fe) {
        return compact(fe) + " FE";
    }

    public static String rate(double fePerTick) {
        return compact(fePerTick) + " FE/t";
    }

    public static String compact(double v) {
        double a = Math.abs(v);
        String[] suffix = {"", "k", "M", "G", "T", "P"};
        int i = 0;
        while (a >= 1000 && i < suffix.length - 1) {
            a /= 1000;
            v /= 1000;
            i++;
        }
        if (i == 0) return a >= 100 || v == Math.rint(v) ? String.format(Locale.ROOT, "%.0f", v) : String.format(Locale.ROOT, "%.1f", v);
        return String.format(Locale.ROOT, a >= 100 ? "%.0f%s" : a >= 10 ? "%.1f%s" : "%.2f%s", v, suffix[i]);
    }
}
