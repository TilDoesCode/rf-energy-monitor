package dev.gridwatch.test;

import dev.gridwatch.client.BaseGridScreen;
import dev.gridwatch.client.ClientData;
import dev.gridwatch.client.ControllerScreen;
import dev.gridwatch.client.DisplayScreen;
import dev.gridwatch.client.MonitorScreen;
import dev.gridwatch.client.PartitionScreen;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.registry.ModRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.DataPackConfig;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.List;

/** Scripted client session that builds the showcase base and takes screenshots (dev only). */
public final class DemoDirector {
    private static int tick = -1;
    private static boolean worldRequested;
    private static final List<Runnable> steps = new ArrayList<>();
    private static int stepIndex;
    private static int stepWait;
    private static BlockPos origin;

    private DemoDirector() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> onTick());
    }

    private static void onTick() {
        Minecraft mc = Minecraft.getInstance();
        if (!worldRequested && mc.screen instanceof TitleScreen) {
            worldRequested = true;
            LevelSettings settings = new LevelSettings("gridwatch-demo", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(),
                    new WorldDataConfiguration(new DataPackConfig(List.of("vanilla", "mod_resources"), List.of()), FeatureFlags.DEFAULT_FLAGS));
            mc.createWorldOpenFlows().createFreshLevel("gridwatch-demo", settings, new WorldOptions(42L, false, false),
                    reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        tick++;
        if (tick == 40) {
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                ServerLevel level = server.overworld();
                ServerPlayer sp = server.getPlayerList().getPlayers().get(0);
                origin = sp.blockPosition().offset(-8, 0, 2);
                DemoBuilder.build(level, origin);
                sp.getAbilities().flying = true;
                sp.onUpdateAbilities();
            });
        }
        if (tick == 60) planSteps(mc);
        if (tick > 1300 && stepIndex < steps.size()) {
            if (stepWait > 0) {
                stepWait--;
                return;
            }
            steps.get(stepIndex++).run();
        }
    }

    private static void wait(int ticks) {
        steps.add(() -> stepWait = ticks);
    }

    private static void shot(String name) {
        steps.add(() -> Screenshot.grab(Minecraft.getInstance().gameDirectory, name + ".png", Minecraft.getInstance().getMainRenderTarget(), c -> {
        }));
        wait(10);
    }

    private static void tp(double x, double y, double z, float yaw, float pitch) {
        steps.add(() -> {
            var server = Minecraft.getInstance().getSingleplayerServer();
            server.execute(() -> {
                ServerPlayer sp = server.getPlayerList().getPlayers().get(0);
                sp.teleportTo(server.overworld(), origin.getX() + x, origin.getY() + y, origin.getZ() + z, yaw, pitch);
            });
        });
        wait(40);
    }

    /** Turns the client camera to the centre of the given world block (accounts for the current eye height, e.g. sneaking). */
    private static void aimAt(BlockPos target) {
        var p = Minecraft.getInstance().player;
        if (p == null) return;
        var eye = p.getEyePosition();
        double dx = target.getX() + 0.5 - eye.x, dy = target.getY() + 0.5 - eye.y, dz = target.getZ() + 0.5 - eye.z;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz)), pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        p.setYRot(yaw);
        p.setXRot(pitch);
        p.yRotO = yaw;
        p.xRotO = pitch;
        p.setYHeadRot(yaw);
    }

    /** Teleports to the offset and faces the centre of the given world block. */
    private static void tpLookAt(double x, double y, double z, BlockPos target) {
        steps.add(() -> {
            var server = Minecraft.getInstance().getSingleplayerServer();
            server.execute(() -> {
                ServerPlayer sp = server.getPlayerList().getPlayers().get(0);
                double ex = origin.getX() + x, ey = origin.getY() + y + sp.getEyeHeight(), ez = origin.getZ() + z;
                double dx = target.getX() + 0.5 - ex, dy = target.getY() + 0.5 - ey, dz = target.getZ() + 0.5 - ez;
                float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
                float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
                sp.teleportTo(server.overworld(), origin.getX() + x, origin.getY() + y, origin.getZ() + z, yaw, pitch);
            });
        });
        wait(40);
    }

    private static void screen(java.util.function.Supplier<net.minecraft.client.gui.screens.Screen> s) {
        steps.add(() -> Minecraft.getInstance().setScreen(s.get()));
        steps.add(() -> org.lwjgl.glfw.GLFW.glfwSetCursorPos(Minecraft.getInstance().getWindow().getWindow(), 5, 5));
        wait(45);
    }

    private static void act(Runnable r) {
        steps.add(r);
        wait(30);
    }

    private static void planSteps(Minecraft mc) {
        steps.clear();
        BaseGridScreen.suppressHover = true;
        if (Boolean.getBoolean("gridwatch.demo.v07")) {
            planV07(mc);
            return;
        }
        if (Boolean.getBoolean("gridwatch.demo.v06")) {
            planV06(mc);
            return;
        }
        if (Boolean.getBoolean("gridwatch.demo.v05")) {
            planV05(mc);
            return;
        }
        if (Boolean.getBoolean("gridwatch.demo.v04")) {
            planV04(mc);
            return;
        }
        if (Boolean.getBoolean("gridwatch.demo.multiroute")) {
            planMultiRoute(mc);
            return;
        }
        act(() -> mc.options.hideGui = true);
        tp(9.5, 1.2, -1.5, 0, 8);
        shot("01_display_wall");
        tp(8.5, 7, -11, -15, 28);
        shot("02_base_overview");
        tp(12.5, 2.5, 3.5, 150, 30);
        shot("03_partitions_closeup");
        tp(9.5, 1.2, -3.0, 180, -3);
        shot("04_display_sizes");
        tp(5.0, 1.6, -7.0, 180, -6);
        shot("07_display_modes_closeup");
        tp(15.0, 1.0, -7.5, 180, -4);
        shot("05_display_bigmap");
        tp(4.5, 1.0, -9.0, 180, -2);
        shot("06_display_small_closeup");
        act(() -> mc.options.hideGui = false);
        tp(1.5, 1, 3.5, 180, 20);
        screen(() -> new MonitorScreen(DemoBuilder.monitor));
        shot("10_monitor_overview");
        act(() -> current().selectTab(1));
        shot("11_monitor_map");
        act(() -> current().selectTab(2));
        act(() -> focusByName("Erzverarbeitung"));
        shot("12_monitor_subnets");
        act(() -> current().selectTab(3));
        shot("13_monitor_graphs");
        act(() -> current().selectTab(4));
        wait(30);
        shot("14_monitor_devices");
        screen(() -> new MonitorScreen(DemoBuilder.bigMonitor));
        act(() -> current().selectTab(1));
        wait(20);
        shot("15_map_nested");
        act(() -> selectOnMap(DemoBuilder.bigMonitor, "Schmelzerei"));
        wait(50);
        shot("16_map_detail");
        act(() -> selectOnMap(DemoBuilder.bigMonitor, "Gewächshaus"));
        wait(50);
        shot("17_map_detail_right");
        act(() -> ((MonitorScreen) mc.screen).mapPanel().select(Long.MIN_VALUE));
        act(() -> hoverOnMap(DemoBuilder.bigMonitor, "Mobfarm"));
        wait(10);
        shot("18_map_hover");
        act(() -> BaseGridScreen.demoMouse = null);
        screen(() -> new MonitorScreen(DemoBuilder.emptyMonitor));
        act(() -> current().selectTab(1));
        wait(20);
        shot("19_map_empty");
        screen(() -> new ControllerScreen(DemoBuilder.controller));
        act(() -> current().selectTab(5));
        wait(20);
        act(() -> current().selectTab(5));
        shot("20_controller_shedding");
        act(() -> current().selectTab(6));
        act(() -> {
            GridSnapshot s = ClientData.get(DemoBuilder.controller);
            if (s != null) for (SegmentStat st : s.segments) if (st.name.equals("Farm")) ((ControllerScreen) mc.screen).selectRuleSegment(st);
        });
        shot("21_controller_rules");
        screen(() -> new PartitionScreen(DemoBuilder.partition));
        shot("30_partition");
        screen(() -> new DisplayScreen(DemoBuilder.wallDisplay));
        shot("31_display_config");
        screen(() -> new DisplayScreen(DemoBuilder.sizeDash));
        wait(20);
        shot("32_display_config_dashboard");
        screen(() -> new DisplayScreen(DemoBuilder.sizeTrend));
        wait(20);
        shot("33_display_config_trend");
        screen(() -> new DisplayScreen(DemoBuilder.sizeBig));
        act(() -> ((DisplayScreen) mc.screen).selectView(dev.gridwatch.data.DisplayView.CAROUSEL));
        wait(30);
        shot("34_display_config_carousel");
        act(() -> ((DisplayScreen) mc.screen).selectView(dev.gridwatch.data.DisplayView.BIG_VALUE));
        act(() -> mc.setScreen(null));
        act(() -> {
            ItemStack analyzer = new ItemStack(ModRegistry.GRID_ANALYZER.get());
            analyzer.set(ModRegistry.LINKED_GRID.get(), GlobalPos.of(mc.level.dimension(), DemoBuilder.controller));
            analyzer.set(ModRegistry.LINKED_CONTROLLER.get(), true);
            var server = mc.getSingleplayerServer();
            server.execute(() -> server.getPlayerList().getPlayers().get(0).setItemInHand(InteractionHand.MAIN_HAND, analyzer));
        });
        tp(8.6, 0.2, -2.5, -90, 25);
        wait(40);
        shot("40_analyzer_hud");
        act(() -> org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 1920, 1080));
        wait(20);
        act(() -> {
            mc.options.guiScale().set(4);
            mc.resizeDisplay();
        });
        screen(() -> new MonitorScreen(DemoBuilder.monitor));
        act(() -> current().selectTab(1));
        shot("50_monitor_map_guiscale4");
        act(() -> current().selectTab(0));
        shot("53_monitor_overview_guiscale4");
        screen(() -> new MonitorScreen(DemoBuilder.bigMonitor));
        act(() -> current().selectTab(1));
        act(() -> selectOnMap(DemoBuilder.bigMonitor, "Schmelzerei"));
        wait(40);
        shot("54_map_detail_guiscale4");
        screen(() -> new DisplayScreen(DemoBuilder.sizeDash));
        shot("55_display_config_guiscale4");
        act(() -> org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 1600, 900));
        wait(20);
        act(() -> {
            mc.options.guiScale().set(2);
            mc.resizeDisplay();
        });
        screen(() -> new MonitorScreen(DemoBuilder.bigMonitor));
        act(() -> current().selectTab(1));
        shot("51_monitor_map_guiscale2");
        act(() -> current().selectTab(0));
        shot("52_monitor_overview_guiscale2");
        act(() -> current().selectTab(2));
        shot("56_monitor_subnets_guiscale2");
        act(() -> current().selectTab(4));
        wait(20);
        shot("57_monitor_devices_guiscale2");
        screen(() -> new ControllerScreen(DemoBuilder.controller));
        act(() -> current().selectTab(5));
        shot("58_controller_shedding_guiscale2");
        screen(() -> new DisplayScreen(DemoBuilder.sizeDash));
        shot("59_display_config_guiscale2");
        act(() -> mc.setScreen(null));
        act(() -> {
            mc.options.guiScale().set(3);
            mc.resizeDisplay();
            mc.options.languageCode = "en_us";
            mc.getLanguageManager().setSelected("en_us");
            mc.reloadResourcePacks();
        });
        wait(400);
        screen(() -> new MonitorScreen(DemoBuilder.monitor));
        shot("60_monitor_overview_en");
        act(() -> current().selectTab(1));
        shot("61_monitor_map_en");
        act(() -> mc.setScreen(null));
        act(() -> mc.options.hideGui = true);
        tp(9.5, 1.2, -1.5, 0, 8);
        shot("62_display_wall_en");
        tp(9.5, 1.2, -3.0, 180, -3);
        shot("63_display_sizes_en");
        act(() -> mc.options.hideGui = false);
        tp(1.5, 1, 3.5, 180, 20);
        screen(() -> new MonitorScreen(DemoBuilder.bigMonitor));
        act(() -> current().selectTab(1));
        act(() -> selectOnMap(DemoBuilder.bigMonitor, "Mobfarm"));
        wait(50);
        shot("64_map_detail_en");
        screen(() -> new DisplayScreen(DemoBuilder.sizeStatus));
        wait(20);
        shot("65_display_config_en");
        act(() -> mc.setScreen(null));
        steps.add(() -> {
            mc.options.languageCode = "de_de";
            mc.options.save();
            mc.stop();
        });
    }

    /** Shots for parallel feeds, couplings and bypassed partitions. */
    private static void planMultiRoute(Minecraft mc) {
        wait(200);
        tp(1.5, 1, 3.5, 180, 20);
        screen(() -> new MonitorScreen(DemoBuilder.monitor));
        act(() -> current().selectTab(1));
        wait(40);
        shot("70_map_multiroute");
        act(() -> selectOnMap(DemoBuilder.monitor, "Mobfarm"));
        wait(40);
        shot("71_map_multiroute_detail");
        screen(() -> new PartitionScreen(DemoBuilder.feed2));
        shot("72_partition_feed_group");
        screen(() -> new PartitionScreen(DemoBuilder.coupling));
        shot("73_partition_coupling");
        screen(() -> new PartitionScreen(DemoBuilder.bypassed));
        shot("74_partition_bypassed");
        act(() -> mc.setScreen(null));
        act(() -> {
            ItemStack analyzer = new ItemStack(ModRegistry.GRID_ANALYZER.get());
            var server = mc.getSingleplayerServer();
            server.execute(() -> server.getPlayerList().getPlayers().get(0).setItemInHand(InteractionHand.MAIN_HAND, analyzer));
        });
        tp(5.5, 0.1, 4.5, -135, 15);
        wait(60);
        shot("75_analyzer_bypass");
        tp(16.5, 0.1, 0.8, -163, 18);
        wait(60);
        shot("76_analyzer_coupling");
        steps.add(mc::stop);
    }

    /** Shots for inflow/outflow accounting, buffer breakdown, graph hover, the override switch and levers on partitions. */
    private static void planV04(Minecraft mc) {
        act(() -> {
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                if (server.overworld().getBlockEntity(DemoBuilder.labor) instanceof dev.gridwatch.block.entity.PartitionBlockEntity p) p.setOverride(2);
            });
        });
        wait(260);
        tp(1.5, 1, 3.5, 180, 20);
        screen(() -> new MonitorScreen(DemoBuilder.monitor));
        wait(40);
        shot("80_overview_root");
        act(() -> focusByName("Mobfarm"));
        wait(50);
        shot("81_overview_subnet");
        act(() -> current().setFocus(0));
        act(() -> current().selectTab(3));
        wait(50);
        act(() -> BaseGridScreen.demoMouse = new int[]{440, 150});
        wait(5);
        shot("82_graph_hover");
        act(() -> BaseGridScreen.demoMouse = null);
        screen(() -> new ControllerScreen(DemoBuilder.controller));
        act(() -> focusByName("Labor"));
        wait(50);
        shot("83_controller_override");
        act(() -> focusByName("Mobfarm"));
        act(() -> current().selectTab(2));
        wait(50);
        shot("84_controller_subnets");
        act(() -> current().selectTab(1));
        wait(50);
        shot("85_map");
        act(() -> mc.setScreen(null));
        act(() -> mc.options.hideGui = true);
        tp(16.6, 0.0, -4.9, -20, 25);
        wait(40);
        shot("86_lever_on_coupling");
        tp(19.4, 0.0, -4.8, 46, 25);
        wait(40);
        shot("87_lever_side");
        steps.add(mc::stop);
    }

    /** Shots for generator capacity (overview, device list sorted by capacity, block screen) and opening it through a wall. */
    /** Shots for Ø/peak demand, the restart plan and the load shedding modes. */
    private static void planV07(Minecraft mc) {
        act(() -> dev.gridwatch.client.ClientConfig.setDeviceSort(dev.gridwatch.data.DeviceSort.MAX, true));
        wait(400);
        tp(1.5, 1, 3.5, 180, 20);
        screen(() -> new MonitorScreen(DemoBuilder.monitor));
        wait(40);
        shot("b0_overview_all");
        act(() -> focusByName("Erzverarbeitung"));
        wait(50);
        shot("b1_overview_subnet");
        act(() -> current().selectTab(2));
        wait(50);
        shot("b3_subnets");
        act(() -> current().setFocus(SegmentStat.ALL_ID));
        act(() -> current().selectTab(4));
        wait(50);
        shot("b2_devices");
        act(() -> current().selectTab(1));
        wait(40);
        act(() -> selectOnMap(DemoBuilder.monitor, "Mobfarm"));
        wait(40);
        shot("b4_map_detail");
        screen(() -> new dev.gridwatch.client.BlockScreen(DemoBuilder.demoConsumer, DemoBuilder.monitor, null));
        wait(30);
        shot("b5_block_consumer");
        screen(() -> new ControllerScreen(DemoBuilder.controller));
        act(() -> current().selectTab(5));
        wait(50);
        shot("b6_shed_both");
        act(() -> BaseGridScreen.demoMouse = ((ControllerScreen) mc.screen).planRowCenter(4));
        wait(5);
        shot("b7_plan_tooltip");
        act(() -> BaseGridScreen.demoMouse = null);
        act(() -> {
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                if (server.overworld().getBlockEntity(DemoBuilder.controller) instanceof dev.gridwatch.block.entity.ControllerBlockEntity cc)
                    cc.configureCapacity(1, cc.capThresholds());
            });
        });
        screen(() -> new ControllerScreen(DemoBuilder.controller));
        act(() -> current().selectTab(5));
        wait(60);
        shot("b8_shed_capacity");
        act(() -> {
            mc.options.guiScale().set(4);
            mc.resizeDisplay();
        });
        screen(() -> new ControllerScreen(DemoBuilder.controller));
        act(() -> current().selectTab(5));
        wait(40);
        shot("b9_shed_guiscale4");
        screen(() -> new MonitorScreen(DemoBuilder.monitor));
        act(() -> current().selectTab(4));
        wait(40);
        shot("ba_devices_guiscale4");
        steps.add(mc::stop);
    }

    private static void planV06(Minecraft mc) {
        act(() -> dev.gridwatch.client.ClientConfig.setDeviceSort(dev.gridwatch.data.DeviceSort.CAPACITY, true));
        wait(300);
        tp(1.5, 1, 3.5, 180, 20);
        screen(() -> new MonitorScreen(DemoBuilder.monitor));
        wait(40);
        shot("a0_overview_capacity");
        act(() -> current().selectTab(4));
        wait(50);
        shot("a1_devices_by_capacity");
        screen(() -> new dev.gridwatch.client.BlockScreen(DemoBuilder.enteredGenerator, DemoBuilder.monitor, new MonitorScreen(DemoBuilder.monitor)));
        wait(30);
        shot("a2_block_entered");
        screen(() -> new dev.gridwatch.client.BlockScreen(DemoBuilder.measuredGenerator, DemoBuilder.monitor, null));
        wait(30);
        shot("a3_block_measured");
        act(() -> mc.setScreen(null));
        act(() -> {
            ItemStack analyzer = new ItemStack(ModRegistry.GRID_ANALYZER.get());
            var server = mc.getSingleplayerServer();
            server.execute(() -> server.getPlayerList().getPlayers().get(0).setItemInHand(InteractionHand.MAIN_HAND, analyzer));
        });
        tpLookAt(3.5, 1.0, 8.5, DemoBuilder.measuredGenerator);
        act(() -> mc.options.keyShift.setDown(true));
        wait(40);
        act(() -> aimAt(DemoBuilder.measuredGenerator));
        wait(40);
        act(() -> aimAt(DemoBuilder.measuredGenerator));
        wait(10);
        shot("a4_xray_generator_hud");
        act(() -> {
            net.minecraft.core.BlockPos t = dev.gridwatch.client.XrayView.screenTarget();
            if (t != null) mc.setScreen(new dev.gridwatch.client.BlockScreen(t, null, null));
        });
        wait(40);
        shot("a5_block_through_wall");
        act(() -> mc.setScreen(null));
        act(() -> mc.options.keyShift.setDown(false));
        act(() -> {
            mc.options.guiScale().set(2);
            mc.resizeDisplay();
        });
        screen(() -> new dev.gridwatch.client.BlockScreen(DemoBuilder.enteredGenerator, DemoBuilder.monitor, null));
        wait(30);
        shot("a6_block_guiscale2");
        screen(() -> new MonitorScreen(DemoBuilder.monitor));
        act(() -> current().selectTab(4));
        wait(50);
        shot("a7_devices_guiscale2");
        steps.add(mc::stop);
    }

    /** Shots for the whole-grid overview with the network dropdown and the analyzer's X-ray view. */
    private static void planV05(Minecraft mc) {
        wait(260);
        tp(1.5, 1, 3.5, 180, 20);
        screen(() -> new MonitorScreen(DemoBuilder.monitor));
        wait(40);
        shot("90_overview_all");
        act(() -> ((MonitorScreen) mc.screen).netDropdown().openForDemo());
        wait(10);
        shot("91_dropdown_open");
        act(() -> ((MonitorScreen) mc.screen).netDropdown().close());
        act(() -> focusByName("Erzverarbeitung"));
        wait(50);
        shot("92_overview_subnet");
        act(() -> current().setFocus(SegmentStat.ALL_ID));
        act(() -> current().selectTab(3));
        wait(50);
        shot("93_graphs_all");
        act(() -> current().selectTab(2));
        wait(40);
        shot("94_subnets_all");
        screen(() -> new ControllerScreen(DemoBuilder.controller));
        act(() -> focusByName("Mobfarm"));
        wait(50);
        shot("95_controller_subnet");
        act(() -> mc.setScreen(null));
        act(() -> {
            ItemStack analyzer = new ItemStack(ModRegistry.GRID_ANALYZER.get());
            var server = mc.getSingleplayerServer();
            server.execute(() -> server.getPlayerList().getPlayers().get(0).setItemInHand(InteractionHand.MAIN_HAND, analyzer));
        });
        tp(9.5, 1.5, 9.5, 180, 14);
        act(() -> mc.options.keyShift.setDown(true));
        wait(80);
        shot("96_xray_wall");
        tp(9.5, 0.6, 7.5, 180, 30);
        wait(60);
        shot("97_xray_target_through_wall");
        tp(6.5, 6.0, 9.5, 160, 38);
        wait(60);
        shot("98_xray_overview");
        act(() -> mc.options.keyShift.setDown(false));
        wait(20);
        shot("99_no_xray");
        steps.add(mc::stop);
    }

    private static BaseGridScreen current() {
        return (BaseGridScreen) Minecraft.getInstance().screen;
    }

    private static void selectOnMap(BlockPos pos, String name) {
        GridSnapshot s = ClientData.get(pos);
        if (s == null || !(Minecraft.getInstance().screen instanceof MonitorScreen ms)) return;
        for (SegmentStat st : s.segments) if (st.name.equals(name)) ms.mapPanel().select(st.id);
    }

    private static void hoverOnMap(BlockPos pos, String name) {
        Minecraft mc = Minecraft.getInstance();
        GridSnapshot s = ClientData.get(pos);
        if (s == null || !(mc.screen instanceof MonitorScreen ms)) return;
        for (SegmentStat st : s.segments) {
            float[] c = st.name.equals(name) ? ms.mapPanel().cardCenter(st.id) : null;
            if (c == null) continue;
            BaseGridScreen.demoMouse = new int[]{(int) c[0], (int) c[1]};
        }
    }

    private static void focusByName(String name) {
        GridSnapshot s = ClientData.get(DemoBuilder.monitor);
        if (s == null) return;
        for (SegmentStat st : s.segments) if (st.name.equals(name)) current().setFocus(st.id);
    }
}
