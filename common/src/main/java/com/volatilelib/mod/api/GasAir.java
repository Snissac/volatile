package com.volatilelib.mod.api;

/**
 * Air temperature at a position, returned by {@link VolatileApi#airAt}.
 *
 * @param celsius the current temperature, in degrees Celsius
 * @param dayMean the mean temperature of the day, in degrees Celsius
 */
public record GasAir(float celsius, float dayMean) {
    /**
     * Returns how many degrees the air is below the mean of the day. Positive at night and negative in the afternoon.
     */
    public float cooledBy() {
        return dayMean - celsius;
    }
}
