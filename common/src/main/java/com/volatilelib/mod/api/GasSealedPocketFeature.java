package com.volatilelib.mod.api;

import com.mojang.serialization.Codec;
import com.volatilelib.mod.core.GasProperties;
import com.volatilelib.mod.core.worldgen.GasPocketFeature;
import com.volatilelib.mod.core.worldgen.WorldgenHash;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * A sealed bubble of gas inside rock. The gas stays there until someone digs into it, although a later feature in a
 * neighbor chunk may open it.
 *
 * <p>Extend this class to generate a different kind of pocket.
 */
public class GasSealedPocketFeature extends Feature<NoneFeatureConfiguration> {
    private static final long SALT = 0x5EA1EDL;

    /**
     * Pockets that touch too many open blocks are skipped, because closing the shell would leave a ball of stone in a
     * cave.
     */
    private static final int MAX_OPEN_SHELL_DIVISOR = 4;

    /** Returns the salt of the random generator. Use a different one for each kind of pocket. */
    protected long salt() {
        return SALT;
    }

    /** Returns the rarity. A pocket is tried once every this many chunks. */
    protected int rarity() {
        return GasProperties.sealedPocketRarity;
    }

    /** Returns the smallest radius, in blocks. */
    protected int radiusMin() {
        return GasProperties.sealedRadiusMin;
    }

    /** Returns the largest radius, in blocks. */
    protected int radiusMax() {
        return GasProperties.sealedRadiusMax;
    }

    /** Returns the lowest volume per cell. */
    protected int pressureMin() {
        return GasProperties.sealedPressureMin;
    }

    /** Returns the highest volume per cell. */
    protected int pressureMax() {
        return GasProperties.sealedPressureMax;
    }

    /**
     * Returns the block of the gas to use, or null to pick one by weight. In that case the {@link GasPockets} of the
     * gas may override the radius and pressure.
     */
    @Nullable
    protected Block pickGas(RandomSource random) {
        return null;
    }

    /** Creates the feature. */
    public GasSealedPocketFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        if (!GasProperties.worldGenEnabled) {
            return false;
        }
        WorldGenLevel level = context.level();
        BlockPos origin = context.origin();
        long chunkKey = ChunkPos.asLong(origin.getX() >> 4, origin.getZ() >> 4);
        if (WorldgenHash.unitFloat(level.getSeed(), chunkKey ^ salt()) >= 1f / rarity()) {
            return false;
        }
        if (!level.getBlockState(origin).is(BlockTags.BASE_STONE_OVERWORLD)) {
            return false;
        }

        RandomSource random = context.random();
        Block gas = pickGas(random);
        GasPockets pockets = GasPockets.NONE;
        if (gas == null) {
            RegisteredGas drawn = GasPocketFeature.pick(level, origin, random, true);
            if (drawn == null) {
                return false;
            }
            gas = drawn.block();
            pockets = drawn.behavior().pockets();
        }
        GasPockets.Range radius = pockets.radius() != null
                ? pockets.radius()
                : new GasPockets.Range(radiusMin(), Math.max(radiusMin(), radiusMax()));
        List<BlockPos> interior = shape(origin, radius.pick(random), random);
        if (interior.isEmpty()) {
            return false;
        }

        java.util.Set<BlockPos> inside = new java.util.HashSet<>(interior);
        List<BlockPos> toClose = new ArrayList<>();
        java.util.Set<BlockPos> shell = new java.util.HashSet<>();
        for (BlockPos pos : interior) {
            if (!canReplace(level, pos)) {
                return false;
            }
            for (Direction dir : Direction.values()) {
                BlockPos next = pos.relative(dir);
                if (!inside.contains(next) && shell.add(next)) {
                    if (level.isOutsideBuildHeight(next) || !canReplace(level, next)) {
                        return false;
                    }
                    if (!level.getBlockState(next).canOcclude()) {
                        toClose.add(next);
                    }
                }
            }
        }
        if (toClose.size() * MAX_OPEN_SHELL_DIVISOR > shell.size()) {
            return false;
        }

        for (BlockPos pos : toClose) {
            level.setBlock(
                    pos, (pos.getY() < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        // All cells get the same pressure, so the gas doesn't move until the pocket is opened
        GasPockets.Range range = pockets.pressure() != null
                ? pockets.pressure()
                : new GasPockets.Range(pressureMin(), Math.max(pressureMin(), pressureMax()));
        int pressure = range.pick(random);
        for (BlockPos pos : interior) {
            level.setBlock(pos, gas.defaultBlockState(), Block.UPDATE_CLIENTS);
            com.volatilelib.mod.core.block.entity.GasBlockEntity entity =
                    com.volatilelib.mod.core.block.entity.GasBlockEntity.find(level, pos);
            if (entity != null) {
                entity.setAmount(pressure);
            }
        }
        return true;
    }

    /** Joins a few flattened spheres around the origin. */
    private static List<BlockPos> shape(BlockPos origin, int radius, RandomSource random) {
        int spheres = 3 + random.nextInt(3);
        float[][] centers = new float[spheres][4];
        for (int i = 0; i < spheres; i++) {
            float size = radius * (0.45f + random.nextFloat() * 0.3f);
            float reach = Math.max(0f, radius - size);
            centers[i][0] = (random.nextFloat() * 2f - 1f) * reach;
            centers[i][1] = (random.nextFloat() * 2f - 1f) * reach * 0.6f;
            centers[i][2] = (random.nextFloat() * 2f - 1f) * reach;
            centers[i][3] = size * size;
        }
        List<BlockPos> cells = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    for (float[] center : centers) {
                        float x = dx - center[0];
                        float y = (dy - center[1]) * 1.3f;
                        float z = dz - center[2];
                        if (x * x + y * y + z * z <= center[3]) {
                            cells.add(origin.offset(dx, dy, dz));
                            break;
                        }
                    }
                }
            }
        }
        return cells;
    }

    private static boolean canReplace(WorldGenLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return !state.hasBlockEntity() && state.getDestroySpeed(level, pos) >= 0f;
    }
}
