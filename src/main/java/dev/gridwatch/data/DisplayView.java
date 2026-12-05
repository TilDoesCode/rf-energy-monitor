package dev.gridwatch.data;

public enum DisplayView {
    OVERVIEW, POWER_GRAPH, STORAGE_GRAPH, MAP, RANKING, SUBNET;

    public static DisplayView byId(int id) {
        DisplayView[] v = values();
        return id >= 0 && id < v.length ? v[id] : OVERVIEW;
    }

    public String key() {
        return "gridwatch.view." + name().toLowerCase(java.util.Locale.ROOT);
    }
}
