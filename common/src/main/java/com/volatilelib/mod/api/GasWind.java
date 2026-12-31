package com.volatilelib.mod.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Provides the wind that moves gas under open sky. Without a wind mod there is no wind. Register it with
 * {@link VolatileApi#useWind}.
 */
@FunctionalInterface
public interface GasWind {
    /**
     * Returns the wind in blocks per second. The y component is ignored, and speeds above 4 have no extra effect.
     *
     * <p>Only called for positions under open sky. The result is cached for one second per section.
     */
    Vec3 at(ServerLevel level, BlockPos pos);
}
