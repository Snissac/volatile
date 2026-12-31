package com.volatilelib.mod.api;

import com.volatilelib.mod.core.platform.Platform;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import org.jetbrains.annotations.ApiStatus;

/** Texture and color of the gas fluids. Client only. */
@ApiStatus.Internal
public final class GasFluidLooks {
    /** The vanilla water texture is gray, so it can be tinted. */
    private static final ResourceLocation STILL = Platform.id("block/water_still");

    private static final ResourceLocation FLOWING = Platform.id("block/water_flow");

    private GasFluidLooks() {}

    /** Called by the library on the mod event bus. */
    public static void onRegister(RegisterClientExtensionsEvent event) {
        VolatileApi.gases().stream()
                .filter(RegisteredGas::hasOwnFluid)
                .forEach(gas -> event.registerFluidType(
                        look(gas.behavior()),
                        BuiltInRegistries.FLUID.get(gas.blockId()).getFluidType()));
    }

    private static IClientFluidTypeExtensions look(GasBehavior behavior) {
        return new IClientFluidTypeExtensions() {
            @Override
            public ResourceLocation getStillTexture() {
                return STILL;
            }

            @Override
            public ResourceLocation getFlowingTexture() {
                return FLOWING;
            }

            @Override
            public int getTintColor() {
                GasLook look = behavior.look() == null ? GasLook.DEFAULT : behavior.look();
                return 0xFF000000
                        | Math.round(look.red() * 255f) << 16
                        | Math.round(look.green() * 255f) << 8
                        | Math.round(look.blue() * 255f);
            }
        };
    }
}
