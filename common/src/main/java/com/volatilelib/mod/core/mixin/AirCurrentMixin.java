package com.volatilelib.mod.core.mixin;

import com.simibubi.create.content.kinetics.fan.AirCurrent;
import com.volatilelib.mod.core.compat.CreateFans;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Create has no event for this. */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.kinetics.fan.AirCurrent", remap = false)
abstract class AirCurrentMixin {
    @Inject(method = "tick", at = @At("HEAD"), remap = false)
    private void volatile_lib$pushGas(CallbackInfo callback) {
        CreateFans.blow((AirCurrent) (Object) this);
    }
}
