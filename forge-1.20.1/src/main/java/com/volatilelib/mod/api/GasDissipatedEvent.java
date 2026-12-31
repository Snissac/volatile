package com.volatilelib.mod.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.eventbus.api.Event;

/**
 * Fired on the Forge event bus when gas leaves the world. Losses are summed per chunk and reported once per second.
 */
public final class GasDissipatedEvent extends Event {
    /** Why the gas left the world. */
    public enum Cause {
        /** The gas rose to the sky or was blown away by the wind. */
        SKY,

        /** The gas faded into clean air. */
        AIR,

        /** The gas burned or exploded. */
        BURNED,

        /** The gas evaporated because the air got warm or windy. */
        EVAPORATED
    }

    private final ServerLevel level;
    private final BlockPos pos;
    private final GasStack gas;
    private final String id;
    private final Cause cause;

    /** Created by the library. */
    public GasDissipatedEvent(ServerLevel level, BlockPos pos, GasStack gas, Cause cause) {
        this.level = level;
        this.pos = pos;
        this.gas = gas;
        this.id = gas.id();
        this.cause = cause;
    }

    /** Returns the level the gas was in. */
    public ServerLevel getLevel() {
        return level;
    }

    /** Returns the center of the lost gas in the chunk, weighted by volume. */
    public BlockPos getPos() {
        return pos;
    }

    /** Returns the chunk the gas was in. */
    public ChunkPos getChunk() {
        return new ChunkPos(pos);
    }

    /** Returns the gas that was lost. */
    public GasBehavior getGas() {
        return gas.gas();
    }

    /** Returns the id of the gas, such as {@code mymod:smoke}. */
    public String getGasId() {
        return id;
    }

    /** Returns the volume lost. 1000 is one full block. */
    public int getAmount() {
        return gas.amount();
    }

    /** Returns why the gas was lost. */
    public Cause getCause() {
        return cause;
    }
}
