package dev.gridwatch;

import dev.gridwatch.energy.ConnectorEnergy;
import dev.gridwatch.energy.FlowTracker;
import dev.gridwatch.energy.SharedStorageLinks;
import dev.gridwatch.energy.TrackedEnergyStorage;
import dev.gridwatch.grid.GridManager;
import dev.gridwatch.grid.WirelessLinks;
import dev.gridwatch.net.ModNetwork;
import dev.gridwatch.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(GridWatch.MODID)
public class GridWatch {
    public static final String MODID = "gridwatch";
    public static final Logger LOG = LoggerFactory.getLogger("GridWatch");

    public GridWatch(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) container.registerConfig(ModConfig.Type.CLIENT, dev.gridwatch.client.ClientConfig.SPEC);
        ModRegistry.register(modBus);
        if (Boolean.getBoolean("gridwatch.demo") && net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) dev.gridwatch.test.DemoDirector.init();
        if (ModList.get().isLoaded("mekanism")) initMekanism();
        modBus.addListener(ModNetwork::register);
        modBus.addListener(GridWatch::registerCapabilities);
        modBus.addListener((ModConfigEvent.Loading e) -> TrackedEnergyStorage.enabled = Config.flowTracking());
        modBus.addListener((ModConfigEvent.Reloading e) -> TrackedEnergyStorage.enabled = Config.flowTracking());

        NeoForge.EVENT_BUS.addListener((ServerStartingEvent e) -> {
            FlowTracker.setServerThread(Thread.currentThread());
            GridManager.clear();
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> {
            FlowTracker.setServerThread(null);
            GridManager.clear();
            SharedStorageLinks.clear();
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            FlowTracker.setTime(e.getServer().overworld().getGameTime());
            GridManager.tick(e.getServer());
        });
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> invalidateAround(e.getLevel(), e.getPos()));
        NeoForge.EVENT_BUS.addListener((BlockEvent.BreakEvent e) -> {
            invalidateAround(e.getLevel(), e.getPos());
            if (e.getLevel() instanceof Level l && !l.isClientSide() && l.getServer() != null) {
                WirelessLinks.get(l.getServer()).remove(GlobalPos.of(l.dimension(), e.getPos()));
                dev.gridwatch.energy.GeneratorCapacity.get(l.getServer()).remove(GlobalPos.of(l.dimension(), e.getPos()));
                dev.gridwatch.energy.DemandData.get(l.getServer()).remove(GlobalPos.of(l.dimension(), e.getPos()));
            }
        });
    }

    private static void initMekanism() {
        try {
            dev.gridwatch.compat.mekanism.MekanismBridge.init();
        } catch (LinkageError e) {
            LOG.warn("Mekanism bridge disabled (incompatible Mekanism API): {}", e.toString());
        }
    }

    private static void invalidateAround(LevelAccessor accessor, BlockPos pos) {
        if (!(accessor instanceof Level level) || level.isClientSide()) return;
        GridManager.invalidate(GlobalPos.of(level.dimension(), pos));
        for (Direction d : Direction.values()) GridManager.invalidate(GlobalPos.of(level.dimension(), pos.relative(d)));
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModRegistry.PARTITION_BE.get(), (be, side) -> be.handler(side));
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModRegistry.MONITOR_BE.get(), (be, side) -> ConnectorEnergy.INSTANCE);
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModRegistry.CONTROLLER_BE.get(), (be, side) -> ConnectorEnergy.INSTANCE);
        if (Boolean.getBoolean("gridwatch.testblocks")) dev.gridwatch.test.TestBlocks.registerCapabilities(event);
    }
}
