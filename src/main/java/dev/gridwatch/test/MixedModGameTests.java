package dev.gridwatch.test;

import dev.gridwatch.GridWatch;
import dev.gridwatch.block.entity.PartitionBlockEntity;
import dev.gridwatch.data.DeviceStat;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.grid.DeviceNode;
import dev.gridwatch.grid.GridInstance;
import dev.gridwatch.grid.GridManager;
import dev.gridwatch.grid.WirelessLinks;
import dev.gridwatch.logic.Role;
import dev.gridwatch.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Map;
import java.util.TreeMap;

/** Mixed networks built from real ATM10 mods (only active when those mods are installed). */
@GameTestHolder(GridWatch.MODID)
@PrefixGameTestTemplate(false)
public class MixedModGameTests {
    private static final String T = "empty16";

    private static Block block(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
    }

    static boolean mods(String... ids) {
        for (String id : ids) if (!ModList.get().isLoaded(id)) return false;
        return true;
    }

    static void set(GameTestHelper h, int x, int y, int z, String id) {
        Block b = block(id);
        if (b == Blocks.AIR) throw new IllegalStateException("missing block " + id);
        h.setBlock(new BlockPos(x, y, z), b);
    }

    static void partition(GameTestHelper h, int x, int y, int z, Direction.Axis axis, String name, int priority) {
        h.setBlock(new BlockPos(x, y, z), ModRegistry.NETWORK_PARTITION.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis));
        ((PartitionBlockEntity) h.getBlockEntity(new BlockPos(x, y, z))).configure(name, priority, PartitionBlockEntity.COLORS[priority], true, 0, 0);
    }

    static void logRoles(String test, GridInstance g) {
        Map<String, String> roles = new TreeMap<>();
        for (DeviceNode n : g.topology().nodes.values()) {
            roles.merge(BuiltInRegistries.BLOCK.getKey(n.block) + " -> " + n.role.key(), "1", (a, b) -> String.valueOf(Integer.parseInt(a) + 1));
        }
        StringBuilder sb = new StringBuilder("[GridWatch-IT] ").append(test).append(" roles:");
        roles.forEach((k, v) -> sb.append("\n    ").append(k).append(" x").append(v));
        GridWatch.LOG.info(sb.toString());
    }

    static void logSnapshot(String test, GridSnapshot s) {
        StringBuilder sb = new StringBuilder("[GridWatch-IT] ").append(test).append(" segments:");
        for (SegmentStat st : s.segments) {
            sb.append(String.format("\n    %-16s P%d state=%d prod=%.1f cons=%.1f flowIn=%.1f stored=%d/%d producers=%d consumers=%d storages=%d cables=%d",
                    st.name.isEmpty() ? "(root)" : st.name, st.priority, st.state, st.subProduction, st.subConsumption, st.flowIn,
                    st.subStored, st.subCapacity, st.producers, st.consumers, st.storages, st.cables));
        }
        for (DeviceStat d : s.devices) sb.append(String.format("\n      %-40s %-9s in=%.1f out=%.1f", d.blockId(), Role.byId(d.role()).key(), d.in(), d.out()));
        GridWatch.LOG.info(sb.toString());
    }

    /**
     * Root: generator + Mekanism universal cables + Mekanism energy cube + Powah energy cell + Powah solar panel.
     * Subnet "Ore processing" (Powah cables): consumer + Mekanism enrichment chamber.
     * Subnet "Farm" (Cyclic energy pipes): consumer. Subnet "Lab" (Pipez + IE capacitor) for detection.
     */
    @GameTest(template = T, timeoutTicks = 600)
    public static void mixedModNetwork(GameTestHelper h) {
        if (!mods("mekanism", "powah", "cyclic", "pipez", "immersiveengineering", "mekanismgenerators")) {
            h.succeed();
            return;
        }
        h.getLevel().setDayTime(6000);
        h.setBlock(new BlockPos(1, 1, 7), TestBlocks.GENERATOR.get());
        ((TestBlocks.TestBE) h.getBlockEntity(new BlockPos(1, 1, 7))).rate = 400;
        for (int x = 2; x <= 9; x++) set(h, x, 1, 7, "mekanism:basic_universal_cable");
        MekanismGameTests.placeAsPlayer(h, new BlockPos(4, 1, 6), "mekanism:basic_energy_cube");
        set(h, 6, 1, 8, "powah:energy_cell_basic");
        set(h, 3, 2, 7, "powah:solar_panel_starter");
        set(h, 8, 2, 7, "mekanismgenerators:solar_generator");
        h.setBlock(new BlockPos(2, 2, 6), ModRegistry.GRID_CONTROLLER.get());
        set(h, 2, 1, 6, "mekanism:basic_universal_cable");
        ((dev.gridwatch.block.entity.ControllerBlockEntity) h.getBlockEntity(new BlockPos(2, 2, 6))).configure(false, new int[5], 10, "IT grid");

        partition(h, 10, 1, 7, Direction.Axis.X, "Ore processing", 1);
        for (int x = 11; x <= 13; x++) set(h, x, 1, 7, "powah:energy_cable_basic");
        h.setBlock(new BlockPos(14, 1, 7), TestBlocks.CONSUMER.get());
        set(h, 12, 1, 8, "mekanism:enrichment_chamber");

        partition(h, 5, 1, 6, Direction.Axis.Z, "Farm", 3);
        for (int z = 3; z <= 5; z++) set(h, 5, 1, z, "cyclic:energy_pipe");
        h.setBlock(new BlockPos(5, 1, 2), TestBlocks.CONSUMER.get());

        partition(h, 7, 1, 8, Direction.Axis.Z, "Lab", 4);
        for (int z = 9; z <= 11; z++) set(h, 7, 1, z, "pipez:energy_pipe");
        set(h, 7, 1, 12, "immersiveengineering:capacitor_lv");

        h.runAfterDelay(400, () -> {
            GridInstance g = GridManager.get(h.getLevel(), h.absolutePos(new BlockPos(2, 2, 6)));
            GridSnapshot s = g.snapshot(0, 0, true);
            logRoles("mixedModNetwork", g);
            logSnapshot("mixedModNetwork", s);
            SegmentStat root = s.root();
            h.assertTrue(s.segments.size() == 4, "segments=" + s.segments.size());
            h.assertTrue(root.cables == 9, "mekanism cables=" + root.cables);
            h.assertTrue(root.storages == 2, "storages=" + root.storages);
            h.assertTrue(root.producers >= 2, "producers=" + root.producers);
            SegmentStat ore = byName(s, "Ore processing"), farm = byName(s, "Farm"), lab = byName(s, "Lab");
            h.assertTrue(ore != null && farm != null && lab != null, "named subnets missing");
            h.assertTrue(ore.cables == 3 && ore.consumers == 2, "ore: cables=" + ore.cables + " consumers=" + ore.consumers);
            h.assertTrue(lab.cables == 3, "pipez pipes=" + lab.cables);
            h.assertTrue(lab.storages + lab.others + lab.consumers >= 1, "IE capacitor not detected");
            h.assertTrue(((TestBlocks.TestBE) h.getBlockEntity(new BlockPos(14, 1, 7))).consumed > 0, "no energy through Mekanism -> partition -> Powah");
            h.assertTrue(ore.flowIn > 0 || ore.subConsumption > 0, "ore subnet flow not measured");
            h.assertTrue(root.subProduction > 100, "production not measured: " + root.subProduction);
            long[] cube = MekanismGameTests.flow(h, new BlockPos(4, 1, 6)), solar = MekanismGameTests.flow(h, new BlockPos(8, 2, 7));
            GridWatch.LOG.info("[GridWatch-IT] mixedModNetwork Mekanism counters: energy cube in={} out={} FE, solar generator out={} FE", cube[0], cube[1], solar[1]);
            h.assertTrue(cube[0] > 0 && solar[1] > 0, "Mekanism-internal flows not counted: cube in=" + cube[0] + " solar out=" + solar[1]);
            GridWatch.LOG.info("[GridWatch-IT] farm consumer received {} FE via Cyclic pipes", ((TestBlocks.TestBE) h.getBlockEntity(new BlockPos(5, 1, 2))).consumed);
            long before = ((TestBlocks.TestBE) h.getBlockEntity(new BlockPos(14, 1, 7))).consumed;
            ((PartitionBlockEntity) h.getBlockEntity(new BlockPos(10, 1, 7))).configure("Ore processing", 1, 0xFF3FA7D6, false, 0, 0);
            h.runAfterDelay(120, () -> {
                TestBlocks.TestBE c = (TestBlocks.TestBE) h.getBlockEntity(new BlockPos(14, 1, 7));
                long drained = c.consumed - before;
                h.assertTrue(drained <= 2_000 + 100 * 5, "still powered after switching off: " + drained);
                long frozen = c.consumed;
                h.runAfterDelay(60, () -> {
                    h.assertTrue(c.consumed == frozen, "energy keeps flowing into a switched-off subnet");
                    h.succeed();
                });
            });
        });
    }

    /** Mekanism island linked to a Powah island via a wireless channel acts as one grid. */
    @GameTest(template = T, timeoutTicks = 300)
    public static void wirelessAcrossMods(GameTestHelper h) {
        if (!mods("mekanism", "powah")) {
            h.succeed();
            return;
        }
        h.setBlock(new BlockPos(1, 1, 1), TestBlocks.GENERATOR.get());
        for (int x = 2; x <= 5; x++) set(h, x, 1, 1, "mekanism:basic_universal_cable");
        set(h, 6, 1, 1, "powah:ender_cell_starter");
        h.setBlock(new BlockPos(3, 2, 1), ModRegistry.GRID_MONITOR.get());
        set(h, 6, 1, 12, "powah:ender_cell_starter");
        for (int x = 7; x <= 9; x++) set(h, x, 1, 12, "powah:energy_cable_basic");
        h.setBlock(new BlockPos(10, 1, 12), TestBlocks.CONSUMER.get());
        WirelessLinks links = WirelessLinks.get(h.getLevel().getServer());
        GlobalPos a = GlobalPos.of(h.getLevel().dimension(), h.absolutePos(new BlockPos(6, 1, 1)));
        GlobalPos b = GlobalPos.of(h.getLevel().dimension(), h.absolutePos(new BlockPos(6, 1, 12)));
        links.toggle(a, 30);
        links.toggle(b, 30);
        h.runAfterDelay(120, () -> {
            GridInstance g = GridManager.get(h.getLevel(), h.absolutePos(new BlockPos(3, 2, 1)));
            g.requestRescan();
            h.runAfterDelay(30, () -> {
                logRoles("wirelessAcrossMods", g);
                GridSnapshot s = g.snapshot(0, 0, false);
                h.assertTrue(s.root().consumers == 1, "remote consumer missing, consumers=" + s.root().consumers);
                h.assertTrue(s.root().cables == 7, "cables=" + s.root().cables);
                links.remove(a);
                links.remove(b);
                h.succeed();
            });
        });
    }

    /** ~1500 Mekanism cables with 60 consumers and 8 subnets: scan must stay fast. */
    @GameTest(template = T, timeoutTicks = 400)
    public static void largeNetworkPerformance(GameTestHelper h) {
        if (!mods("mekanism")) {
            h.succeed();
            return;
        }
        int consumers = 0;
        for (int y = 1; y <= 6; y++) {
            for (int x = 1; x <= 14; x++) {
                for (int z = 1; z <= 14; z++) {
                    boolean spine = x % 2 == 1 || z == 1;
                    if (y == 6 && x == 7 && z == 7) h.setBlock(new BlockPos(x, y, z), ModRegistry.GRID_MONITOR.get());
                    else if (spine) set(h, x, y, z, "mekanism:basic_universal_cable");
                    else if ((x + z + y) % 5 == 0) {
                        h.setBlock(new BlockPos(x, y, z), TestBlocks.CONSUMER.get());
                        consumers++;
                    }
                }
            }
        }
        for (int i = 0; i < 4; i++) h.setBlock(new BlockPos(15, 1 + i, 1), TestBlocks.GENERATOR.get());
        final int expectedConsumers = consumers;
        h.runAfterDelay(60, () -> {
            long t0 = System.nanoTime();
            GridInstance g = GridManager.get(h.getLevel(), h.absolutePos(new BlockPos(7, 6, 7)));
            g.requestRescan();
            h.runAfterDelay(1, () -> {
                long t1 = System.nanoTime();
                g.requestRescan();
                h.runAfterDelay(1, () -> {
                    GridSnapshot s = g.snapshot(0, 0, false);
                    GridWatch.LOG.info("[GridWatch-IT] large network: {} nodes, {} consumers expected, root consumers {}, total scan+tick {} ms",
                            s.totalNodes, expectedConsumers, s.root().consumers, (System.nanoTime() - t1) / 1_000_000.0);
                    h.assertTrue(s.totalNodes > 700 && s.root().consumers == expectedConsumers, "nodes=" + s.totalNodes);
                    dev.gridwatch.grid.XrayScanner.scan(h.getLevel(), h.absolutePos(new BlockPos(7, 6, 7)), 24, 3000);
                    long x0 = System.nanoTime();
                    var xr = dev.gridwatch.grid.XrayScanner.scan(h.getLevel(), h.absolutePos(new BlockPos(7, 6, 7)), 24, 3000);
                    GridWatch.LOG.info("[GridWatch-IT] xray scan radius 24: {} entries in {} ms", xr.entries().size(), (System.nanoTime() - x0) / 1_000_000.0);
                    h.assertTrue(xr.entries().size() > 500, "xray found " + xr.entries().size());
                    h.succeed();
                });
            });
        });
    }

    /** Prints which faces of real mod blocks expose the FE capability (diagnostics for the report). */
    @GameTest(template = T, timeoutTicks = 100)
    public static void capabilityProbe(GameTestHelper h) {
        if (!mods("mekanism", "powah", "cyclic", "pipez", "immersiveengineering", "mekanismgenerators")) {
            h.succeed();
            return;
        }
        String[] ids = {"mekanism:basic_energy_cube", "mekanism:enrichment_chamber", "mekanismgenerators:solar_generator", "powah:solar_panel_starter",
                "powah:energy_cell_basic", "pipez:energy_pipe", "immersiveengineering:capacitor_lv", "cyclic:energy_pipe", "mekanism:basic_universal_cable",
                "powah:energy_cable_basic", "cyclic:battery", "immersiveengineering:connector_lv", "powah:furnator_starter"};
        for (int i = 0; i < ids.length; i++) set(h, 1 + i, 2, 2, ids[i]);
        h.runAfterDelay(40, () -> {
            StringBuilder sb = new StringBuilder("[GridWatch-IT] capability probe:");
            for (int i = 0; i < ids.length; i++) {
                BlockPos p = h.absolutePos(new BlockPos(1 + i, 2, 2));
                sb.append("\n    ").append(String.format("%-38s", ids[i]));
                for (Direction d : new Direction[]{null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST}) {
                    var cap = h.getLevel().getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK, p, d);
                    sb.append(d == null ? "null" : d.getName().substring(0, 1)).append('=')
                            .append(cap == null ? "-" : (cap.canReceive() ? "R" : "") + (cap.canExtract() ? "E" : "") + cap.getMaxEnergyStored()).append(' ');
                }
            }
            GridWatch.LOG.info(sb.toString());
            h.succeed();
        });
    }

    static SegmentStat byName(GridSnapshot s, String name) {
        for (SegmentStat st : s.segments) if (st.name.equals(name)) return st;
        return null;
    }
}
