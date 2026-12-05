package dev.gridwatch.energy;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.BlockCapability;

import java.util.IdentityHashMap;
import java.util.Map;

/** Extra block capabilities (other energy APIs) whose handlers get a counting proxy; filled by optional compat code. */
public final class CapabilityWrappers {
    @FunctionalInterface
    public interface Wrapper {
        Object wrap(Object handler, Level level, BlockPos pos);
    }

    private static volatile Map<BlockCapability<?, ?>, Wrapper> wrappers = Map.of();

    private CapabilityWrappers() {
    }

    public static synchronized void register(BlockCapability<?, ?> capability, Wrapper wrapper) {
        Map<BlockCapability<?, ?>, Wrapper> copy = new IdentityHashMap<>(wrappers);
        copy.put(capability, wrapper);
        wrappers = copy;
    }

    public static Wrapper get(BlockCapability<?, ?> capability) {
        Map<BlockCapability<?, ?>, Wrapper> map = wrappers;
        return map.isEmpty() ? null : map.get(capability);
    }

    public static boolean isEmpty() {
        return wrappers.isEmpty();
    }
}
