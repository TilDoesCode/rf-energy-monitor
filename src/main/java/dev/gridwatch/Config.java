package dev.gridwatch;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class Config {
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.IntValue RESCAN_TICKS;
    private static final ModConfigSpec.IntValue MAX_SCAN_BLOCKS;
    private static final ModConfigSpec.BooleanValue FLOW_TRACKING;
    private static final ModConfigSpec.IntValue LOCKOUT_TICKS;
    private static final ModConfigSpec.IntValue MAX_DISPLAY_SIZE;
    private static final ModConfigSpec.IntValue XRAY_RADIUS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("grid");
        RESCAN_TICKS = b.comment("Ticks between topology rescans of a grid").defineInRange("rescanTicks", 100, 20, 2400);
        MAX_SCAN_BLOCKS = b.comment("Maximum number of FE blocks discovered per grid").defineInRange("maxScanBlocks", 20000, 100, 200000);
        FLOW_TRACKING = b.comment("Count real FE transfers of all mods by proxying block energy capabilities").define("flowTracking", true);
        LOCKOUT_TICKS = b.comment("After a partition pushed energy into a side it refuses energy coming back from that side for this many ticks (prevents ping-pong)").defineInRange("partitionLockoutTicks", 2, 0, 20);
        MAX_DISPLAY_SIZE = b.comment("Maximum width/height of a display multiblock").defineInRange("maxDisplaySize", 16, 1, 32);
        b.pop();
        b.push("analyzer");
        XRAY_RADIUS = b.comment("Radius in blocks of the analyzer's X-ray view (hold sneak with the analyzer)").defineInRange("xrayRadius", 24, 8, 48);
        b.pop();
        SPEC = b.build();
    }

    private Config() {
    }

    public static int rescanTicks() {
        return SPEC.isLoaded() ? RESCAN_TICKS.get() : 100;
    }

    public static int maxScanBlocks() {
        return SPEC.isLoaded() ? MAX_SCAN_BLOCKS.get() : 20000;
    }

    public static boolean flowTracking() {
        return !SPEC.isLoaded() || FLOW_TRACKING.get();
    }

    public static int xrayRadius() {
        return SPEC.isLoaded() ? XRAY_RADIUS.get() : 24;
    }

    public static int lockoutTicks() {
        return SPEC.isLoaded() ? LOCKOUT_TICKS.get() : 2;
    }

    public static int maxDisplaySize() {
        return SPEC.isLoaded() ? MAX_DISPLAY_SIZE.get() : 16;
    }
}
