package dev.gridwatch.energy;

import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.energy.IEnergyStorage;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Auto-detected wireless links: when the very same storage object is handed out at several non-adjacent
 * positions (typical for ender/quantum storages sharing one buffer), those positions are one network.
 */
public final class SharedStorageLinks {
    private static final Map<Integer, Set<GlobalPos>> GROUPS = new HashMap<>();
    private static final Map<GlobalPos, Integer> BY_POS = new HashMap<>();

    private SharedStorageLinks() {
    }

    static void report(IEnergyStorage storage, ResourceKey<Level> dim, LongSet positions) {
        report(storage, storage.getMaxEnergyStored(), dim, positions);
    }

    /** {@code key} is the shared buffer object (compared by identity), {@code capacity} must be positive to count. */
    public static synchronized void report(Object key, long capacity, ResourceKey<Level> dim, LongSet positions) {
        if (capacity <= 0) return;
        BlockPos first = BlockPos.of(positions.iterator().nextLong());
        boolean spread = false;
        for (long p : positions) if (BlockPos.of(p).distManhattan(first) > 2) spread = true;
        if (!spread) return;
        int id = System.identityHashCode(key);
        Set<GlobalPos> group = GROUPS.computeIfAbsent(id, k -> new HashSet<>());
        for (long p : positions) {
            GlobalPos g = GlobalPos.of(dim, BlockPos.of(p));
            group.add(g);
            BY_POS.put(g, id);
        }
    }

    public static synchronized Set<GlobalPos> linkedTo(ResourceKey<Level> dim, BlockPos pos) {
        Integer id = BY_POS.get(GlobalPos.of(dim, pos));
        if (id == null) return Set.of();
        return Set.copyOf(GROUPS.getOrDefault(id, Set.of()));
    }

    public static synchronized void clear() {
        GROUPS.clear();
        BY_POS.clear();
    }
}
