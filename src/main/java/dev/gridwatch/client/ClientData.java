package dev.gridwatch.client;

import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.net.Payloads;
import net.minecraft.core.BlockPos;

import java.util.HashMap;
import java.util.Map;

public final class ClientData {
    private static final Map<BlockPos, GridSnapshot> SNAPSHOTS = new HashMap<>();
    public static Payloads.AnalyzerInfo analyzer;
    public static long analyzerTime;
    public static java.util.List<net.minecraft.core.BlockPos> bypassPath = java.util.List.of();
    public static long bypassUntil;

    private ClientData() {
    }

    public static void put(BlockPos pos, GridSnapshot s) {
        SNAPSHOTS.put(pos, s);
    }

    public static GridSnapshot get(BlockPos pos) {
        return SNAPSHOTS.get(pos);
    }

    public static void clear() {
        SNAPSHOTS.clear();
        analyzer = null;
        bypassPath = java.util.List.of();
    }
}
