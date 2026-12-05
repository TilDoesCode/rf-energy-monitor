package dev.gridwatch.registry;

import dev.gridwatch.GridWatch;
import dev.gridwatch.block.GridControllerBlock;
import dev.gridwatch.block.GridDisplayBlock;
import dev.gridwatch.block.GridMonitorBlock;
import dev.gridwatch.block.NetworkPartitionBlock;
import dev.gridwatch.block.entity.ControllerBlockEntity;
import dev.gridwatch.block.entity.DisplayBlockEntity;
import dev.gridwatch.block.entity.MonitorBlockEntity;
import dev.gridwatch.block.entity.PartitionBlockEntity;
import dev.gridwatch.item.GridAnalyzerItem;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import com.mojang.serialization.Codec;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public final class ModRegistry {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(GridWatch.MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(GridWatch.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, GridWatch.MODID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, GridWatch.MODID);
    public static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(GridWatch.MODID);

    private static BlockBehaviour.Properties machine() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.5f, 6f).sound(SoundType.METAL)
                .requiresCorrectToolForDrops().noOcclusion();
    }

    public static final DeferredBlock<GridMonitorBlock> GRID_MONITOR = BLOCKS.register("grid_monitor",
            () -> new GridMonitorBlock(machine().lightLevel(s -> 6)));
    public static final DeferredBlock<NetworkPartitionBlock> NETWORK_PARTITION = BLOCKS.register("network_partition",
            () -> new NetworkPartitionBlock(machine().lightLevel(s -> 4)));
    public static final DeferredBlock<GridControllerBlock> GRID_CONTROLLER = BLOCKS.register("grid_controller",
            () -> new GridControllerBlock(machine().lightLevel(s -> s.getValue(GridControllerBlock.ACTIVE) ? 9 : 2)));
    public static final DeferredBlock<GridDisplayBlock> GRID_DISPLAY = BLOCKS.register("grid_display",
            () -> new GridDisplayBlock(machine().strength(1.5f, 6f).lightLevel(s -> 5)));

    public static final DeferredItem<BlockItem> GRID_MONITOR_ITEM = ITEMS.registerSimpleBlockItem(GRID_MONITOR);
    public static final DeferredItem<BlockItem> NETWORK_PARTITION_ITEM = ITEMS.registerSimpleBlockItem(NETWORK_PARTITION);
    public static final DeferredItem<BlockItem> GRID_CONTROLLER_ITEM = ITEMS.registerSimpleBlockItem(GRID_CONTROLLER);
    public static final DeferredItem<BlockItem> GRID_DISPLAY_ITEM = ITEMS.registerSimpleBlockItem(GRID_DISPLAY);
    public static final DeferredItem<GridAnalyzerItem> GRID_ANALYZER = ITEMS.register("grid_analyzer",
            () -> new GridAnalyzerItem(new Item.Properties().stacksTo(1)));

    public static final Supplier<BlockEntityType<MonitorBlockEntity>> MONITOR_BE = BLOCK_ENTITIES.register("grid_monitor",
            () -> BlockEntityType.Builder.of(MonitorBlockEntity::new, GRID_MONITOR.get()).build(null));
    public static final Supplier<BlockEntityType<PartitionBlockEntity>> PARTITION_BE = BLOCK_ENTITIES.register("network_partition",
            () -> BlockEntityType.Builder.of(PartitionBlockEntity::new, NETWORK_PARTITION.get()).build(null));
    public static final Supplier<BlockEntityType<ControllerBlockEntity>> CONTROLLER_BE = BLOCK_ENTITIES.register("grid_controller",
            () -> BlockEntityType.Builder.of(ControllerBlockEntity::new, GRID_CONTROLLER.get()).build(null));
    public static final Supplier<BlockEntityType<DisplayBlockEntity>> DISPLAY_BE = BLOCK_ENTITIES.register("grid_display",
            () -> BlockEntityType.Builder.of(DisplayBlockEntity::new, GRID_DISPLAY.get()).build(null));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<GlobalPos>> LINKED_GRID = COMPONENTS.registerComponentType("linked_grid",
            b -> b.persistent(GlobalPos.CODEC).networkSynchronized(GlobalPos.STREAM_CODEC));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> LINKED_CONTROLLER = COMPONENTS.registerComponentType("linked_controller",
            b -> b.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> CHANNEL = COMPONENTS.registerComponentType("channel",
            b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));

    public static final Supplier<CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.gridwatch"))
            .icon(() -> new ItemStack(GRID_MONITOR_ITEM.get()))
            .displayItems((params, out) -> {
                out.accept(GRID_MONITOR_ITEM.get());
                out.accept(GRID_CONTROLLER_ITEM.get());
                out.accept(NETWORK_PARTITION_ITEM.get());
                out.accept(GRID_DISPLAY_ITEM.get());
                out.accept(GRID_ANALYZER.get());
            }).build());

    private ModRegistry() {
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        TABS.register(bus);
        COMPONENTS.register(bus);
        if (Boolean.getBoolean("gridwatch.testblocks")) dev.gridwatch.test.TestBlocks.register(bus);
    }

    public static Block[] gridBlocks() {
        return new Block[]{GRID_MONITOR.get(), NETWORK_PARTITION.get(), GRID_CONTROLLER.get(), GRID_DISPLAY.get()};
    }
}
