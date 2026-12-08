package dev.gridwatch.compat;

import dev.gridwatch.GridWatch;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToDoubleFunction;

/**
 * Nominal generation (FE/t) that some mods know internally but expose through no standard: Powah's configured generation and
 * Mekanism's configured peak production. Everything is looked up defensively; any mismatch after a mod update falls back to
 * "unknown" (and with it to the measured value) instead of failing.
 */
public final class ModCapacity {
    private static final ToDoubleFunction<BlockEntity> NONE = be -> -1;
    private static final Map<Class<?>, ToDoubleFunction<BlockEntity>> CACHE = new ConcurrentHashMap<>();

    private ModCapacity() {
    }

    /** Nominal generation of the block entity in FE/t, or -1 when the mod does not reveal it. */
    public static double nominal(BlockEntity be) {
        if (be == null) return -1;
        ToDoubleFunction<BlockEntity> f = CACHE.computeIfAbsent(be.getClass(), ModCapacity::resolve);
        try {
            double v = f.applyAsDouble(be);
            return Double.isFinite(v) && v >= 0 ? v : -1;
        } catch (Throwable t) {
            CACHE.put(be.getClass(), NONE);
            GridWatch.LOG.debug("Nominal capacity lookup failed for {}, falling back to measurement", be.getClass().getName(), t);
            return -1;
        }
    }

    private static ToDoubleFunction<BlockEntity> resolve(Class<?> cls) {
        try {
            String name = cls.getName();
            if (name.startsWith("owmii.powah.") && ModList.get().isLoaded("powah")) {
                Method m = find(cls, "getGeneration");
                if (m != null && m.getReturnType() == long.class) return be -> invokeLong(m, be);
            }
            if (name.startsWith("mekanism.generators.") && ModList.get().isLoaded("mekanism")) {
                ToDoubleFunction<BlockEntity> joules = dev.gridwatch.compat.mekanism.MekanismCapacity.resolve(cls);
                if (joules != null) {
                    return be -> {
                        double j = joules.applyAsDouble(be);
                        return j < 0 ? -1 : j / dev.gridwatch.compat.mekanism.TrackedStrictEnergyHandler.joulesPerFe();
                    };
                }
            }
        } catch (Throwable t) {
            GridWatch.LOG.debug("No nominal capacity for {}", cls.getName(), t);
        }
        return NONE;
    }

    static double invokeLong(Method m, Object target) {
        try {
            return ((Number) m.invoke(target)).doubleValue();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Declared or inherited method without parameters, made accessible. */
    public static Method find(Class<?> cls, String name) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(name);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }
}
