package com.volatilelib.mod.api;

/**
 * How a gas evaporates when the air gets warm or windy.
 *
 * <p>At 1 degree or 1 block per second over the limit, half of the gas is lost in {@code seconds}. The rate grows with
 * the distance to the limit.
 *
 * @param byCooling whether {@code limit} is relative to the mean of the day
 * @param limit the temperature limit, in degrees Celsius
 * @param windLimit the wind limit, in blocks per second
 * @param seconds the time to lose half of the gas at 1 over a limit
 */
public record GasEvaporation(boolean byCooling, float limit, float windLimit, float seconds) {
    /** Evaporates when the air is above this temperature, in degrees Celsius. */
    public static GasEvaporation above(float celsius, float seconds) {
        return new GasEvaporation(false, celsius, Float.POSITIVE_INFINITY, seconds);
    }

    /** Evaporates when the air is less than this many degrees below the mean of the day. */
    public static GasEvaporation whenCooledLessThan(float degrees, float seconds) {
        return new GasEvaporation(true, degrees, Float.POSITIVE_INFINITY, seconds);
    }

    /** Evaporates when the wind is above this speed, in blocks per second. */
    public static GasEvaporation inWindAbove(float speed, float seconds) {
        return new GasEvaporation(false, Float.POSITIVE_INFINITY, speed, seconds);
    }

    /** Adds a wind limit, in blocks per second. */
    public GasEvaporation orInWindAbove(float speed) {
        return new GasEvaporation(byCooling, limit, speed, seconds);
    }

    /** Returns the share of the gas lost in {@code elapsed} seconds. */
    public float lost(float celsius, float cooledBy, float wind, float elapsed) {
        float over = Math.max(0f, byCooling ? limit - cooledBy : celsius - limit) + Math.max(0f, wind - windLimit);
        return over <= 0f ? 0f : 1f - (float) Math.pow(0.5, over * elapsed / seconds);
    }
}
