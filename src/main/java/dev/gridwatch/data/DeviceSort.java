package dev.gridwatch.data;

/** Columns of the device list; persisted per player, applied on the server before the list is cut to its maximum size. */
public enum DeviceSort {
    ACTIVITY, NAME, ROLE, NOW, AVG, MAX, STORED, CAPACITY;

    public static DeviceSort byId(int id) {
        DeviceSort[] v = values();
        return id >= 0 && id < v.length ? v[id] : ACTIVITY;
    }

    public static DeviceSort parse(String name) {
        if ("in".equalsIgnoreCase(name) || "out".equalsIgnoreCase(name)) return NOW;
        for (DeviceSort s : values()) if (s.name().equalsIgnoreCase(name)) return s;
        return ACTIVITY;
    }

    /** Natural first direction when a column is clicked: text ascending, numbers descending. */
    public boolean defaultDescending() {
        return this != NAME && this != ROLE;
    }

    public static int encode(DeviceSort s, boolean desc) {
        return s.ordinal() | (desc ? 0x80 : 0);
    }
}
