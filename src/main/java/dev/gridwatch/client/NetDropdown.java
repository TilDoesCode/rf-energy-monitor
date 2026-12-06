package dev.gridwatch.client;

import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;

import java.util.ArrayList;
import java.util.List;

/** Dropdown to pick the shown network: whole grid, main grid or any subnet (indented by nesting). */
public final class NetDropdown {
    public static final float W = 118, H = 14, ROW = 12;
    private static final int MAX_ROWS = 10;

    private boolean open;
    private int scroll;
    private float bx = Float.NaN, by;

    public boolean isOpen() {
        return open;
    }

    public void openForDemo() {
        open = true;
    }

    public void close() {
        open = false;
    }

    private static List<SegmentStat> entries(GridSnapshot snap) {
        List<SegmentStat> out = new ArrayList<>();
        if (snap == null || snap.whole() == null) return out;
        out.add(snap.whole());
        out.addAll(snap.segments);
        return out;
    }

    private static int dotColor(SegmentStat s) {
        if (s.isAll() || s.isRoot()) return Theme.MUTED;
        return !s.fed && s.state == SegmentStat.ON ? Theme.WARN : GridViews.stateColor(s);
    }

    /** Draws the closed dropdown with its right edge at {@code right}. */
    public void drawButton(Canvas c, GridSnapshot snap, long selected, float right, float y, int mx, int my) {
        bx = right - W;
        by = y;
        SegmentStat sel = snap.segment(selected);
        boolean hover = !open && mx >= bx && mx < bx + W && my >= by && my < by + H;
        c.rect(bx, by, bx + W, by + H, open || hover ? Theme.PANEL_HI : Theme.PANEL, Canvas.L_FILL);
        c.frame(bx, by, bx + W, by + H, 1, open ? Theme.ACCENT : Theme.BORDER, Canvas.L_LINE);
        int col = sel == null ? Theme.MUTED : sel.isAll() ? Theme.TEXT : sel.isRoot() ? Theme.ACCENT : sel.color;
        c.rect(bx + 4, by + 4, bx + 8, by + H - 4, col, Canvas.L_MARK);
        c.text(c.fit(sel == null ? "" : label(snap, sel), W - 24, 0.75f), bx + 11, by + 4, Theme.TEXT, 0.75f);
        c.text(open ? "▴" : "▾", bx + W - 9, by + 3, Theme.MUTED, 0.85f);
    }

    private static String label(GridSnapshot snap, SegmentStat s) {
        if (s.isRoot() && !s.isAll() && !snap.gridName.isEmpty()) return snap.gridName;
        return GridViews.name(s);
    }

    /** Draws the open list on top of everything else. */
    public void drawList(Canvas c, GridSnapshot snap, long selected, int mx, int my) {
        if (!open || Float.isNaN(bx) || snap == null) return;
        List<SegmentStat> list = entries(snap);
        int rows = Math.min(MAX_ROWS, list.size());
        scroll = Math.max(0, Math.min(scroll, list.size() - rows));
        float ly = by + H + 1, lh = rows * ROW + 4;
        c.rect(bx, ly, bx + W, ly + lh, 0xF80E1318, Canvas.L_TEXT);
        c.frame(bx, ly, bx + W, ly + lh, 1, Theme.BORDER, Canvas.L_TEXT);
        for (int i = 0; i < rows; i++) {
            SegmentStat s = list.get(i + scroll);
            float ry = ly + 2 + i * ROW;
            boolean hover = mx >= bx && mx < bx + W && my >= ry && my < ry + ROW;
            if (s.id == selected) c.rect(bx + 1, ry, bx + W - 1, ry + ROW, Theme.alpha(Theme.ACCENT, 0x50), Canvas.L_TEXT);
            else if (hover) c.rect(bx + 1, ry, bx + W - 1, ry + ROW, Theme.alpha(Theme.TEXT, 0x22), Canvas.L_TEXT);
            float indent = s.isAll() ? 0 : Math.min(4, s.depth + 1) * 5;
            int col = s.isAll() ? Theme.TEXT : s.isRoot() ? Theme.ACCENT : s.color;
            c.rect(bx + 4 + indent, ry + 3, bx + 8 + indent, ry + ROW - 3, col, Canvas.L_TEXT);
            c.text(c.fit(label(snap, s), W - 24 - indent, 0.72f), bx + 11 + indent, ry + 2.5f, s.isAll() ? Theme.TEXT : Theme.TEXT, 0.72f);
            if (!s.isAll() && !s.isRoot()) c.disc(bx + W - 6, ry + ROW / 2f, 1.6f, dotColor(s), Canvas.L_TEXT);
            if (s.isAll()) c.rect(bx + 3, ry + ROW - 0.5f, bx + W - 3, ry + ROW, Theme.BORDER, Canvas.L_TEXT);
        }
        if (list.size() > rows) {
            float track = lh - 4, th = track * rows / list.size(), ty = ly + 2 + (track - th) * scroll / (list.size() - rows);
            c.rect(bx + W - 2.5f, ty, bx + W - 1, ty + th, Theme.MUTED, Canvas.L_TEXT);
        }
    }

    /** Handles a click; returns the picked segment id, {@link Long#MIN_VALUE} when nothing was picked. Consumes clicks while open. */
    public long click(GridSnapshot snap, double mx, double my) {
        if (Float.isNaN(bx)) return Long.MIN_VALUE;
        boolean onButton = mx >= bx && mx < bx + W && my >= by && my < by + H;
        if (!open) {
            if (onButton) open = true;
            return Long.MIN_VALUE;
        }
        List<SegmentStat> list = entries(snap);
        int rows = Math.min(MAX_ROWS, list.size());
        float ly = by + H + 1 + 2;
        open = false;
        if (mx >= bx && mx < bx + W && my >= ly && my < ly + rows * ROW) {
            int i = (int) ((my - ly) / ROW) + scroll;
            if (i >= 0 && i < list.size()) return list.get(i).id;
        }
        return Long.MIN_VALUE;
    }

    /** True when the click hits the closed button (so the caller can consume it). */
    public boolean hitsButton(double mx, double my) {
        return !Float.isNaN(bx) && mx >= bx && mx < bx + W && my >= by && my < by + H;
    }

    public boolean scrolled(double mx, double my, double delta) {
        if (!open) return false;
        scroll -= (int) Math.signum(delta);
        return true;
    }

    /** Forget the position when the dropdown is not drawn on the current tab. */
    public void hide() {
        bx = Float.NaN;
        open = false;
    }
}
