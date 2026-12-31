package com.volatilelib.mod.core.worldgen;

import com.mojang.serialization.Codec;
import com.volatilelib.mod.api.GasPockets;
import com.volatilelib.mod.api.RegisteredGas;
import com.volatilelib.mod.api.VolatileApi;
import com.volatilelib.mod.core.GasProperties;
import com.volatilelib.mod.core.mc.GasSpawner;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * Places gas in caves. The rarity is checked here instead of in the placed feature, so that it can be changed in the
 * config.
 */
public class GasPocketFeature extends Feature<NoneFeatureConfiguration> {
    public GasPocketFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        if (!GasProperties.worldGenEnabled) {
            return false;
        }

        WorldGenLevel level = context.level();
        BlockPos origin = context.origin();
        // The placed feature tries 6 positions per chunk, which must share the same result
        long chunkKey = ChunkPos.asLong(origin.getX() >> 4, origin.getZ() >> 4);
        if (WorldgenHash.unitFloat(level.getSeed(), chunkKey) >= 1f / GasProperties.openPocketRarity
                || !level.getBlockState(origin).isAir()) {
            return false;
        }

        RandomSource random = context.random();
        RegisteredGas gas = pick(level, origin, random, false);
        if (gas == null) {
            return false;
        }
        GasPockets.Range volume = gas.behavior().pockets().volume();
        if (volume == null) {
            volume = new GasPockets.Range(
                    GasProperties.worldGenMinAmount,
                    Math.max(GasProperties.worldGenMinAmount, GasProperties.worldGenMaxAmount));
        }
        GasSpawner.Result result = GasSpawner.spawnPocket(level, origin, gas.block(), volume.pick(random));
        return result.cellsFilled() > 0;
    }

    /** Picks a gas by weight for this position, or null if there is none. */
    @Nullable
    public static RegisteredGas pick(WorldGenLevel level, BlockPos origin, RandomSource random, boolean sealed) {
        Holder<Biome> biome = level.getBiome(origin);
        int total = 0;
        for (RegisteredGas gas : VolatileApi.gases()) {
            total += gas.behavior().pockets().weight(sealed, origin.getY(), biome);
        }
        if (total <= 0) {
            return null;
        }
        int roll = random.nextInt(total);
        for (RegisteredGas gas : VolatileApi.gases()) {
            roll -= gas.behavior().pockets().weight(sealed, origin.getY(), biome);
            if (roll < 0) {
                return gas;
            }
        }
        return null;
    }
}
