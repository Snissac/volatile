package com.volatilelib.mod.core;

import com.volatilelib.mod.core.platform.ConfigFile;

/**
 * Simulation options, in {@code config/volatile_lib-common.toml}. The values are copied to {@link GasProperties} for
 * fast access.
 */
public final class EngineConfig {
    public static final ConfigFile CONFIG = new ConfigFile();

    static {
        CONFIG.whole(
                "maxAmount",
                "Gas a block holds at normal pressure",
                1,
                Integer.MAX_VALUE,
                () -> GasProperties.maxAmount,
                value -> GasProperties.maxAmount = value);
        CONFIG.whole(
                "minAmount",
                "Below this amount a block gives what is left to a neighbor and becomes air",
                0,
                Integer.MAX_VALUE,
                () -> GasProperties.minAmount,
                value -> GasProperties.minAmount = value);
        CONFIG.decimal(
                "diffusionRate",
                "How fast gas evens out between neighboring blocks",
                0.0,
                5.0,
                () -> GasProperties.diffusionRate,
                value -> GasProperties.diffusionRate = value);
        CONFIG.whole(
                "dissipationRate",
                "How much very thin gas evaporates per simulation cycle",
                0,
                Integer.MAX_VALUE,
                () -> GasProperties.dissipationRate,
                value -> GasProperties.dissipationRate = value);
        CONFIG.whole(
                "tickInterval",
                "Ticks between simulation cycles",
                1,
                200,
                () -> GasProperties.tickInterval,
                value -> GasProperties.tickInterval = value);
        CONFIG.decimal(
                "particles",
                "Gas particles, from 0 (none) to 1",
                0.0,
                1.0,
                () -> GasProperties.particleIntensity,
                value -> GasProperties.particleIntensity = value);
        CONFIG.whole(
                "drainRange",
                "How far, in blocks, gas looks for a hole to flow into on the same level",
                0,
                16,
                () -> GasProperties.drainSearchRange,
                value -> GasProperties.drainSearchRange = value);
        CONFIG.flag(
                "stratificationEnabled",
                "Gases of different densities swap places: dense ones sink, light ones rise",
                () -> GasProperties.stratificationEnabled,
                value -> GasProperties.stratificationEnabled = value);
        CONFIG.flag(
                "evenSpreadEnabled",
                "Spreads gas evenly to every open side",
                () -> GasProperties.evenSpreadEnabled,
                value -> GasProperties.evenSpreadEnabled = value);
        CONFIG.flag(
                "proportionalSpreadEnabled",
                "Thin gas spreads into air less often (needs evenSpreadEnabled)",
                () -> GasProperties.proportionalSpreadEnabled,
                value -> GasProperties.proportionalSpreadEnabled = value);
        CONFIG.flag(
                "mobEffectsEnabled",
                "Gases affect mobs, not only players",
                () -> GasProperties.mobEffectsEnabled,
                value -> GasProperties.mobEffectsEnabled = value);
        CONFIG.flag(
                "worldGenEnabled",
                "Gas pockets in new chunks: caves, sealed pockets and geodes",
                () -> GasProperties.worldGenEnabled,
                value -> GasProperties.worldGenEnabled = value);
        CONFIG.whole(
                "worldGenMinAmount",
                "Least gas in an open cave pocket",
                1,
                Integer.MAX_VALUE,
                () -> GasProperties.worldGenMinAmount,
                value -> GasProperties.worldGenMinAmount = value);
        CONFIG.whole(
                "worldGenMaxAmount",
                "Most gas in an open cave pocket",
                1,
                Integer.MAX_VALUE,
                () -> GasProperties.worldGenMaxAmount,
                value -> GasProperties.worldGenMaxAmount = value);
        CONFIG.whole(
                "openPocketRarity",
                "One in this many chunks tries to place an open cave pocket",
                1,
                100000,
                () -> GasProperties.openPocketRarity,
                value -> GasProperties.openPocketRarity = value);
        CONFIG.whole(
                "sealedPocketRarity",
                "One in this many chunks tries to place a sealed pocket",
                1,
                100000,
                () -> GasProperties.sealedPocketRarity,
                value -> GasProperties.sealedPocketRarity = value);
        CONFIG.whole(
                "sealedRadiusMin",
                "Smallest radius of a sealed pocket, in blocks",
                1,
                15,
                () -> GasProperties.sealedRadiusMin,
                value -> GasProperties.sealedRadiusMin = value);
        CONFIG.whole(
                "sealedRadiusMax",
                "Largest radius of a sealed pocket, in blocks",
                1,
                15,
                () -> GasProperties.sealedRadiusMax,
                value -> GasProperties.sealedRadiusMax = value);
        CONFIG.whole(
                "sealedPressureMin",
                "Least gas per block in a sealed pocket. Above maxAmount it is under pressure",
                1,
                100000,
                () -> GasProperties.sealedPressureMin,
                value -> GasProperties.sealedPressureMin = value);
        CONFIG.whole(
                "sealedPressureMax",
                "Most gas per block in a sealed pocket. Above maxAmount it is under pressure",
                1,
                100000,
                () -> GasProperties.sealedPressureMax,
                value -> GasProperties.sealedPressureMax = value);
        CONFIG.whole(
                "geodeMinAmount",
                "Least gas in a geode",
                1,
                Integer.MAX_VALUE,
                () -> GasProperties.geodeMinAmount,
                value -> GasProperties.geodeMinAmount = value);
        CONFIG.whole(
                "geodeMaxAmount",
                "Most gas in a geode",
                1,
                Integer.MAX_VALUE,
                () -> GasProperties.geodeMaxAmount,
                value -> GasProperties.geodeMaxAmount = value);
        CONFIG.flag(
                "emissionEnabled",
                "Gas sources release gas",
                () -> GasProperties.emissionEnabled,
                value -> GasProperties.emissionEnabled = value);
        CONFIG.whole(
                "emissionInterval",
                "Ticks between checks for gas sources",
                1,
                72000,
                () -> GasProperties.emissionInterval,
                value -> GasProperties.emissionInterval = value);
        CONFIG.whole(
                "emissionSamples",
                "Random blocks checked in each 16x16x16 section every time. More makes sources release gas more often",
                0,
                4096,
                () -> GasProperties.emissionSamples,
                value -> GasProperties.emissionSamples = value);
        CONFIG.whole(
                "chunkGasCap",
                "Sources stop while there is more gas than this near them in the chunk",
                0,
                Integer.MAX_VALUE,
                () -> GasProperties.chunkGasCap,
                value -> GasProperties.chunkGasCap = value);
        CONFIG.whole(
                "autoIgnitionHeat",
                "Degrees Celsius above the surroundings at which flammable gas ignites by itself",
                1,
                3000,
                () -> GasProperties.autoIgnitionHeat,
                value -> GasProperties.autoIgnitionHeat = value);
        CONFIG.whole(
                "heatCoolingShift",
                "How slowly hot gas cools down. Each +1 doubles the time",
                1,
                14,
                () -> GasProperties.heatCoolingShift,
                value -> GasProperties.heatCoolingShift = value);
        CONFIG.whole(
                "maxFeltHeat",
                "Most degrees Celsius that hot gas adds to what a player feels, for temperature mods. Thermometers still show the real temperature",
                0,
                3000,
                () -> GasProperties.maxFeltHeat,
                value -> GasProperties.maxFeltHeat = value);
        CONFIG.decimal(
                "daySwing",
                "Degrees Celsius the air goes above the daily average in the afternoon and below it before dawn (twice that in dry biomes). A datapack can override it",
                0.0,
                50.0,
                () -> GasProperties.daySwing,
                value -> GasProperties.daySwing = value);
        CONFIG.decimal(
                "dayVariation",
                "Most degrees Celsius a whole day can be warmer or colder than usual. Colder days also have colder nights. 0 makes every day the same. A datapack can override it",
                0.0,
                50.0,
                () -> GasProperties.dayVariation,
                value -> GasProperties.dayVariation = value);
        CONFIG.decimal(
                "shadeCooling",
                "Degrees Celsius the air loses in the shade of trees and roofs. A datapack can override it",
                0.0,
                50.0,
                () -> GasProperties.shadeCooling,
                value -> GasProperties.shadeCooling = value);
        CONFIG.decimal(
                "windStrength",
                "How strongly the wind of a wind mod, such as Living Wind, carries gas outdoors. 0 turns it off",
                0.0,
                10.0,
                () -> GasProperties.windStrength,
                value -> GasProperties.windStrength = value);
        CONFIG.decimal(
                "fanStrength",
                "How much gas the fans of Create push. 0 turns it off",
                0.0,
                10.0,
                () -> GasProperties.fanStrength,
                value -> GasProperties.fanStrength = value);
        CONFIG.whole(
                "asphyxiaMinPercent",
                "Gas at eye level, in percent of maxAmount, from which unbreathable gas suffocates",
                0,
                100,
                () -> GasProperties.asphyxiaMinPercent,
                value -> GasProperties.asphyxiaMinPercent = value);
        CONFIG.whole(
                "nauseaMinPercent",
                "Gas at eye level, in percent of maxAmount, from which unbreathable gas makes players nauseous",
                0,
                100,
                () -> GasProperties.nauseaMinPercent,
                value -> GasProperties.nauseaMinPercent = value);
        CONFIG.whole(
                "volatility",
                "How far, in blocks, flammable gas is ignited by a flame",
                1,
                6,
                () -> GasProperties.volatility,
                value -> GasProperties.volatility = value);
        CONFIG.whole(
                "explosionThreshold",
                "Amount in a block from which explosive gas detonates instead of just burning",
                0,
                1000,
                () -> GasProperties.explosionThreshold,
                value -> GasProperties.explosionThreshold = value);
        CONFIG.close();
    }

    private EngineConfig() {}
}
