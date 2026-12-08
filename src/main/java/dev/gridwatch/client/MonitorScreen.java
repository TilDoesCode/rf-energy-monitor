package dev.gridwatch.client;

import dev.gridwatch.client.view.MapPanel;
import dev.gridwatch.data.DeviceSort;
import dev.gridwatch.data.DeviceStat;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.logic.HistoryRange;
import dev.gridwatch.logic.Role;
import dev.gridwatch.logic.Units;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;


public class MonitorScreen extends BaseGridScreen {
    public MapPanel mapPanel() {
        return map;
    }

    protected static final String[] TABS = {"gridwatch.tab.overview", "gridwatch.tab.map", "gridwatch.tab.subnets", "gridwatch.tab.graphs", "gridwatch.tab.devices"};
    protected static final int OVERVIEW = 0, MAP = 1, SUBNETS = 2, GRAPHS = 3, DEVICES = 4;

    private long focusBeforeMap = Long.MIN_VALUE;
    private final MapPanel map = new MapPanel(new MapPanel.Listener() {
        @Override
        public void select(long id) {
            if (id == Long.MIN_VALUE) {
                if (focusBeforeMap != Long.MIN_VALUE) focus = focusBeforeMap;
                focusBeforeMap = Long.MIN_VALUE;
            } else {
                if (focusBeforeMap == Long.MIN_VALUE) focusBeforeMap = focus;
                focus = id;
            }
            subscribe();
        }

        @Override
        public void focus(long id) {
            focusBeforeMap = Long.MIN_VALUE;
            map.clearSelection();
            focus = id;
            tab = OVERVIEW;
            rebuildWidgets();
            subscribe();
        }
    });
    private boolean rankByProduction;
    private int graphKind;
    private int scroll;

    public MonitorScreen(BlockPos pos) {
        this(Component.translatable("block.gridwatch.grid_monitor"), pos);
    }

    protected MonitorScreen(Component title, BlockPos pos) {
        super(title, pos);
    }

    @Override
    protected String[] tabs() {
        return TABS;
    }

    @Override
    protected boolean wantsDevices() {
        return tab == DEVICES;
    }

    @Override
    protected void initWidgets() {
        int bx = left + w - 6;
        int by = top + h - 22;
        if (tab == GRAPHS || tab == OVERVIEW || tab == SUBNETS) {
            bx -= 70;
            addRenderableWidget(Button.builder(Component.translatable("gridwatch.range." + HistoryRange.byId(range).name().toLowerCase(java.util.Locale.ROOT)),
                    b -> {
                        range = (range + 1) % HistoryRange.values().length;
                        rebuildWidgets();
                        subscribe();
                    }).bounds(bx, by, 70, 16).build());
        }
        if (tab == GRAPHS) {
            String[] kinds = {"gridwatch.graph.power", "gridwatch.graph.storage", "gridwatch.graph.flow"};
            bx -= 92;
            addRenderableWidget(Button.builder(Component.translatable(kinds[graphKind]), b -> {
                graphKind = (graphKind + 1) % kinds.length;
                rebuildWidgets();
            }).bounds(bx, by, 88, 16).build());
        }
        if (tab == SUBNETS) {
            bx -= 92;
            addRenderableWidget(Button.builder(Component.translatable(rankByProduction ? "gridwatch.rank.production" : "gridwatch.rank.consumption"), b -> {
                rankByProduction = !rankByProduction;
                rebuildWidgets();
            }).bounds(bx, by, 88, 16).build());
        }
        if (tab == MAP) {
            bx -= 74;
            addRenderableWidget(Button.builder(Component.translatable("gridwatch.map.fit"), b -> map.fit()).bounds(bx, by, 70, 16).build());
        }
    }

    protected final NetDropdown nets = new NetDropdown();

    public NetDropdown netDropdown() {
        return nets;
    }

    /** Tabs that show the network dropdown in the header. */
    protected boolean showsDropdown() {
        return tab == OVERVIEW || tab == GRAPHS || tab == DEVICES;
    }

    @Override
    protected void renderContent(GuiCanvas c, int mx, int my, float pt) {
        GridSnapshot snap = snapshot();
        float x = left + 8, y = contentTop(), cw = w - 16, ch = h - 24 - 28;
        if (snap == null || snap.root() == null) {
            boolean notLoaded = snap != null && snap.warnings.contains("gridwatch.warning.not_loaded");
            c.textCentered(GridViews.t(notLoaded ? "gridwatch.warning.not_loaded" : "gridwatch.screen.loading"), left + w / 2f, top + h / 2f, Theme.MUTED, 1f);
            return;
        }
        SegmentStat seg = snap.focus();
        GridViews.wholeInfo(snap);
        if (!showsDropdown()) nets.hide();
        footer(c, snap);
        switch (tab) {
            case OVERVIEW -> {
                GridViews.subnetHeader(c, seg, x, y, cw, 1f, headerReserve(seg));
                headerExtras(c, seg, x + cw, y, mx, my);
                GridViews.overview(c, snap, seg, x, y + 26, cw, ch - 26, 1f);
            }
            case MAP -> {
                map.render(c, snap, x, y, cw, ch, mx, my, time);
            }
            case SUBNETS -> {
                float listW = cw * 0.52f;
                GridViews.ranking(c, snap, x, y, listW, ch, 1f, rankByProduction, focus);
                float rx = x + listW + 6, rw = cw - listW - 6;
                GridViews.subnetHeader(c, seg, rx, y, rw, 0.85f, headerReserve(seg));
                headerExtras(c, seg, rx + rw, y, mx, my);
                subnetDetails(c, seg, rx, y + 24, rw);
                GridViews.powerGraph(c, snap, rx, y + 24 + 60, rw, ch - 84, 0.8f);
            }
            case GRAPHS -> {
                GridViews.subnetHeader(c, seg, x, y, cw, 1f, headerReserve(seg));
                headerExtras(c, seg, x + cw, y, mx, my);
                float gy = y + 26, gh = ch - 26;
                switch (graphKind) {
                    case 1 -> GridViews.storageGraph(c, snap, x, gy, cw, gh, 1f);
                    case 2 -> GridViews.flowGraph(c, snap, x, gy, cw, gh, 1f);
                    default -> GridViews.powerGraph(c, snap, x, gy, cw, gh, 1f);
                }
            }
            case DEVICES -> devices(c, snap, seg, x, y, cw, ch, mx, my);
            default -> {
            }
        }
    }

    /** Space kept free at the right of segment headers for the dropdown and controls of subclasses. */
    protected float headerReserve(SegmentStat seg) {
        return showsDropdown() ? NetDropdown.W + 6 : 0;
    }

    protected void headerExtras(GuiCanvas c, SegmentStat seg, float right, float y, int mx, int my) {
        GridSnapshot snap = snapshot();
        if (showsDropdown() && snap != null) nets.drawButton(c, snap, focus, right, y + 1, mx, my);
    }

    private void subnetDetails(GuiCanvas c, SegmentStat s, float x, float y, float w) {
        String[] l = {
                GridViews.t("gridwatch.stat.production") + ": " + Units.rate(s.production) + " · " + GridViews.t("gridwatch.stat.flow_in") + ": " + Units.rate(s.flowIn),
                GridViews.t("gridwatch.stat.consumption") + ": " + Units.rate(s.consumption) + " · " + GridViews.t("gridwatch.stat.flow_out") + ": " + Units.rate(s.flowOut),
                Math.abs(s.subDemandPeak - s.demandPeak) > 0.5f
                        ? GridViews.t("gridwatch.stat.demand_line_sub", Units.compact(s.demandAvg), Units.rate(s.demandPeak), Units.compact(s.subDemandAvg), Units.rate(s.subDemandPeak))
                        : GridViews.t("gridwatch.stat.demand_line", Units.compact(s.demandAvg), Units.rate(s.demandPeak)),
                GridViews.t("gridwatch.stat.devices_short", s.producers, s.consumers, s.storages),
                GridViews.t("gridwatch.stat.stored") + ": " + (s.capacity > 0 ? Units.energy(s.stored) + " / " + Units.energy(s.capacity) : "—"),
        };
        int[] colors = {Theme.PRODUCTION, Theme.CONSUMPTION, Theme.MUTED, Theme.TEXT, Theme.TEXT};
        for (int i = 0; i < l.length; i++) c.text(c.fit(l[i], w, 0.8f), x, y + i * 10, colors[i], 0.8f);
    }

    private void footer(GuiCanvas c, GridSnapshot snap) {
        String text = GridViews.t("gridwatch.footer", snap.totalNodes, snap.segments.size());
        if (snap.truncated) text += " · " + GridViews.t("gridwatch.warning.truncated");
        if (tab == MAP) text += " · " + GridViews.t("gridwatch.map.hint");
        c.text(c.fit(text, w - 100, 0.75f), left + 8, top + h - 17, Theme.MUTED, 0.75f);
        if (!snap.warnings.isEmpty()) {
            String warn = GridViews.warning(snap.warnings.get(0)) + (snap.warnings.size() > 1 ? "  (+" + (snap.warnings.size() - 1) + ")" : "");
            boolean severe = snap.warnings.get(0).startsWith("gridwatch.warning.bypassed");
            c.text(c.fit("⚠ " + warn, w - 130, 0.75f), left + 8, top + h - 8, severe ? Theme.OFF : Theme.WARN, 0.75f);
        }
    }

    private static final DeviceSort[] COLUMNS = {DeviceSort.NAME, DeviceSort.ROLE, DeviceSort.NOW, DeviceSort.AVG, DeviceSort.MAX, DeviceSort.STORED,
            DeviceSort.CAPACITY};
    private static final String[] HEADS = {"gridwatch.devices.name", "gridwatch.devices.role", "gridwatch.devices.now", "gridwatch.devices.avg",
            "gridwatch.devices.max", "gridwatch.devices.stored", "gridwatch.devices.capacity"};
    private static final float[] COL_START = {0, 0.31f, 0.43f, 0.52f, 0.61f, 0.70f, 0.85f};

    /** Current rate in the device's main direction: generation for producers, charge/discharge for storage, else consumption. */
    static float nowRate(DeviceStat d) {
        return switch (Role.byId(d.role())) {
            case PRODUCER -> Math.max(0, d.out() - d.in());
            case STORAGE -> Math.abs(d.in() - d.out());
            default -> Math.max(0, d.in() - d.out());
        };
    }
    private float[] headerHits;
    private float devicesTop, devicesRowH = 11;
    private List<DeviceStat> shownDevices = List.of();

    @Override
    protected int deviceSortCode() {
        return DeviceSort.encode(ClientConfig.deviceSort(), ClientConfig.deviceSortDesc());
    }

    /** Device list in the persisted order; names are re-sorted by their translated text. */
    private List<DeviceStat> sortedDevices(GridSnapshot snap) {
        List<DeviceStat> list = new ArrayList<>(snap.devices);
        DeviceSort sort = ClientConfig.deviceSort();
        boolean desc = ClientConfig.deviceSortDesc();
        java.util.Comparator<DeviceStat> cmp = switch (sort) {
            case NAME -> java.util.Comparator.comparing((DeviceStat d) -> blockName(d.blockId()).toLowerCase(java.util.Locale.ROOT));
            case ROLE -> java.util.Comparator.comparingInt(DeviceStat::role);
            case NOW -> java.util.Comparator.comparingDouble(MonitorScreen::nowRate);
            case AVG -> java.util.Comparator.comparingDouble(DeviceStat::avg);
            case MAX -> java.util.Comparator.comparingDouble(DeviceStat::max);
            case STORED -> java.util.Comparator.comparingInt(DeviceStat::stored);
            case CAPACITY -> java.util.Comparator.comparingDouble(DeviceStat::genCapacity);
            case ACTIVITY -> java.util.Comparator.comparingDouble((DeviceStat d) -> d.in() + d.out());
        };
        if (desc) cmp = cmp.reversed();
        list.sort(cmp.thenComparingDouble(d -> -(d.in() + d.out())));
        return list;
    }

    private void devices(GuiCanvas c, GridSnapshot snap, SegmentStat seg, float x, float y, float cw, float ch, int mx, int my) {
        GridViews.subnetHeader(c, seg, x, y, cw, 0.85f, headerReserve(seg));
        headerExtras(c, seg, x + cw, y, mx, my);
        float ly = y + 22;
        c.rect(x, ly, x + cw, y + ch, Theme.PANEL, Canvas.L_PANEL);
        float[] colX = new float[COL_START.length];
        for (int i = 0; i < colX.length; i++) colX[i] = x + 4 + (cw - 8) * COL_START[i];
        DeviceSort sort = ClientConfig.deviceSort();
        boolean desc = ClientConfig.deviceSortDesc();
        headerHits = new float[COLUMNS.length * 2];
        for (int i = 0; i < HEADS.length; i++) {
            float end = i + 1 < colX.length ? colX[i + 1] - 2 : x + cw - 2;
            headerHits[i * 2] = colX[i] - 2;
            headerHits[i * 2 + 1] = end;
            boolean hover = mx >= colX[i] - 2 && mx < end && my >= ly && my < ly + 12;
            boolean active = COLUMNS[i] == sort;
            if (hover) c.rect(colX[i] - 2, ly + 1, end, ly + 12, Theme.alpha(Theme.TEXT, 0x18), Canvas.L_FILL);
            String label = GridViews.t(HEADS[i]);
            float lw = Math.min(c.textWidth(label, 0.75f), end - colX[i] - 8);
            c.text(c.fit(label, end - colX[i] - 8, 0.75f), colX[i], ly + 3, active ? Theme.TEXT : hover ? Theme.ACCENT : Theme.MUTED, 0.75f);
            if (active) c.text(desc ? "▼" : "▲", colX[i] + lw + 1.5f, ly + 3, Theme.ACCENT, 0.6f);
        }
        devicesTop = ly + 14;
        int rows = (int) ((y + ch - ly - 14) / devicesRowH);
        List<DeviceStat> list = sortedDevices(snap);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, list.size() - rows)));
        shownDevices = list.subList(scroll, Math.min(list.size(), scroll + rows));
        DeviceStat hovered = null;
        for (int i = 0; i < shownDevices.size(); i++) {
            DeviceStat d = shownDevices.get(i);
            float ry = devicesTop + i * devicesRowH;
            Role role = Role.byId(d.role());
            boolean gen = role == Role.PRODUCER;
            if (mx >= x && mx < x + cw && my >= ry - 1 && my < ry + devicesRowH - 1) {
                c.rect(x + 1, ry - 1, x + cw - 1, ry + devicesRowH - 1, Theme.PANEL_HI, Canvas.L_FILL);
                hovered = d;
            }
            c.text(c.fit(blockName(d.blockId()), colX[1] - colX[0] - 4, 0.8f), colX[0], ry, Theme.TEXT, 0.8f);
            c.text(c.fit(GridViews.t("gridwatch.role." + role.key()), colX[2] - colX[1] - 3, 0.8f), colX[1], ry, roleColor(role), 0.8f);
            float now = nowRate(d);
            int flowCol = gen ? Theme.PRODUCTION : role == Role.STORAGE ? Theme.STORAGE : Theme.CONSUMPTION;
            String nowText = role == Role.STORAGE && now > 0 ? (d.in() >= d.out() ? "↓" : "↑") + Units.compact(now) : Units.compact(now);
            c.text(c.fit(nowText, colX[3] - colX[2] - 3, 0.8f), colX[2], ry, now > 0 ? flowCol : Theme.MUTED, 0.8f);
            c.text(d.avg() >= 0 ? Units.compact(d.avg()) : "—", colX[3], ry, d.avg() > 0 ? Theme.TEXT : Theme.MUTED, 0.8f);
            c.text(d.max() >= 0 ? Units.compact(d.max()) : "—", colX[4], ry, d.max() > 0 ? Theme.TEXT : Theme.MUTED, 0.8f);
            c.text(c.fit(d.capacity() > 0 ? Units.compact(d.stored()) + "/" + Units.compact(d.capacity()) : "—", colX[6] - colX[5] - 3, 0.8f),
                    colX[5], ry, Theme.STORAGE, 0.8f);
            if (gen) {
                String v = d.genCapacity() > 0 ? Units.compact(d.genCapacity()) : "—";
                c.text(v, colX[6], ry, d.genCapacity() > 0 ? Theme.TEXT : Theme.MUTED, 0.8f);
                c.text(CapacityViews.sourceMark(d.capSource()), colX[6] + c.textWidth(v, 0.8f) + 3, ry, CapacityViews.sourceColor(d.capSource()), 0.75f);
            }
        }
        if (snap.devices.isEmpty()) c.textCentered(GridViews.t("gridwatch.devices.none"), x + cw / 2, ly + 40, Theme.MUTED, 0.9f);
        if (hovered != null) {
            final DeviceStat hd = hovered;
            List<String> tip = new ArrayList<>(List.of(blockName(hd.blockId()), hd.blockId(), hd.pos().toShortString(),
                    "▼ " + Units.rate(hd.in()) + "   ▲ " + Units.rate(hd.out())));
            if (hd.avg() >= 0) tip.add(GridViews.t(Role.byId(hd.role()) == Role.PRODUCER ? "gridwatch.devices.stats_gen" : "gridwatch.devices.stats_use",
                    Units.rate(hd.avg()), Units.rate(hd.max())));
            if (Role.byId(hd.role()) == Role.PRODUCER) {
                tip.add(GridViews.t("gridwatch.devices.capacity") + ": " + (hd.genCapacity() > 0 ? Units.rate(hd.genCapacity()) : "—") + " ("
                        + GridViews.t("gridwatch.cap.source." + dev.gridwatch.energy.GeneratorCapacity.source(hd.capSource())) + ")");
                tip.add(GridViews.t("gridwatch.devices.click_edit"));
            }
            pendingTooltip = tip.toArray(String[]::new);
        } else pendingTooltip = null;
    }


    private String[] pendingTooltip;

    @Override
    protected void renderOverlay(GuiCanvas c, int mx, int my) {
        if (nets.isOpen()) {
            nets.drawList(c, snapshot(), focus, mx, my);
            return;
        }
        if (tab == DEVICES && pendingTooltip != null) tooltipBox(c, pendingTooltip, mx + 8, my + 4);
        if (tab == MAP) {
            GridSnapshot snap = snapshot();
            String[] tip = snap == null || snap.root() == null ? null : map.tooltip(snap, mx, my);
            if (tip != null) tooltipBox(c, tip, Math.min(mx + 8, left + w - 4 - tooltipWidth(c, tip)), my + 4);
        }
    }

    public static String blockName(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) return id;
        return BuiltInRegistries.BLOCK.getOptional(rl).map(b -> b.getName().getString()).orElse(id);
    }

    public static int roleColor(Role r) {
        return switch (r) {
            case PRODUCER -> Theme.PRODUCTION;
            case CONSUMER -> Theme.CONSUMPTION;
            case STORAGE -> Theme.STORAGE;
            case WIRELESS -> Theme.FLOW;
            default -> Theme.MUTED;
        };
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        GridSnapshot ds = snapshot();
        if (ds != null && ds.whole() != null && (nets.isOpen() || nets.hitsButton(mx, my))) {
            long picked = nets.click(ds, mx, my);
            if (picked != Long.MIN_VALUE && picked != focus) setFocus(picked);
            return true;
        }
        if (super.mouseClicked(mx, my, button)) return true;
        GridSnapshot snap = snapshot();
        if (snap == null) return false;
        if (tab == MAP && map.mouseClicked(mx, my, button)) return true;
        if (tab == DEVICES && headerHits != null && my >= devicesTop - 14 && my < devicesTop - 2) {
            for (int i = 0; i < COLUMNS.length; i++) {
                if (mx < headerHits[i * 2] || mx >= headerHits[i * 2 + 1]) continue;
                DeviceSort cur = ClientConfig.deviceSort();
                boolean desc = COLUMNS[i] == cur ? !ClientConfig.deviceSortDesc() : COLUMNS[i].defaultDescending();
                ClientConfig.setDeviceSort(COLUMNS[i], desc);
                subscribe();
                return true;
            }
        }
        if (tab == DEVICES && my >= devicesTop - 1 && mx >= left + 8 && mx < left + w - 8) {
            int i = (int) ((my - devicesTop + 1) / devicesRowH);
            if (i >= 0 && i < shownDevices.size() && Role.byId(shownDevices.get(i).role()) == Role.PRODUCER) {
                if (minecraft != null) minecraft.setScreen(new BlockScreen(shownDevices.get(i).pos(), pos, this));
                return true;
            }
        }
        if (tab == SUBNETS && mx < left + 8 + (w - 16) * 0.52f && my > contentTop()) {
            SegmentStat s = GridViews.rankingAt(snap, contentTop(), (float) my, 1f, rankByProduction);
            if (s != null) {
                focus = s.id;
                rebuildWidgets();
                subscribe();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (tab == MAP && map.mouseDragged(mx, my, button, dx, dy)) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (tab == MAP && map.mouseReleased(mx, my, button)) return true;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (nets.scrolled(mx, my, sy)) return true;
        if (tab == MAP && map.mouseScrolled(mx, my, sy)) return true;
        if (tab == DEVICES) {
            scroll -= (int) Math.signum(sy) * 3;
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }
}
