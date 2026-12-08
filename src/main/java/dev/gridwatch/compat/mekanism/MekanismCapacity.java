package dev.gridwatch.compat.mekanism;

import dev.gridwatch.compat.ModCapacity;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.LongSupplier;
import java.util.function.ToDoubleFunction;

/** Configured peak production of Mekanism Generators in Joules/t (solar, advanced solar, heat, bio, wind). */
public final class MekanismCapacity {
    private MekanismCapacity() {
    }

    public static ToDoubleFunction<BlockEntity> resolve(Class<?> cls) throws ReflectiveOperationException {
        Method configuredMax = ModCapacity.find(cls, "getConfiguredMax");
        if (configuredMax != null && configuredMax.getReturnType() == long.class) {
            return be -> call(configuredMax, be);
        }
        String simple = cls.getSimpleName();
        if (simple.equals("TileEntityHeatGenerator")) {
            Field f = cls.getDeclaredField("MAX_PRODUCTION");
            f.setAccessible(true);
            LongSupplier max = (LongSupplier) f.get(null);
            return be -> max.getAsLong();
        }
        if (simple.equals("TileEntityBioGenerator")) {
            LongSupplier gen = config("bioGeneration");
            return be -> gen.getAsLong();
        }
        if (simple.equals("TileEntityWindGenerator")) {
            LongSupplier min = config("windGenerationMin");
            Method multiplier = ModCapacity.find(cls, "getMultiplier");
            if (multiplier == null || multiplier.getReturnType() != double.class) return null;
            return be -> {
                try {
                    return min.getAsLong() * (double) multiplier.invoke(be);
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            };
        }
        return null;
    }

    private static double call(Method m, Object target) {
        try {
            return ((Number) m.invoke(target)).doubleValue();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static LongSupplier config(String field) throws ReflectiveOperationException {
        Class<?> cfg = Class.forName("mekanism.generators.common.config.MekanismGeneratorsConfig");
        Object generators = cfg.getField("generators").get(null);
        return (LongSupplier) generators.getClass().getField(field).get(generators);
    }
}
