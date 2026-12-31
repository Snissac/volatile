package com.volatilelib.mod.api;

import net.minecraft.core.BlockPos;

/**
 * A gas in a cell as seen by the client, returned by {@link GasClientApi}.
 *
 * <p>Volume, temperature and pressure are only known by the server. Invisible gases are included.
 *
 * @param id the numeric id, which may change between sessions
 * @param name the id of the gas, such as {@code mymod:smoke}
 * @param behavior the properties of the gas
 * @param level the visible level, from 1 to 15 for a full cell
 */
public record VisibleGas(int id, String name, GasBehavior behavior, int level) {
    /**
     * A result of {@link GasClientApi#nearestGas}.
     *
     * @param pos the cell of the gas
     * @param distance the distance in blocks, along the axis where it is largest
     * @param gas the gas that was found
     */
    public record Hit(BlockPos pos, int distance, VisibleGas gas) {}
}
