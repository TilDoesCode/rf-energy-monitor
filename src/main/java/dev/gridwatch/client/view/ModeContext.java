package dev.gridwatch.client.view;

import dev.gridwatch.client.GridViews;
import dev.gridwatch.data.DisplayMetric;
import dev.gridwatch.data.DisplaySettings;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;

/** What a display mode needs to draw itself. */
public record ModeContext(GridSnapshot snap, DisplaySettings cfg, SegmentStat focus, float time, int wb, int hb) {
    public static ModeContext of(GridSnapshot snap, DisplaySettings cfg, float time, int wb, int hb) {
        return new ModeContext(snap, cfg, snap.focus(), time, wb, hb);
    }

    public DisplayMetric metric() {
        return cfg.displayMetric();
    }

    /** Subnet name suffix for labels, empty for the whole grid. */
    public String focusSuffix() {
        return focus == null || focus.isRoot() ? "" : " · " + GridViews.name(focus);
    }
}
