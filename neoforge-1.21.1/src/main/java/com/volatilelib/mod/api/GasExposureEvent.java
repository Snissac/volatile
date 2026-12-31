package com.volatilelib.mod.api;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Fired once per second for each gas that a living entity breathes, after protections are applied.
 *
 * <p>Cancelling this event skips poison, damage and effects for that second. It does not stop suffocation, which is
 * applied every tick. Use a {@link GasProtection} for that.
 */
public final class GasExposureEvent extends Event implements ICancellableEvent {
    private final LivingEntity entity;
    private final GasReading.Gas gas;

    /** Created by the library. */
    public GasExposureEvent(LivingEntity entity, GasReading.Gas gas) {
        this.entity = entity;
        this.gas = gas;
    }

    /** Returns the entity breathing the gas. */
    public LivingEntity getEntity() {
        return entity;
    }

    /** Returns the gas being breathed. */
    public GasBehavior getGas() {
        return gas.behavior();
    }

    /** Returns the id of the gas, such as {@code mymod:smoke}. */
    public String getGasId() {
        return gas.name();
    }

    /** Returns the share of the block filled by this gas. Compressed gas goes above 1. */
    public float getFraction() {
        return gas.fraction();
    }

    /** Returns the temperature of the gas, in degrees Celsius. */
    public int getCelsius() {
        return gas.celsius();
    }
}
