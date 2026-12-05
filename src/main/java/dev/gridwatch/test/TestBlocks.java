package dev.gridwatch.test;

import dev.gridwatch.GridWatch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import com.mojang.serialization.MapCodec;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

/** Minimal FE blocks used only by the game tests (registered with -Dgridwatch.testblocks=true). */
public final class TestBlocks {
    public enum Kind { GENERATOR, CONSUMER, CABLE, BATTERY }

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(GridWatch.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, GridWatch.MODID);

    public static final DeferredBlock<TestBlock> GENERATOR = BLOCKS.register("test_generator", () -> new TestBlock(Kind.GENERATOR));
    public static final DeferredBlock<TestBlock> CONSUMER = BLOCKS.register("test_consumer", () -> new TestBlock(Kind.CONSUMER));
    public static final DeferredBlock<TestBlock> CABLE = BLOCKS.register("test_cable", () -> new TestBlock(Kind.CABLE));
    public static final DeferredBlock<TestBlock> BATTERY = BLOCKS.register("test_battery", () -> new TestBlock(Kind.BATTERY));
    public static final Supplier<BlockEntityType<TestBE>> BE = BES.register("test_energy",
            () -> BlockEntityType.Builder.of(TestBE::new, GENERATOR.get(), CONSUMER.get(), CABLE.get(), BATTERY.get()).build(null));

    private TestBlocks() {
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        BES.register(bus);
    }

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, BE.get(), (be, side) -> be.storage);
    }

    public static final class TestBlock extends BaseEntityBlock {
        final Kind kind;

        TestBlock(Kind kind) {
            super(BlockBehaviour.Properties.of().strength(1f));
            this.kind = kind;
        }

        @Override
        protected MapCodec<? extends BaseEntityBlock> codec() {
            return simpleCodec(p -> new TestBlock(kind));
        }

        @Override
        protected RenderShape getRenderShape(BlockState state) {
            return RenderShape.MODEL;
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new TestBE(pos, state);
        }

        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            return level.isClientSide() ? null : (l, p, s, be) -> ((TestBE) be).tick();
        }
    }

    public static final class TestBE extends BlockEntity {
        public final Kind kind;
        public final EnergyStorage storage;
        public int rate = 100;
        public long consumed;
        public float wobble;

        public TestBE(BlockPos pos, BlockState state) {
            super(BE.get(), pos, state);
            kind = ((TestBlock) state.getBlock()).kind;
            storage = switch (kind) {
                case GENERATOR -> new EnergyStorage(10_000, 0, 10_000);
                case CONSUMER -> new EnergyStorage(2_000, 1_000, 0);
                case CABLE -> new EnergyStorage(1_000, 1_000, 1_000);
                case BATTERY -> new EnergyStorage(1_000_000, 10_000, 10_000);
            };
        }

        void tick() {
            switch (kind) {
                case GENERATOR -> {
                    int want = wobble <= 0 || level == null ? rate : (int) (rate * (1 + wobble * Math.sin((level.getGameTime() + worldPosition.getZ() * 53) / 160.0)));
                    int produced = Math.min(want, storage.getMaxEnergyStored() - storage.getEnergyStored());
                    setEnergy(storage.getEnergyStored() + produced);
                    pushToNeighbors();
                }
                case CONSUMER -> {
                    int want = wobble <= 0 || level == null ? rate : (int) (rate * (1 + wobble * Math.sin((level.getGameTime() + worldPosition.getX() * 37) / 90.0)));
                    int used = Math.min(want, storage.getEnergyStored());
                    setEnergy(storage.getEnergyStored() - used);
                    consumed += used;
                }
                case CABLE -> pushToNeighbors();
                case BATTERY -> {
                }
            }
        }

        private void pushToNeighbors() {
            int available = storage.getEnergyStored();
            if (available <= 0 || level == null) return;
            int targets = 0;
            IEnergyStorage[] caps = new IEnergyStorage[6];
            for (Direction d : Direction.values()) {
                IEnergyStorage t = level.getCapability(Capabilities.EnergyStorage.BLOCK, worldPosition.relative(d), d.getOpposite());
                if (t != null && t.canReceive() && !(level.getBlockEntity(worldPosition.relative(d)) instanceof TestBE o && o.kind == Kind.GENERATOR)) {
                    caps[d.ordinal()] = t;
                    targets++;
                }
            }
            if (targets == 0) return;
            int share = Math.max(1, available / targets);
            for (IEnergyStorage t : caps) {
                if (t == null) continue;
                int sent = t.receiveEnergy(Math.min(share, storage.getEnergyStored()), false);
                setEnergy(storage.getEnergyStored() - sent);
            }
        }

        public void setEnergy(int value) {
            storage.deserializeNBT(null, net.minecraft.nbt.IntTag.valueOf(Math.max(0, Math.min(value, storage.getMaxEnergyStored()))));
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putInt("energy", storage.getEnergyStored());
        }
    }
}
