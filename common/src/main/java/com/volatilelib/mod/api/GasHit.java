package com.volatilelib.mod.api;

import net.minecraft.core.BlockPos;

/**
 * A gas found by {@link VolatileApi#nearestGas}.
 *
 * @param pos the cell of the gas
 * @param distance the distance in blocks, along the axis where it is largest
 * @param gas the gas that was found
 */
public record GasHit(BlockPos pos, int distance, GasReading.Gas gas) {}
