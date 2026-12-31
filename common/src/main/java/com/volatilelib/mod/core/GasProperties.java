package com.volatilelib.mod.core;

/** The current values of the options. They can be changed with {@code /volatile set}. */
public class GasProperties {
    public static int maxAmount = 1000;
    public static int minAmount = 20;
    public static float diffusionRate = 2f;

    /** Volume lost per cycle by cells below 1/15 of the maximum. Dense gas loses nothing. */
    public static int dissipationRate = 2;

    public static int tickInterval = 5;

    /** Amount of particles, from 0 to 1. At 1, a full block shows about 10 per tick. */
    public static float particleIntensity = 0f;

    /** How far gas searches for a drain on the same level, in blocks. Water uses 4. */
    public static int drainSearchRange = 4;

    /** Lets denser gas sink through lighter gas. If disabled, different gases block each other. */
    public static boolean stratificationEnabled = true;

    /** Spreads gas evenly to all sides. If disabled, the sides are processed in a fixed order. */
    public static boolean evenSpreadEnabled = true;

    /** Makes thin gas spread less often, so that it slows down gradually. Requires {@link #evenSpreadEnabled}. */
    public static boolean proportionalSpreadEnabled = true;

    /** Whether gas affects mobs. */
    public static boolean mobEffectsEnabled = true;

    /** View distance when entering gas, in blocks. Drops to {@link #fogDistanceMin} with depth. */
    public static float fogDistance = 32f;

    /** View distance at {@code fogDepthRange} blocks of depth. */
    public static float fogDistanceMin = 6f;

    /** Depth at which the fog reaches {@link #fogDistanceMin}, in blocks. */
    public static float fogDepthRange = 6f;

    /** Whether fog limits the view distance inside gas. */
    public static boolean fogDistanceEnabled = true;

    /**
     * Fog and screen overlay inside gas. Disabled by default, since the volume is already rendered around the camera.
     */
    public static boolean cameraEffectsEnabled = false;

    /** Whether gas pockets are generated. */
    public static boolean worldGenEnabled = true;

    /** Volume range of open pockets. Limited to about 8 million by {@code GasSpawner.MAX_CELLS}. */
    public static int worldGenMinAmount = 50000;

    public static int worldGenMaxAmount = 150000;

    /** One in this many chunks tries to generate an open pocket. */
    public static int openPocketRarity = 32;

    /** One in this many chunks tries to generate a sealed pocket. */
    public static int sealedPocketRarity = 16;

    public static int sealedRadiusMin = 3;
    public static int sealedRadiusMax = 7;

    /** Volume range of each cell of sealed pockets. Values above the maximum are compressed. */
    public static int sealedPressureMin = 1000;

    public static int sealedPressureMax = 5000;

    /** Volume range of geodes. */
    public static int geodeMinAmount = 300000;

    public static int geodeMaxAmount = 700000;

    /**
     * Every {@code emissionInterval} ticks, sources are sampled at {@code emissionSamples} positions per section.
     * Nothing is emitted above {@code chunkGasCap}.
     */
    public static boolean emissionEnabled = true;

    public static int emissionInterval = 100;
    public static int emissionSamples = 8;
    public static int chunkGasCap = 96000;

    /** Temperature at which flammable gas ignites without a flame, in degrees above ambient. */
    public static int autoIgnitionHeat = 500;

    /** Largest temperature change caused by the hour, in degrees. Doubled in dry biomes. */
    public static float daySwing = 7f;

    /** Largest temperature difference between days, in degrees. 0 disables it. */
    public static float dayVariation = 5f;

    /** How much cooler the shade is, in degrees. */
    public static float shadeCooling = 2f;

    /** Multiplier of the wind. 0 disables it. */
    public static float windStrength = 1f;

    /** Multiplier of the volume moved by the fans of Create. 0 disables it. */
    public static float fanStrength = 1f;

    /** Largest strength of the nausea effect, from 0 to 1. */
    public static float nauseaStrength = 0.35f;

    /** Multiplier of the opacity. Visual only. */
    public static float opacityScale = 1.0f;

    /** Gas loses 1/2^N of its heat per cycle, so each increment doubles the time to cool. */
    public static int heatCoolingShift = 9;

    /**
     * Limit of the heat returned by {@link com.volatilelib.mod.api.VolatileApi#gasHeatAt VolatileApi.gasHeatAt}, in
     * degrees.
     */
    public static int maxFeltHeat = 30;

    /**
     * Volume of unbreathable gas, in % of the maximum. Causes nausea above the first value and suffocation above the
     * second.
     */
    public static int asphyxiaMinPercent = 70;

    public static int nauseaMinPercent = 50;

    /** Distance at which a flame ignites gas, in blocks. */
    public static int volatility = 1;

    /** Smallest volume that explodes. Smaller amounts burn. */
    public static int explosionThreshold = 850;

    private GasProperties() {}
}
