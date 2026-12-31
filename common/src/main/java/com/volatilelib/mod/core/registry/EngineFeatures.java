package com.volatilelib.mod.core.registry;

import com.volatilelib.mod.api.GasSealedPocketFeature;
import com.volatilelib.mod.core.platform.Registrar;
import com.volatilelib.mod.core.worldgen.GasGeodeFeature;
import com.volatilelib.mod.core.worldgen.GasPocketFeature;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

public class EngineFeatures {
    public static final Registrar<Feature<?>> FEATURES = new Registrar<>(Registries.FEATURE);

    public static final Supplier<Feature<NoneFeatureConfiguration>> GAS_POCKET =
            FEATURES.add("gas_pocket", () -> new GasPocketFeature(NoneFeatureConfiguration.CODEC));

    public static final Supplier<Feature<NoneFeatureConfiguration>> GAS_GEODE_FILL =
            FEATURES.add("gas_geode_fill", () -> new GasGeodeFeature(NoneFeatureConfiguration.CODEC));

    public static final Supplier<Feature<NoneFeatureConfiguration>> GAS_SEALED_POCKET =
            FEATURES.add("gas_sealed_pocket", () -> new GasSealedPocketFeature(NoneFeatureConfiguration.CODEC));

    private EngineFeatures() {}
}
