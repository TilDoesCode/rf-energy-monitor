package dev.gridwatch.grid;

import dev.gridwatch.energy.SharedStorageLinks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Manual wireless channels assigned with the Grid Analyzer: all blocks on one channel count as connected. */
public final class WirelessLinks extends SavedData {
    private static final String NAME = "gridwatch_links";
    public static final int MAX_CHANNEL = 32;

    private final Map<GlobalPos, Integer> channelOf = new HashMap<>();
    private final Map<Integer, Set<GlobalPos>> members = new HashMap<>();

    public static WirelessLinks get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(WirelessLinks::new, WirelessLinks::load, null), NAME);
    }

    public int channelOf(GlobalPos pos) {
        return channelOf.getOrDefault(pos, 0);
    }

    /** Assigns the block to the channel, or removes it when it already is on that channel. Returns the new channel (0 = none). */
    public int toggle(GlobalPos pos, int channel) {
        Integer old = channelOf.remove(pos);
        if (old != null) {
            Set<GlobalPos> set = members.get(old);
            if (set != null) set.remove(pos);
        }
        int result = 0;
        if (old == null || old != channel) {
            channelOf.put(pos, channel);
            members.computeIfAbsent(channel, k -> new HashSet<>()).add(pos);
            result = channel;
        }
        setDirty();
        return result;
    }

    public void remove(GlobalPos pos) {
        Integer old = channelOf.remove(pos);
        if (old != null) {
            members.getOrDefault(old, Set.of()).remove(pos);
            setDirty();
        }
    }

    public int memberCount(int channel) {
        return members.getOrDefault(channel, Set.of()).size();
    }

    /** All positions linked to this one: same manual channel or same shared storage object. */
    public Set<GlobalPos> linkedTo(GlobalPos pos) {
        Set<GlobalPos> out = new HashSet<>();
        Integer ch = channelOf.get(pos);
        if (ch != null) out.addAll(members.getOrDefault(ch, Set.of()));
        out.addAll(SharedStorageLinks.linkedTo(pos.dimension(), pos.pos()));
        out.remove(pos);
        return out;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        channelOf.forEach((pos, ch) -> {
            CompoundTag e = new CompoundTag();
            e.putString("dim", pos.dimension().location().toString());
            e.putLong("pos", pos.pos().asLong());
            e.putInt("ch", ch);
            list.add(e);
        });
        tag.put("links", list);
        return tag;
    }

    private static WirelessLinks load(CompoundTag tag, HolderLookup.Provider registries) {
        WirelessLinks links = new WirelessLinks();
        for (Tag t : tag.getList("links", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            ResourceLocation dim = ResourceLocation.tryParse(e.getString("dim"));
            if (dim == null) continue;
            GlobalPos pos = GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dim), BlockPos.of(e.getLong("pos")));
            int ch = e.getInt("ch");
            links.channelOf.put(pos, ch);
            links.members.computeIfAbsent(ch, k -> new HashSet<>()).add(pos);
        }
        return links;
    }
}
