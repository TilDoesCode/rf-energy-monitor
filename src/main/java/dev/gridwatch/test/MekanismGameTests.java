package dev.gridwatch.test;

import dev.gridwatch.GridWatch;
import dev.gridwatch.block.entity.ControllerBlockEntity;
import dev.gridwatch.block.entity.PartitionBlockEntity;
import dev.gridwatch.compat.mekanism.MekanismBridge;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.energy.FlowTracker;
import dev.gridwatch.grid.DeviceNode;
import dev.gridwatch.grid.GridInstance;
import dev.gridwatch.grid.GridManager;
import dev.gridwatch.logic.Role;
import dev.gridwatch.registry.ModRegistry;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Mekanism bridge tests (no-ops unless Mekanism is installed). */
@GameTestHolder(GridWatch.MODID)
@PrefixGameTestTemplate(false)
public class MekanismGameTests {
    private static final String T = "empty16";

    static Block block(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
    }

    static boolean mods(String... ids) {
        for (String id : ids) if (!ModList.get().isLoaded(id)) return false;
        return true;
    }

    static void set(GameTestHelper h, BlockPos p, String id) {
        Block b = block(id);
        if (b == Blocks.AIR) throw new IllegalStateException("missing block " + id);
        h.setBlock(p, b);
    }

    /** Places a block through BlockItem#place like a player south of it looking north; Mekanism's owner lookup needs a profile cache the GameTest server lacks, so no player entity is passed. */
    static void placeAsPlayer(GameTestHelper h, BlockPos rel, String id, Direction looking) {
        Block b = block(id);
        BlockPos abs = h.absolutePos(rel);
        ItemStack stack = new ItemStack(b.asItem());
        h.setBlock(rel, Blocks.AIR);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false);
        BlockPlaceContext ctx = new BlockPlaceContext(h.getLevel(), null, InteractionHand.MAIN_HAND, stack, hit) {
            @Override
            public Direction getHorizontalDirection() {
                return looking;
            }

            @Override
            public Direction getNearestLookingDirection() {
                return looking;
            }

            @Override
            public Direction[] getNearestLookingDirections() {
                return new Direction[]{looking, Direction.DOWN, looking.getClockWise(), Direction.UP, looking.getCounterClockWise(), looking.getOpposite()};
            }
        };
        if (!(b.asItem() instanceof BlockItem bi)) throw new IllegalStateException("no item for " + id);
        if (!bi.place(ctx).consumesAction() || !ctx.getClickedPos().equals(abs)) throw new IllegalStateException("could not place " + id);
    }

    static String faces(GameTestHelper h, BlockPos rel) {
        BlockPos p = h.absolutePos(rel);
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%-36s", BuiltInRegistries.BLOCK.getKey(h.getLevel().getBlockState(p).getBlock()))).append(' ');
        h.getLevel().getBlockState(p).getValues().forEach((k, v) -> {
            if (k.getName().equals("facing")) sb.append("facing=").append(v).append(' ');
        });
        for (Direction d : new Direction[]{null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST}) {
            var fe = h.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, p, d);
            Object strict = h.getLevel().getCapability(MekanismBridge.STRICT_ENERGY, p, d);
            sb.append(d == null ? "null" : d.getName().substring(0, 1)).append('=')
                    .append(fe == null ? "-" : (fe.canReceive() ? "R" : "") + (fe.canExtract() ? "E" : ""))
                    .append(strict == null ? "" : "/J").append(' ');
        }
        return sb.toString();
    }

    /** Diagnostics: which faces expose energy after setBlock vs. player placement. */
    @GameTest(template = T, timeoutTicks = 100)
    public static void mekanismPlacementProbe(GameTestHelper h) {
        if (!mods("mekanism", "mekanismgenerators")) {
            h.succeed();
            return;
        }
        String[] ids = {"mekanism:enrichment_chamber", "mekanism:basic_energy_cube", "mekanismgenerators:heat_generator", "mekanismgenerators:solar_generator"};
        for (int i = 0; i < ids.length; i++) {
            set(h, new BlockPos(1 + 2 * i, 1, 2), ids[i]);
            placeAsPlayer(h, new BlockPos(1 + 2 * i, 1, 6), ids[i], Direction.NORTH);
        }
        h.runAfterDelay(20, () -> {
            StringBuilder sb = new StringBuilder("[GridWatch-IT] mekanism placement probe (FE flags, /J = strict handler):");
            for (int i = 0; i < ids.length; i++) {
                sb.append("\n    setBlock ").append(faces(h, new BlockPos(1 + 2 * i, 1, 2)));
                sb.append("\n    player   ").append(faces(h, new BlockPos(1 + 2 * i, 1, 6)));
            }
            GridWatch.LOG.info(sb.toString());
            h.succeed();
        });
    }

    static long[] flow(GameTestHelper h, BlockPos rel) {
        FlowTracker.Counter c = FlowTracker.get(h.getLevel().dimension(), h.absolutePos(rel));
        return c == null ? new long[2] : new long[]{c.in, c.out};
    }

    static long joules(GameTestHelper h, BlockPos rel) {
        return MekanismTestHooks.joules(h.getLevel(), h.absolutePos(rel));
    }

    static void insert(GameTestHelper h, BlockPos rel, ItemStack stack) {
        for (Direction d : new Direction[]{null, Direction.UP, Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST}) {
            IItemHandler items = h.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, h.absolutePos(rel), d);
            if (items == null) continue;
            ItemStack rest = ItemHandlerHelper.insertItemStacked(items, stack.copy(), false);
            if (rest.getCount() < stack.getCount()) return;
        }
        throw new IllegalStateException("could not insert " + stack + " at " + rel);
    }

    static Role role(GridInstance g, GameTestHelper h, BlockPos rel) {
        DeviceNode n = g.topology().nodes.get(GlobalPos.of(h.getLevel().dimension(), h.absolutePos(rel)));
        return n == null ? null : n.role;
    }

    static boolean near(double counted, double reference, double relTol, double absTol) {
        return Math.abs(counted - reference) <= Math.max(absTol, Math.abs(reference) * relTol);
    }

    /**
     * FE generator -> Mekanism cables -> cube (FE->J path) and pre-filled cube -> Mekanism cables -> FE consumer (J->FE path).
     * Counted FE must match the cube's own stored-energy delta and the consumer's real intake (no double counting).
     */
    @GameTest(template = T, timeoutTicks = 400)
    public static void mekanismNoDoubleCounting(GameTestHelper h) {
        if (!mods("mekanism")) {
            h.succeed();
            return;
        }
        BlockPos gen = new BlockPos(1, 1, 2), cubeA = new BlockPos(5, 1, 2);
        h.setBlock(gen, TestBlocks.GENERATOR.get());
        ((TestBlocks.TestBE) h.getBlockEntity(gen)).rate = 200;
        for (int x = 2; x <= 4; x++) set(h, new BlockPos(x, 1, 2), "mekanism:basic_universal_cable");
        placeAsPlayer(h, cubeA, "mekanism:basic_energy_cube", Direction.NORTH);

        BlockPos cubeB = new BlockPos(10, 1, 10), consumer = new BlockPos(10, 1, 6);
        placeAsPlayer(h, cubeB, "mekanism:basic_energy_cube", Direction.NORTH);
        for (int z = 7; z <= 9; z++) set(h, new BlockPos(10, 1, z), "mekanism:basic_universal_cable");
        h.setBlock(consumer, TestBlocks.CONSUMER.get());
        BlockPos charger = new BlockPos(11, 1, 10);
        h.setBlock(charger, TestBlocks.GENERATOR.get());
        ((TestBlocks.TestBE) h.getBlockEntity(charger)).rate = 1000;

        h.runAfterDelay(100, () -> {
            h.setBlock(charger, Blocks.AIR);
            h.assertTrue(MekanismTestHooks.isTracked(h.getLevel(), h.absolutePos(cubeA), Direction.WEST), "strict handler not wrapped");
            long[] g0 = flow(h, gen), a0 = flow(h, cubeA), b0 = flow(h, cubeB);
            long ja0 = joules(h, cubeA), jb0 = joules(h, cubeB);
            TestBlocks.TestBE c = (TestBlocks.TestBE) h.getBlockEntity(consumer);
            long c0 = c.consumed + c.storage.getEnergyStored();
            h.runAfterDelay(200, () -> {
                long[] g1 = flow(h, gen), a1 = flow(h, cubeA), b1 = flow(h, cubeB);
                double perFe = MekanismTestHooks.joulesPerFe();
                double genOut = g1[1] - g0[1], cubeIn = a1[0] - a0[0], cubeAStored = (joules(h, cubeA) - ja0) / perFe;
                double cubeOut = b1[1] - b0[1], cubeBDrain = (jb0 - joules(h, cubeB)) / perFe;
                double consumerGot = c.consumed + c.storage.getEnergyStored() - c0;
                GridWatch.LOG.info(String.format("[GridWatch-IT] mekanism double-count check (200 ticks): FE gen out=%.0f, cube A counted in=%.0f, cube A stored +%.0f FE | cube B counted out=%.0f, cube B stored -%.0f FE, FE consumer received=%.0f",
                        genOut, cubeIn, cubeAStored, cubeOut, cubeBDrain, consumerGot));
                h.assertTrue(cubeIn > 1000, "cube A received nothing through Mekanism cables: " + cubeIn);
                h.assertTrue(near(cubeIn, cubeAStored, 0.03, 50), "cube A counted " + cubeIn + " but stored " + cubeAStored);
                h.assertTrue(near(genOut, cubeIn, 0.05, 400), "generator out " + genOut + " vs cube in " + cubeIn);
                h.assertTrue(consumerGot > 1000, "FE consumer got nothing from the Mekanism cube");
                h.assertTrue(near(cubeOut, cubeBDrain, 0.03, 50), "cube B counted out " + cubeOut + " but drained " + cubeBDrain);
                h.assertTrue(near(cubeOut, consumerGot, 0.05, 400), "cube B out " + cubeOut + " vs consumer " + consumerGot);
                h.succeed();
            });
        });
    }

    /** Generators -> universal cables -> machines + energy cube, all Mekanism: flows non-zero and plausible, roles correct. */
    @GameTest(template = T, timeoutTicks = 600)
    public static void mekanismOnlyChain(GameTestHelper h) {
        if (!mods("mekanism", "mekanismgenerators")) {
            h.succeed();
            return;
        }
        h.getLevel().setDayTime(6000);
        BlockPos heat = new BlockPos(2, 1, 5), solarA = new BlockPos(3, 2, 4), solarB = new BlockPos(4, 2, 4);
        BlockPos chamberA = new BlockPos(5, 1, 5), cube = new BlockPos(7, 1, 4), chamberB = new BlockPos(10, 1, 3);
        for (int x = 2; x <= 6; x++) set(h, new BlockPos(x, 1, 4), "mekanism:basic_universal_cable");
        set(h, heat, "mekanismgenerators:heat_generator");
        set(h, solarA, "mekanismgenerators:solar_generator");
        set(h, solarB, "mekanismgenerators:solar_generator");
        placeAsPlayer(h, chamberA, "mekanism:enrichment_chamber", Direction.NORTH);
        placeAsPlayer(h, cube, "mekanism:basic_energy_cube", Direction.NORTH);
        for (int x = 7; x <= 9; x++) set(h, new BlockPos(x, 1, 3), "mekanism:basic_universal_cable");
        placeAsPlayer(h, chamberB, "mekanism:enrichment_chamber", Direction.NORTH);
        h.setBlock(new BlockPos(5, 2, 4), ModRegistry.GRID_MONITOR.get());
        insert(h, heat, new ItemStack(Items.COAL_BLOCK, 16));
        insert(h, chamberA, new ItemStack(Items.SAND, 64));
        insert(h, chamberB, new ItemStack(Items.SAND, 64));

        h.runAfterDelay(200, () -> {
            BlockPos[] devs = {heat, solarA, solarB, chamberA, cube, chamberB};
            long[][] f0 = new long[devs.length][];
            for (int i = 0; i < devs.length; i++) f0[i] = flow(h, devs[i]);
            long cube0 = joules(h, cube);
            h.runAfterDelay(200, () -> {
                GridInstance g = GridManager.get(h.getLevel(), h.absolutePos(new BlockPos(5, 2, 4)));
                GridSnapshot s = g.snapshot(0, 0, true);
                MixedModGameTests.logRoles("mekanismOnlyChain", g);
                MixedModGameTests.logSnapshot("mekanismOnlyChain", s);
                double[] in = new double[devs.length], out = new double[devs.length];
                for (int i = 0; i < devs.length; i++) {
                    long[] f1 = flow(h, devs[i]);
                    in[i] = (f1[0] - f0[i][0]) / 200.0;
                    out[i] = (f1[1] - f0[i][1]) / 200.0;
                }
                double cubeNet = (joules(h, cube) - cube0) / MekanismTestHooks.joulesPerFe() / 200.0;
                GridWatch.LOG.info(String.format("[GridWatch-IT] mekanismOnlyChain FE/t: heat out=%.1f solarA out=%.1f solarB out=%.1f chamberA in=%.1f cube in=%.1f out=%.1f (stored %+.1f) chamberB in=%.1f",
                        out[0], out[1], out[2], in[3], in[4], out[4], cubeNet, in[5]));
                h.assertTrue(role(g, h, heat) == Role.PRODUCER && role(g, h, solarA) == Role.PRODUCER, "generator roles " + role(g, h, heat) + "/" + role(g, h, solarA));
                h.assertTrue(role(g, h, cube) == Role.STORAGE, "cube role " + role(g, h, cube));
                h.assertTrue(role(g, h, chamberA) == Role.CONSUMER && role(g, h, chamberB) == Role.CONSUMER, "machine roles " + role(g, h, chamberA) + "/" + role(g, h, chamberB));
                h.assertTrue(out[0] > 20 && out[1] > 5 && out[2] > 5, "generators not counted: " + out[0] + " / " + out[1] + " / " + out[2]);
                h.assertTrue(in[3] > 5 && in[5] > 5, "machines not powered: " + in[3] + " / " + in[5]);
                h.assertTrue(in[4] > 5 && out[4] > 5, "cube flows missing: in=" + in[4] + " out=" + out[4]);
                h.assertTrue(near(in[4] - out[4], cubeNet, 0.03, 0.5), "cube counted net " + (in[4] - out[4]) + " vs stored " + cubeNet);
                double produced = out[0] + out[1] + out[2], used = in[3] + in[5] + (in[4] - out[4]);
                h.assertTrue(near(produced, used, 0.05, 2), "balance: produced " + produced + " vs absorbed " + used);
                SegmentStat root = s.root();
                h.assertTrue(root.producers == 3 && root.consumers == 2 && root.storages == 1, "counts p=" + root.producers + " c=" + root.consumers + " s=" + root.storages);
                h.assertTrue(root.subProduction > 60 && root.subConsumption > 10, "snapshot rates prod=" + root.subProduction + " cons=" + root.subConsumption);
                h.succeed();
            });
        });
    }

    /** Mekanism generator + cables -> partition -> Powah cables (machine) and -> Cyclic pipes (FE consumer). */
    @GameTest(template = T, timeoutTicks = 600)
    public static void mekanismMixedChain(GameTestHelper h) {
        if (!mods("mekanism", "mekanismgenerators", "powah", "cyclic")) {
            h.succeed();
            return;
        }
        BlockPos heat = new BlockPos(1, 1, 8), chamber = new BlockPos(13, 1, 8), late = new BlockPos(11, 1, 8), farm = new BlockPos(6, 1, 3), part = new BlockPos(9, 1, 7);
        set(h, heat, "mekanismgenerators:heat_generator");
        placeAsPlayer(h, chamber, "mekanism:enrichment_chamber", Direction.NORTH);
        for (int x = 1; x <= 8; x++) set(h, new BlockPos(x, 1, 7), "mekanism:basic_universal_cable");
        h.setBlock(new BlockPos(2, 2, 7), ModRegistry.GRID_CONTROLLER.get());
        ((ControllerBlockEntity) h.getBlockEntity(new BlockPos(2, 2, 7))).configure(false, new int[5], 10, "Mek IT");
        placeAsPlayer(h, new BlockPos(4, 1, 6), "mekanism:basic_energy_cube", Direction.NORTH);
        MixedModGameTests.partition(h, 9, 1, 7, Direction.Axis.X, "Ore processing", 1);
        for (int x = 10; x <= 13; x++) set(h, new BlockPos(x, 1, 7), "powah:energy_cable_basic");
        placeAsPlayer(h, late, "mekanism:enrichment_chamber", Direction.NORTH);
        MixedModGameTests.partition(h, 6, 1, 6, Direction.Axis.Z, "Farm", 3);
        for (int z = 4; z <= 5; z++) set(h, new BlockPos(6, 1, z), "cyclic:energy_pipe");
        h.setBlock(farm, TestBlocks.CONSUMER.get());
        ((TestBlocks.TestBE) h.getBlockEntity(farm)).rate = 20;
        insert(h, heat, new ItemStack(Items.COAL_BLOCK, 16));
        insert(h, chamber, new ItemStack(Items.SAND, 64));
        insert(h, late, new ItemStack(Items.SAND, 64));

        h.runAfterDelay(400, () -> {
            GridInstance g = GridManager.get(h.getLevel(), h.absolutePos(new BlockPos(2, 2, 7)));
            GridSnapshot s = g.snapshot(0, 0, true);
            MixedModGameTests.logRoles("mekanismMixedChain", g);
            MixedModGameTests.logSnapshot("mekanismMixedChain", s);
            PartitionBlockEntity p = (PartitionBlockEntity) h.getBlockEntity(part);
            long passed = p.passedFrom(Direction.WEST);
            long[] ch = flow(h, chamber), he = flow(h, heat);
            GridWatch.LOG.info("[GridWatch-IT] mekanismMixedChain: heat out={} FE, partition passed {} FE, chamber in={} FE (placed after the Powah cable: {} FE), farm consumer got {} FE",
                    he[1], passed, ch[0], flow(h, late)[0], ((TestBlocks.TestBE) h.getBlockEntity(farm)).consumed);
            SegmentStat ore = MixedModGameTests.byName(s, "Ore processing"), farmSeg = MixedModGameTests.byName(s, "Farm");
            h.assertTrue(s.segments.size() == 3 && ore != null && farmSeg != null, "segments=" + s.segments.size());
            h.assertTrue(passed > 1000, "partition did not pass Mekanism energy: " + passed);
            h.assertTrue(ch[0] > 1000, "Mekanism machine behind Powah cables got nothing: " + ch[0]);
            h.assertTrue(((TestBlocks.TestBE) h.getBlockEntity(farm)).consumed > 1000, "Cyclic subnet got nothing");
            h.assertTrue(he[1] > 1000 && s.root().subProduction > 30, "Mekanism generator production not counted: " + s.root().subProduction);
            h.assertTrue(ore.subConsumption > 5 && ore.flowIn > 5, "ore subnet: cons=" + ore.subConsumption + " flowIn=" + ore.flowIn);
            h.assertTrue(role(g, h, chamber) == Role.CONSUMER && ore.consumers == 2, "chamber role " + role(g, h, chamber));
            h.succeed();
        });
    }
}
