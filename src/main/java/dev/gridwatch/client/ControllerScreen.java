package dev.gridwatch.client;

import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.logic.ScheduleRule;
import dev.gridwatch.logic.Units;
import dev.gridwatch.net.Payloads;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** Monitor views plus load shedding and per-subnet rules. */
public class ControllerScreen extends MonitorScreen {
    private static final String[] CTABS = {"gridwatch.tab.overview", "gridwatch.tab.map", "gridwatch.tab.subnets", "gridwatch.tab.graphs",
            "gridwatch.tab.devices", "gridwatch.tab.shedding", "gridwatch.tab.rules"};
    private static final int SHED = 5, RULES = 6;

    private boolean configLoaded;
    private boolean enabled = true;
    private final int[] thresholds = new int[5];
    private int hysteresis = 10;
    private String gridName = "";
    private final EditBox[] thresholdBoxes = new EditBox[5];
    private final int[] capThresholds = new int[5];
    private final EditBox[] capBoxes = new EditBox[5];
    private int shedMode;
    private EditBox hystBox, nameBox;

    private long ruleSeg = Long.MIN_VALUE;
    private int ruleMode, ruleA, ruleB, maxRate;
    private boolean ruleInvert;
    private EditBox aBox, bBox, rateBox;
    private int ruleScroll;
    private float[][] switchHits;
    private SegmentStat switchSeg;

    public ControllerScreen(BlockPos pos) {
        super(Component.translatable("block.gridwatch.grid_controller"), pos);
    }

    @Override
    protected String[] tabs() {
        return CTABS;
    }

    @Override
    protected void initWidgets() {
        if (tab < SHED) {
            super.initWidgets();
            return;
        }
        loadConfig();
        int x = left + 10, y = contentTop();
        if (tab == SHED) {
            int fx = left + w / 2 + 4, fw = w / 2 - 14, half = (fw - 4) / 2;
            addRenderableWidget(Button.builder(Component.translatable(enabled ? "gridwatch.shed.enabled" : "gridwatch.shed.disabled"), b -> {
                enabled = !enabled;
                sendConfig();
                rebuildWidgets();
            }).bounds(fx, y + 2, half, 16).build());
            addRenderableWidget(Button.builder(Component.translatable("gridwatch.shed.mode." + shedMode), b -> {
                shedMode = (shedMode + 1) % 3;
                sendConfig();
                rebuildWidgets();
            }).bounds(fx + half + 4, y + 2, fw - half - 4, 16).build());
            nameBox = new EditBox(font, fx, y + 34, w / 2 - 14, 14, Component.translatable("gridwatch.controller.name"));
            nameBox.setMaxLength(32);
            nameBox.setValue(gridName);
            nameBox.setHint(Component.translatable("gridwatch.segment.root"));
            nameBox.setResponder(s -> gridName = s);
            addRenderableWidget(nameBox);
            for (int i = 0; i < 5; i++) {
                final int level = i;
                EditBox box = new EditBox(font, fx + storageColumn(), y + 66 + (4 - i) * 17, 26, 14, Component.literal("L" + i));
                box.setMaxLength(3);
                box.setValue(String.valueOf(thresholds[i]));
                box.setFilter(s -> s.matches("\\d{0,3}"));
                box.setResponder(s -> thresholds[level] = parse(s, thresholds[level], 0, 100));
                box.visible = shedMode != 1;
                thresholdBoxes[i] = box;
                addRenderableWidget(box);
                EditBox cap = new EditBox(font, fx + capacityColumn(), y + 66 + (4 - i) * 17, 26, 14, Component.literal("C" + i));
                cap.setMaxLength(3);
                cap.setValue(String.valueOf(capThresholds[i]));
                cap.setFilter(s -> s.matches("\\d{0,3}"));
                cap.setResponder(s -> capThresholds[level] = parse(s, capThresholds[level], 0, 200));
                cap.visible = shedMode != 0 && i > 0;
                capBoxes[i] = cap;
                addRenderableWidget(cap);
            }
            hystBox = new EditBox(font, fx + (shedMode == 1 ? capacityColumn() : storageColumn()), y + 66 + 5 * 17 + 4, 26, 14, Component.literal("H"));
            hystBox.setMaxLength(2);
            hystBox.setValue(String.valueOf(hysteresis));
            hystBox.setFilter(s -> s.matches("\\d{0,2}"));
            hystBox.setResponder(s -> hysteresis = parse(s, hysteresis, 1, 50));
            addRenderableWidget(hystBox);
            addRenderableWidget(Button.builder(Component.translatable("gridwatch.button.save"), b -> sendConfig())
                    .bounds(left + w - 76, top + h - 22, 70, 16).build());
        } else {
            GridSnapshot snap = snapshot();
            SegmentStat seg = snap == null || ruleSeg == Long.MIN_VALUE ? null : findSeg(snap, ruleSeg);
            if (seg == null) return;
            int rx = left + w / 2 + 4, rw = w / 2 - 14;
            addRenderableWidget(Button.builder(Component.translatable("gridwatch.rule." + ScheduleRule.Mode.byId(ruleMode).name().toLowerCase(java.util.Locale.ROOT)), b -> {
                ruleMode = (ruleMode + 1) % ScheduleRule.Mode.values().length;
                ScheduleRule.Mode m = ScheduleRule.Mode.byId(ruleMode);
                if (m == ScheduleRule.Mode.GAME_TIME || m == ScheduleRule.Mode.REAL_TIME) {
                    ruleA = 18 * 60;
                    ruleB = 6 * 60;
                } else if (m == ScheduleRule.Mode.STORAGE_ABOVE || m == ScheduleRule.Mode.STORAGE_BELOW) {
                    ruleA = 50;
                }
                rebuildWidgets();
            }).bounds(rx, y + 40, rw, 16).build());
            ScheduleRule.Mode m = ScheduleRule.Mode.byId(ruleMode);
            boolean time = m == ScheduleRule.Mode.GAME_TIME || m == ScheduleRule.Mode.REAL_TIME;
            boolean pct = m == ScheduleRule.Mode.STORAGE_ABOVE || m == ScheduleRule.Mode.STORAGE_BELOW;
            if (time || pct) {
                aBox = new EditBox(font, rx + 50, y + 62, 44, 14, Component.literal("A"));
                aBox.setValue(time ? ScheduleRule.formatMinute(ruleA) : String.valueOf(ruleA));
                aBox.setResponder(s -> ruleA = time ? parseTime(s, ruleA) : parse(s, ruleA, 0, 100));
                addRenderableWidget(aBox);
            }
            if (time) {
                bBox = new EditBox(font, rx + 50 + 62, y + 62, 44, 14, Component.literal("B"));
                bBox.setValue(ScheduleRule.formatMinute(ruleB));
                bBox.setResponder(s -> ruleB = parseTime(s, ruleB));
                addRenderableWidget(bBox);
            }
            if (m != ScheduleRule.Mode.ALWAYS && m != ScheduleRule.Mode.NEVER) {
                addRenderableWidget(Button.builder(Component.translatable(ruleInvert ? "gridwatch.rule.invert_on" : "gridwatch.rule.invert_off"), b -> {
                    ruleInvert = !ruleInvert;
                    rebuildWidgets();
                }).bounds(rx, y + 82, rw, 16).build());
            }
            rateBox = new EditBox(font, rx + 90, y + 112, rw - 90, 14, Component.literal("FE/t"));
            rateBox.setValue(String.valueOf(maxRate));
            rateBox.setFilter(s -> s.matches("\\d{0,9}"));
            rateBox.setResponder(s -> maxRate = parse(s, maxRate, 0, Integer.MAX_VALUE));
            addRenderableWidget(rateBox);
            addRenderableWidget(Button.builder(Component.translatable("gridwatch.button.apply"), b -> {
                if (seg.partitionPos != null) {
                    PacketDistributor.sendToServer(new Payloads.PartitionRule(pos, seg.partitionPos, ruleMode, ruleA, ruleB, ruleInvert, maxRate));
                }
            }).bounds(left + w - 76, top + h - 22, 70, 16).build());
        }
    }

    /** x offset of the storage threshold inputs (first column) and of the capacity inputs (second column or first in capacity mode). */
    private int storageColumn() {
        return labelColumn();
    }

    private int capacityColumn() {
        return shedMode == 1 ? labelColumn() : labelColumn() + 46;
    }

    private int labelColumn() {
        float max = font.width(GridViews.t("gridwatch.shed.hysteresis"));
        for (int i = 0; i < 5; i++) max = Math.max(max, font.width(GridViews.t("gridwatch.shed.level", i)));
        return (int) (12 + max * 0.8f + 6);
    }

    private void loadConfig() {
        GridSnapshot snap = snapshot();
        if (configLoaded || snap == null || snap.root() == null) return;
        enabled = snap.controllerEnabled;
        System.arraycopy(snap.thresholds, 0, thresholds, 0, Math.min(5, snap.thresholds.length));
        hysteresis = snap.hysteresis;
        gridName = snap.gridName;
        shedMode = snap.shedMode;
        System.arraycopy(snap.capThresholds, 0, capThresholds, 0, Math.min(5, snap.capThresholds.length));
        configLoaded = true;
    }

    private void sendConfig() {
        PacketDistributor.sendToServer(new Payloads.ControllerConfig(pos, enabled, thresholds.clone(), hysteresis, gridName, shedMode, capThresholds.clone()));
    }

    private static int parse(String s, int fallback, int lo, int hi) {
        try {
            return Math.max(lo, Math.min(hi, Integer.parseInt(s.trim())));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int parseTime(String s, int fallback) {
        String[] p = s.trim().split(":");
        try {
            int h = Integer.parseInt(p[0]);
            int m = p.length > 1 ? Integer.parseInt(p[1]) : 0;
            if (h < 0 || h > 23 || m < 0 || m > 59) return fallback;
            return h * 60 + m;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static SegmentStat findSeg(GridSnapshot snap, long id) {
        for (SegmentStat s : snap.segments) if (s.id == id) return s;
        return null;
    }

    @Override
    public void tick() {
        super.tick();
        if (!configLoaded && tab >= SHED && snapshot() != null && snapshot().root() != null) rebuildWidgets();
    }

    @Override
    protected float headerReserve(SegmentStat seg) {
        return super.headerReserve(seg) + (hasSwitch(seg) ? OverrideSwitch.width() + 6 : 0);
    }

    private static boolean hasSwitch(SegmentStat seg) {
        return !seg.isRoot() && seg.partitionPos != null;
    }

    @Override
    protected void headerExtras(GuiCanvas c, SegmentStat seg, float right, float y, int mx, int my) {
        super.headerExtras(c, seg, right, y, mx, my);
        if (!hasSwitch(seg)) return;
        switchSeg = seg;
        switchHits = OverrideSwitch.draw(c, right - super.headerReserve(seg), y + 1, seg.override, mx, my);
    }

    @Override
    protected void renderContent(GuiCanvas c, int mx, int my, float pt) {
        switchHits = null;
        if (tab < SHED) {
            super.renderContent(c, mx, my, pt);
            return;
        }
        GridSnapshot snap = snapshot();
        if (snap == null || snap.root() == null) {
            c.textCentered(GridViews.t("gridwatch.screen.loading"), left + w / 2f, top + h / 2f, Theme.MUTED, 1f);
            return;
        }
        if (tab == SHED) renderShed(c, snap, mx, my);
        else renderRules(c, snap, mx, my);
    }

    private static final int[] LEVEL_COLORS = {0xFF59C26B, 0xFF9BD14F, 0xFFE8C14A, 0xFFE8892B, 0xFFE0645A};

    private String[] planTooltip;
    private final float[] planRowY = new float[5];
    private float planRowX;

    /** Centre of a restart-plan row on screen (for the scripted screenshots). */
    public int[] planRowCenter(int level) {
        return new int[]{(int) planRowX, (int) planRowY[level]};
    }

    private void renderShed(GuiCanvas c, GridSnapshot snap, int mx, int my) {
        float x = left + 10, y = contentTop(), lw = w / 2f - 18;
        planTooltip = null;
        String status = !snap.controllerEnabled ? GridViews.t("gridwatch.shed.status_disabled")
                : snap.shedFrom >= 5 ? GridViews.t("gridwatch.shed.status_none") : GridViews.t("gridwatch.stat.shedding", snap.shedFrom);
        c.text(c.fit(status, lw, 0.9f), x, y + 2, !snap.controllerEnabled ? Theme.MUTED : snap.shedFrom < 5 ? Theme.WARN : Theme.PRODUCTION, 0.9f);
        String why = snap.shedMode == 2 ? GridViews.t("gridwatch.shed.why_both", fromText(snap.storageFrom), fromText(snap.capacityFrom))
                : snap.shedMode == 1 ? GridViews.t("gridwatch.shed.why_capacity") : GridViews.t(snap.balanceMode ? "gridwatch.shed.mode_balance" : "gridwatch.shed.mode_storage");
        c.text(c.fit(why, lw, 0.65f), x, y + 13, Theme.MUTED, 0.65f);
        float fy = y + 24;
        if (snap.shedMode != 1) {
            float fill = snap.controlFill;
            String fl = GridViews.t("gridwatch.shed.fill_basis") + ": " + (Float.isNaN(fill) ? GridViews.t("gridwatch.stat.no_storage") : String.format("%.1f %%", fill));
            c.text(c.fit(fl, lw, 0.7f), x, fy, Theme.TEXT, 0.7f);
            float by = fy + 9;
            c.rect(x, by, x + lw, by + 4, Theme.PANEL_HI, Canvas.L_PANEL);
            if (!Float.isNaN(fill)) c.rect(x, by, x + lw * Math.min(1, fill / 100f), by + 4, Theme.STORAGE, Canvas.L_FILL);
            for (int i = 0; i < 5; i++) {
                if (thresholds[i] <= 0) continue;
                float tx = x + lw * thresholds[i] / 100f;
                c.rect(tx - 0.5f, by - 1.5f, tx + 0.5f, by + 5.5f, LEVEL_COLORS[i], Canvas.L_LINE);
            }
            fy = by + 10;
        }
        restartPlan(c, snap, x, fy, lw, top + h - 30 - fy, mx, my);
        float fx = left + w / 2f + 4;
        c.text(GridViews.t("gridwatch.controller.name"), fx, y + 24, Theme.MUTED, 0.8f);
        c.text(GridViews.t("gridwatch.shed.when"), fx + 12, y + 54, Theme.MUTED, 0.7f);
        if (shedMode != 1) c.text(GridViews.t("gridwatch.shed.col_storage"), fx + storageColumn(), y + 54, Theme.STORAGE, 0.65f);
        if (shedMode != 0) c.text(GridViews.t("gridwatch.shed.col_capacity"), fx + capacityColumn(), y + 54, Theme.PRODUCTION, 0.65f);
        for (int i = 0; i < 5; i++) {
            float ly = y + 69 + (4 - i) * 17;
            c.rect(fx, ly, fx + 8, ly + 8, LEVEL_COLORS[i], Canvas.L_MARK);
            c.text(GridViews.t("gridwatch.shed.level", i), fx + 12, ly, Theme.TEXT, 0.8f);
            if (shedMode != 1) c.text(thresholds[i] <= 0 ? GridViews.t("gridwatch.shed.never") : "%", fx + storageColumn() + 28, ly, Theme.MUTED, 0.7f);
            if (shedMode != 0) c.text(i == 0 || capThresholds[i] <= 0 ? (i == 0 ? GridViews.t("gridwatch.shed.never") : GridViews.t("gridwatch.shed.never")) : "%",
                    fx + capacityColumn() + (i == 0 ? 0 : 28), ly, Theme.MUTED, 0.7f);
            int count = 0;
            for (SegmentStat s : snap.segments) if (!s.isRoot() && s.priority == i) count++;
            c.textRight(GridViews.t("gridwatch.shed.subnets", count), left + w - 12, ly, Theme.MUTED, 0.65f);
        }
        c.text(GridViews.t("gridwatch.shed.hysteresis"), fx + 12, y + 69 + 5 * 17 + 4, Theme.TEXT, 0.8f);
    }

    @Override
    protected void renderOverlay(GuiCanvas c, int mx, int my) {
        super.renderOverlay(c, mx, my);
        if (tab == SHED && planTooltip != null) {
            float tw = 0;
            for (String l : planTooltip) tw = Math.max(tw, c.textWidth(l, 0.8f));
            tooltipBox(c, planTooltip, Math.min(mx + 8, left + w - 14 - tw), Math.min(my + 4, top + h - 10 - planTooltip.length * 9));
        }
    }

    private static String fromText(int from) {
        return from >= 5 ? GridViews.t("gridwatch.shed.from_none") : GridViews.t("gridwatch.shed.from", from);
    }

    /**
     * Restart plan: per level L the demand if levels 0..L run (solid = Ø, light = peak when all start at once) against the generation
     * capacity of those networks (white line); in capacity mode also the threshold (level-coloured tick).
     */
    private void restartPlan(GuiCanvas c, GridSnapshot snap, float x, float y, float w, float h, int mx, int my) {
        c.text(GridViews.t("gridwatch.plan.title"), x, y + 1, Theme.TEXT, 0.8f);
        float rowsTop = y + 12, legendH = 10;
        float rowH = Math.max(11, Math.min(20, (h - 12 - legendH) / 5f));
        float scale = 1;
        for (int i = 0; i < 5; i++) scale = Math.max(scale, Math.max(snap.planPeak[i], snap.planCap[i]));
        scale *= 1.05f;
        float labelW = 26, valueW = Math.min(92, w * 0.42f);
        float bx = x + labelW, bw = w - labelW - valueW - 4;
        for (int i = 0; i < 5; i++) {
            float ry = rowsTop + i * rowH, bh = Math.min(7, rowH - 4), by = ry + (rowH - bh) / 2 - 1;
            boolean shed = snap.shedFrom <= i && i > 0;
            float avg = snap.planAvg[i], peak = snap.planPeak[i], cap = snap.planCap[i];
            int status = avg > cap && cap > 0 || cap <= 0 && avg > 0 ? Theme.CONSUMPTION : peak > cap ? Theme.WARN : Theme.PRODUCTION;
            boolean hover = mx >= x && mx < x + w && my >= ry && my < ry + rowH;
            if (hover) c.rect(x - 2, ry, x + w + 2, ry + rowH, Theme.alpha(Theme.TEXT, 0x14), Canvas.L_PANEL);
            c.rect(x, by, x + 3, by + bh, LEVEL_COLORS[i], Canvas.L_MARK);
            c.text(i == 0 ? "0" : "0–" + i, x + 6, by + (bh - 7 * 0.75f) / 2, shed ? Theme.MUTED : Theme.TEXT, 0.75f);
            c.rect(bx, by, bx + bw, by + bh, Theme.PANEL_HI, Canvas.L_PANEL);
            c.rect(bx, by, bx + bw * Math.min(1, peak / scale), by + bh, Theme.alpha(status, 0x55), Canvas.L_FILL);
            c.rect(bx, by, bx + bw * Math.min(1, avg / scale), by + bh, Theme.alpha(status, shed ? 0x90 : 0xE0), Canvas.L_LINE);
            if (cap > 0) {
                float cx = bx + bw * Math.min(1, cap / scale);
                c.rect(cx - 0.6f, by - 2, cx + 0.6f, by + bh + 2, Theme.TEXT, Canvas.L_MARK);
                if (snap.shedMode != 0 && i > 0 && capThresholds[i] > 0) {
                    float tx = bx + bw * Math.min(1, cap * capThresholds[i] / 100f / scale);
                    c.rect(tx - 0.5f, by - 1, tx + 0.5f, by + bh + 1, LEVEL_COLORS[i], Canvas.L_MARK);
                }
            }
            String v = Units.compact(avg) + " / " + Units.compact(peak) + " · " + (cap > 0 ? Units.compact(cap) : "?");
            c.textRight(c.fit(v, valueW, 0.65f), x + w, by + (bh - 7 * 0.65f) / 2, shed ? Theme.MUTED : status, 0.65f);
            if (hover) planTooltip = planTooltip(snap, i);
            planRowY[i] = ry + rowH / 2;
            planRowX = bx + bw / 2;
        }
        float ly = rowsTop + 5 * rowH + 2;
        c.text(c.fit(GridViews.t("gridwatch.plan.legend"), w, 0.58f), x, ly, Theme.MUTED, 0.58f);
    }

    private String[] planTooltip(GridSnapshot snap, int level) {
        List<String> lines = new ArrayList<>();
        lines.add(GridViews.t("gridwatch.plan.tip_title", level));
        lines.add(GridViews.t("gridwatch.plan.tip_values", Units.rate(snap.planAvg[level]), Units.rate(snap.planPeak[level]),
                snap.planCap[level] > 0 ? Units.rate(snap.planCap[level]) : "?"));
        float avg = snap.planAvg[level], peak = snap.planPeak[level], cap = snap.planCap[level];
        lines.add(GridViews.t(cap <= 0 ? "gridwatch.plan.verdict_unknown" : peak <= cap ? "gridwatch.plan.verdict_safe"
                : avg <= cap ? "gridwatch.plan.verdict_stagger" : "gridwatch.plan.verdict_short"));
        for (SegmentStat s : snap.segments) {
            if (s.isRoot() || s.priority != level) continue;
            lines.add("  " + GridViews.name(s) + ": Ø " + Units.compact(s.demandAvg) + " · ▲ " + Units.compact(s.demandPeak)
                    + (s.genRate > 0 ? " · ⚡ " + Units.compact(s.genRate) : ""));
            if (lines.size() > 12) break;
        }
        return lines.toArray(String[]::new);
    }

    private void renderRules(GuiCanvas c, GridSnapshot snap, int mx, int my) {
        float x = left + 10, y = contentTop();
        float listW = w / 2f - 16;
        c.rect(x, y, x + listW, top + h - 28, Theme.PANEL, Canvas.L_PANEL);
        List<SegmentStat> subs = subnets(snap);
        if (subs.isEmpty()) {
            c.textCentered(GridViews.t("gridwatch.rules.none"), x + listW / 2, y + 30, Theme.MUTED, 0.85f);
        }
        float rowH = 20;
        int rows = (int) ((top + h - 28 - y) / rowH);
        ruleScroll = Math.max(0, Math.min(ruleScroll, Math.max(0, subs.size() - rows)));
        for (int i = 0; i < rows && i + ruleScroll < subs.size(); i++) {
            SegmentStat s = subs.get(i + ruleScroll);
            float ry = y + 2 + i * rowH;
            boolean sel = s.id == ruleSeg, hover = mx >= x && mx < x + listW && my >= ry && my < ry + rowH;
            if (sel || hover) c.rect(x + 1, ry, x + listW - 1, ry + rowH - 1, sel ? Theme.PANEL_HI : Theme.alpha(Theme.PANEL_HI, 0x80), Canvas.L_FILL);
            c.rect(x + 4, ry + 4, x + 7, ry + rowH - 5, s.color, Canvas.L_MARK);
            c.text(c.fit("  ".repeat(Math.max(0, s.depth - 1)) + GridViews.name(s), listW - 60, 0.8f), x + 11, ry + 3, Theme.TEXT, 0.8f);
            c.text(c.fit(PartitionScreen.ruleText(new ScheduleRule(ScheduleRule.Mode.byId(s.ruleMode), s.ruleA, s.ruleB, s.ruleInvert)), listW - 60, 0.65f),
                    x + 11, ry + 12, Theme.MUTED, 0.65f);
            c.textRight("P" + s.priority, x + listW - 5, ry + 3, Theme.MUTED, 0.75f);
            c.textRight(GridViews.stateLabel(s), x + listW - 5, ry + 12, GridViews.stateColor(s), 0.6f);
        }
        SegmentStat seg = ruleSeg == Long.MIN_VALUE ? null : findSeg(snap, ruleSeg);
        float rx = left + w / 2f + 4, rw = w / 2f - 14;
        if (seg == null) {
            c.text(GridViews.t("gridwatch.rules.select"), rx, y + 4, Theme.MUTED, 0.85f);
            return;
        }
        GridViews.subnetHeader(c, seg, rx, y, rw, 0.85f, headerReserve(seg));
        headerExtras(c, seg, rx + rw, y, mx, my);
        c.text(GridViews.t("gridwatch.rules.condition"), rx, y + 30, Theme.MUTED, 0.75f);
        ScheduleRule.Mode m = ScheduleRule.Mode.byId(ruleMode);
        if (m == ScheduleRule.Mode.GAME_TIME || m == ScheduleRule.Mode.REAL_TIME) {
            c.text(GridViews.t("gridwatch.rules.from"), rx, y + 65, Theme.TEXT, 0.8f);
            c.text(GridViews.t("gridwatch.rules.to"), rx + 98, y + 65, Theme.TEXT, 0.8f);
        } else if (m == ScheduleRule.Mode.STORAGE_ABOVE || m == ScheduleRule.Mode.STORAGE_BELOW) {
            c.text(GridViews.t("gridwatch.rules.percent"), rx, y + 65, Theme.TEXT, 0.8f);
        } else if (m == ScheduleRule.Mode.REDSTONE) {
            c.text(c.fit(GridViews.t("gridwatch.rules.redstone_hint"), rw, 0.7f), rx, y + 65, Theme.MUTED, 0.7f);
        }
        c.text(GridViews.t("gridwatch.rules.max_rate"), rx, y + 115, Theme.TEXT, 0.8f);
        c.text(c.fit(GridViews.t("gridwatch.rules.max_rate_hint") + (seg.maxRate > 0 ? " · " + GridViews.t("gridwatch.limit.short", Units.rate(seg.maxRate)) : ""), rw, 0.68f),
                rx, y + 130, Theme.MUTED, 0.68f);
    }

    private static List<SegmentStat> subnets(GridSnapshot snap) {
        List<SegmentStat> out = new ArrayList<>();
        for (SegmentStat s : snap.segments) if (!s.isRoot()) out.add(s);
        return out;
    }

    private static List<String> wrap(Canvas c, String text, float width, float scale) {
        List<String> lines = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String word : text.split(" ")) {
            String test = cur.isEmpty() ? word : cur + " " + word;
            if (c.textWidth(test, scale) > width && !cur.isEmpty()) {
                lines.add(cur.toString());
                cur = new StringBuilder(word);
            } else {
                cur = new StringBuilder(test);
            }
        }
        if (!cur.isEmpty()) lines.add(cur.toString());
        return lines;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int mode = nets.isOpen() ? -1 : OverrideSwitch.hit(switchHits, mx, my);
        if (mode >= 0 && switchSeg != null && switchSeg.partitionPos != null) {
            PacketDistributor.sendToServer(new Payloads.SegmentOverride(pos, switchSeg.partitionPos, mode));
            switchSeg.override = mode;
            net.minecraft.client.Minecraft.getInstance().getSoundManager().play(
                    net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
            return true;
        }
        if (tab == RULES) {
            GridSnapshot snap = snapshot();
            float x = left + 10, y = contentTop(), listW = w / 2f - 16;
            if (snap != null && mx >= x && mx < x + listW && my >= y && my < top + h - 28) {
                int i = (int) ((my - y - 2) / 20) + ruleScroll;
                List<SegmentStat> subs = subnets(snap);
                if (i >= 0 && i < subs.size()) {
                    SegmentStat s = subs.get(i);
                    ruleSeg = s.id;
                    ruleMode = s.ruleMode;
                    ruleA = s.ruleA;
                    ruleB = s.ruleB;
                    ruleInvert = s.ruleInvert;
                    maxRate = s.maxRate;
                    rebuildWidgets();
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    public void selectRuleSegment(SegmentStat s) {
        ruleSeg = s.id;
        ruleMode = s.ruleMode;
        ruleA = s.ruleA;
        ruleB = s.ruleB;
        ruleInvert = s.ruleInvert;
        maxRate = s.maxRate;
        rebuildWidgets();
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (tab == RULES) {
            ruleScroll -= (int) Math.signum(sy);
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }
}
