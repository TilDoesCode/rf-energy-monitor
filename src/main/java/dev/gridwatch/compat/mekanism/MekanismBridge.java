package dev.gridwatch.compat.mekanism;

import dev.gridwatch.GridWatch;
import dev.gridwatch.energy.CapabilityWrappers;
import mekanism.api.energy.IStrictEnergyHandler;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Optional Mekanism bridge: counts Mekanism-to-Mekanism transfers, which bypass the FE capability. Only loaded with Mekanism present. */
public final class MekanismBridge {
    public static final BlockCapability<IStrictEnergyHandler, Direction> STRICT_ENERGY =
            BlockCapability.createSided(ResourceLocation.fromNamespaceAndPath("mekanism", "strict_energy_handler"), IStrictEnergyHandler.class);

    private MekanismBridge() {
    }

    public static void init() {
        CapabilityWrappers.register(STRICT_ENERGY, TrackedStrictEnergyHandler::wrap);
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) ->
                GridWatch.LOG.info("Mekanism bridge active: counting {} at {} J/FE", STRICT_ENERGY.name(), TrackedStrictEnergyHandler.joulesPerFe()));
    }
}
