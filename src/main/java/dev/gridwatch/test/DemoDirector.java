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
        act(() -> mc.options.hideGui = true);
        tp(9.5, 1.2, -1.5, 0, 8);
        shot("01_display_wall");
        tp(8.5, 7, -11, -15, 28);
        shot("02_base_overview");
        tp(12.5, 2.5, 3.5, 150, 30);
        shot("03_partitions_closeup");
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
        act(() -> {
            mc.options.guiScale().set(4);
            mc.resizeDisplay();
        });
        screen(() -> new MonitorScreen(DemoBuilder.monitor));
        act(() -> current().selectTab(1));
        shot("50_monitor_map_guiscale4");
        act(() -> mc.setScreen(null));
        act(() -> {
            mc.options.guiScale().set(3);
            mc.resizeDisplay();
            mc.options.languageCode = "en_us";
            mc.getLanguageManager().setSelected("en_us");
            mc.reloadResourcePacks();
        });
        wait(100);
        screen(() -> new MonitorScreen(DemoBuilder.monitor));
        shot("60_monitor_overview_en");
        act(() -> current().selectTab(1));
        shot("61_monitor_map_en");
        act(() -> mc.setScreen(null));
        act(() -> mc.options.hideGui = true);
        tp(9.5, 1.2, -1.5, 0, 8);
        shot("62_display_wall_en");
        steps.add(() -> {
            mc.options.languageCode = "de_de";
            mc.options.save();
            mc.stop();
        });
    }

    private static BaseGridScreen current() {
        return (BaseGridScreen) Minecraft.getInstance().screen;
    }

    private static void focusByName(String name) {
        GridSnapshot s = ClientData.get(DemoBuilder.monitor);
        if (s == null) return;
        for (SegmentStat st : s.segments) if (st.name.equals(name)) current().setFocus(st.id);
    }
}
