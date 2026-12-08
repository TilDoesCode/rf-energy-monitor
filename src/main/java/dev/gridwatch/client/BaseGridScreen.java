package dev.gridwatch.client;

import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.net.Payloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Shared frame for all GridWatch screens: dark panel, title, tab strip and periodic snapshot subscription. */
public abstract class BaseGridScreen extends Screen {
    protected final BlockPos pos;
    protected int left, top, w, h;
    protected int tab;
    protected long focus = dev.gridwatch.data.SegmentStat.ALL_ID;
    protected int range;
    private int ticks;
    protected float time;
    public boolean remote;
    public static boolean suppressHover;
    public static int[] demoMouse;

    protected BaseGridScreen(Component title, BlockPos pos) {
        super(title);
        this.pos = pos;
    }

    protected abstract String[] tabs();

    public void selectTab(int t) {
        tab = t;
        rebuildWidgets();
        onTabChanged();
    }

    public void setFocus(long id) {
        focus = id;
        rebuildWidgets();
        if (subscribes()) subscribe();
    }

    protected boolean wantsDevices() {
        return false;
    }

    protected boolean subscribes() {
        return true;
    }

    @Override
    protected void init() {
        w = (int) Math.min(Math.min(Math.max(440, width * 0.72f), 620), width - 16);
        h = (int) Math.min(Math.min(Math.max(270, height * 0.76f), 370), height - 16);
        left = (width - w) / 2;
        top = (height - h) / 2;
        initWidgets();
        if (subscribes()) subscribe();
    }

    protected void initWidgets() {
    }

    protected void subscribe() {
        PacketDistributor.sendToServer(new Payloads.Subscribe(pos, focus, range, wantsDevices(), deviceSortCode()));
    }

    protected int deviceSortCode() {
        return 0;
    }

    @Override
    public void tick() {
        super.tick();
        if (subscribes() && ++ticks % 20 == 0) subscribe();
        if (!remote && minecraft != null && minecraft.player != null && minecraft.player.distanceToSqr(pos.getCenter()) > 64 * 64) onClose();
    }

    protected GridSnapshot snapshot() {
        return ClientData.get(pos);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        if (suppressHover) mx = my = -1000;
        if (demoMouse != null) {
            mx = demoMouse[0];
            my = demoMouse[1];
        }
        time += pt / 20f;
        renderBackground(g, mx, my, pt);
        GuiCanvas c = new GuiCanvas(g);
        c.rect(left, top, left + w, top + h, Theme.BG, Canvas.L_BG);
        c.frame(left, top, left + w, top + h, 1, Theme.BORDER, Canvas.L_PANEL);
        c.rect(left + 1, top + 1, left + w - 1, top + 18, Theme.PANEL, Canvas.L_PANEL);
        c.rect(left + 1, top + 18, left + w - 1, top + 19, Theme.ACCENT, Canvas.L_FILL);
        String[] tabs = tabs();
        float ts = tabScale();
        float tabsW = 0;
        for (String t : tabs) tabsW += c.textWidth(GridViews.t(t), ts) + 12;
        c.text(c.fit(title.getString(), w - tabsW - 18, 1f), left + 7, top + 6, Theme.TEXT, 1f);
        float tx = left + w - 6;
        for (int i = tabs.length - 1; i >= 0; i--) {
            String label = GridViews.t(tabs[i]);
            float tw = c.textWidth(label, ts) + 10;
            tx -= tw;
            boolean hover = mx >= tx && mx < tx + tw && my >= top + 3 && my < top + 17;
            if (i == tab) c.rect(tx, top + 3, tx + tw, top + 18, Theme.PANEL_HI, Canvas.L_FILL);
            if (i == tab) c.rect(tx, top + 16, tx + tw, top + 18, Theme.ACCENT, Canvas.L_LINE);
            c.text(label, tx + 5, top + 7, i == tab ? Theme.TEXT : hover ? Theme.ACCENT : Theme.MUTED, ts);
            tx -= 2;
        }
        GridViews.hoverX = mx;
        GridViews.hoverY = my;
        renderContent(c, mx, my, pt);
        GridViews.hoverX = GridViews.hoverY = Float.NaN;
        g.pose().pushPose();
        g.pose().translate(0, 0, 20);
        for (Renderable r : renderables) r.render(g, mx, my, pt);
        renderOverlay(c, mx, my);
        g.pose().popPose();
    }

    /** Tab font scale: smaller when many tabs would not leave room for the title. */
    protected float tabScale() {
        float total = 0;
        for (String t : tabs()) total += font.width(GridViews.t(t)) + 12;
        return total * 0.85f > w - 120 ? 0.72f : 0.85f;
    }

    protected abstract void renderContent(GuiCanvas c, int mx, int my, float pt);

    protected void renderOverlay(GuiCanvas c, int mx, int my) {
    }

    protected int contentTop() {
        return top + 24;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        String[] tabs = tabs();
        float tx = left + w - 6;
        for (int i = tabs.length - 1; i >= 0; i--) {
            float tw = font.width(GridViews.t(tabs[i])) * tabScale() + 10;
            tx -= tw;
            if (mx >= tx && mx < tx + tw && my >= top + 3 && my < top + 17 && i != tab) {
                tab = i;
                rebuildWidgets();
                onTabChanged();
                return true;
            }
            tx -= 2;
        }
        return super.mouseClicked(mx, my, button);
    }

    protected void onTabChanged() {
        if (subscribes()) subscribe();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        renderTransparentBackground(g);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    protected static float tooltipWidth(GuiCanvas c, String[] lines) {
        float w = 0;
        for (String l : lines) w = Math.max(w, c.textWidth(l, 0.8f));
        return w + 10;
    }

    protected static void tooltipBox(GuiCanvas c, String[] lines, float x, float y) {
        float w = tooltipWidth(c, lines) - 10;
        float h = lines.length * 9 + 6;
        c.rect(x, y, x + w + 10, y + h, 0xF0101418, Canvas.L_TEXT);
        c.frame(x, y, x + w + 10, y + h, 1, Theme.BORDER, Canvas.L_TEXT);
        for (int i = 0; i < lines.length; i++) c.text(lines[i], x + 5, y + 4 + i * 9, i == 0 ? Theme.TEXT : Theme.MUTED, 0.8f);
    }
}
