package dev.gridwatch.block.entity;

import dev.gridwatch.block.GridDisplayBlock;
import dev.gridwatch.data.DisplayView;
import dev.gridwatch.data.GridSnapshot;
import dev.gridwatch.grid.GridInstance;
import dev.gridwatch.grid.GridManager;
import dev.gridwatch.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

public class DisplayBlockEntity extends BlockEntity {
    private BlockPos master;
    private int width = 1, height = 1, cellU, cellV;
    @Nullable
    private GlobalPos link;
    private int view = DisplayView.OVERVIEW.ordinal();
    private long focus;
    private int range;
    private byte[] data = new byte[0];
    private boolean linkValid;

    // client cache
    private GridSnapshot decoded;
    private byte[] decodedFrom;

    public DisplayBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.DISPLAY_BE.get(), pos, state);
        master = pos;
    }

    public boolean isMaster() {
        return master.equals(worldPosition);
    }

    public BlockPos masterPos() {
        return master;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public Direction facing() {
        return getBlockState().getValue(GridDisplayBlock.FACING);
    }

    public void setStructure(BlockPos master, int width, int height, int u, int v, @Nullable CompoundTag config) {
        this.master = master;
        this.width = width;
        this.height = height;
        this.cellU = u;
        this.cellV = v;
        if (config != null) readConfig(config);
        sync();
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl) || !isMaster() || sl.getGameTime() % 20 != 3) return;
        GridSnapshot snap = null;
        if (link != null) {
            ServerLevel target = sl.getServer().getLevel(link.dimension());
            if (target != null && target.isLoaded(link.pos())
                    && (target.getBlockEntity(link.pos()) instanceof MonitorBlockEntity || target.getBlockEntity(link.pos()) instanceof ControllerBlockEntity)) {
                GridInstance grid = GridManager.get(target, link.pos());
                DisplayView v = DisplayView.byId(view);
                snap = grid.snapshot(v == DisplayView.OVERVIEW || v == DisplayView.MAP || v == DisplayView.RANKING ? 0 : focus, range, false);
            }
        }
        linkValid = snap != null;
        data = snap == null ? new byte[0] : snap.toBytes();
        sync();
    }

    public void setLink(@Nullable GlobalPos link) {
        this.link = link;
        sync();
    }

    @Nullable
    public GlobalPos link() {
        return link;
    }

    public boolean linkValid() {
        return linkValid;
    }

    public DisplayView view() {
        return DisplayView.byId(view);
    }

    public long focus() {
        return focus;
    }

    public int range() {
        return range;
    }

    public void configure(int view, long focus, int range) {
        this.view = DisplayView.byId(view).ordinal();
        this.focus = focus;
        this.range = Math.max(0, Math.min(2, range));
        sync();
    }

    @Nullable
    public GridSnapshot snapshot() {
        if (decodedFrom != data) {
            decoded = GridSnapshot.fromBytes(data);
            decodedFrom = data;
        }
        return decoded;
    }

    public CompoundTag writeConfig() {
        CompoundTag tag = new CompoundTag();
        if (link != null) {
            tag.putString("linkDim", link.dimension().location().toString());
            tag.putLong("linkPos", link.pos().asLong());
        }
        tag.putInt("view", view);
        tag.putLong("focus", focus);
        tag.putInt("range", range);
        return tag;
    }

    public void readConfig(CompoundTag tag) {
        link = null;
        if (tag.contains("linkDim")) {
            ResourceLocation dim = ResourceLocation.tryParse(tag.getString("linkDim"));
            if (dim != null) link = GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dim), BlockPos.of(tag.getLong("linkPos")));
        }
        view = tag.getInt("view");
        focus = tag.getLong("focus");
        range = tag.getInt("range");
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        writeStructure(tag);
        tag.put("config", writeConfig());
    }

    private void writeStructure(CompoundTag tag) {
        tag.putLong("master", master.asLong());
        tag.putInt("w", width);
        tag.putInt("h", height);
        tag.putInt("u", cellU);
        tag.putInt("v", cellV);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("master")) master = BlockPos.of(tag.getLong("master"));
        width = Math.max(1, tag.getInt("w"));
        height = Math.max(1, tag.getInt("h"));
        cellU = tag.getInt("u");
        cellV = tag.getInt("v");
        if (tag.contains("config")) readConfig(tag.getCompound("config"));
        if (tag.contains("data")) {
            data = tag.getByteArray("data");
            linkValid = tag.getBoolean("valid");
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        writeStructure(tag);
        tag.put("config", writeConfig());
        if (isMaster()) {
            tag.putByteArray("data", data);
            tag.putBoolean("valid", linkValid);
        }
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** Render bounds cover the whole multiblock screen. */
    public AABB renderBox() {
        if (!isMaster()) return new AABB(worldPosition);
        Direction right = GridDisplayBlock.right(facing());
        BlockPos far = worldPosition.relative(right, width - 1).below(height - 1);
        return new AABB(worldPosition).minmax(new AABB(far)).inflate(0.1);
    }
}
