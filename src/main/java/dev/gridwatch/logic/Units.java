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

    /** Parses "820", "1.2k", "1,2 k", "5M", "300 FE/t" into a number; returns -1 when the text is not a valid non-negative amount. */
    public static double parse(String text) {
        if (text == null) return -1;
        String t = text.trim().replace(" ", "").replace(',', '.');
        String low = t.toLowerCase(Locale.ROOT);
        for (String unit : new String[]{"fe/t", "rf/t", "fe", "rf", "/t"}) {
            if (low.endsWith(unit)) {
                t = t.substring(0, t.length() - unit.length());
                low = low.substring(0, low.length() - unit.length());
                break;
            }
        }
        if (t.isEmpty()) return -1;
        double mul = 1;
        char last = low.charAt(low.length() - 1);
        int idx = "kmgt".indexOf(last);
        if (idx >= 0) {
            mul = Math.pow(1000, idx + 1);
            t = t.substring(0, t.length() - 1);
        }
        try {
            double v = Double.parseDouble(t) * mul;
            return Double.isFinite(v) && v >= 0 ? v : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
