package dev.gridwatch.data;

/** Wall display modes. Ordinals are saved in NBT: only ever append. */
public enum DisplayView {
    OVERVIEW(3, 2, Kind.GRID),
    POWER_GRAPH(3, 2, Kind.FOCUS_RANGE),
    STORAGE_GRAPH(3, 2, Kind.FOCUS_RANGE),
    MAP(4, 3, Kind.GRID),
    RANKING(2, 2, Kind.GRID),
    SUBNET(3, 2, Kind.FOCUS_RANGE),
    BIG_VALUE(1, 1, Kind.METRIC),
    VALUE_TREND(2, 1, Kind.METRIC),
    TANK(1, 1, Kind.FOCUS),
    BALANCE(2, 1, Kind.FOCUS),
    RUNTIME(1, 1, Kind.FOCUS),
    STATUS_BOARD(1, 2, Kind.GRID),
    ALERTS(2, 1, Kind.GRID),
    DEVICES(2, 1, Kind.FOCUS),
    TOP_CONSUMERS(2, 2, Kind.FOCUS),
    DASHBOARD(1, 1, Kind.FOCUS_RANGE),
    CAROUSEL(1, 1, Kind.CAROUSEL);

    public enum Kind { GRID, FOCUS, FOCUS_RANGE, METRIC, CAROUSEL }

    public final int recW, recH;
    public final Kind kind;

    DisplayView(int recW, int recH, Kind kind) {
        this.recW = recW;
        this.recH = recH;
        this.kind = kind;
    }

    public static DisplayView byId(int id) {
        DisplayView[] v = values();
        return id >= 0 && id < v.length ? v[id] : OVERVIEW;
    }

    public String key() {
        return "gridwatch.view." + name().toLowerCase(java.util.Locale.ROOT);
    }

    public boolean usesFocus() {
        return kind != Kind.GRID;
    }

    public boolean usesRange() {
        return kind == Kind.FOCUS_RANGE || kind == Kind.METRIC || kind == Kind.CAROUSEL;
    }

    public boolean usesMetric() {
        return kind == Kind.METRIC || this == DASHBOARD || this == CAROUSEL;
    }

    /** Value-style modes keep the whole face for themselves unless the display is large. */
    public boolean compact() {
        return kind == Kind.METRIC || kind == Kind.FOCUS || this == CAROUSEL;
    }

    public boolean fits(int w, int h) {
        return w >= recW && h >= recH;
    }
}
