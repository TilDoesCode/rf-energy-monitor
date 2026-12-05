package dev.gridwatch.test;

import dev.gridwatch.compat.mekanism.MekanismBridge;
import mekanism.api.energy.IStrictEnergyHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

/** Mekanism-typed helpers for the game tests; only touched after checking that Mekanism is loaded. */
final class MekanismTestHooks {
    private MekanismTestHooks() {
    }

    static long joules(Level level, BlockPos pos) {
        IStrictEnergyHandler h = level.getCapability(MekanismBridge.STRICT_ENERGY, pos, (Direction) null);
        if (h == null) return -1;
        long sum = 0;
        for (int i = 0; i < h.getEnergyContainerCount(); i++) sum += h.getEnergy(i);
        return sum;
    }

    static double joulesPerFe() {
        return mekanism.api.energy.IEnergyConversionHelper.INSTANCE.feConversion().getConversion();
    }

    static boolean isTracked(Level level, BlockPos pos, Direction side) {
        return level.getCapability(MekanismBridge.STRICT_ENERGY, pos, side) instanceof dev.gridwatch.compat.mekanism.TrackedStrictEnergyHandler;
    }
}
