package dev.gridwatch.logic;

public enum Role {
    PRODUCER, CONSUMER, STORAGE, CABLE, WIRELESS, GRIDWATCH, UNKNOWN;

    public boolean conducts() {
        return this == CABLE || this == STORAGE || this == WIRELESS;
    }

    public static Role byId(int id) {
        Role[] v = values();
        return id >= 0 && id < v.length ? v[id] : UNKNOWN;
    }

    public String key() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
