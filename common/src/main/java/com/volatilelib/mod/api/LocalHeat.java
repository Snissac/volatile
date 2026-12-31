package com.volatilelib.mod.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Adds heat to the air of a place, such as next to a campfire. The library doesn't provide any. Temperature mods can
 * register one with {@link VolatileApi#addLocalHeat}.
 */
@FunctionalInterface
public interface LocalHeat {
    /** Returns the degrees Celsius to add to the air. The heat of gas must not be included. */
    float at(ServerLevel level, BlockPos pos);
}
