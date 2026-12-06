package dev.gridwatch.client;

import dev.gridwatch.block.entity.PartitionBlockEntity;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.logic.ScheduleRule;
import dev.gridwatch.logic.Units;
import dev.gridwatch.net.Payloads;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

public class PartitionScreen extends BaseGridScreen {
    private EditBox nameBox;
    private String name;
    private int priority, color, direction, redstoneMode;
    private boolean on;
    private boolean loaded;

    public PartitionScreen(BlockPos pos) {
        super(Component.translatable("block.gridwatch.network_partition"), pos);
    }

    @Override
    protected String[] tabs() {
        return new String[0];
    }

    @Override
    protected boolean subscribes() {
        return false;
    }

    private PartitionBlockEntity be() {
        return minecraft != null && minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof PartitionBlockEntity p ? p : null;
    }

    @Override
    protected void init() {
        PartitionBlockEntity be = be();
        if (be != null && !loaded) {
            name = be.name();
            priority = be.priority();
            color = be.color();
            on = be.manualOn();
            direction = be.directionMode();
            redstoneMode = be.redstoneMode();
            loaded = true;
        }
        if (!loaded) name = "";
        super.init();
        w = Math.min(320, width - 16);
        h = Math.min(220, height - 16);
        left = (width - w) / 2;
        top = (height - h) / 2;
        clearWidgets();
        initWidgets();
    }

    @Override
    protected void initWidgets() {
        int x = left + 10, y = contentTop() + 12;
        nameBox = new EditBox(font, x, y, w - 20, 16, Component.translatable("gridwatch.partition.name"));
        nameBox.setMaxLength(32);
        nameBox.setValue(name == null ? "" : name);
        nameBox.setHint(Component.translatable("gridwatch.partition.name_hint"));
        nameBox.setResponder(s -> name = s);
        nameBox.setEditable(!crossLink());
        addRenderableWidget(nameBox);
        y += 36;
        for (int p = 0; p <= PartitionBlockEntity.MAX_PRIORITY; p++) {
            final int level = p;
            Button b = Button.builder(Component.literal(String.valueOf(p)), btn -> {
                priority = level;
                send();
                rebuildWidgets();
            }).bounds(x + p * 26, y, 24, 16).build();
            b.active = p != priority && !crossLink();
            addRenderableWidget(b);
        }
        y += 50;
        int bw = (w - 26) / 3;
        addRenderableWidget(Button.builder(Component.translatable(on ? "gridwatch.partition.on" : "gridwatch.partition.off"), b -> {
            on = !on;
            send();
            rebuildWidgets();
        }).bounds(x, y, bw, 16).build());
        addRenderableWidget(Button.builder(Component.translatable("gridwatch.partition.redstone." + redstoneMode), b -> {
            redstoneMode = (redstoneMode + 1) % 3;
            send();
            rebuildWidgets();
        }).bounds(x + bw + 3, y, bw, 16).build());
        PartitionBlockEntity pe = be();
        Component dirLabel = crossLink() && direction > 0 && pe != null
                ? Component.translatable("gridwatch.partition.direction_cross." + direction, pe.peerA(), pe.peerB())
                : Component.translatable("gridwatch.partition.direction." + direction);
        addRenderableWidget(Button.builder(dirLabel, b -> {
            direction = (direction + 1) % 3;
            send();
            rebuildWidgets();
        }).bounds(x + 2 * (bw + 3), y, bw, 16).build());
    }

    private void send() {
        PacketDistributor.sendToServer(new Payloads.PartitionConfig(pos, name == null ? "" : name, priority, color, on, direction, redstoneMode));
    }

    @Override
    public void onClose() {
        if (loaded) send();
        super.onClose();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 257 && nameBox.isFocused()) {
            send();
            nameBox.setFocused(false);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected void renderContent(GuiCanvas c, int mx, int my, float pt) {
        PartitionBlockEntity be = be();
        int x = left + 10, y = contentTop();
        c.text(GridViews.t("gridwatch.partition.name"), x, y + 2, Theme.MUTED, 0.8f);
        c.text(GridViews.t("gridwatch.partition.priority"), x, y + 36, Theme.MUTED, 0.8f);
        c.text(GridViews.t("gridwatch.partition.priority_hint"), x + 136, y + 52, Theme.MUTED, 0.7f);
        c.text(GridViews.t("gridwatch.partition.color"), x, y + 70, Theme.MUTED, 0.8f);
        for (int i = 0; i < PartitionBlockEntity.COLORS.length; i++) {
            float sx = x + i * 18, sy = y + 80;
            int col = PartitionBlockEntity.COLORS[i];
            if ((col | 0xFF000000) == (color | 0xFF000000)) c.rect(sx - 2, sy - 2, sx + 16, sy + 12, Theme.TEXT, Canvas.L_FILL);
            c.rect(sx, sy, sx + 14, sy + 10, col, Canvas.L_LINE);
        }
        c.text(GridViews.t("gridwatch.partition.switching"), x, y + 98, Theme.MUTED, 0.8f);
        if (be == null) return;
        float iy = y + 132;
        c.rect(x, iy, left + w - 10, top + h - 8, Theme.PANEL, Canvas.L_PANEL);
        SegmentStat fake = new SegmentStat();
        fake.state = be.stateCode();
        String status = GridViews.stateLabel(fake);
        c.text(GridViews.t("gridwatch.partition.status") + ": ", x + 5, iy + 5, Theme.MUTED, 0.8f);
        c.text(status, x + 5 + c.textWidth(GridViews.t("gridwatch.partition.status") + ": ", 0.8f), iy + 5, GridViews.stateColor(fake), 0.8f);
        c.text("↓ " + Units.rate(be.rateDown()) + "   ↑ " + Units.rate(be.rateUp()), x + 5, iy + 16, Theme.FLOW, 0.8f);
        c.text(GridViews.t("gridwatch.partition.redstone_level", be.redstone()), x + 5, iy + 27, Theme.MUTED, 0.75f);
        String[] role = roleLine(be);
        c.text(c.fit(role[0], w - 30, 0.75f), x + 5, iy + 49, (int) Long.parseLong(role[1], 16), 0.75f);
        String ctrl = crossLink() ? GridViews.t("gridwatch.partition.coupling_rules") : be.isGridControlled() ? GridViews.t("gridwatch.partition.controlled", ruleText(be.rule()))
                + (be.maxRate() > 0 ? " · " + GridViews.t("gridwatch.limit.short", Units.rate(be.maxRate())) : "")
                : GridViews.t("gridwatch.partition.uncontrolled");
        c.text(c.fit(ctrl, w - 30, 0.75f), x + 5, iy + 38, Theme.MUTED, 0.75f);
    }

    /** Text and colour describing the role of the partition in its grid. */
    static String[] roleLine(PartitionBlockEntity be) {
        return switch (be.linkKind()) {
            case FEED -> be.groupSize() > 1
                    ? new String[]{GridViews.t("gridwatch.partition.role.feed_group", be.groupIndex() + 1, be.groupSize(), be.peerB()), hex(Theme.ACCENT)}
                    : new String[]{GridViews.t("gridwatch.partition.role.feed", be.peerB()), hex(Theme.MUTED)};
            case CROSS -> new String[]{GridViews.t("gridwatch.partition.role.cross", be.peerA(), be.peerB()), hex(Theme.WARN)};
            case BYPASSED -> new String[]{GridViews.t("gridwatch.partition.role.bypassed", be.bypassLength()), hex(Theme.OFF)};
            case DANGLING -> new String[]{GridViews.t("gridwatch.partition.role.dangling"), hex(Theme.MUTED)};
            default -> new String[]{GridViews.t("gridwatch.partition.role.standalone"), hex(Theme.MUTED)};
        };
    }

    private static String hex(int argb) {
        return Integer.toHexString(argb);
    }

    private boolean crossLink() {
        PartitionBlockEntity be = be();
        return be != null && be.linkKind() == dev.gridwatch.grid.PartitionLink.Kind.CROSS;
    }

    public static String ruleText(ScheduleRule r) {
        String mode = GridViews.t("gridwatch.rule." + r.mode().name().toLowerCase(java.util.Locale.ROOT));
        return switch (r.mode()) {
            case GAME_TIME, REAL_TIME -> mode + " " + ScheduleRule.formatMinute(r.a()) + "–" + ScheduleRule.formatMinute(r.b()) + (r.invert() ? " (¬)" : "");
            case STORAGE_ABOVE, STORAGE_BELOW -> mode + " " + r.a() + "%" + (r.invert() ? " (¬)" : "");
            case REDSTONE -> mode + (r.invert() ? " (¬)" : "");
            default -> mode;
        };
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int x = left + 10, y = contentTop();
        for (int i = 0; i < PartitionBlockEntity.COLORS.length && !crossLink(); i++) {
            float sx = x + i * 18, sy = y + 80;
            if (mx >= sx && mx < sx + 14 && my >= sy && my < sy + 10) {
                color = PartitionBlockEntity.COLORS[i];
                send();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }
}
