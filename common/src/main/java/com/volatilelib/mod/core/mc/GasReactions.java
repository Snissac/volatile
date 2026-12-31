package com.volatilelib.mod.core.mc;

import com.volatilelib.mod.api.GasReaction;
import com.volatilelib.mod.api.VolatileApi;
import com.volatilelib.mod.core.GasProperties;
import com.volatilelib.mod.core.platform.Platform;
import com.volatilelib.mod.core.sim.GasGrid;
import com.volatilelib.mod.core.sim.GasRegistry;
import com.volatilelib.mod.core.sim.GasSection;
import com.volatilelib.mod.gas.BlockText;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Applies the registered {@link GasReaction}s. Each column is checked every {@code PERIOD} ticks, including the block
 * in the cell of the gas and its six neighbors.
 */
public final class GasReactions {
    private static final int PERIOD = 100;
    private static final int[][] TOUCHED = {
        {0, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}
    };
    private static final GasReaction[] NONE = {};

    /** Cached by gas and block state. Cleared when datapacks or tags change. */
    private static final Map<Integer, Map<BlockState, GasReaction[]>> KNOWN = new HashMap<>();

    private record Hit(BlockPos gas, BlockPos block, BlockState state, int gasId, GasReaction reaction) {}

    private final GasStore store;
    private final ServerLevel level;
    private final List<Hit> hits = new ArrayList<>();

    GasReactions(GasStore store, ServerLevel level) {
        this.store = store;
        this.level = level;
    }

    static void forgetKnown() {
        KNOWN.clear();
    }

    void tick(List<GasGrid.Column> columns) {
        if (VolatileApi.reactions().isEmpty()) {
            return;
        }
        long time = level.getGameTime();
        for (GasGrid.Column column : columns) {
            if (Math.floorMod(time + column.cx * 31L + column.cz, (long) PERIOD) == 0
                    && !column.unloading
                    && level.shouldTickBlocksAt(ChunkPos.asLong(column.cx, column.cz))) {
                for (GasSection section : column.sections.values()) {
                    look(section);
                }
            }
        }
        // Applied after the scan, because changing a block may modify the sections
        for (Hit hit : hits) {
            react(hit);
        }
        hits.clear();
    }

    private void look(GasSection section) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < section.count; i++) {
            Map<BlockState, GasReaction[]> known = of(section.gas[i]);
            if (known == null) {
                continue;
            }
            int cell = section.index[i] & 0xFFFF;
            int x = section.sx << 4 | cell & 15;
            int y = section.sy << 4 | cell >> 8 & 15;
            int z = section.sz << 4 | cell >> 4 & 15;
            for (int[] side : TOUCHED) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x + side[0] >> 4, z + side[2] >> 4);
                if (chunk == null) {
                    continue;
                }
                BlockState state = chunk.getBlockState(pos.set(x + side[0], y + side[1], z + side[2]));
                BlockPos at = pos;
                if (state.isAir()) {
                    // Use the displayed position of blocks on bodies
                    at = store.hullBlockAt(pos.getX(), pos.getY(), pos.getZ());
                    if (at == null) {
                        continue;
                    }
                    state = level.getBlockState(at);
                }
                String name = GasRegistry.name(section.gas[i]);
                for (GasReaction reaction : known.computeIfAbsent(state, block -> matching(name, block))) {
                    // Chance for an average of one reaction every reaction.seconds()
                    if (section.amount[i] >= reaction.minFraction() * GasProperties.maxAmount
                            && section.amount[i] >= reaction.consumes()
                            && level.random.nextFloat() < 1.0 - Math.exp(-PERIOD / 20.0 / reaction.seconds())) {
                        hits.add(new Hit(new BlockPos(x, y, z), at.immutable(), state, section.gas[i], reaction));
                    }
                }
            }
        }
    }

    private static Map<BlockState, GasReaction[]> of(int gasId) {
        Integer key = gasId;
        if (!KNOWN.containsKey(key)) {
            String name = GasRegistry.name(gasId);
            KNOWN.put(
                    key,
                    VolatileApi.reactions().stream().anyMatch(reaction -> applies(reaction, name))
                            ? new IdentityHashMap<>()
                            : null);
        }
        return KNOWN.get(key);
    }

    private static GasReaction[] matching(String gas, BlockState block) {
        GasReaction[] found = VolatileApi.reactions().stream()
                .filter(reaction -> applies(reaction, gas) && reaction.blocks().has(block))
                .toArray(GasReaction[]::new);
        return found.length == 0 ? NONE : found;
    }

    /**
     * Returns whether the blocks and gases of a reaction exist. The registry returns air for unknown blocks, so an
     * invalid reaction would delete the blocks around the gas.
     */
    private static boolean applies(GasReaction reaction, String gas) {
        return reaction.gases().hasName(gas)
                && (reaction.becomes() == null || exists(BlockText.of(reaction.becomes())))
                && (reaction.releases() == null || GasRegistry.find(reaction.releases()) != null);
    }

    /** A state without an id refers to the original block. */
    private static boolean exists(BlockText becomes) {
        return becomes.id().isEmpty() || BuiltInRegistries.BLOCK.containsKey(Platform.id(becomes.id()));
    }

    private static BlockState after(GasReaction reaction, BlockState before) {
        BlockText becomes = BlockText.of(reaction.becomes());
        return becomes.applyTo(
                becomes.id().isEmpty()
                        ? before
                        : BuiltInRegistries.BLOCK.get(Platform.id(becomes.id())).withPropertiesOf(before));
    }

    private void react(Hit hit) {
        GasReaction reaction = hit.reaction();
        BlockPos gas = hit.gas();
        // A previous reaction may have changed the block or consumed the gas
        if (level.getBlockState(hit.block()) != hit.state()
                || store.grid.amountOf(gas.getX(), gas.getY(), gas.getZ(), hit.gasId())
                        < Math.max(1, reaction.consumes())) {
            return;
        }
        BlockState after = reaction.becomes() == null ? null : after(reaction, hit.state());
        // No change
        if (after == hit.state()) {
            return;
        }
        if (Platform.isReactionCanceled(level, hit.block(), hit.state(), GasRegistry.name(hit.gasId()), reaction)) {
            return;
        }
        if (reaction.consumes() > 0) {
            int heat = store.grid.heatOf(gas.getX(), gas.getY(), gas.getZ(), hit.gasId());
            store.grid.take(gas.getX(), gas.getY(), gas.getZ(), hit.gasId(), reaction.consumes());
            if (reaction.releases() != null) {
                store.grid.give(
                        gas.getX(),
                        gas.getY(),
                        gas.getZ(),
                        GasRegistry.id(reaction.releases()),
                        reaction.consumes(),
                        heat);
            }
        }
        if (reaction.grow() && hit.state().isRandomlyTicking()) {
            hit.state().randomTick(level, hit.block(), level.random);
        }
        if (after != null) {
            if (after.isAir() && reaction.drops()) {
                level.destroyBlock(hit.block(), true);
            } else {
                level.setBlock(hit.block(), after, Block.UPDATE_ALL);
            }
        }
    }
}
