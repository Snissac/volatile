package com.volatilelib.mod.api;

import java.util.List;

/**
 * A snapshot of the gas in a cell, returned by {@link VolatileApi#gasesAt}.
 *
 * <p>Gas temperatures assume an ambient of 20 degrees. For the temperature of the place use
 * {@link VolatileApi#celsiusAt}.
 *
 * @param gases the gases of the cell, in no particular order
 * @param pressure the pressure, above 1 if compressed
 * @param celsius the mean temperature weighted by volume, or 20 in clean air
 */
public record GasReading(List<Gas> gases, float pressure, int celsius) {
    /** Temperature of gas that was not heated, in degrees Celsius. */
    public static final int AMBIENT_CELSIUS = 20;

    /** A cell without gas. */
    public static final GasReading CLEAN = new GasReading(List.of(), 1f, AMBIENT_CELSIUS);

    /**
     * A gas in the cell.
     *
     * @param id the numeric id, which may change between sessions
     * @param name the id of the gas, such as {@code mymod:smoke}
     * @param behavior the properties of the gas
     * @param fraction the share of the cell filled by the gas, above 1 if compressed
     * @param celsius the temperature of the gas, in degrees Celsius
     */
    public record Gas(int id, String name, GasBehavior behavior, float fraction, int celsius) {}

    /** Returns whether there is no gas. */
    public boolean isClean() {
        return gases.isEmpty();
    }

    /** Returns the share of the cell filled by this gas, or 0. */
    public float fractionOf(GasBehavior behavior) {
        for (Gas gas : gases) {
            if (gas.behavior() == behavior) {
                return gas.fraction();
            }
        }
        return 0f;
    }
}
