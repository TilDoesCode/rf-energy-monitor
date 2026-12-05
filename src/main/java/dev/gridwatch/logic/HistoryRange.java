package dev.gridwatch.logic;

public enum HistoryRange {
    MINUTES_5(1, 300),
    HOUR_1(10, 360),
    HOURS_24(240, 360);

    public final int secondsPerPoint;
    public final int points;

    HistoryRange(int secondsPerPoint, int points) {
        this.secondsPerPoint = secondsPerPoint;
        this.points = points;
    }

    public static HistoryRange byId(int id) {
        HistoryRange[] v = values();
        return v[Math.floorMod(id, v.length)];
    }
}
