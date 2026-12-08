package dev.gridwatch.client;

import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.energy.GeneratorCapacity;
import dev.gridwatch.logic.Units;

import java.util.ArrayList;
import java.util.List;

/** Shared texts and colours for generator capacity. */
public final class CapacityViews {
    private CapacityViews() {
    }

    public static int sourceColor(byte source) {
        return switch (source) {
            case GeneratorCapacity.SRC_MANUAL -> Theme.ACCENT;
            case GeneratorCapacity.SRC_MOD -> Theme.STORAGE;
            case GeneratorCapacity.SRC_MEASURED -> Theme.PRODUCTION;
            default -> Theme.MUTED;
        };
    }

    /** One-character marker for the device list: entered, from the mod, measured. */
    public static String sourceMark(byte source) {
        return switch (source) {
            case GeneratorCapacity.SRC_MANUAL -> "✎";
            case GeneratorCapacity.SRC_MOD -> "★";
            case GeneratorCapacity.SRC_MEASURED -> "~";
            default -> "?";
        };
    }

    /** "3 entered · 5 from mod · 12 measured · 2 unknown" for the sources that occur. */
    public static String sources(SegmentStat s) {
        List<String> parts = new ArrayList<>();
        String[] keys = {"unknown", "measured", "mod", "manual"};
        for (int i = 3; i >= 0; i--) if (s.capSources[i] > 0) parts.add(GridViews.t("gridwatch.cap.count." + keys[i], s.capSources[i]));
        return String.join(" · ", parts);
    }

    public static String utilisationLabel(SegmentStat s) {
        float u = s.utilisation();
        if (Float.isNaN(u)) return GridViews.t("gridwatch.cap.util_unknown");
        return GridViews.t("gridwatch.cap.util", String.format(java.util.Locale.ROOT, "%.0f %%", u), Units.compact(s.production), Units.rate(s.genRate));
    }
}
