package com.volatilelib.mod.api;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * Provides the air temperature. The default depends on hour, biome and height.
 *
 * <p>Season and weather mods can replace it with {@link VolatileApi#useClimate}, and extend the current one with
 * {@link VolatileApi#climate}. Use {@link LocalHeat} for heat sources such as a campfire.
 */
@FunctionalInterface
public interface GasClimate {
    /** Returns the air at this position. The result is cached for a few seconds per section. */
    GasAir at(Level level, BlockPos pos, float sky);
}
