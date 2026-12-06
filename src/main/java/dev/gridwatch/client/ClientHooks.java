package dev.gridwatch.client;

import dev.gridwatch.net.Payloads;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;

/** Entry points from common code; only ever invoked on the client. */
public final class ClientHooks {
    private ClientHooks() {
    }

    public static void openMonitor(BlockPos pos) {
        Minecraft.getInstance().setScreen(new MonitorScreen(pos));
    }

    public static void openController(BlockPos pos) {
        Minecraft.getInstance().setScreen(new ControllerScreen(pos));
    }

    public static void openPartition(BlockPos pos) {
        Minecraft.getInstance().setScreen(new PartitionScreen(pos));
    }

    public static void openDisplay(BlockPos pos) {
        Minecraft.getInstance().setScreen(new DisplayScreen(pos));
    }

    public static void openRemote(GlobalPos link, boolean controller) {
        BaseGridScreen screen = controller ? new ControllerScreen(link.pos()) : new MonitorScreen(link.pos());
        screen.remote = true;
        Minecraft.getInstance().setScreen(screen);
    }

    public static void onSnapshot(Payloads.Snapshot p) {
        ClientData.put(p.pos(), p.snapshot());
    }

    public static void onXray(Payloads.XrayResult p) {
        XrayView.onResult(p);
    }

    public static void onAnalyzerInfo(Payloads.AnalyzerInfo p) {
        ClientData.analyzer = p;
        ClientData.analyzerTime = System.currentTimeMillis();
        if (!p.path().isEmpty()) {
            ClientData.bypassPath = p.path();
            ClientData.bypassUntil = System.currentTimeMillis() + 15000;
        }
    }
}
