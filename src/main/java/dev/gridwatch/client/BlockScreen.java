package dev.gridwatch.client;

import dev.gridwatch.energy.GeneratorCapacity;
import dev.gridwatch.item.GridAnalyzerItem;
import dev.gridwatch.logic.Role;
import dev.gridwatch.logic.Units;
import dev.gridwatch.net.Payloads;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/** Analyzer details of one FE block: live values, generator capacity (entered / mod / measured) and its wireless channel. */
public class BlockScreen extends BaseGridScreen {
    private static final int BTN_W = 96;
    @Nullable
    private final BlockPos via;
    @Nullable
    private final Screen parent;
    private EditBox valueBox;
    private Button applyBtn, autoBtn, resetBtn, channelBtn, statsBtn;
    private String error = "";
    private String draft;
    private int ticks;

    public BlockScreen(BlockPos pos, @Nullable BlockPos via, @Nullable Screen parent) {
        super(Component.translatable("gridwatch.block.title"), pos);
        this.via = via;
        this.parent = parent;
    }

    @Override
    protected String[] tabs() {
        return new String[0];
    }

    @Override
    protected boolean subscribes() {
        return false;
    }

    private Payloads.BlockInfo info() {
        return ClientData.blockInfo(pos);
    }

    private boolean producer() {
        Payloads.BlockInfo i = info();
        return i != null && Role.byId(i.role()) == Role.PRODUCER;
    }

    @Override
    protected void init() {
        w = Math.min(300, width - 16);
        h = Math.min(226, height - 16);
        left = (width - w) / 2;
        top = (height - h) / 2;
        clearWidgets();
        initWidgets();
        query();
    }

    private void query() {
        PacketDistributor.sendToServer(new Payloads.BlockQuery(pos, via));
    }

    @Override
    protected void initWidgets() {
        int x = left + 10, bottom = top + h - 24;
        int capY = contentTop() + 122;
        valueBox = new EditBox(font, x + 84, capY, 70, 14, Component.translatable("gridwatch.block.enter"));
        valueBox.setMaxLength(16);
        valueBox.setHint(Component.translatable("gridwatch.block.hint").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        if (draft != null) valueBox.setValue(draft);
        valueBox.setResponder(s -> {
            draft = s;
            error = "";
        });
        addRenderableWidget(valueBox);
        applyBtn = addRenderableWidget(Button.builder(Component.translatable("gridwatch.block.apply"), b -> apply()).bounds(x + 160, capY - 1, 70, 16).build());
        autoBtn = addRenderableWidget(Button.builder(Component.translatable("gridwatch.block.auto"), b -> send(Payloads.BlockAction.CLEAR, 0))
                .bounds(x, capY + 20, BTN_W, 16).build());
        resetBtn = addRenderableWidget(Button.builder(Component.translatable("gridwatch.block.reset_peak"), b -> send(Payloads.BlockAction.RESET_PEAK, 0))
                .bounds(x + BTN_W + 4, capY + 20, BTN_W + 30, 16).build());
        statsBtn = addRenderableWidget(Button.builder(Component.translatable("gridwatch.block.reset_stats"), b -> send(Payloads.BlockAction.RESET_STATS, 0))
                .bounds(x, contentTop() + 90, BTN_W + 30, 16).build());
        channelBtn = addRenderableWidget(Button.builder(Component.empty(), b -> send(Payloads.BlockAction.TOGGLE_CHANNEL, 0))
                .bounds(x, bottom, 170, 16).build());
        addRenderableWidget(Button.builder(Component.translatable(parent != null ? "gridwatch.block.back" : "gridwatch.block.close"), b -> onClose())
                .bounds(left + w - 10 - 70, bottom, 70, 16).build());
        updateWidgets();
    }

    private void updateWidgets() {
        Payloads.BlockInfo i = info();
        boolean gen = producer();
        valueBox.visible = applyBtn.visible = autoBtn.visible = resetBtn.visible = gen;
        autoBtn.active = i != null && i.manual() >= 0;
        resetBtn.active = i != null && i.peak() > 0;
        Role r = i == null ? Role.UNKNOWN : Role.byId(i.role());
        statsBtn.visible = !gen && i != null && r != Role.STORAGE && r != Role.CABLE && r != Role.GRIDWATCH && r != Role.UNKNOWN;
        statsBtn.active = i != null && i.avg() >= 0;
        ItemStack held = analyzer();
        channelBtn.visible = held != null && i != null && i.energy() && via == null;
        if (held != null && i != null) {
            int ch = GridAnalyzerItem.channel(held);
            channelBtn.setMessage(Component.translatable(i.channel() == ch ? "gridwatch.block.channel_remove" : "gridwatch.block.channel_add", ch));
        }
    }

    @Nullable
    private ItemStack analyzer() {
        if (minecraft == null || minecraft.player == null) return null;
        if (minecraft.player.getMainHandItem().getItem() instanceof GridAnalyzerItem) return minecraft.player.getMainHandItem();
        if (minecraft.player.getOffhandItem().getItem() instanceof GridAnalyzerItem) return minecraft.player.getOffhandItem();
        return null;
    }

    private void apply() {
        double v = Units.parse(valueBox.getValue());
        if (v < 0) {
            error = GridViews.t("gridwatch.block.invalid");
            return;
        }
        draft = "";
        valueBox.setValue("");
        send(Payloads.BlockAction.SET, (float) v);
    }

    private void send(int action, float value) {
        PacketDistributor.sendToServer(new Payloads.BlockAction(pos, via, action, value));
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((key == 257 || key == 335) && valueBox != null && valueBox.isFocused()) {
            apply();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void tick() {
        super.tick();
        if (++ticks % 20 == 0) query();
        if (valueBox != null) updateWidgets();
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    protected void renderContent(GuiCanvas c, int mx, int my, float pt) {
        Payloads.BlockInfo i = info();
        float x = left + 10, y = contentTop(), cw = w - 20;
        if (i == null) {
            c.textCentered(GridViews.t("gridwatch.screen.loading"), left + w / 2f, top + h / 2f, Theme.MUTED, 1f);
            return;
        }
        if (!i.energy()) {
            c.textCentered(GridViews.t("gridwatch.block.no_energy"), left + w / 2f, top + h / 2f, Theme.MUTED, 0.9f);
            return;
        }
        Role role = Role.byId(i.role());
        c.rect(x, y, x + 3, y + 20, i.color(), Canvas.L_MARK);
        c.text(c.fit(MonitorScreen.blockName(i.blockId()), cw - 90, 1.1f), x + 7, y + 1, Theme.TEXT, 1.1f);
        c.textRight(GridViews.t("gridwatch.role." + role.key()), x + cw, y + 2, MonitorScreen.roleColor(role), 0.8f);
        String net = i.segment().isEmpty() ? GridViews.t("gridwatch.xray.untracked") : GridViews.t("gridwatch.analyzer.part_of", i.segment());
        c.text(c.fit(net + "  ·  " + pos.toShortString(), cw - 10, 0.7f), x + 7, y + 13, Theme.MUTED, 0.7f);
        float ry = y + 28;
        c.rect(x, ry, x + cw, ry + 42, Theme.PANEL, Canvas.L_PANEL);
        c.text(GridViews.t("gridwatch.devices.out") + ": " + Units.rate(i.out()), x + 5, ry + 4, i.out() > 0 ? Theme.PRODUCTION : Theme.MUTED, 0.8f);
        c.text(GridViews.t("gridwatch.devices.in") + ": " + Units.rate(i.in()), x + cw / 2, ry + 4, i.in() > 0 ? Theme.CONSUMPTION : Theme.MUTED, 0.8f);
        String stored = i.capacity() > 0 ? Units.energy(i.stored()) + " / " + Units.energy(i.capacity()) : "—";
        c.text(GridViews.t("gridwatch.devices.stored") + ": " + stored, x + 5, ry + 16, Theme.STORAGE, 0.8f);
        if (i.channel() > 0) c.text(GridViews.t("gridwatch.analyzer.on_channel", i.channel()), x + cw / 2, ry + 16, Theme.FLOW, 0.8f);
        boolean stats = role != Role.STORAGE && role != Role.CABLE && role != Role.GRIDWATCH && role != Role.UNKNOWN;
        String statLine = !stats ? GridViews.t("gridwatch.block.stats_none_role")
                : i.avg() < 0 ? GridViews.t("gridwatch.block.stats_pending")
                : GridViews.t(producer() ? "gridwatch.block.stats_gen" : "gridwatch.block.stats_use", Units.rate(i.avg()), Units.rate(i.max()));
        c.text(c.fit(statLine, cw - 10, 0.8f), x + 5, ry + 28, stats && i.avg() >= 0 ? Theme.TEXT : Theme.MUTED, 0.8f);
        float cy = ry + 48;
        if (!producer()) {
            c.text(c.fit(GridViews.t("gridwatch.block.only_generators"), cw, 0.7f), x, cy, Theme.MUTED, 0.7f);
            return;
        }
        c.text(GridViews.t("gridwatch.block.capacity"), x, cy, Theme.TEXT, 0.9f);
        String eff = i.effective() > 0 ? Units.rate(i.effective()) : "—";
        String src = GridViews.t("gridwatch.cap.source." + GeneratorCapacity.source((byte) i.source()));
        c.textRight(eff + "  (" + src + ")", x + cw, cy, CapacityViews.sourceColor((byte) i.source()), 0.9f);
        float ly = cy + 12;
        row(c, x, ly, cw, GridViews.t("gridwatch.block.measured"), i.peak() > 0
                ? Units.rate(i.peak()) + "  ·  " + GridViews.t("gridwatch.block.now", Units.rate(i.generation())) : GridViews.t("gridwatch.block.not_yet"),
                i.source() == GeneratorCapacity.SRC_MEASURED);
        row(c, x, ly + 10, cw, GridViews.t("gridwatch.block.mod"), i.nominal() >= 0 ? Units.rate(i.nominal()) : GridViews.t("gridwatch.block.mod_none"),
                i.source() == GeneratorCapacity.SRC_MOD);
        row(c, x, ly + 20, cw, GridViews.t("gridwatch.block.manual"), i.manual() >= 0 ? Units.rate(i.manual()) : "—",
                i.source() == GeneratorCapacity.SRC_MANUAL);
        c.text(GridViews.t("gridwatch.block.enter") + ":", x, valueBox.getY() + 3, Theme.MUTED, 0.75f);
        if (!error.isEmpty()) c.text(error, x, valueBox.getY() + 41, Theme.OFF, 0.7f);
        else c.text(c.fit(GridViews.t("gridwatch.block.priority_hint"), cw, 0.62f), x, valueBox.getY() + 41, Theme.MUTED, 0.62f);
    }

    private static void row(GuiCanvas c, float x, float y, float w, String label, String value, boolean active) {
        if (active) c.rect(x - 2, y - 1.5f, x + w + 2, y + 8.5f, Theme.alpha(Theme.ACCENT, 0x30), Canvas.L_FILL);
        c.text(label, x + 2, y, active ? Theme.TEXT : Theme.MUTED, 0.75f);
        c.textRight(value, x + w, y, active ? Theme.TEXT : Theme.MUTED, 0.75f);
    }
}
