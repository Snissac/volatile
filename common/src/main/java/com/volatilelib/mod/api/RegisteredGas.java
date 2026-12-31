package com.volatilelib.mod.api;

import com.volatilelib.mod.core.platform.Platform;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/**
 * A registered gas, returned by {@link VolatileApi#register(GasType)}. The block and the canister are only available
 * after the game registers them.
 */
public final class RegisteredGas {
    private final String name;
    private final GasBehavior behavior;
    private final boolean hasCanister;

    RegisteredGas(String name, GasBehavior behavior, boolean hasCanister) {
        this.name = name;
        this.behavior = behavior;
        this.hasCanister = hasCanister;
    }

    /** Returns the id of the gas. */
    public String name() {
        return name;
    }

    /** Returns the properties of the gas. They can be compared by identity. */
    public GasBehavior behavior() {
        return behavior;
    }

    /** Returns the id of the gas block. */
    public ResourceLocation blockId() {
        return Platform.id(name);
    }

    /** Returns the id of the canister item. */
    public ResourceLocation canisterId() {
        return blockId().withSuffix("_canister");
    }

    /** Returns whether the gas has a canister. */
    public boolean hasCanister() {
        return hasCanister;
    }

    /** Returns whether the library created a fluid for this gas. */
    boolean hasOwnFluid() {
        return name.equals(behavior.fluid());
    }

    /** Returns the gas block. */
    public Block block() {
        return BuiltInRegistries.BLOCK.get(blockId());
    }

    /** Returns the canister item. Throws if the gas has no canister. */
    public Item canister() {
        if (!hasCanister) {
            throw new IllegalStateException("Gas " + name + " has no canister: add .canister() to its GasType builder");
        }
        return BuiltInRegistries.ITEM.get(canisterId());
    }
}
