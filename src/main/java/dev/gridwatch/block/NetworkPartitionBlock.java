package dev.gridwatch.block;

import com.mojang.serialization.MapCodec;
import dev.gridwatch.block.entity.PartitionBlockEntity;
import dev.gridwatch.client.ClientHooks;
import dev.gridwatch.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.capabilities.Capabilities;
import org.jetbrains.annotations.Nullable;

public class NetworkPartitionBlock extends RotatedPillarBlock implements EntityBlock {
    public static final MapCodec<NetworkPartitionBlock> CODEC = simpleCodec(NetworkPartitionBlock::new);
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");
    private static final VoxelShape Y = Shapes.or(Block.box(2, 0, 2, 14, 3, 14), Block.box(2, 13, 2, 14, 16, 14), Block.box(4, 3, 4, 12, 13, 12));
    private static final VoxelShape X = Shapes.or(Block.box(0, 2, 2, 3, 14, 14), Block.box(13, 2, 2, 16, 14, 14), Block.box(3, 4, 4, 13, 12, 12));
    private static final VoxelShape Z = Shapes.or(Block.box(2, 2, 0, 14, 14, 3), Block.box(2, 2, 13, 14, 14, 16), Block.box(4, 4, 3, 12, 12, 13));

    public NetworkPartitionBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.Y).setValue(ACTIVE, true));
    }

    @Override
    public MapCodec<? extends RotatedPillarBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(AXIS, ACTIVE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        Direction.Axis best = ctx.getClickedFace().getAxis();
        for (Direction.Axis axis : Direction.Axis.values()) {
            Direction a = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE);
            if (hasEnergy(level, pos.relative(a), a.getOpposite()) && hasEnergy(level, pos.relative(a.getOpposite()), a)) {
                best = axis;
                break;
            }
        }
        return defaultBlockState().setValue(AXIS, best);
    }

    private static boolean hasEnergy(Level level, BlockPos pos, Direction side) {
        return !level.isClientSide() ? level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, side) != null
                : level.getBlockEntity(pos) != null;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return switch (state.getValue(AXIS)) {
            case X -> X;
            case Y -> Y;
            case Z -> Z;
        };
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) ClientHooks.openPartition(pos);
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        super.neighborChanged(state, level, pos, block, from, moving);
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof PartitionBlockEntity be) be.updateRedstone();
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PartitionBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() || type != ModRegistry.PARTITION_BE.get() ? null
                : (l, p, s, be) -> ((PartitionBlockEntity) be).serverTick();
    }
}
