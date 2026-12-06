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
    /** Redstone socket shown on a side where a lever, button or wall torch is mounted. */
    public static final java.util.Map<Direction, BooleanProperty> SOCKETS = net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION;
    private static final VoxelShape Y = Shapes.or(Block.box(2, 0, 2, 14, 3, 14), Block.box(2, 13, 2, 14, 16, 14), Block.box(4, 3, 4, 12, 13, 12));
    private static final VoxelShape X = Shapes.or(Block.box(0, 2, 2, 3, 14, 14), Block.box(13, 2, 2, 16, 14, 14), Block.box(3, 4, 4, 13, 12, 12));
    private static final VoxelShape Z = Shapes.or(Block.box(2, 2, 0, 14, 14, 3), Block.box(2, 2, 13, 14, 14, 16), Block.box(4, 4, 3, 12, 12, 13));

    public NetworkPartitionBlock(Properties props) {
        super(props);
        BlockState def = stateDefinition.any().setValue(AXIS, Direction.Axis.Y).setValue(ACTIVE, true);
        for (BooleanProperty p : SOCKETS.values()) def = def.setValue(p, false);
        registerDefaultState(def);
    }

    @Override
    public MapCodec<? extends RotatedPillarBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(AXIS, ACTIVE);
        for (BooleanProperty p : SOCKETS.values()) b.add(p);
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
        BlockState state = defaultBlockState().setValue(AXIS, best);
        for (Direction d : Direction.values()) state = state.setValue(SOCKETS.get(d), mounted(state, d, level.getBlockState(pos.relative(d))));
        return state;
    }

    /** True when the neighbour on side {@code d} is a lever, button or wall torch hanging on this block's side face. */
    static boolean mounted(BlockState self, Direction d, BlockState neighbour) {
        if (d.getAxis() == self.getValue(AXIS)) return false;
        Block b = neighbour.getBlock();
        if (b instanceof net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock) {
            Direction facing = neighbour.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING);
            Direction connected = switch (neighbour.getValue(net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock.FACE)) {
                case CEILING -> Direction.DOWN;
                case FLOOR -> Direction.UP;
                default -> facing;
            };
            return connected == d;
        }
        if (b instanceof net.minecraft.world.level.block.WallTorchBlock || b instanceof net.minecraft.world.level.block.RedstoneWallTorchBlock) {
            return neighbour.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING) == d;
        }
        return false;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction d, BlockState neighbour, net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockPos from) {
        return state.setValue(SOCKETS.get(d), mounted(state, d, neighbour));
    }

    @Override
    protected BlockState rotate(BlockState state, net.minecraft.world.level.block.Rotation rot) {
        BlockState r = super.rotate(state, rot);
        for (Direction d : Direction.Plane.HORIZONTAL) r = r.setValue(SOCKETS.get(rot.rotate(d)), state.getValue(SOCKETS.get(d)));
        return r;
    }

    /** Full support faces so levers, buttons and torches can be mounted on every side. */
    @Override
    protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.block();
    }

    private static boolean hasEnergy(Level level, BlockPos pos, Direction side) {
        return !level.isClientSide() ? level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, side) != null
                : level.getBlockEntity(pos) != null;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        VoxelShape base = switch (state.getValue(AXIS)) {
            case X -> X;
            case Y -> Y;
            case Z -> Z;
        };
        for (Direction d : Direction.values()) if (state.getValue(SOCKETS.get(d))) base = Shapes.or(base, SOCKET_SHAPES.get(d));
        return base;
    }

    private static final java.util.Map<Direction, VoxelShape> SOCKET_SHAPES = java.util.Map.of(
            Direction.NORTH, Block.box(4, 4, 0, 12, 12, 5), Direction.SOUTH, Block.box(4, 4, 11, 12, 12, 16),
            Direction.WEST, Block.box(0, 4, 4, 5, 12, 12), Direction.EAST, Block.box(11, 4, 4, 16, 12, 12),
            Direction.DOWN, Block.box(4, 0, 4, 12, 5, 12), Direction.UP, Block.box(4, 11, 4, 12, 16, 12));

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
