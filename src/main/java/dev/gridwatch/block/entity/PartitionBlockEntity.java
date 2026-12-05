package dev.gridwatch.block.entity;

import dev.gridwatch.Config;
import dev.gridwatch.block.NetworkPartitionBlock;
import dev.gridwatch.data.SegmentStat;
import dev.gridwatch.energy.FlowTracker;
import dev.gridwatch.logic.ScheduleRule;
import dev.gridwatch.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

/** Lossless, unlimited pass-through between the two axis faces that can be switched off. */
public class PartitionBlockEntity extends BlockEntity {
    public static final int MAX_PRIORITY = 4;
    public static final int[] COLORS = {0xFF3FA7D6, 0xFF59C26B, 0xFFC75BD6, 0xFFD6C03F, 0xFFE8892B, 0xFFE05A5A,
            0xFF4FD6C2, 0xFF9C8CF0, 0xFFB0B8C4, 0xFFF07FB0, 0xFF8BD64F, 0xFF5A7DE0};
    public static final int MODE_BOTH = 0, MODE_DOWN = 1, MODE_UP = 2;
    public static final int RS_IGNORE = 0, RS_OFF_WHEN_POWERED = 1, RS_ON_WHEN_POWERED = 2;

    private String name = "";
    private int priority = 2;
    private int color;
    private boolean manualOn = true;
    private int directionMode = MODE_BOTH;
    private ScheduleRule rule = ScheduleRule.ALWAYS;
    private int redstoneMode = RS_OFF_WHEN_POWERED;
    private int maxRate;
    private long budgetTick = -1;
    private long budgetUsed;
    private boolean limitHit;
    private long limitHitTick = -1000;
    @Nullable
    private Direction upstreamFace;

    private boolean ruleOk = true;
    private boolean shed;
    private long lastControl = -10000;
    private int redstone;
    private final long[] passed = new long[6];
    private final long[] lockUntil = new long[6];
    private boolean forwarding;
    private final Handler[] handlers = new Handler[6];
    @SuppressWarnings("unchecked")
    private final BlockCapabilityCache<IEnergyStorage, Direction>[] targets = new BlockCapabilityCache[6];
    private float rateDown, rateUp;
    private long lastDown, lastUp;

    public PartitionBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.PARTITION_BE.get(), pos, state);
        color = COLORS[Math.floorMod(pos.hashCode(), COLORS.length)];
        for (Direction d : Direction.values()) handlers[d.ordinal()] = new Handler(d);
    }

    @Nullable
    public IEnergyStorage handler(@Nullable Direction side) {
        if (side == null || side.getAxis() != getBlockState().getValue(NetworkPartitionBlock.AXIS)) return null;
        return handlers[side.ordinal()];
    }

    public boolean redstoneAllows() {
        return switch (redstoneMode) {
            case RS_OFF_WHEN_POWERED -> redstone == 0;
            case RS_ON_WHEN_POWERED -> redstone > 0;
            default -> true;
        };
    }

    public boolean isPassing() {
        boolean controlled = level != null && level.getGameTime() - lastControl < 100;
        return manualOn && redstoneAllows() && (!controlled || (ruleOk && !shed));
    }

    public byte stateCode() {
        if (!manualOn) return SegmentStat.MANUAL_OFF;
        if (!redstoneAllows()) return SegmentStat.REDSTONE_OFF;
        boolean controlled = level != null && level.getGameTime() - lastControl < 100;
        if (controlled && !ruleOk) return SegmentStat.RULE_OFF;
        if (controlled && shed) return SegmentStat.SHED;
        if (controlled && maxRate > 0 && level.getGameTime() - limitHitTick < 40) return SegmentStat.LIMITED;
        return SegmentStat.ON;
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) return;
        long t = sl.getGameTime();
        if (t % 20 == 7) {
            Direction up = upstreamFace != null ? upstreamFace : negativeFace();
            long down = passed[up.ordinal()], upward = passed[up.getOpposite().ordinal()];
            float rd = (down - lastDown) / 20f, ru = (upward - lastUp) / 20f;
            lastDown = down;
            lastUp = upward;
            boolean active = isPassing();
            BlockState s = getBlockState();
            if (s.getValue(NetworkPartitionBlock.ACTIVE) != active) {
                level.setBlock(worldPosition, s.setValue(NetworkPartitionBlock.ACTIVE, active), Block.UPDATE_CLIENTS);
            }
            if (rd != rateDown || ru != rateUp) {
                rateDown = rd;
                rateUp = ru;
                sync();
            }
        }
    }

    private Direction negativeFace() {
        return Direction.fromAxisAndDirection(getBlockState().getValue(NetworkPartitionBlock.AXIS), Direction.AxisDirection.NEGATIVE);
    }

    @Nullable
    private IEnergyStorage target(Direction out) {
        if (!(level instanceof ServerLevel sl)) return null;
        BlockCapabilityCache<IEnergyStorage, Direction> cache = targets[out.ordinal()];
        if (cache == null) {
            cache = BlockCapabilityCache.create(Capabilities.EnergyStorage.BLOCK, sl, worldPosition.relative(out), out.getOpposite());
            targets[out.ordinal()] = cache;
        }
        return cache.getCapability();
    }

    private final class Handler implements IEnergyStorage {
        private final Direction face;

        Handler(Direction face) {
            this.face = face;
        }

        @Override
        public int receiveEnergy(int amount, boolean simulate) {
            if (amount <= 0 || forwarding || level == null || !isPassing()) return 0;
            long now = level.getGameTime();
            if (lockUntil[face.ordinal()] > now) return 0;
            if (directionMode != MODE_BOTH && upstreamFace != null) {
                boolean down = face == upstreamFace;
                if ((directionMode == MODE_DOWN) != down) return 0;
            }
            boolean downward = upstreamFace == null ? face.getAxisDirection() == Direction.AxisDirection.NEGATIVE : face == upstreamFace;
            if (downward && maxRate > 0 && isControlled()) {
                if (budgetTick != now) {
                    budgetTick = now;
                    budgetUsed = 0;
                }
                long left = maxRate - budgetUsed;
                if (left <= 0) {
                    limitHitTick = now;
                    return 0;
                }
                if (amount > left) {
                    amount = (int) left;
                    limitHitTick = now;
                }
            }
            Direction out = face.getOpposite();
            IEnergyStorage t = target(out);
            if (t == null || !t.canReceive()) return 0;
            forwarding = true;
            FlowTracker.TickerState prev = FlowTracker.pushTicker(level.dimension(), worldPosition);
            int r;
            try {
                r = t.receiveEnergy(amount, simulate);
            } finally {
                FlowTracker.popTicker(prev);
                forwarding = false;
            }
            if (!simulate && r > 0) {
                if (downward && budgetTick == now) budgetUsed += r;
                passed[face.ordinal()] += r;
                lockUntil[out.ordinal()] = now + Config.lockoutTicks();
            }
            return r;
        }

        @Override
        public int extractEnergy(int amount, boolean simulate) {
            if (amount <= 0 || forwarding || level == null || !isPassing()) return 0;
            Direction source = face.getOpposite();
            boolean downward = upstreamFace == null ? source.getAxisDirection() == Direction.AxisDirection.NEGATIVE : source == upstreamFace;
            if (directionMode != MODE_BOTH && upstreamFace != null && (directionMode == MODE_DOWN) != downward) return 0;
            long now = level.getGameTime();
            if (downward && maxRate > 0 && isControlled()) {
                if (budgetTick != now) {
                    budgetTick = now;
                    budgetUsed = 0;
                }
                long left = maxRate - budgetUsed;
                if (left <= 0) {
                    limitHitTick = now;
                    return 0;
                }
                amount = (int) Math.min(amount, left);
            }
            IEnergyStorage t = target(source);
            if (t == null || !t.canExtract()) return 0;
            forwarding = true;
            FlowTracker.TickerState prev = FlowTracker.pushTicker(level.dimension(), worldPosition);
            int r;
            try {
                r = t.extractEnergy(amount, simulate);
            } finally {
                FlowTracker.popTicker(prev);
                forwarding = false;
            }
            if (!simulate && r > 0) {
                if (downward && budgetTick == now) budgetUsed += r;
                passed[source.ordinal()] += r;
            }
            return r;
        }

        @Override
        public int getEnergyStored() {
            return 0;
        }

        @Override
        public int getMaxEnergyStored() {
            return Integer.MAX_VALUE;
        }

        @Override
        public boolean canExtract() {
            return isPassing();
        }

        @Override
        public boolean canReceive() {
            return isPassing();
        }
    }

    public long passedFrom(Direction face) {
        return passed[face.ordinal()];
    }

    public void setUpstreamFace(@Nullable Direction face) {
        if (face != upstreamFace) {
            upstreamFace = face;
            sync();
        }
    }

    @Nullable
    public Direction upstreamFace() {
        return upstreamFace;
    }

    public void applyController(boolean ruleOk, boolean shed, long now) {
        boolean changed = this.ruleOk != ruleOk || this.shed != shed;
        this.ruleOk = ruleOk;
        this.shed = shed;
        this.lastControl = level != null ? level.getGameTime() : now;
        if (changed) sync();
    }

    public void updateRedstone() {
        if (level == null) return;
        int r = level.getBestNeighborSignal(worldPosition);
        if (r != redstone) {
            redstone = r;
            BlockState s = getBlockState();
            if (s.getValue(NetworkPartitionBlock.ACTIVE) != isPassing()) {
                level.setBlock(worldPosition, s.setValue(NetworkPartitionBlock.ACTIVE, isPassing()), Block.UPDATE_CLIENTS);
            }
            sync();
        }
    }

    public void configure(String name, int priority, int color, boolean manualOn, int directionMode, int redstoneMode) {
        this.redstoneMode = Math.max(0, Math.min(2, redstoneMode));
        this.name = name.length() > 32 ? name.substring(0, 32) : name;
        this.priority = Math.max(0, Math.min(MAX_PRIORITY, priority));
        this.color = color | 0xFF000000;
        this.manualOn = manualOn;
        this.directionMode = Math.max(0, Math.min(2, directionMode));
        sync();
    }

    public void setControl(ScheduleRule rule, int maxRate) {
        this.rule = rule;
        this.maxRate = Math.max(0, maxRate);
        sync();
    }

    public int redstoneMode() {
        return redstoneMode;
    }

    public int maxRate() {
        return maxRate;
    }

    public String name() {
        return name;
    }

    public int priority() {
        return priority;
    }

    public int color() {
        return color;
    }

    public boolean manualOn() {
        return manualOn;
    }

    public int directionMode() {
        return directionMode;
    }

    public ScheduleRule rule() {
        return rule;
    }

    public int redstone() {
        return redstone;
    }

    public float rateDown() {
        return rateDown;
    }

    public float rateUp() {
        return rateUp;
    }

    public boolean isControlled() {
        return level != null && level.getGameTime() - lastControl < 100;
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide()) redstone = level.getBestNeighborSignal(worldPosition);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        writeConfig(tag);
    }

    private void writeConfig(CompoundTag tag) {
        tag.putString("name", name);
        tag.putInt("priority", priority);
        tag.putInt("color", color);
        tag.putBoolean("on", manualOn);
        tag.putInt("dir", directionMode);
        tag.putInt("ruleMode", rule.mode().ordinal());
        tag.putInt("ruleA", rule.a());
        tag.putInt("ruleB", rule.b());
        tag.putBoolean("ruleInv", rule.invert());
        if (upstreamFace != null) tag.putInt("up", upstreamFace.ordinal());
        tag.putInt("rsMode", redstoneMode);
        tag.putInt("maxRate", maxRate);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        name = tag.getString("name");
        if (tag.contains("priority")) priority = tag.getInt("priority");
        if (tag.contains("color")) color = tag.getInt("color");
        if (tag.contains("on")) manualOn = tag.getBoolean("on");
        directionMode = tag.getInt("dir");
        rule = new ScheduleRule(ScheduleRule.Mode.byId(tag.getInt("ruleMode")), tag.getInt("ruleA"), tag.getInt("ruleB"), tag.getBoolean("ruleInv"));
        upstreamFace = tag.contains("up") ? Direction.from3DDataValue(tag.getInt("up")) : null;
        if (tag.contains("rsMode")) redstoneMode = tag.getInt("rsMode");
        maxRate = tag.getInt("maxRate");
        if (tag.contains("rs")) {
            redstone = tag.getInt("rs");
            ruleOk = tag.getBoolean("ruleOk");
            shed = tag.getBoolean("shed");
            rateDown = tag.getFloat("rd");
            rateUp = tag.getFloat("ru");
            if (tag.getBoolean("controlled") && level != null) lastControl = level.getGameTime();
            else lastControl = -10000;
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        writeConfig(tag);
        tag.putInt("rs", redstone);
        tag.putBoolean("ruleOk", ruleOk);
        tag.putBoolean("shed", shed);
        tag.putFloat("rd", rateDown);
        tag.putFloat("ru", rateUp);
        tag.putBoolean("controlled", isControlled());
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
