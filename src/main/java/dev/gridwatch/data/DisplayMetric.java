package dev.gridwatch.data;

/** Number shown by the big-value style display modes. */
public enum DisplayMetric {
    NET, PRODUCTION, CONSUMPTION, STORED, FILL, FLOW, INFLOW, OUTFLOW;

    public static DisplayMetric byId(int id) {
        DisplayMetric[] v = values();
        return id >= 0 && id < v.length ? v[id] : NET;
    }

    public String key() {
        return "gridwatch.metric." + name().toLowerCase(java.util.Locale.ROOT);
    }

    public boolean isRate() {
        return this != STORED && this != FILL;
    }
}
