package com.volatilelib.mod.api;

import com.volatilelib.mod.core.sim.GasRegistry;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;
import org.jetbrains.annotations.ApiStatus;

/** Holds the gases registered through the API and by modpack files. */
@ApiStatus.Internal
public final class GasRegistrar {
    private static final Map<String, RegisteredGas> GASES = new ConcurrentSkipListMap<>();

    /** All gases, after the registry closes. */
    private static volatile List<RegisteredGas> all = List.of();

    private GasRegistrar() {}

    static RegisteredGas add(String name, GasBehavior behavior, boolean canister) {
        GasRegistry.register(name, behavior);
        RegisteredGas gas = new RegisteredGas(name, behavior, canister);
        GASES.put(name, gas);
        return gas;
    }

    /**
     * Applies the modpack files and closes the registry. Called after all mods were constructed. Later calls do
     * nothing.
     */
    static List<RegisteredGas> close() {
        if (!GasRegistry.isFrozen()) {
            GasFiles.apply();
            GasRegistry.freeze();
            all = List.copyOf(GASES.values());
            for (RegisteredGas gas : all) {
                if (gas.behavior() instanceof GasType type) {
                    type.rememberLaunch();
                }
            }
        }
        return all;
    }

    static List<RegisteredGas> all() {
        return all;
    }
}
