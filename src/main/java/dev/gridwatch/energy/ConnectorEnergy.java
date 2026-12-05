package dev.gridwatch.energy;

import net.neoforged.neoforge.energy.IEnergyStorage;

/** Lets cables visually and logically connect to monitor/controller without taking any energy. */
public final class ConnectorEnergy implements IEnergyStorage {
    public static final ConnectorEnergy INSTANCE = new ConnectorEnergy();

    @Override
    public int receiveEnergy(int toReceive, boolean simulate) {
        return 0;
    }

    @Override
    public int extractEnergy(int toExtract, boolean simulate) {
        return 0;
    }

    @Override
    public int getEnergyStored() {
        return 0;
    }

    @Override
    public int getMaxEnergyStored() {
        return 0;
    }

    @Override
    public boolean canExtract() {
        return false;
    }

    @Override
    public boolean canReceive() {
        return false;
    }
}
