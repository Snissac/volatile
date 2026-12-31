package com.volatilelib.mod.core.mixin;

import com.simibubi.create.content.fluids.OpenEndedPipe;
import com.volatilelib.mod.api.GasFluids;
import com.volatilelib.mod.api.VolatileApi;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Makes the open end of a Create pipe release and collect gas. Create only handles liquid blocks. */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.fluids.OpenEndedPipe$OpenEndFluidHandler", remap = false)
abstract class OpenEndedPipeMixin {
    @Shadow(remap = false)
    @Final
    OpenEndedPipe this$0;

    @Inject(method = "fill", at = @At("HEAD"), cancellable = true, remap = false)
    private void volatile_lib$release(
            FluidStack stack, IFluidHandler.FluidAction action, CallbackInfoReturnable<Integer> callback) {
        IFluidHandler air = GasFluids.toGas(stack).isEmpty() ? null : volatile_lib$air();
        if (air != null) {
            callback.setReturnValue(air.fill(stack, action));
        }
    }

    @Inject(method = "drainInner", at = @At("HEAD"), cancellable = true, remap = false)
    private void volatile_lib$suck(
            int amount,
            FluidStack wanted,
            IFluidHandler.FluidAction action,
            CallbackInfoReturnable<FluidStack> callback) {
        IFluidHandler air = amount <= 0 ? null : volatile_lib$air();
        if (air == null) {
            return;
        }
        FluidStack taken;
        if (wanted == null) {
            taken = air.drain(amount, action);
        } else {
            FluidStack some = wanted.copy();
            some.setAmount(amount);
            taken = air.drain(some, action);
        }
        if (!taken.isEmpty()) {
            callback.setReturnValue(taken);
        }
    }

    /** Returns the air in front of the pipe, or null on the client and in unloaded chunks. */
    private IFluidHandler volatile_lib$air() {
        BlockPos mouth = this$0.getOutputPos();
        return this$0.getWorld() instanceof ServerLevel level && level.isLoaded(mouth)
                ? GasFluids.asFluids(VolatileApi.cell(level, mouth))
                : null;
    }
}
