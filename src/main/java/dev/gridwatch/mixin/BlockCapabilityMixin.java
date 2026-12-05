package dev.gridwatch.mixin;

import dev.gridwatch.energy.TrackedEnergyStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BlockCapability.class, remap = false)
public abstract class BlockCapabilityMixin {
    @Inject(method = "getCapability", at = @At("RETURN"), cancellable = true)
    private void gridwatch$wrapEnergy(Level level, BlockPos pos, BlockState state, BlockEntity blockEntity, Object context,
                                      CallbackInfoReturnable<Object> cir) {
        if ((Object) this != Capabilities.EnergyStorage.BLOCK || level.isClientSide()) return;
        if (cir.getReturnValue() instanceof IEnergyStorage storage) {
            cir.setReturnValue(TrackedEnergyStorage.wrap(storage, level, pos));
        }
    }
}
