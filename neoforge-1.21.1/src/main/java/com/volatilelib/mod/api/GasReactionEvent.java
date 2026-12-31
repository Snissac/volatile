package com.volatilelib.mod.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/** Fired before a {@link GasReaction} changes a block. Cancel it to keep the block. */
public final class GasReactionEvent extends Event implements ICancellableEvent {
    private final ServerLevel level;
    private final BlockPos pos;
    private final BlockState state;
    private final String gasId;
    private final GasReaction reaction;

    /** Created by the library. */
    public GasReactionEvent(ServerLevel level, BlockPos pos, BlockState state, String gasId, GasReaction reaction) {
        this.level = level;
        this.pos = pos;
        this.state = state;
        this.gasId = gasId;
        this.reaction = reaction;
    }

    /** Returns the level of the block. */
    public ServerLevel getLevel() {
        return level;
    }

    /** Returns the position of the block. */
    public BlockPos getPos() {
        return pos;
    }

    /** Returns the block before the change. */
    public BlockState getState() {
        return state;
    }

    /** Returns the id of the gas, such as {@code mymod:smoke}. */
    public String getGasId() {
        return gasId;
    }

    /** Returns the reaction that matched. */
    public GasReaction getReaction() {
        return reaction;
    }
}
