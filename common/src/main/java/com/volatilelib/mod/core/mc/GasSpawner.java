package com.volatilelib.mod.core.mc;

import com.volatilelib.mod.core.GasProperties;
import com.volatilelib.mod.core.block.GasBlock;
import com.volatilelib.mod.core.block.entity.GasBlockEntity;
import com.volatilelib.mod.core.platform.Bodies;
import com.volatilelib.mod.core.sim.GasRegistry;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Fills the space around a position with gas. Used by {@code /volatile spawn}, canisters and world generation. */
public class GasSpawner {
    private static final int MAX_CELLS = 8192;

    public record Result(int cellsFilled, int remaining) {}

    public static Result spawnPocket(LevelAccessor level, BlockPos origin, Block gasBlock, int amount) {
        // Features can only change the chunks next to their own. The game logs "Detected setBlock in a far chunk"
        // otherwise
        int minX = Integer.MIN_VALUE;
        int maxX = Integer.MAX_VALUE;
        int minZ = Integer.MIN_VALUE;
        int maxZ = Integer.MAX_VALUE;
        if (level instanceof WorldGenRegion region) {
            ChunkPos center = region.getCenter();
            minX = (center.x - 1) << 4;
            maxX = ((center.x + 1) << 4) + 15;
            minZ = (center.z - 1) << 4;
            maxZ = ((center.z + 1) << 4) + 15;
        }
        // The grid is not available during world generation, so gas blocks are placed instead
        GasStore store = null;
        if (level instanceof ServerLevel serverLevel) {
            store = GasStore.of(serverLevel);
            // Blocks of a Sable body, or near one
            store.prepare(Bodies.inWorld(serverLevel, origin));
            origin = store.shown(origin);
        }
        int gasId = GasRegistry.id(((GasBlock) gasBlock).getBehavior());

        int remaining = amount;
        int cellsFilled = 0;
        Set<BlockPos> visited = new HashSet<>();
        ArrayDeque<BlockPos> frontier = new ArrayDeque<>();
        visited.add(origin);
        frontier.add(origin);

        while (remaining > 0 && !frontier.isEmpty() && visited.size() < MAX_CELLS) {
            BlockPos pos = frontier.poll();
            BlockState state = level.getBlockState(pos);
            boolean isGasHere = store == null
                    ? state.is(gasBlock)
                    : store.grid.amountOf(pos.getX(), pos.getY(), pos.getZ(), gasId) > 0;
            if (store != null && store.isHull(pos) || !isGasHere && !GasFillable.isFillable(level, pos, state)) {
                continue;
            }
            // Thin blocks are not replaced
            boolean isDecoration = !isGasHere && !state.isAir();

            // The cell may already have gas
            int existing = 0;
            if (store != null) {
                existing = store.grid.cellTotal(pos.getX(), pos.getY(), pos.getZ());
            } else if (isGasHere) {
                GasBlockEntity existingGas = GasBlockEntity.find(level, pos);
                existing = existingGas == null ? 0 : existingGas.getAmount();
            }
            int room = GasProperties.maxAmount - existing;
            int give = Math.min(remaining, room);
            // The grid can also store gas in thin blocks
            if (give > 0 && (!isDecoration || store != null)) {
                if (store != null) {
                    store.grid.give(pos.getX(), pos.getY(), pos.getZ(), gasId, give, 0);
                } else {
                    // Only count the volume if the block was placed
                    if (!isGasHere && !level.setBlock(pos, gasBlock.defaultBlockState(), 3)) {
                        continue;
                    }
                    GasBlockEntity gas = GasBlockEntity.find(level, pos);
                    if (gas != null) {
                        gas.setAmount(existing + give);
                    }
                }
                remaining -= give;
                cellsFilled++;
            }

            for (Direction dir : Direction.values()) {
                BlockPos next = pos.relative(dir);
                if (next.getX() < minX
                        || next.getX() > maxX
                        || next.getZ() < minZ
                        || next.getZ() > maxZ
                        || level.isOutsideBuildHeight(next)) {
                    continue;
                }
                if (visited.add(next)) {
                    frontier.add(next);
                }
            }
        }

        return new Result(cellsFilled, remaining);
    }

    private GasSpawner() {}
}
