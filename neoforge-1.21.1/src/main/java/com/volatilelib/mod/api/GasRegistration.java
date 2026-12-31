package com.volatilelib.mod.api;

import com.volatilelib.mod.core.block.GasBlock;
import com.volatilelib.mod.core.block.GasCanisterItem;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jetbrains.annotations.ApiStatus;

/** Registers the block, canister and fluid of each gas. */
@ApiStatus.Internal
public final class GasRegistration {
    private static final Map<String, FluidType> FLUID_TYPES = new HashMap<>();

    private GasRegistration() {}

    /** Called by the library on the mod event bus. */
    public static void onRegister(RegisterEvent event) {
        List<RegisteredGas> gases = GasRegistrar.close();
        event.register(
                Registries.BLOCK,
                helper -> gases.forEach(gas -> helper.register(gas.blockId(), GasBlock.create(gas.behavior()))));
        event.register(Registries.ITEM, helper -> gases.stream()
                .filter(RegisteredGas::hasCanister)
                .forEach(gas ->
                        helper.register(gas.canisterId(), new GasCanisterItem(new Item.Properties(), gas::block))));
        event.register(NeoForgeRegistries.Keys.FLUID_TYPES, helper -> gases.stream()
                .filter(RegisteredGas::hasOwnFluid)
                .forEach(gas -> helper.register(gas.blockId(), fluidType(gas))));
        event.register(Registries.FLUID, helper -> gases.stream()
                .filter(RegisteredGas::hasOwnFluid)
                .forEach(gas -> helper.register(gas.blockId(), new GasFluid(fluidType(gas)))));
    }

    /**
     * Returns the fluid type of a gas. The type and the fluid are registered in separate events and must share the same
     * instance.
     */
    private static FluidType fluidType(RegisteredGas gas) {
        return FLUID_TYPES.computeIfAbsent(gas.name(), name -> GasFluid.type(gas));
    }
}
