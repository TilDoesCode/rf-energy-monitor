package dev.gridwatch.data;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/** Everything the player configures on a wall display (except the link). */
public record DisplaySettings(int view, long focus, int range, int metric, int header, int carousel, int interval) {
    public static final int HEADER_AUTO = 0, HEADER_ON = 1, HEADER_OFF = 2;
    public static final int[] INTERVALS = {5, 10, 20, 30};
    public static final int DEFAULT_CAROUSEL = bit(DisplayView.BIG_VALUE) | bit(DisplayView.VALUE_TREND) | bit(DisplayView.TANK) | bit(DisplayView.STATUS_BOARD);
    public static final DisplaySettings DEFAULT = new DisplaySettings(DisplayView.OVERVIEW.ordinal(), SegmentStat.ALL_ID, 0, 0, HEADER_AUTO, DEFAULT_CAROUSEL, 10);

    public DisplaySettings {
        view = DisplayView.byId(view).ordinal();
        range = Math.max(0, Math.min(2, range));
        metric = DisplayMetric.byId(metric).ordinal();
        header = Math.max(0, Math.min(2, header));
        carousel &= (1 << DisplayView.values().length) - 1;
        carousel &= ~bit(DisplayView.CAROUSEL);
        if (carousel == 0) carousel = DEFAULT_CAROUSEL;
        interval = validInterval(interval);
    }

    public static int bit(DisplayView v) {
        return 1 << v.ordinal();
    }

    private static int validInterval(int s) {
        for (int i : INTERVALS) if (i == s) return s;
        return 10;
    }

    public DisplayView displayView() {
        return DisplayView.byId(view);
    }

    public DisplayMetric displayMetric() {
        return DisplayMetric.byId(metric);
    }

    public boolean inCarousel(DisplayView v) {
        return (carousel & bit(v)) != 0;
    }

    public DisplaySettings withView(int v) {
        return new DisplaySettings(v, focus, range, metric, header, carousel, interval);
    }

    public DisplaySettings withFocus(long f) {
        return new DisplaySettings(view, f, range, metric, header, carousel, interval);
    }

    public DisplaySettings withRange(int r) {
        return new DisplaySettings(view, focus, r, metric, header, carousel, interval);
    }

    public DisplaySettings withMetric(int m) {
        return new DisplaySettings(view, focus, range, m, header, carousel, interval);
    }

    public DisplaySettings withHeader(int h) {
        return new DisplaySettings(view, focus, range, metric, h, carousel, interval);
    }

    public DisplaySettings withCarousel(int c) {
        return new DisplaySettings(view, focus, range, metric, header, c, interval);
    }

    public DisplaySettings withInterval(int s) {
        return new DisplaySettings(view, focus, range, metric, header, carousel, s);
    }

    public DisplaySettings toggleCarousel(DisplayView v) {
        int c = carousel ^ bit(v);
        return c == 0 ? this : withCarousel(c);
    }

    /** Modes the carousel cycles through, in enum order. */
    public DisplayView[] carouselViews() {
        return java.util.Arrays.stream(DisplayView.values()).filter(this::inCarousel).toArray(DisplayView[]::new);
    }

    /** Whether the server must include the top consumers in the snapshot. */
    public boolean needsTopConsumers() {
        DisplayView v = displayView();
        return v == DisplayView.TOP_CONSUMERS || v == DisplayView.DASHBOARD || v == DisplayView.CAROUSEL && inCarousel(DisplayView.TOP_CONSUMERS);
    }

    public void save(CompoundTag tag) {
        tag.putInt("view", view);
        tag.putLong("focus", focus);
        tag.putInt("range", range);
        tag.putInt("metric", metric);
        tag.putInt("header", header);
        tag.putInt("carousel", carousel);
        tag.putInt("interval", interval);
        tag.putInt("fv", 2);
    }

    public static DisplaySettings load(CompoundTag tag) {
        long focus = tag.getLong("focus");
        if (tag.getInt("fv") < 2 && focus == 0) focus = SegmentStat.ALL_ID;
        return new DisplaySettings(tag.getInt("view"), focus, tag.getInt("range"), tag.getInt("metric"), tag.getInt("header"),
                tag.contains("carousel") ? tag.getInt("carousel") : DEFAULT_CAROUSEL, tag.contains("interval") ? tag.getInt("interval") : 10);
    }

    public void write(FriendlyByteBuf b) {
        b.writeByte(view);
        b.writeLong(focus);
        b.writeByte(range);
        b.writeByte(metric);
        b.writeByte(header);
        b.writeVarInt(carousel);
        b.writeByte(interval);
    }

    public static DisplaySettings read(FriendlyByteBuf b) {
        return new DisplaySettings(b.readByte(), b.readLong(), b.readByte(), b.readByte(), b.readByte(), b.readVarInt(), b.readByte());
    }
}
