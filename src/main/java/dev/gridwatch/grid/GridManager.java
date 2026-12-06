package dev.gridwatch.grid;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Server-wide registry of live grids. Grids are created on demand and dropped when nobody uses them. */
public final class GridManager {
    private static final List<GridInstance> INSTANCES = new ArrayList<>();
    private static long now;
    private static final int EXPIRE_TICKS = 600;

    private GridManager() {
    }

    public static long now() {
        return now;
    }

    public static GridInstance get(ServerLevel level, BlockPos pos) {
        GlobalPos gp = GlobalPos.of(level.dimension(), pos);
        GridInstance found = find(gp);
        if (found != null) {
            found.touch();
            return found;
        }
        GridInstance inst = new GridInstance(level.getServer(), gp, now);
        inst.rescan(now);
        INSTANCES.add(inst);
        return inst;
    }

    @Nullable
    public static GridInstance find(GlobalPos pos) {
        for (GridInstance i : INSTANCES) if (i.isAlive() && i.contains(pos)) return i;
        return null;
    }

    /** Re-evaluates switching of every grid containing the position on its next tick (redstone, settings). */
    public static void controlChanged(GlobalPos pos) {
        for (GridInstance i : INSTANCES) if (i.isAlive() && i.contains(pos)) i.markControlDirty();
    }

    /** A partition's settings were edited: copy them to its parallel feeds and re-evaluate. */
    public static void partitionEdited(GlobalPos pos) {
        for (GridInstance i : INSTANCES) if (i.isAlive() && i.contains(pos)) i.syncGroupFrom(pos);
    }

    /** Forces every grid containing the position to rescan on its next tick. */
    public static void invalidate(GlobalPos pos) {
        for (GridInstance i : INSTANCES) if (i.contains(pos)) i.requestRescan();
    }

    public static void tick(MinecraftServer server) {
        now = server.overworld().getGameTime();
        INSTANCES.removeIf(i -> !i.isAlive() || now - i.lastTouched() > EXPIRE_TICKS);
        for (GridInstance i : new ArrayList<>(INSTANCES)) {
            if (i.isAlive()) i.tick(now);
        }
        dedupe();
    }

    private static void dedupe() {
        for (int a = 0; a < INSTANCES.size(); a++) {
            GridInstance x = INSTANCES.get(a);
            if (!x.isAlive()) continue;
            for (int b = a + 1; b < INSTANCES.size(); b++) {
                GridInstance y = INSTANCES.get(b);
                if (!y.isAlive()) continue;
                if (x.topology().contains(y.anchor) || y.topology().contains(x.anchor)) {
                    GridInstance older = x.created <= y.created ? x : y;
                    GridInstance younger = older == x ? y : x;
                    younger.kill();
                    older.touch();
                    older.requestRescan();
                }
            }
        }
    }

    public static List<GridInstance> all() {
        return java.util.Collections.unmodifiableList(INSTANCES);
    }

    public static void clear() {
        INSTANCES.clear();
    }

    public static int count() {
        return INSTANCES.size();
    }
}
