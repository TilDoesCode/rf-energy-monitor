package dev.gridwatch.registry;

import dev.gridwatch.GridWatch;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

/** Data-pack overrides for the automatic role detection. */
public final class ModTags {
    public static final TagKey<Block> CABLES = tag("role/cables");
    public static final TagKey<Block> STORAGE = tag("role/storage");
    public static final TagKey<Block> PRODUCERS = tag("role/producers");
    public static final TagKey<Block> CONSUMERS = tag("role/consumers");
    public static final TagKey<Block> IGNORED = tag("role/ignored");
    /** Cables whose capability reports the buffer of their whole cable network (counted once per connected group). */
    public static final TagKey<Block> SHARED_BUFFER_CABLES = tag("shared_buffer_cables");

    private static TagKey<Block> tag(String path) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(GridWatch.MODID, path));
    }

    private ModTags() {
    }
}
