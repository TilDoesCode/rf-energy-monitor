package dev.gridwatch.block.entity;

import dev.gridwatch.block.GridControllerBlock;
import dev.gridwatch.grid.GridManager;
import dev.gridwatch.logic.LoadShedder;
import dev.gridwatch.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class ControllerBlockEntity extends BlockEntity {
    public static final int[] DEFAULT_THRESHOLDS = {0, 5, 15, 25, 40};

    private boolean sheddingEnabled = true;
    private final int[] thresholds = DEFAULT_THRESHOLDS.clone();
    private int hysteresis = 10;
    private String gridName = "";
    private final LoadShedder shedder = new LoadShedder();
    private long lastControl = -1000;
    private int lastShedFrom = LoadShedder.NONE_SHED;

    public ControllerBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.CONTROLLER_BE.get(), pos, state);
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) return;
        long t = sl.getGameTime();
        if (t % 20 == 0) {
            GridManager.get(sl, worldPosition);
            boolean active = GridManager.now() - lastControl < 60;
            BlockState s = getBlockState();
            if (s.getValue(GridControllerBlock.ACTIVE) != active) level.setBlock(worldPosition, s.setValue(GridControllerBlock.ACTIVE, active), Block.UPDATE_CLIENTS);
        }
    }

    public boolean isSheddingEnabled() {
        return sheddingEnabled;
    }

    public int updateShedding(double fill, double production, double consumption) {
        int from = sheddingEnabled ? shedder.update(thresholds, hysteresis, fill, production, consumption) : LoadShedder.NONE_SHED;
        if (!sheddingEnabled) shedder.reset();
        if (from != lastShedFrom) {
            lastShedFrom = from;
            sync();
        }
        return from;
    }

    public void markControlling(long now) {
        lastControl = now;
    }

    public int[] thresholds() {
        return thresholds;
    }

    public int hysteresis() {
        return hysteresis;
    }

    public String gridName() {
        return gridName;
    }

    public int shedFrom() {
        return lastShedFrom;
    }

    public void configure(boolean enabled, int[] newThresholds, int newHysteresis, String name) {
        sheddingEnabled = enabled;
        for (int i = 0; i < thresholds.length && i < newThresholds.length; i++) thresholds[i] = clamp(newThresholds[i], 0, 100);
        hysteresis = clamp(newHysteresis, 1, 50);
        gridName = name.length() > 32 ? name.substring(0, 32) : name;
        shedder.reset();
        sync();
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("shedding", sheddingEnabled);
        tag.putIntArray("thresholds", thresholds);
        tag.putInt("hysteresis", hysteresis);
        tag.putString("name", gridName);
        tag.putInt("shedFrom", lastShedFrom);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("shedding")) sheddingEnabled = tag.getBoolean("shedding");
        int[] t = tag.getIntArray("thresholds");
        for (int i = 0; i < Math.min(t.length, thresholds.length); i++) thresholds[i] = t[i];
        if (tag.contains("hysteresis")) hysteresis = tag.getInt("hysteresis");
        gridName = tag.getString("name");
        if (tag.contains("shedFrom")) lastShedFrom = tag.getInt("shedFrom");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
