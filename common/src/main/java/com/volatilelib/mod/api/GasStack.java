package com.volatilelib.mod.api;

import com.volatilelib.mod.core.sim.GasRegistry;

/**
 * An amount of gas outside the world, such as the content of a tank.
 *
 * @param gas the registered gas, from {@link GasType} or {@link RegisteredGas#behavior}
 * @param amount the volume, where 1000 fills a block and 1 is 1 mB of fluid
 * @param celsius the temperature in degrees Celsius. The world doesn't store less than 20
 */
public record GasStack(GasBehavior gas, int amount, int celsius) {
    /** An empty stack. */
    public static final GasStack EMPTY = new GasStack(null, 0, GasReading.AMBIENT_CELSIUS);

    /** Validates the amount. */
    public GasStack {
        if (amount < 0) {
            throw new IllegalArgumentException("Gas amount cannot be negative: " + amount);
        }
    }

    /** Creates a stack at ambient temperature. */
    public static GasStack of(GasBehavior gas, int amount) {
        return new GasStack(gas, amount, GasReading.AMBIENT_CELSIUS);
    }

    /** Creates a stack from the id of a gas, such as {@code mymod:smoke}. Throws if it doesn't exist. */
    public static GasStack of(String gas, int amount) {
        GasBehavior behavior = GasRegistry.find(gas);
        if (behavior == null) {
            throw new IllegalArgumentException("There is no gas \"" + gas + "\"");
        }
        return of(behavior, amount);
    }

    /** Returns the id of the gas. */
    public String id() {
        return GasRegistry.name(GasRegistry.id(gas));
    }

    /** Returns a copy with another volume. */
    public GasStack withAmount(int amount) {
        return new GasStack(gas, amount, celsius);
    }

    /** Returns whether the stack is empty. */
    public boolean isEmpty() {
        return gas == null || amount == 0;
    }
}
