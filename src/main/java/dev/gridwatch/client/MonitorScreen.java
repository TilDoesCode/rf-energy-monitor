package dev.gridwatch.client;

import dev.gridwatch.client.view.MapPanel;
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
                GridViews.powerGraph(c, snap, rx, y + 24 + 50, rw, ch - 74, 0.8f);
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
                GridViews.t("gridwatch.stat.devices_short", s.producers, s.consumers, s.storages),
                GridViews.t("gridwatch.stat.stored") + ": " + (s.capacity > 0 ? Units.energy(s.stored) + " / " + Units.energy(s.capacity) : "—"),
        };
        for (int i = 0; i < l.length; i++) c.text(c.fit(l[i], w, 0.8f), x, y + i * 10, i < 2 ? (i == 0 ? Theme.PRODUCTION : Theme.CONSUMPTION) : Theme.TEXT, 0.8f);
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

    private void devices(GuiCanvas c, GridSnapshot snap, SegmentStat seg, float x, float y, float cw, float ch, int mx, int my) {
        GridViews.subnetHeader(c, seg, x, y, cw, 0.85f, headerReserve(seg));
        headerExtras(c, seg, x + cw, y, mx, my);
        float ly = y + 22;
        c.rect(x, ly, x + cw, y + ch, Theme.PANEL, Canvas.L_PANEL);
        float[] colX = {x + 4, x + cw * 0.44f, x + cw * 0.58f, x + cw * 0.72f, x + cw * 0.86f};
        String[] heads = {"gridwatch.devices.name", "gridwatch.devices.role", "gridwatch.devices.in", "gridwatch.devices.out", "gridwatch.devices.stored"};
        for (int i = 0; i < heads.length; i++) c.text(GridViews.t(heads[i]), colX[i], ly + 3, Theme.MUTED, 0.75f);
        float rowH = 11;
        int rows = (int) ((y + ch - ly - 14) / rowH);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, snap.devices.size() - rows)));
        DeviceStat hovered = null;
        for (int i = 0; i < rows && i + scroll < snap.devices.size(); i++) {
            DeviceStat d = snap.devices.get(i + scroll);
            float ry = ly + 14 + i * rowH;
            if (mx >= x && mx < x + cw && my >= ry - 1 && my < ry + rowH - 1) {
                c.rect(x + 1, ry - 1, x + cw - 1, ry + rowH - 1, Theme.PANEL_HI, Canvas.L_FILL);
                hovered = d;
            }
            Role role = Role.byId(d.role());
            c.text(c.fit(blockName(d.blockId()), colX[1] - colX[0] - 4, 0.8f), colX[0], ry, Theme.TEXT, 0.8f);
            c.text(GridViews.t("gridwatch.role." + role.key()), colX[1], ry, roleColor(role), 0.8f);
            c.text(Units.compact(d.in()), colX[2], ry, d.in() > 0 ? Theme.CONSUMPTION : Theme.MUTED, 0.8f);
            c.text(Units.compact(d.out()), colX[3], ry, d.out() > 0 ? Theme.PRODUCTION : Theme.MUTED, 0.8f);
            c.text(d.capacity() > 0 ? Units.compact(d.stored()) + "/" + Units.compact(d.capacity()) : "—", colX[4], ry, Theme.STORAGE, 0.8f);
        }
        if (snap.devices.isEmpty()) c.textCentered(GridViews.t("gridwatch.devices.none"), x + cw / 2, ly + 40, Theme.MUTED, 0.9f);
        if (hovered != null) {
            final DeviceStat hd = hovered;
            pendingTooltip = new String[]{blockName(hd.blockId()), hd.blockId(), hd.pos().toShortString()};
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
