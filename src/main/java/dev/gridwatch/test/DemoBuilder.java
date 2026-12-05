package dev.gridwatch.test;

import dev.gridwatch.block.GridDisplayBlock;
import dev.gridwatch.block.entity.ControllerBlockEntity;
import dev.gridwatch.block.entity.DisplayBlockEntity;
import dev.gridwatch.block.entity.PartitionBlockEntity;
import dev.gridwatch.data.DisplayView;
import dev.gridwatch.logic.ScheduleRule;
import dev.gridwatch.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;

/** Builds a showcase base with real mod machines for screenshots (dev only, -Dgridwatch.demo=true). */
public final class DemoBuilder {
    public static BlockPos monitor, controller, partition, analyzerTarget, wallDisplay;

    private DemoBuilder() {
    }

    private static void set(ServerLevel l, BlockPos p, String id) {
        Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
        l.setBlock(p, (b == Blocks.AIR ? Blocks.IRON_BLOCK : b).defaultBlockState(), 3);
    }

    private static void hidden(ServerLevel l, BlockPos p, Block b, int rate, float wobble) {
        set(l, p, "mekanism:basic_universal_cable");
        p = p.below();
        l.setBlock(p, b.defaultBlockState(), 3);
        if (l.getBlockEntity(p) instanceof TestBlocks.TestBE be) {
            be.rate = rate;
            be.wobble = wobble;
        }
    }

    private static PartitionBlockEntity part(ServerLevel l, BlockPos p, Direction.Axis axis, String name, int prio, int color) {
        l.setBlock(p, ModRegistry.NETWORK_PARTITION.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis), 3);
        PartitionBlockEntity be = (PartitionBlockEntity) l.getBlockEntity(p);
        be.configure(name, prio, color, true, 0, 1);
        return be;
    }

    private static void fill(ServerLevel l, BlockPos p, int amount) {
        IEnergyStorage cap = l.getCapability(Capabilities.EnergyStorage.BLOCK, p, null);
        if (cap == null) return;
        for (int i = 0; i < 200000 && amount > 0; i++) {
            int r = cap.receiveEnergy(Math.min(amount, 1_000_000), false);
            if (r <= 0) break;
            amount -= r;
        }
    }

    public static void build(ServerLevel l, BlockPos o) {
        String cable = "mekanism:basic_universal_cable", powah = "powah:energy_cable_basic", cyc = "cyclic:energy_pipe";
        for (int x = -2; x <= 24; x++) for (int z = -12; z <= 10; z++) for (int y = 0; y <= 8; y++) l.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        for (int x = -2; x <= 24; x++) for (int z = -12; z <= 10; z++) l.setBlock(o.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 2);
        for (int x = 0; x <= 20; x++) set(l, o.offset(x, 0, 0), cable);
        for (int x = 2; x <= 5; x++) set(l, o.offset(x, 1, 0), "powah:solar_panel_hardened");
        set(l, o.offset(6, 1, 0), "mekanismgenerators:solar_generator");
        set(l, o.offset(7, 1, 0), "mekanismgenerators:solar_generator");
        hidden(l, o.offset(1, -1, 0), TestBlocks.GENERATOR.get(), 900, 0.35f);
        hidden(l, o.offset(9, -1, 0), TestBlocks.GENERATOR.get(), 500, 0.5f);
        set(l, o.offset(3, 0, 1), "powah:energy_cell_hardened");
        set(l, o.offset(4, 0, 1), "powah:energy_cell_hardened");
        set(l, o.offset(5, 0, 1), "mekanism:advanced_energy_cube");
        set(l, o.offset(6, 0, 1), "cyclic:battery");

        controller = o.offset(0, 0, 1);
        l.setBlock(controller, ModRegistry.GRID_CONTROLLER.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH), 3);
        monitor = o.offset(1, 0, 1);
        l.setBlock(monitor, ModRegistry.GRID_MONITOR.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH), 3);

        // Ore processing (P1) with nested lab (P2)
        PartitionBlockEntity ore = part(l, o.offset(10, 0, -1), Direction.Axis.Z, "Erzverarbeitung", 1, 0xFF3FA7D6);
        partition = o.offset(10, 0, -1);
        for (int z = -2; z >= -5; z--) set(l, o.offset(10, 0, z), powah);
        set(l, o.offset(11, 0, -3), "mekanism:crusher");
        set(l, o.offset(9, 0, -3), "mekanism:enrichment_chamber");
        set(l, o.offset(11, 0, -5), "mekanism:metallurgic_infuser");
        hidden(l, o.offset(10, -1, -3), TestBlocks.CONSUMER.get(), 320, 0.6f);
        hidden(l, o.offset(10, -1, -5), TestBlocks.CONSUMER.get(), 180, 0.4f);
        analyzerTarget = o.offset(10, 0, -4);
        part(l, o.offset(10, 0, -6), Direction.Axis.Z, "Labor", 2, 0xFF9C8CF0);
        for (int z = -7; z >= -9; z--) set(l, o.offset(10, 0, z), cyc);
        set(l, o.offset(11, 0, -9), "mekanism:basic_energy_cube");
        hidden(l, o.offset(10, -1, -8), TestBlocks.CONSUMER.get(), 90, 0.8f);

        // Mob farm (P3)
        part(l, o.offset(14, 0, -1), Direction.Axis.Z, "Mobfarm", 3, 0xFFE05A5A);
        for (int z = -2; z >= -4; z--) set(l, o.offset(14, 0, z), cable);
        set(l, o.offset(15, 0, -3), "mekanism:precision_sawmill");
        hidden(l, o.offset(14, -1, -3), TestBlocks.CONSUMER.get(), 260, 0.5f);

        // Lighting (P0) at the end of the bus
        part(l, o.offset(21, 0, 0), Direction.Axis.X, "Beleuchtung", 0, 0xFF8BD64F);
        for (int x = 22; x <= 24; x++) set(l, o.offset(x, 0, 0), powah);
        hidden(l, o.offset(23, -1, 0), TestBlocks.CONSUMER.get(), 60, 0.2f);

        // Toys (P4), shed first
        part(l, o.offset(8, 0, 1), Direction.Axis.Z, "Spielerei", 4, 0xFFD6C03F);
        for (int z = 2; z <= 3; z++) set(l, o.offset(8, 0, z), cyc);
        hidden(l, o.offset(8, -1, 3), TestBlocks.CONSUMER.get(), 220, 0.7f);

        // Farm (P2) with a time rule
        PartitionBlockEntity farm = part(l, o.offset(18, 0, -1), Direction.Axis.Z, "Farm", 2, 0xFF4FD6C2);
        for (int z = -2; z >= -3; z--) set(l, o.offset(18, 0, z), powah);
        hidden(l, o.offset(18, -1, -3), TestBlocks.CONSUMER.get(), 140, 0.5f);
        farm.setControl(new ScheduleRule(ScheduleRule.Mode.REAL_TIME, 6 * 60, 23 * 60, false), 400);

        ControllerBlockEntity c = (ControllerBlockEntity) l.getBlockEntity(controller);
        c.configure(true, new int[]{0, 1, 2, 3, 25}, 2, "Hauptbasis");
        fill(l, o.offset(3, 0, 1), 9_000_000);
        fill(l, o.offset(4, 0, 1), 9_000_000);
        fill(l, o.offset(6, 0, 1), 1_000_000);
        fill(l, o.offset(5, 0, 1), 2_000_000);

        // Display wall facing north at z = 7
        for (int x = 0; x <= 17; x++) for (int y = 0; y <= 5; y++) l.setBlock(o.offset(x, y, 8), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), 2);
        BlockState d = ModRegistry.GRID_DISPLAY.get().defaultBlockState().setValue(GridDisplayBlock.FACING, Direction.NORTH);
        wall(l, o, d, 12, 16, 1, 4, DisplayView.MAP);
        wall(l, o, d, 6, 10, 1, 4, DisplayView.POWER_GRAPH);
        wall(l, o, d, 1, 4, 1, 3, DisplayView.OVERVIEW);
        wallDisplay = o.offset(14, 2, 7);
        l.setDayTime(6000);
        l.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, l.getServer());
        l.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_WEATHER_CYCLE).set(false, l.getServer());
        l.setWeatherParameters(100000, 0, false, false);
    }

    private static void wall(ServerLevel l, BlockPos o, BlockState d, int x0, int x1, int y0, int y1, DisplayView view) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) l.setBlock(o.offset(x, y, 7), d, 3);
        BlockPos any = o.offset(x0, y0, 7);
        if (l.getBlockEntity(any) instanceof DisplayBlockEntity be && l.getBlockEntity(be.masterPos()) instanceof DisplayBlockEntity m) {
            m.setLink(GlobalPos.of(l.dimension(), monitor));
            m.configure(view.ordinal(), 0, 0);
        }
    }
}
