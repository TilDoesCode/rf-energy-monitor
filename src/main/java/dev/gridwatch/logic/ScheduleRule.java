package dev.gridwatch.logic;

/** A switching condition for one subnet, evaluated by the controller. */
public record ScheduleRule(Mode mode, int a, int b, boolean invert) {
    public static final ScheduleRule ALWAYS = new ScheduleRule(Mode.ALWAYS, 0, 0, false);

    public enum Mode {
        ALWAYS, NEVER, REDSTONE, GAME_TIME, REAL_TIME, STORAGE_ABOVE, STORAGE_BELOW;

        public static Mode byId(int id) {
            Mode[] v = values();
            return id >= 0 && id < v.length ? v[id] : ALWAYS;
        }
    }

    /**
     * @param redstone redstone power at the partition (0..15)
     * @param dayTime in-game time of day 0..23999 (0 = 06:00)
     * @param realMinute real-world minute of day 0..1439
     * @param fillPercent grid storage fill, NaN when no storage
     */
    public boolean evaluate(int redstone, long dayTime, int realMinute, double fillPercent) {
        boolean r = switch (mode) {
            case ALWAYS -> true;
            case NEVER -> false;
            case REDSTONE -> redstone > 0;
            case GAME_TIME -> inWindow(gameMinute(dayTime), a, b);
            case REAL_TIME -> inWindow(realMinute, a, b);
            case STORAGE_ABOVE -> !Double.isNaN(fillPercent) && fillPercent >= a;
            case STORAGE_BELOW -> !Double.isNaN(fillPercent) && fillPercent <= a;
        };
        return mode == Mode.ALWAYS || mode == Mode.NEVER ? r : r != invert;
    }

    /** Converts in-game day ticks to a clock minute (0 ticks = 06:00). */
    public static int gameMinute(long dayTime) {
        long t = Math.floorMod(dayTime, 24000L);
        return (int) ((t * 1440L / 24000L + 360) % 1440);
    }

    /** Inclusive start, exclusive end, wrapping past midnight when from > to. */
    public static boolean inWindow(int minute, int from, int to) {
        if (from == to) return true;
        if (from < to) return minute >= from && minute < to;
        return minute >= from || minute < to;
    }

    public static String formatMinute(int minute) {
        int m = Math.floorMod(minute, 1440);
        return String.format("%02d:%02d", m / 60, m % 60);
    }
}
