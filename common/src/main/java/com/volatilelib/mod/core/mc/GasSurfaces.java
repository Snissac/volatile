package com.volatilelib.mod.core.mc;

import com.volatilelib.mod.api.GasSource;
import com.volatilelib.mod.api.GasWhen;
import com.volatilelib.mod.api.VolatileApi;
import com.volatilelib.mod.core.GasProperties;
import com.volatilelib.mod.core.sim.GasRegistry;
import com.volatilelib.mod.core.sim.GasWorld;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Emits gas from surface sources, such as grass, leaves or water.
 *
 * <p>Each visit picks random columns and fills the layer up to {@code source.fill()}. When a chunk comes into range the
 * whole layer is created at once, so players don't see it appear.
 */
final class GasSurfaces {
    /** Distance to a player, in chunks. Gas isn't rendered further away ({@code GasVolumeRenderer.RANGE_XZ}). */
    static final int REACH = 7;

    private static final int COLUMNS = 256;
    private static final int SAMPLES = 8;
    private static final int WHOLE_CHUNKS_PER_TICK = 4;

    /** Smaller cells would merge into their neighbors or disappear. */
    private static final int MIN_CELL = 70;

    private static final int UNSEEN_AFTER = 200;
    private static final int FORGET_PERIOD = 1200;
    private static final int BANK_SIZE = 24;
    private static final float BANK_EDGE = 0.25f;

    private final GasStore store;
    private final ServerLevel level;

    private final Long2LongOpenHashMap seen = new Long2LongOpenHashMap();

    private final Map<GasSource, GasSource> active = new HashMap<>();

    private long lastDayTime;
    private int wholeLeft;

    GasSurfaces(GasStore store, ServerLevel level) {
        this.store = store;
        this.level = level;
    }

    void startTick(boolean skyDimension) {
        long time = level.getGameTime();
        long dayTime = level.getDayTime();
        // After sleeping or /time, fill the layer at once
        if (Math.abs(dayTime - lastDayTime) > UNSEEN_AFTER) {
            seen.clear();
        }
        lastDayTime = dayTime;
        if (time % FORGET_PERIOD == 0) {
            seen.long2LongEntrySet().removeIf(entry -> time - entry.getLongValue() > UNSEEN_AFTER);
        }
        wholeLeft = WHOLE_CHUNKS_PER_TICK;
        active.clear();
        for (GasSource source : VolatileApi.sources()) {
            GasSource today = source.kind() == GasSource.Kind.SURFACE && (skyDimension || !source.onlyWithSky())
                    ? store.today(source)
                    : null;
            if (today != null && today.gasId() > 0) {
                active.put(source, today);
            }
        }
    }

    boolean isIdle() {
        return active.isEmpty();
    }

    void visit(LevelChunk chunk, int period) {
        long key = chunk.getPos().toLong();
        long time = level.getGameTime();
        boolean whole = !seen.containsKey(key) || time - seen.get(key) > UNSEEN_AFTER;
        if (whole && wholeLeft-- <= 0) {
            return;
        }
        seen.put(key, time);
        // The chosen columns also emit the share of the others
        float share = (float) COLUMNS / SAMPLES * period / GasProperties.emissionInterval;
        for (int i = 0; i < (whole ? COLUMNS : SAMPLES); i++) {
            int column = whole ? i : level.random.nextInt(COLUMNS);
            int fx = column & 15;
            int fz = column >> 4;
            int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, fx, fz);
            release(chunk, fx, top, fz, whole, share);
            // The ground under trees also counts
            int ground = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, fx, fz);
            if (ground < top - 1) {
                release(chunk, fx, ground, fz, whole, share);
            }
        }
    }

    private void release(LevelChunk chunk, int fx, int surface, int fz, boolean whole, float share) {
        if (surface < level.getMinBuildHeight()) {
            return;
        }
        ChunkPos pos = chunk.getPos();
        int x = pos.getMinBlockX() + fx;
        int z = pos.getMinBlockZ() + fz;
        for (GasSource known :
                GasSources.of(GasSource.Kind.SURFACE, chunk.getBlockState(new BlockPos(x, surface, z)))) {
            GasSource source = active.get(known);
            if (source == null) {
                continue;
            }
            float strength = store.strength(source.when(), x, surface + 1, z);
            float bank = bank(source, x, z);
            if (strength * bank <= 0f
                    || !GasRegistry.evaporates(source.gasId())
                            && GasSources.nearbyGas(store.grid, pos.x, pos.z, surface) >= GasProperties.chunkGasCap) {
                continue;
            }
            // Lower temperatures fill the layer faster, but not higher
            layer(
                    source,
                    x,
                    surface + 1,
                    z,
                    Math.min(1f, strength) * bank * source.height(),
                    whole ? Integer.MAX_VALUE : pulse(source.volume() * strength * share));
        }
    }

    /** Returns the volume to emit now. Small volumes are emitted less often to keep the same average. */
    private int pulse(float volume) {
        int pulse = Math.max(MIN_CELL, Math.round(volume));
        return level.random.nextFloat() < volume / pulse ? pulse : 0;
    }

    private void layer(GasSource source, int x, int y, int z, float blocks, int left) {
        for (int up = 0; up < blocks && left > 0; up++) {
            if (store.kind(x, y + up, z) != GasWorld.AIR) {
                return;
            }
            int target = Math.round(source.fill() * GasProperties.maxAmount * Math.min(1f, blocks - up));
            int room = GasProperties.maxAmount - store.grid.cellTotal(x, y + up, z);
            int volume = Math.min(Math.min(target - store.grid.amountOf(x, y + up, z, source.gasId()), room), left);
            if (target >= MIN_CELL && volume > 0) {
                store.grid.give(x, y + up, z, source.gasId(), volume, source.heat());
                left -= volume;
            }
        }
    }

    /**
     * Returns the strength of the source in this column, from 0 to 1. With a {@code cover} below 1 the gas forms banks
     * that move every day.
     */
    private float bank(GasSource source, int x, int z) {
        if (source.cover() >= 1f) {
            return 1f;
        }
        long seed = level.getSeed() ^ GasWhen.day(level.getDayTime()) * 31L;
        int cellX = Math.floorDiv(x, BANK_SIZE);
        int cellZ = Math.floorDiv(z, BANK_SIZE);
        float tx = smooth(Math.floorMod(x, BANK_SIZE) / (float) BANK_SIZE);
        float tz = smooth(Math.floorMod(z, BANK_SIZE) / (float) BANK_SIZE);
        float noise = Mth.lerp(
                tz,
                Mth.lerp(tx, corner(seed, cellX, cellZ, source), corner(seed, cellX + 1, cellZ, source)),
                Mth.lerp(tx, corner(seed, cellX, cellZ + 1, source), corner(seed, cellX + 1, cellZ + 1, source)));
        // Interpolated noise is concentrated around 0.5, so spread it to match the cover
        float spread = 0.5f + (noise - 0.5f) * 1.5f;
        return Mth.clamp((source.cover() - spread) / BANK_EDGE, 0f, 1f);
    }

    private static float corner(long seed, int cellX, int cellZ, GasSource source) {
        return (float) GasWhen.random(seed, ChunkPos.asLong(cellX, cellZ), source.gas());
    }

    private static float smooth(float t) {
        return t * t * (3f - 2f * t);
    }
}
