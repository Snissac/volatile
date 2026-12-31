package com.volatilelib.mod.api;

import com.volatilelib.mod.core.mc.DayClimate;
import com.volatilelib.mod.gas.IdList;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;

/**
 * Conditions of a {@link GasSource}. All of them must be met.
 *
 * <pre>{@code
 * GasSource.surface("minecraft:grass_block").when(GasWhen.always().cooledBy(4).dayChance(0.25f))
 * }</pre>
 *
 * <p>With a temperature condition, the source starts weak at the limit and reaches its volume {@code fullAfter} degrees
 * later. It keeps growing up to {@code maxStrength} times the volume.
 */
public final class GasWhen {
    /** Default search radius for the lowest ground, in blocks. */
    public static final int VALLEY_RADIUS = 32;

    /** Largest search radius for the lowest ground, in blocks. */
    public static final int MAX_VALLEY_RADIUS = 48;

    static final GasWhen ALWAYS = new GasWhen();
    private float colderThan = Float.POSITIVE_INFINITY;
    private float warmerThan = Float.NEGATIVE_INFINITY;
    private float cooledBy = Float.NEGATIVE_INFINITY;
    private float fullAfter = 2f;
    private float maxStrength = 2f;
    private DoubleSupplier dayChance = () -> 1.0;
    private float rainBoost = 1f;
    private float fromHour;
    private float toHour = 24f;
    private float windFrom = Float.POSITIVE_INFINITY;
    private float windTo = Float.POSITIVE_INFINITY;
    private boolean openSky;
    private int minY = Integer.MIN_VALUE;
    private int maxY = Integer.MAX_VALUE;
    private float valleyFrom = Float.POSITIVE_INFINITY;
    private float valleyTo = Float.POSITIVE_INFINITY;
    private int valleyRadius = VALLEY_RADIUS;
    private IdList biomes = IdList.ANY;

    private GasWhen() {}

    /** Returns an empty set of conditions. */
    public static GasWhen always() {
        return ALWAYS;
    }

    private GasWhen with(Consumer<GasWhen> change) {
        GasWhen copy = new GasWhen();
        copy.colderThan = colderThan;
        copy.warmerThan = warmerThan;
        copy.cooledBy = cooledBy;
        copy.fullAfter = fullAfter;
        copy.maxStrength = maxStrength;
        copy.dayChance = dayChance;
        copy.rainBoost = rainBoost;
        copy.fromHour = fromHour;
        copy.toHour = toHour;
        copy.windFrom = windFrom;
        copy.windTo = windTo;
        copy.openSky = openSky;
        copy.minY = minY;
        copy.maxY = maxY;
        copy.valleyFrom = valleyFrom;
        copy.valleyTo = valleyTo;
        copy.valleyRadius = valleyRadius;
        copy.biomes = biomes;
        change.accept(copy);
        return copy;
    }

    /** Requires air below this temperature, in degrees Celsius. */
    public GasWhen colderThan(float celsius) {
        return with(when -> when.colderThan = celsius);
    }

    /** Requires air above this temperature, in degrees Celsius. */
    public GasWhen warmerThan(float celsius) {
        return with(when -> when.warmerThan = celsius);
    }

    /** Requires air at least this many degrees below the mean of the day. See {@link GasAir#cooledBy}. */
    public GasWhen cooledBy(float degrees) {
        return with(when -> when.cooledBy = degrees);
    }

    /** Sets how many degrees past the limit the source reaches its volume. */
    public GasWhen fullAfter(float degrees) {
        if (!(degrees > 0f)) {
            throw new IllegalArgumentException("fullAfter must be above 0: " + degrees);
        }
        return with(when -> when.fullAfter = degrees);
    }

    /** Sets how many times its volume the source can release far from the limit. Use 1 for no increase. */
    public GasWhen maxStrength(float times) {
        if (!(times >= 1f)) {
            throw new IllegalArgumentException("maxStrength must be 1 or more: " + times);
        }
        return with(when -> when.maxStrength = times);
    }

    /**
     * Sets the chance of the source being active on each day.
     *
     * <p>Sources of the same gas with the same chance are active on the same days. A new day starts at 15:00, to avoid
     * changes during the night.
     */
    public GasWhen dayChance(float chance) {
        return dayChance(() -> chance);
    }

    /** Sets a chance that is read on every use. */
    public GasWhen dayChance(DoubleSupplier chance) {
        return with(when -> when.dayChance = chance);
    }

    /** Multiplies the day chance if it rained since the previous sunset. */
    public GasWhen rainBoost(float times) {
        return with(when -> when.rainBoost = times);
    }

    /** Restricts the source to some hours, where sunrise is at 6. The range may cross midnight, as in 20 to 5. */
    public GasWhen hours(float from, float to) {
        return with(when -> {
            when.fromHour = from;
            when.toHour = to;
        });
    }

    /**
     * Weakens the source in wind above {@code from} and stops it at {@code to}, in blocks per second. Only matters if a
     * wind mod is installed.
     */
    public GasWhen wind(float from, float to) {
        if (!(from >= 0f && to >= from)) {
            throw new IllegalArgumentException("wind must go from the weaker to the stronger: " + from + ", " + to);
        }
        return with(when -> {
            when.windFrom = from;
            when.windTo = to;
        });
    }

    /** Requires open sky above. */
    public GasWhen openSky() {
        return with(when -> when.openSky = true);
    }

    /** Sets the lowest height at which gas is released. */
    public GasWhen minY(int y) {
        return with(when -> when.minY = y);
    }

    /** Sets the highest height at which gas is released. */
    public GasWhen maxY(int y) {
        return with(when -> when.maxY = y);
    }

    /**
     * Restricts the source to valleys. It weakens {@code from} blocks above the lowest ground around and stops at
     * {@code to}.
     */
    public GasWhen valley(float from, float to) {
        return valley(from, to, VALLEY_RADIUS);
    }

    /** Restricts the source to valleys, searching for the lowest ground within {@code radius} blocks. */
    public GasWhen valley(float from, float to, int radius) {
        if (!(from >= 0f && to >= from)) {
            throw new IllegalArgumentException("valley must go from the lower to the higher: " + from + ", " + to);
        }
        if (radius < 1 || radius > MAX_VALLEY_RADIUS) {
            throw new IllegalArgumentException("valley radius must be from 1 to " + MAX_VALLEY_RADIUS + ": " + radius);
        }
        return with(when -> {
            when.valleyFrom = from;
            when.valleyTo = to;
            when.valleyRadius = radius;
        });
    }

    /** Sets the biomes, by id or tag. */
    public GasWhen biomes(String... biomes) {
        return biomes(IdList.of(biomes));
    }

    GasWhen biomes(IdList biomes) {
        return with(when -> when.biomes = biomes);
    }

    /** Returns whether the source needs open sky. */
    public boolean needsOpenSky() {
        return openSky;
    }

    /** Returns the biomes of the source. Empty means all. */
    public IdList biomes() {
        return biomes;
    }

    /** Checks the hour and the day chance. */
    public boolean isDay(long worldSeed, long dayTime, String gas) {
        return draw(worldSeed, dayTime, gas, false) >= 0.0;
    }

    /**
     * Returns a number from 0 to 1 used to pick one of {@link GasSource#days}, or a negative number if the source is
     * inactive.
     */
    double draw(long worldSeed, long dayTime, String gas, boolean afterRain) {
        float hour = Math.floorMod(dayTime + 6000L, DayClimate.DAY) / 1000f;
        if (fromHour <= toHour ? hour < fromHour || hour > toHour : hour < fromHour && hour > toHour) {
            return -1.0;
        }
        double chance = Math.min(1.0, dayChance.getAsDouble() * (afterRain ? rainBoost : 1f));
        double drawn = random(worldSeed, day(dayTime), gas);
        return drawn < chance ? drawn / chance : -1.0;
    }

    /** Returns the number of the day, which changes at 15:00. */
    public static long day(long dayTime) {
        return Math.floorDiv(dayTime - DayClimate.WARMEST, DayClimate.DAY);
    }

    /** Returns a random number from 0 to 1 that is fixed for each world, day and gas. */
    public static double random(long worldSeed, long day, String gas) {
        long mixed = worldSeed + day * 0x9E3779B97F4A7C15L + gas.hashCode() * 0xD6E8FEB86659FD93L;
        mixed = (mixed ^ mixed >>> 30) * 0xBF58476D1CE4E5B9L;
        mixed = (mixed ^ mixed >>> 27) * 0x94D049BB133111EBL;
        return ((mixed ^ mixed >>> 31) >>> 11) * 0x1.0p-53;
    }

    /** Returns the multiplier of the volume at this temperature, from 0 to {@code maxStrength}. */
    public float strength(float celsius, float cooled) {
        if (!readsAir()) {
            return 1f;
        }
        float past = Math.min(Math.min(colderThan - celsius, celsius - warmerThan), cooled - cooledBy);
        return Math.max(0f, Math.min(maxStrength, past / fullAfter));
    }

    /** Returns the multiplier for the wind, from 0 to 1. */
    public float calm(float wind) {
        return fade(wind, windFrom, windTo);
    }

    /** Returns the multiplier for the height above the lowest ground, from 0 to 1. */
    public float lowness(float rise) {
        return fade(rise, valleyFrom, valleyTo);
    }

    private static float fade(float value, float from, float to) {
        return value <= from ? 1f : value >= to ? 0f : (to - value) / (to - from);
    }

    /** Returns whether the height is within the limits. */
    public boolean isHeight(int y) {
        return y >= minY && y <= maxY;
    }

    /** Returns whether there is a valley condition. */
    public boolean readsGround() {
        return valleyTo != Float.POSITIVE_INFINITY;
    }

    /** Returns the search radius for the lowest ground, in blocks. */
    public int valleyRadius() {
        return valleyRadius;
    }

    /** Returns whether there is a wind condition. */
    public boolean readsWind() {
        return windTo != Float.POSITIVE_INFINITY;
    }

    /** Returns whether there is a temperature condition. */
    public boolean readsAir() {
        return colderThan != Float.POSITIVE_INFINITY
                || warmerThan != Float.NEGATIVE_INFINITY
                || cooledBy != Float.NEGATIVE_INFINITY;
    }
}
