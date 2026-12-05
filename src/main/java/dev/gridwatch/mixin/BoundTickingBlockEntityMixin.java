package dev.gridwatch.mixin;

import dev.gridwatch.energy.FlowTracker;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Remembers which block entity is ticking so pushes/pulls can be attributed to it. */
@Mixin(targets = "net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")
public abstract class BoundTickingBlockEntityMixin {
    @Shadow
    @Final
    private BlockEntity blockEntity;

    @Inject(method = "tick", at = @At("HEAD"))
    private void gridwatch$begin(CallbackInfo ci) {
        if (blockEntity.getLevel() != null && !blockEntity.getLevel().isClientSide()) {
            FlowTracker.beginTicker(blockEntity.getLevel().dimension(), blockEntity.getBlockPos());
        }
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void gridwatch$end(CallbackInfo ci) {
        FlowTracker.endTicker();
    }
}
