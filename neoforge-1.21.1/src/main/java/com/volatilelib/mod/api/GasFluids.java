package com.volatilelib.mod.api;

import com.mojang.logging.LogUtils;
import com.volatilelib.mod.core.platform.Platform;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.ApiStatus;

/**
 * Converts gas to and from fluids, so that it can go through the fluid pipes and tanks of other mods. 1 unit of gas is
 * 1 mB.
 *
 * <p>Only gases built with {@code .fluid()} can be converted. Fluids don't store the temperature of the gas.
 */
public final class GasFluids {
    private static Map<GasBehavior, Fluid> fluids = Map.of();
    private static Map<Fluid, GasBehavior> gases = Map.of();

    private GasFluids() {}

    /** Resolves the fluid of each gas. Called during common setup, after all fluids are registered. */
    @ApiStatus.Internal
    public static void link() {
        Map<GasBehavior, Fluid> byGas = new IdentityHashMap<>();
        Map<Fluid, GasBehavior> byFluid = new HashMap<>();
        for (RegisteredGas gas : VolatileApi.gases()) {
            String id = gas.behavior().fluid();
            if (id == null || !exists(id)) {
                continue;
            }
            Fluid fluid = BuiltInRegistries.FLUID.get(Platform.id(id));
            byGas.put(gas.behavior(), fluid);
            GasBehavior first = byFluid.putIfAbsent(fluid, gas.behavior());
            if (first != null) {
                LogUtils.getLogger()
                        .warn(
                                "Fluid {} already belongs to another gas: {} turns into it, but not back",
                                id,
                                gas.name());
            }
        }
        fluids = byGas;
        gases = byFluid;
    }

    static boolean exists(String id) {
        ResourceLocation name = ResourceLocation.tryParse(id);
        return name != null && BuiltInRegistries.FLUID.containsKey(name);
    }

    /** Returns the gas as a fluid, or {@code FluidStack.EMPTY} if it has no fluid. */
    public static FluidStack toFluid(GasStack stack) {
        Fluid fluid = stack.isEmpty() ? null : fluids.get(stack.gas());
        return fluid == null ? FluidStack.EMPTY : new FluidStack(fluid, stack.amount());
    }

    /** Returns the fluid as a gas, or {@link GasStack#EMPTY} if it is not a gas. */
    public static GasStack toGas(FluidStack stack) {
        GasBehavior gas = stack.isEmpty() ? null : gases.get(stack.getFluid());
        return gas == null ? GasStack.EMPTY : GasStack.of(gas, stack.getAmount());
    }

    /**
     * Wraps a gas handler as a fluid handler, to register for {@code Capabilities.FluidHandler}. Each gas appears as
     * one tank. Gases without a fluid are hidden.
     */
    public static IFluidHandler asFluids(GasHandler handler) {
        return new IFluidHandler() {
            private List<FluidStack> inside() {
                return handler.gases().stream()
                        .map(GasFluids::toFluid)
                        .filter(fluid -> !fluid.isEmpty())
                        .toList();
            }

            // One extra empty tank, for inserting a new gas
            @Override
            public int getTanks() {
                return inside().size() + 1;
            }

            @Override
            public FluidStack getFluidInTank(int tank) {
                List<FluidStack> inside = inside();
                return tank >= 0 && tank < inside.size() ? inside.get(tank) : FluidStack.EMPTY;
            }

            @Override
            public int getTankCapacity(int tank) {
                return handler.capacity();
            }

            @Override
            public boolean isFluidValid(int tank, FluidStack stack) {
                return gases.containsKey(stack.getFluid());
            }

            @Override
            public int fill(FluidStack stack, FluidAction action) {
                return handler.insert(toGas(stack), action.simulate());
            }

            @Override
            public FluidStack drain(FluidStack stack, FluidAction action) {
                GasStack wanted = toGas(stack);
                return wanted.isEmpty()
                        ? FluidStack.EMPTY
                        : toFluid(handler.extract(wanted.gas(), wanted.amount(), action.simulate()));
            }

            @Override
            public FluidStack drain(int amount, FluidAction action) {
                List<FluidStack> inside = inside();
                return inside.isEmpty() ? FluidStack.EMPTY : drain(inside.get(0).copyWithAmount(amount), action);
            }
        };
    }
}
