package dev.gridwatch.logic;

import java.util.Locale;

/** Generic classification of FE blocks from capability flags, names and observed flows. */
public final class RoleHeuristics {
    private static final String[] CABLE = {"cable", "conduit", "wire", "pipe", "duct", "transmitter", "connector",
            "conductor", "relay", "laser_node", "energy_node", "bus", "line_"};
    private static final String[] STORAGE = {"cell", "battery", "batteries", "cube", "capacitor", "accumulator", "bank",
            "storage", "induction", "buffer", "energy_tank"};
    private static final String[] PRODUCER = {"generator", "reactor", "turbine", "solar", "panel", "furnator", "dynamo",
            "magmator", "engine", "producer", "thermo", "lunar", "windmill", "watermill", "fuel_cell"};
    private static final String[] WIRELESS = {"flux_plug", "flux_point", "entangloporter", "ender_cell", "ender_gate",
            "transmitter_wireless", "wireless", "tesseract", "dimensional"};

    private RoleHeuristics() {
    }

    public static Role classify(String path, boolean canReceive, boolean canExtract, long capacity,
                                long observedIn, long observedOut) {
        String p = path.toLowerCase(Locale.ROOT);
        if (contains(p, WIRELESS)) return Role.WIRELESS;
        if (contains(p, CABLE) && !contains(p, PRODUCER)) return Role.CABLE;
        boolean storageName = contains(p, STORAGE);
        boolean producerName = contains(p, PRODUCER);
        Role observed = observed(observedIn, observedOut);
        if (producerName) return Role.PRODUCER;
        if (storageName) return Role.STORAGE;
        if (canExtract && !canReceive) return Role.PRODUCER;
        if (canReceive && !canExtract) return observed == Role.PRODUCER ? Role.PRODUCER : Role.CONSUMER;
        if (canReceive) {
            if (observed != null) return observed;
            return capacity >= 1_000_000 ? Role.STORAGE : Role.CONSUMER;
        }
        if (observed != null) return observed;
        return capacity > 0 ? Role.PRODUCER : Role.UNKNOWN;
    }

    /** Transport blocks that carry energy without exposing a capability themselves (e.g. Pipez energy pipes). */
    public static boolean isPassiveConduit(String path) {
        String p = path.toLowerCase(Locale.ROOT);
        boolean transport = p.contains("pipe") || p.contains("cable") || p.contains("conduit") || p.contains("duct");
        boolean energy = p.contains("energy") || p.contains("power") || p.contains("universal") || p.contains("flux") || p.contains("electric");
        return transport && energy;
    }

    private static Role observed(long in, long out) {
        if (in + out < 200) return null;
        if (out > in * 3) return Role.PRODUCER;
        if (in > out * 3) return Role.CONSUMER;
        return Role.STORAGE;
    }

    private static boolean contains(String p, String[] keys) {
        for (String k : keys) if (p.contains(k)) return true;
        return false;
    }
}
