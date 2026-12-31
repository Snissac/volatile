package com.volatilelib.mod.api;

import java.util.List;
import net.minecraft.world.entity.LivingEntity;

/**
 * Protects entities from gas, such as a mask, armor or a potion effect. Register it with
 * {@link VolatileApi#registerProtection}.
 *
 * <p>Called on the server for every living entity inside gas. The first registered protection that blocks a gas handles
 * it.
 */
public interface GasProtection {
    /**
     * Returns whether the entity is protected from this gas. A blocked gas has no effect on it, good or bad. Called
     * every tick for each gas, so it should be cheap and have no side effects.
     */
    boolean blocks(LivingEntity entity, GasReading.Gas gas);

    /** Returns whether the eyes are covered, which prevents nausea. Also called when no gas is blocked. */
    default boolean coversFace(LivingEntity entity) {
        return false;
    }

    /** Called once per second with the gases that were blocked. Use it to consume filters or durability. */
    default void onBlocked(LivingEntity entity, List<GasReading.Gas> blocked) {}
}
