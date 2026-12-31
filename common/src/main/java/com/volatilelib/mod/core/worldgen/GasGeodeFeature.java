package com.volatilelib.mod.core.worldgen;

import com.mojang.serialization.Codec;
import com.volatilelib.mod.api.RegisteredGas;
import com.volatilelib.mod.core.GasProperties;
import com.volatilelib.mod.core.mc.GasSpawner;
import java.util.ArrayDeque;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * Fills some amethyst geodes with gas. Vanilla places them in an earlier generation step.
 *
 * <p>Several positions are tried in each chunk. The 50% chance is decided once per geode, using the world seed and the
 * position returned by {@link #geodeAnchor}.
 */
public class GasGeodeFeature extends Feature<NoneFeatureConfiguration> {
    private static final int RAY_LENGTH = 4;
    private static final int REQUIRED_DIRECTIONS = 4;
    private static final float FILL_CHANCE = 0.5f;

    public GasGeodeFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        if (!GasProperties.worldGenEnabled) {
            return false;
        }

        WorldGenLevel level = context.level();
        BlockPos origin = context.origin();
        if (!level.getBlockState(origin).isAir() || !isInsideGeode(level, origin)) {
            return false;
        }

        if (!rollFillDecision(level, origin)) {
            return false;
        }

        RandomSource random = context.random();
        int min = GasProperties.geodeMinAmount;
        int max = Math.max(min, GasProperties.geodeMaxAmount);
        int amount = min + random.nextInt(max - min + 1);

        RegisteredGas gas = GasPocketFeature.pick(level, origin, random, true);
        if (gas == null) {
            return false;
        }
        GasSpawner.Result result = GasSpawner.spawnPocket(level, origin, gas.block(), amount);
        return result.cellsFilled() > 0;
    }

    /** Returns whether this geode should be filled. The result is the same for all positions inside it. */
    private static boolean rollFillDecision(WorldGenLevel level, BlockPos origin) {
        return WorldgenHash.unitFloat(level.getSeed(), geodeAnchor(level, origin)) < FILL_CHANCE;
    }

    private static final int ANCHOR_MAX_CELLS = 1024;
    private static final int ANCHOR_MAX_RADIUS = 12;

    /**
     * Returns the lowest air position inside the geode, which identifies it. Falls back to the chunk if the geode is
     * open.
     */
    private static long geodeAnchor(WorldGenLevel level, BlockPos origin) {
        ArrayDeque<BlockPos> frontier = new ArrayDeque<>();
        it.unimi.dsi.fastutil.longs.LongOpenHashSet visited = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        frontier.add(origin);
        visited.add(origin.asLong());
        long anchor = origin.asLong();
        while (!frontier.isEmpty()) {
            BlockPos current = frontier.poll();
            for (Direction dir : Direction.values()) {
                BlockPos next = current.relative(dir);
                long key = next.asLong();
                if (visited.contains(key) || !level.getBlockState(next).isAir()) {
                    continue;
                }
                if (visited.size() >= ANCHOR_MAX_CELLS
                        || Math.abs(next.getX() - origin.getX()) > ANCHOR_MAX_RADIUS
                        || Math.abs(next.getY() - origin.getY()) > ANCHOR_MAX_RADIUS
                        || Math.abs(next.getZ() - origin.getZ()) > ANCHOR_MAX_RADIUS) {
                    return ChunkPos.asLong(origin.getX() >> 4, origin.getZ() >> 4);
                }
                visited.add(key);
                frontier.add(next);
                anchor = Math.min(anchor, key);
            }
        }
        return anchor;
    }

    /** Returns whether there are geode blocks in most directions. Not in all, because geodes usually have a crack. */
    private static boolean isInsideGeode(WorldGenLevel level, BlockPos pos) {
        int hits = 0;
        for (Direction dir : Direction.values()) {
            if (hasGeodeBlockInDirection(level, pos, dir)) {
                hits++;
                if (hits >= REQUIRED_DIRECTIONS) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasGeodeBlockInDirection(WorldGenLevel level, BlockPos pos, Direction dir) {
        BlockPos.MutableBlockPos cursor = pos.mutable();
        for (int i = 1; i <= RAY_LENGTH; i++) {
            cursor.move(dir);
            if (isGeodeBlock(level.getBlockState(cursor))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isGeodeBlock(BlockState state) {
        return state.is(Blocks.AMETHYST_BLOCK)
                || state.is(Blocks.BUDDING_AMETHYST)
                || state.is(Blocks.CALCITE)
                || state.is(Blocks.SMOOTH_BASALT);
    }
}
