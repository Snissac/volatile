package com.volatilelib.mod.core.mc;

import com.volatilelib.mod.api.GasAir;
import com.volatilelib.mod.api.GasClimate;
import com.volatilelib.mod.api.GasWhen;
import com.volatilelib.mod.core.GasProperties;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

/**
 * The default climate. The mean temperature depends on the biome and height. Under open sky the hour is added to it,
 * and shade is a bit cooler. Caves stay at the mean.
 */
public final class DayClimate implements GasClimate {
    public static final long DAY = 24000L;

    /** The warmest hour is 15:00 and the coldest is 5:00. */
    public static final long WARMEST = 9000L;

    private static final long COLDEST = 23000L;

    /** Biomes below this temperature have snow, which is 0 degrees here. Plains (0.8) are at 16 degrees. */
    private static final float SNOW = 0.15f;

    private static final float CELSIUS_PER_UNIT = 25f;
    private static final float HOTTEST_MEAN = 30f;

    /** Vanilla also starts to cool above this height. */
    private static final int COOLING_HEIGHT = 80;

    private static final float COOLING_PER_BLOCK = 0.03f;

    /** Ticks to change from one day to the next, between 15:00 and 21:00. */
    private static final float NEW_DAY = 6000f;

    /** The coldest night cools this many times more than usual, and the warmest this many times less. */
    private static final double COLDEST_NIGHT = 1.4;

    private static final float USUAL_VARIATION = 5f;

    /** Values changed by datapacks. Null keeps the config value. */
    public record Edit(Float daySwing, Float shadeCooling, Float dayVariation) {}

    private static volatile Edit edit = new Edit(null, null, null);

    /** Later entries override earlier ones. */
    public static void use(List<Edit> edits) {
        Float swing = null;
        Float shade = null;
        Float variation = null;
        for (Edit next : edits) {
            swing = next.daySwing() == null ? swing : next.daySwing();
            shade = next.shadeCooling() == null ? shade : next.shadeCooling();
            variation = next.dayVariation() == null ? variation : next.dayVariation();
        }
        edit = new Edit(swing, shade, variation);
    }

    static float daySwing() {
        Float edited = edit.daySwing();
        return edited == null ? GasProperties.daySwing : edited;
    }

    static float dayVariation() {
        Float edited = edit.dayVariation();
        return edited == null ? GasProperties.dayVariation : edited;
    }

    /** Returns how cold the day is, from -1 to 1. Most days are close to 0. */
    static float cold(long worldSeed, long dayTime) {
        long day = GasWhen.day(dayTime);
        float t = Math.min(1f, Math.floorMod(dayTime - WARMEST, DAY) / NEW_DAY);
        return Mth.lerp(t * t * (3f - 2f * t), drawCold(worldSeed, day - 1L), drawCold(worldSeed, day));
    }

    private static float drawCold(long worldSeed, long day) {
        return (float) (GasWhen.random(worldSeed, day, "cold") + GasWhen.random(worldSeed, day, "colder") - 1.0);
    }

    /** Returns the largest change caused by the hour. Colder days also have colder nights. */
    static float swing(float cold) {
        return daySwing() * (float) Math.pow(COLDEST_NIGHT, cold * Math.min(1f, dayVariation() / USUAL_VARIATION));
    }

    private static float shadeCooling() {
        Float edited = edit.shadeCooling();
        return edited == null ? GasProperties.shadeCooling : edited;
    }

    @Override
    public GasAir at(Level level, BlockPos pos, float sky) {
        Biome biome = level.getBiome(pos).value();
        boolean changes =
                level.dimensionType().hasSkyLight() && !level.dimensionType().hasFixedTime();
        // The client doesn't know the world seed, so it uses an average day
        float cold = changes && level instanceof ServerLevel server ? cold(server.getSeed(), level.getDayTime()) : 0f;
        float mean = dayMean(biome.getBaseTemperature(), pos.getY()) - Math.min(1f, 2f * sky) * dayVariation() * cold;
        // Dry biomes change twice as much
        float swing = !changes ? 0f : biome.hasPrecipitation() ? swing(cold) : 2f * swing(cold);
        return new GasAir(mean + (changes ? change(swing * wave(level.getDayTime()), sky) : 0f), mean);
    }

    /**
     * Returns the difference from the mean temperature. Shade is always cooler than the open field, and places with
     * less than half of the sky light start to count as caves.
     */
    static float change(float open, float sky) {
        return Math.min(1f, 2f * sky) * (open - (sky < 1f ? shadeCooling() : 0f));
    }

    static float dayMean(float biomeTemperature, int y) {
        return Math.min(HOTTEST_MEAN, (biomeTemperature - SNOW) * CELSIUS_PER_UNIT)
                - Math.max(0, y - COOLING_HEIGHT) * COOLING_PER_BLOCK;
    }

    /**
     * Returns the effect of the hour, from -1 to 1. It drops slowly and rises fast after sunrise, so mist stops
     * appearing at about 6:00 and starts to fade at about 7:00.
     */
    static float wave(long dayTime) {
        long sinceWarmest = Math.floorMod(dayTime - WARMEST, DAY);
        long cooling = COLDEST - WARMEST;
        if (sinceWarmest < cooling) {
            return (float) Math.cos(Math.PI * sinceWarmest / cooling);
        }
        float toWarmest = (DAY - sinceWarmest) / (float) (DAY - cooling);
        return 1f - 2f * toWarmest * toWarmest;
    }
}
