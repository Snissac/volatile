package com.volatilelib.mod.api;

import com.volatilelib.mod.gas.IdList;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;

/**
 * World generation settings of a gas.
 *
 * <pre>{@code
 * GasPockets.of(10, 0).maxY(0).radius(2, 4).pressure(3000, 5000)
 * }</pre>
 *
 * @param sealed the weight in sealed pockets and geodes
 * @param open the weight in open pockets
 * @param minY the lowest height
 * @param maxY the highest height
 * @param biomes the biomes where the pockets generate
 * @param radius the radius of sealed pockets in blocks, or null for the config
 * @param pressure the volume of each cell of sealed pockets, or null for the config
 * @param volume the total volume of open pockets, or null for the config
 */
public record GasPockets(
        int sealed,
        int open,
        int minY,
        int maxY,
        IdList biomes,
        @Nullable Range radius,
        @Nullable Range pressure,
        @Nullable Range volume) {
    /** The gas doesn't generate. */
    public static final GasPockets NONE = of(0, 0);

    /** An inclusive range of integers. */
    public record Range(int min, int max) {
        /** Validates the range. */
        public Range {
            if (min < 1 || max < min) {
                throw new IllegalArgumentException(
                        "A range goes from the smaller to the larger, from 1 up: " + min + ", " + max);
            }
        }

        /** Returns a random number in the range. */
        public int pick(RandomSource random) {
            return min + random.nextInt(max - min + 1);
        }
    }

    /** Creates settings with the weights of sealed and open pockets. A weight of 0 disables that kind. */
    public static GasPockets of(int sealed, int open) {
        return new GasPockets(sealed, open, Integer.MIN_VALUE, Integer.MAX_VALUE, IdList.ANY, null, null, null);
    }

    /** Sets the weights. */
    public GasPockets weights(int sealed, int open) {
        return new GasPockets(sealed, open, minY, maxY, biomes, radius, pressure, volume);
    }

    /** Sets the lowest height. */
    public GasPockets minY(int y) {
        return new GasPockets(sealed, open, y, maxY, biomes, radius, pressure, volume);
    }

    /** Sets the highest height. */
    public GasPockets maxY(int y) {
        return new GasPockets(sealed, open, minY, y, biomes, radius, pressure, volume);
    }

    /** Sets the biomes, by id or tag. */
    public GasPockets biomes(String... biomes) {
        return biomes(IdList.of(biomes));
    }

    GasPockets biomes(IdList biomes) {
        return new GasPockets(sealed, open, minY, maxY, biomes, radius, pressure, volume);
    }

    /** Sets the radius of sealed pockets, in blocks. At most 15. */
    public GasPockets radius(int min, int max) {
        return radius(new Range(min, max));
    }

    GasPockets radius(Range radius) {
        return new GasPockets(sealed, open, minY, maxY, biomes, radius, pressure, volume);
    }

    /** Sets the volume of each cell of sealed pockets. Volumes above a full block are compressed. */
    public GasPockets pressure(int min, int max) {
        return pressure(new Range(min, max));
    }

    GasPockets pressure(Range pressure) {
        return new GasPockets(sealed, open, minY, maxY, biomes, radius, pressure, volume);
    }

    /** Sets the total volume of open pockets. */
    public GasPockets volume(int min, int max) {
        return volume(new Range(min, max));
    }

    GasPockets volume(Range volume) {
        return new GasPockets(sealed, open, minY, maxY, biomes, radius, pressure, volume);
    }

    /** Returns the weight of this gas at the given height and biome. */
    public int weight(boolean isSealed, int y, Holder<Biome> biome) {
        int weight = isSealed ? sealed : open;
        return weight > 0 && y >= minY && y <= maxY && (biomes == IdList.ANY || biomes.has(biome, Registries.BIOME))
                ? weight
                : 0;
    }
}
