package com.volatilelib.mod.core.mc;

import com.volatilelib.mod.Volatile;
import com.volatilelib.mod.api.GasAir;
import com.volatilelib.mod.api.GasSource;
import com.volatilelib.mod.api.GasStack;
import com.volatilelib.mod.api.GasWhen;
import com.volatilelib.mod.api.GasWind;
import com.volatilelib.mod.api.VolatileApi;
import com.volatilelib.mod.core.GasProperties;
import com.volatilelib.mod.core.compat.CreateCompat;
import com.volatilelib.mod.core.net.GasCellsPacket;
import com.volatilelib.mod.core.net.GasNetwork;
import com.volatilelib.mod.core.platform.Bodies;
import com.volatilelib.mod.core.platform.Platform;
import com.volatilelib.mod.core.registry.EngineBlocks;
import com.volatilelib.mod.core.sim.GasGrid;
import com.volatilelib.mod.core.sim.GasRegistry;
import com.volatilelib.mod.core.sim.GasSection;
import com.volatilelib.mod.core.sim.GasSim;
import com.volatilelib.mod.core.sim.GasWorld;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

/** Runs the simulation in a level. Handles block queries, saving and client updates. */
public final class GasStore implements GasWorld {
    private static final Map<ServerLevel, GasStore> STORES = new ConcurrentHashMap<>();
    private static final TagKey<Block> LIGHTS_GAS =
            TagKey.create(Registries.BLOCK, Platform.id(Volatile.MODID, "lights_gas"));
    private static final String SAVE_KEY = "volatile_lib_gas";
    private static final Float GAS_BLAST_RESISTANCE = 100f;

    private static final int WORLD_TOP_MARGIN = 8;

    private static final int ENTITY_REACH = 2;

    public final ServerLevel level;
    public final GasGrid grid = new GasGrid();
    public final GasSim sim;
    private final GasSources sources;
    private final GasReactions reactions;
    private final GasHulls hulls;
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private final List<GasGrid.Column> tickList = new ArrayList<>();

    private GasStore(ServerLevel level) {
        this.level = level;
        this.sim = new GasSim(grid, this, new Random());
        this.sources = new GasSources(this, level);
        this.reactions = new GasReactions(this, level);
        this.hulls = new GasHulls(this, level, grid);
    }

    public static GasStore of(ServerLevel level) {
        return STORES.computeIfAbsent(level, GasStore::new);
    }

    /** Clears the caches. Called when sources, reactions or tags change. */
    public static void forgetRules() {
        GasSources.forgetKnown();
        GasReactions.forgetKnown();
        GasDucts.forgetKnown();
    }

    public static void forgetAll() {
        STORES.clear();
    }

    /**
     * Chunks used in the current tick. The cache of the game only has 4 entries. Not used outside the tick, because
     * chunks may be unloaded.
     */
    private final LevelChunk[] found = new LevelChunk[64];

    private final long[] foundAt = new long[64];
    private boolean cycling;

    /** Returns the chunk, or null if it is not loaded. Never loads it. */
    private LevelChunk chunkNow(int cx, int cz) {
        if (!cycling) {
            return level.getChunkSource().getChunkNow(cx, cz);
        }
        int slot = cx & 7 | (cz & 7) << 3;
        long key = ChunkPos.asLong(cx, cz);
        LevelChunk chunk = found[slot];
        if (chunk == null || foundAt[slot] != key) {
            chunk = level.getChunkSource().getChunkNow(cx, cz);
            found[slot] = chunk;
            foundAt[slot] = key;
        }
        return chunk;
    }

    // ---------------------------------------------------------------- GasWorld

    @Override
    public int kind(int x, int y, int z) {
        if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) {
            return BLOCKED;
        }
        LevelChunk chunk = chunkNow(x >> 4, z >> 4);
        if (chunk == null) {
            return BLOCKED;
        }
        cursor.set(x, y, z);
        BlockState state = chunk.getBlockState(cursor);
        // Gas blocks are replaced in the next tick. If they counted as solid, the gas already in the cell would be lost
        if (state.isAir() || state.getBlock() instanceof com.volatilelib.mod.core.block.GasBlock) {
            return hulls.isWall(x, y, z) ? BLOCKED : AIR;
        }
        int duct = GasDucts.kind(state);
        if (duct != GasDucts.NOT_A_DUCT) {
            return duct;
        }
        // Thin blocks, such as torches and flowers, share the cell with the gas
        return GasFillable.isFillable(chunk, cursor, state) && !hulls.isWall(x, y, z) ? AIR : BLOCKED;
    }

    // ---------------------------------------------------------------- Bodies

    /** Returns whether a block of a body stops gas. Ducts count as solid. */
    public static boolean closes(BlockGetter blocks, BlockPos pos, BlockState state) {
        return !state.isAir()
                && !(state.getBlock() instanceof com.volatilelib.mod.core.block.GasBlock)
                && (GasDucts.kind(state) != GasDucts.NOT_A_DUCT || !GasFillable.isFillable(blocks, pos, state));
    }

    /**
     * Returns the cell where a block meets the gas, which is the displayed position for blocks on bodies. Solid blocks
     * of bodies return their stored position.
     */
    public BlockPos shown(BlockPos pos) {
        Vec3 center = Bodies.centerInWorld(level, pos);
        return center == null || kind(pos.getX(), pos.getY(), pos.getZ()) == BLOCKED ? pos : hulls.openNear(center);
    }

    /** Returns the cell at a point. If it is covered by the wall of a body, the nearest free cell is used. */
    public BlockPos cellAt(Vec3 point) {
        return hulls.isEmpty() ? BlockPos.containing(point) : hulls.openNear(point);
    }

    /** Updates the walls of nearby bodies. Call it before releasing a large volume. */
    public void prepare(BlockPos pos) {
        hulls.prepare(pos);
    }

    public boolean isHull(BlockPos pos) {
        return hulls.isWall(pos.getX(), pos.getY(), pos.getZ());
    }

    @Nullable
    BlockPos hullBlockAt(int x, int y, int z) {
        return hulls.isEmpty() ? null : hulls.blockAt(x, y, z);
    }

    public void onHullChanged(BlockPos pos) {
        hulls.changed(pos);
    }

    @Override
    public boolean ignitionNear(int x, int y, int z, int range) {
        for (int dx = -range; dx <= range; dx++) {
            for (int dy = -range; dy <= range; dy++) {
                for (int dz = -range; dz <= range; dz++) {
                    LevelChunk chunk = chunkNow(x + dx >> 4, z + dz >> 4);
                    if (chunk != null && isIgnitionSource(chunk.getBlockState(cursor.set(x + dx, y + dy, z + dz)))) {
                        return true;
                    }
                }
            }
        }
        return hulls.lighterNear(x, y, z, range);
    }

    /**
     * Returns whether the block ignites gas. Blocks with a {@code lit} or {@code powered} property have to be active.
     */
    static boolean isIgnitionSource(BlockState state) {
        if (state.isAir()) {
            return false;
        }
        if (!state.is(LIGHTS_GAS)) {
            return state.is(EngineBlocks.GAS_FLAME.get());
        }
        BooleanProperty on =
                state.hasProperty(BlockStateProperties.LIT) ? BlockStateProperties.LIT : BlockStateProperties.POWERED;
        // The blaze burner of Create without a blaze
        Property<?> blaze = state.getBlock().getStateDefinition().getProperty("blaze");
        return (!state.hasProperty(on) || state.getValue(on))
                && (blaze == null || !state.getValue(blaze).toString().equalsIgnoreCase("none"));
    }

    @Override
    public void explode(int x, int y, int z, float power) {
        // Sent before the explosion, so the client can mute the vanilla sound. See GasExplosionSound
        level.playSound(
                null,
                x + 0.5,
                y + 0.5,
                z + 0.5,
                com.volatilelib.mod.core.registry.EngineSounds.EXPLOSION.get(),
                net.minecraft.sounds.SoundSource.BLOCKS,
                Math.min(1f, 0.5f + power / 16f),
                1f);
        level.explode(
                null, null, GAS_ABSORBS_BLAST, x + 0.5, y + 0.5, z + 0.5, power, true, Level.ExplosionInteraction.TNT);
    }

    /**
     * Gas absorbs part of the explosion. Otherwise it would go through the rest of the pocket and destroy a much larger
     * area.
     */
    private final ExplosionDamageCalculator GAS_ABSORBS_BLAST = new ExplosionDamageCalculator() {
        @Override
        public Optional<Float> getBlockExplosionResistance(
                Explosion explosion, BlockGetter getter, BlockPos pos, BlockState state, FluidState fluid) {
            if (state.isAir() && grid.gasAt(pos.getX(), pos.getY(), pos.getZ()) != 0) {
                return Optional.of(GAS_BLAST_RESISTANCE);
            }
            return super.getBlockExplosionResistance(explosion, getter, pos, state, fluid);
        }
    };

    @Override
    public void smother(int x, int y, int z) {
        LevelChunk chunk = chunkNow(x >> 4, z >> 4);
        if (chunk != null) {
            smother(cursor.set(x, y, z).immutable(), chunk.getBlockState(cursor));
        }
        hulls.eachFlame(x, y, z, pos -> smother(pos, level.getBlockState(pos)));
    }

    private static boolean isTorch(BlockState state) {
        return state.getBlock() instanceof net.minecraft.world.level.block.TorchBlock
                && !(state.getBlock() instanceof net.minecraft.world.level.block.RedstoneTorchBlock);
    }

    private static boolean isFire(BlockState state) {
        return state.is(net.minecraft.tags.BlockTags.FIRE) || state.is(EngineBlocks.GAS_FLAME.get());
    }

    private static boolean isLit(BlockState state) {
        return (state.getBlock() instanceof net.minecraft.world.level.block.CampfireBlock
                        || state.getBlock() instanceof net.minecraft.world.level.block.AbstractCandleBlock)
                && state.hasProperty(BlockStateProperties.LIT)
                && state.getValue(BlockStateProperties.LIT);
    }

    static boolean canSmother(BlockState state) {
        return isTorch(state) || isFire(state) || isLit(state);
    }

    private void smother(BlockPos pos, BlockState state) {
        if (isTorch(state)) {
            level.destroyBlock(pos, true);
        } else if (isFire(state)) {
            level.removeBlock(pos, false);
            level.levelEvent(net.minecraft.world.level.block.LevelEvent.SOUND_EXTINGUISH_FIRE, pos, 0);
        } else if (isLit(state)) {
            level.setBlock(pos, state.setValue(BlockStateProperties.LIT, false), Block.UPDATE_ALL);
            level.levelEvent(net.minecraft.world.level.block.LevelEvent.SOUND_EXTINGUISH_FIRE, pos, 0);
        }
    }

    private static final int DECOMPRESSION_QUIET_TICKS = 200;
    private static final int DECOMPRESSION_QUIET_RADIUS = 32;
    private final List<long[]> recentDecompressions = new ArrayList<>();

    /** Plays the sound of gas escaping. The volume grows with the pressure. */
    @Override
    public void gasLeak(int x, int y, int z, int kind, float strength) {
        // Large pockets have several sections, but the decompression should only play once
        if (kind == LEAK_DECOMPRESSION) {
            long now = level.getGameTime();
            recentDecompressions.removeIf(entry -> now - entry[3] > DECOMPRESSION_QUIET_TICKS);
            for (long[] entry : recentDecompressions) {
                long dx = entry[0] - x;
                long dy = entry[1] - y;
                long dz = entry[2] - z;
                if (dx * dx + dy * dy + dz * dz <= DECOMPRESSION_QUIET_RADIUS * DECOMPRESSION_QUIET_RADIUS) {
                    kind = LEAK_WIND;
                    break;
                }
            }
            if (kind == LEAK_DECOMPRESSION) {
                recentDecompressions.add(new long[] {x, y, z, now});
            }
        }
        var sound = kind == LEAK_BREEZE
                ? com.volatilelib.mod.core.registry.EngineSounds.LEAK_BREEZE
                : kind == LEAK_WIND
                        ? com.volatilelib.mod.core.registry.EngineSounds.LEAK_WIND
                        : kind == LEAK_HISS
                                ? com.volatilelib.mod.core.registry.EngineSounds.LEAK_HISS
                                : com.volatilelib.mod.core.registry.EngineSounds.LEAK_DECOMPRESSION;
        float volume =
                (kind == LEAK_BREEZE ? 0.25f : kind == LEAK_DECOMPRESSION ? 1f : 0.6f) * (0.7f + 0.3f * strength);
        level.playSound(
                null,
                x + 0.5,
                y + 0.5,
                z + 0.5,
                sound.get(),
                net.minecraft.sounds.SoundSource.AMBIENT,
                volume,
                0.8f + 0.3f * strength);
    }

    @Override
    public boolean nearWorldTop(int y) {
        return y >= level.getMaxBuildHeight() - WORLD_TOP_MARGIN;
    }

    @Override
    public boolean openToSky(int x, int y, int z) {
        LevelChunk chunk = chunkNow(x >> 4, z >> 4);
        return chunk != null
                && y
                        >= chunk.getHeight(
                                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15)
                && !hulls.covers(x, y, z);
    }

    // ---------------------------------------------------------------- Air

    private static final int AIR_PERIOD = 100;

    /** One entry per level of sky light, by section. */
    private final Long2ObjectOpenHashMap<GasAir[]> air = new Long2ObjectOpenHashMap<>();

    private final BlockPos.MutableBlockPos airPos = new BlockPos.MutableBlockPos();
    private RainLog rain;
    private long airPeriod;
    private long airDayPeriod;

    private GasAir airOf(int x, int y, int z) {
        long period = level.getGameTime() / AIR_PERIOD;
        long dayPeriod = level.getDayTime() / AIR_PERIOD;
        if (period != airPeriod || dayPeriod != airDayPeriod) {
            air.clear();
            airPeriod = period;
            airDayPeriod = dayPeriod;
        }
        long key = SectionPos.asLong(x >> 4, y >> 4, z >> 4);
        GasAir[] byLight = air.computeIfAbsent(key, k -> new GasAir[16]);
        int light = level.getBrightness(net.minecraft.world.level.LightLayer.SKY, airPos.set(x, y, z));
        if (byLight[light] == null) {
            byLight[light] =
                    VolatileApi.climate().at(level, new BlockPos(x & ~15 | 8, y & ~15 | 8, z & ~15 | 8), light / 15f);
        }
        return byLight[light];
    }

    @Override
    public float airCelsius(int x, int y, int z) {
        return airOf(x, y, z).celsius();
    }

    @Override
    public float airCooledBy(int x, int y, int z) {
        return airOf(x, y, z).cooledBy();
    }

    // ---------------------------------------------------------------- Wind

    private static final int WIND_PERIOD = 20;
    private final Long2ObjectOpenHashMap<Vec3> winds = new Long2ObjectOpenHashMap<>();
    private long windPeriod;

    public Vec3 windOf(int x, int y, int z) {
        GasWind wind = VolatileApi.wind();
        if (wind == null || GasProperties.windStrength <= 0f) {
            return Vec3.ZERO;
        }
        long period = level.getGameTime() / WIND_PERIOD;
        if (period != windPeriod) {
            winds.clear();
            windPeriod = period;
        }
        long key = SectionPos.asLong(x >> 4, y >> 4, z >> 4);
        Vec3 here = winds.get(key);
        if (here == null) {
            here = wind.at(level, new BlockPos(x & ~15 | 8, y & ~15 | 8, z & ~15 | 8))
                    .multiply(GasProperties.windStrength, 0.0, GasProperties.windStrength);
            winds.put(key, here);
        }
        return here;
    }

    @Override
    public float windX(int x, int y, int z) {
        return (float) windOf(x, y, z).x;
    }

    @Override
    public float windZ(int x, int y, int z) {
        return (float) windOf(x, y, z).z;
    }

    @Override
    public boolean simulates(int cx, int cz) {
        return level.shouldTickBlocksAt(ChunkPos.asLong(cx, cz));
    }

    private RainLog rain() {
        rain = rain == null ? RainLog.of(level) : rain;
        return rain;
    }

    GasSource today(GasSource source) {
        return source.today(level.getSeed(), level.getDayTime(), rain().before(level.getDayTime()));
    }

    private final LowGround lowGround = new LowGround(this::groundAt);

    private int groundAt(int x, int z) {
        LevelChunk chunk = chunkNow(x >> 4, z >> 4);
        return chunk == null
                ? LowGround.UNKNOWN
                : chunk.getHeight(
                        net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15);
    }

    /** Returns the multiplier of a source at this position. Doesn't check the hour or the day. */
    float strength(GasWhen when, int x, int y, int z) {
        if (!when.isHeight(y)
                || when.needsOpenSky() && !openToSky(x, y, z)
                || when.biomes() != com.volatilelib.mod.gas.IdList.ANY
                        && !when.biomes()
                                .has(
                                        level.getBiome(airPos.set(x, y, z)),
                                        net.minecraft.core.registries.Registries.BIOME)) {
            return 0f;
        }
        // Surface sources release the gas one block above
        float calm = when.readsGround()
                ? when.lowness(lowGround.rise(x, y - 1, z, when.valleyRadius(), level.getGameTime()))
                : 1f;
        if (calm > 0f && when.readsWind() && VolatileApi.wind() != null && openToSky(x, y, z)) {
            calm *= when.calm((float) windOf(x, y, z).horizontalDistance());
        }
        return calm <= 0f
                ? 0f
                : calm * (when.readsAir() ? when.strength(airCelsius(x, y, z), airCooledBy(x, y, z)) : 1f);
    }

    @Override
    public void placeFire(int x, int y, int z) {
        level.setBlock(cursor.set(x, y, z), EngineBlocks.GAS_FLAME.get().defaultBlockState(), Block.UPDATE_ALL);
    }

    @Override
    public void removeFire(int x, int y, int z) {
        cursor.set(x, y, z);
        BlockState state = level.getBlockState(cursor);
        if (state.is(EngineBlocks.GAS_FLAME.get()) || state.is(Blocks.FIRE)) {
            level.removeBlock(cursor, false);
        }
    }

    @Override
    public void smoke(int x, int y, int z) {
        level.sendParticles(ParticleTypes.SMOKE, x + 0.5, y + 1.1, z + 0.5, 2, 0.25, 0.1, 0.25, 0.01);
    }

    @Override
    public void gasParticles(int x, int y, int z, int count) {
        level.sendParticles(ParticleTypes.SMOKE, x + 0.5, y + 0.5, z + 0.5, count, 0.25, 0.25, 0.25, 0.005);
    }

    // ---------------------------------------------------------------- Cycle

    /** Duration of the last gas tick, in nanoseconds. */
    public long tickNanos;

    public void tick() {
        long start = System.nanoTime();
        cycling = true;
        cycle();
        cycling = false;
        Arrays.fill(found, null);
        tickNanos = System.nanoTime() - start;
    }

    /**
     * Returns whether the chunk is ready to be simulated. {@code shouldTickBlocksAt} returns true before the chunk is
     * loaded, and its gas would then be displaced and lost.
     */
    private boolean runs(GasGrid.Column column) {
        return !column.unloading
                && simulates(column.cx, column.cz)
                && chunkNow(column.cx, column.cz) != null
                && (column.settled || settles(column));
    }

    /** Returns whether the entities of the chunk are loaded. Gas inside contraptions has to wait for them. */
    private boolean settles(GasGrid.Column column) {
        for (int cx = column.cx - ENTITY_REACH; CreateCompat.PRESENT && cx <= column.cx + ENTITY_REACH; cx++) {
            for (int cz = column.cz - ENTITY_REACH; cz <= column.cz + ENTITY_REACH; cz++) {
                if (chunkNow(cx, cz) != null && !level.areEntitiesLoaded(ChunkPos.asLong(cx, cz))) {
                    return false;
                }
            }
        }
        return column.settled = true;
    }

    private void cycle() {
        long time = level.getGameTime();
        grid.tick = (int) time;
        if (time % 20 == 0 && level.isRaining()) {
            rain().rained(level.getDayTime());
        }
        hulls.tick();
        int interval = GasProperties.tickInterval;
        if (time % interval == 0 && VolatileApi.wind() != null) {
            tickList.clear();
            for (GasGrid.Column column : grid.columns.values()) {
                if (runs(column)) {
                    tickList.add(column);
                }
            }
            sim.blow(tickList);
        }
        tickList.clear();
        tickList.addAll(grid.columns.values());
        for (GasGrid.Column column : tickList) {
            // Spread the columns over the interval
            int phase = Math.floorMod(column.cx * 31 + column.cz, interval);
            long shifted = time + phase;
            if (shifted % interval == 0 && runs(column)) {
                sim.tickColumn(column, shifted / interval);
            }
        }
        for (GasGrid.Column column : tickList) {
            if (column.pressureActive && runs(column)) {
                sim.tickPressure(column);
            }
        }
        applyJets();
        sources.tick();
        reactions.tick(tickList);
        if (time % LOSS_PERIOD == 0) {
            reportLosses();
        }
        flush();
    }

    // ---------------------------------------------------------------- Losses

    private static final int LOSS_PERIOD = 20;

    /** Volume lost in a chunk since the last event, and its weighted position. */
    private static final class Loss {
        long volume;
        long x;
        long y;
        long z;
    }

    private record LossKey(int cx, int cz, int gasId, int cause) {}

    private final Map<LossKey, Loss> losses = new java.util.HashMap<>();

    @Override
    public void dissipated(int x, int y, int z, int gasId, int volume, int cause) {
        if (volume <= 0) {
            return;
        }
        Loss loss = losses.computeIfAbsent(new LossKey(x >> 4, z >> 4, gasId, cause), key -> new Loss());
        loss.volume += volume;
        loss.x += (long) x * volume;
        loss.y += (long) y * volume;
        loss.z += (long) z * volume;
    }

    private void reportLosses() {
        if (losses.isEmpty()) {
            return;
        }
        // Copied because listeners may change the gas
        Map<LossKey, Loss> reported = new java.util.HashMap<>(losses);
        losses.clear();
        reported.forEach((key, loss) -> {
            BlockPos pos = new BlockPos(
                    (int) Math.floorDiv(loss.x, loss.volume), (int) Math.floorDiv(loss.y, loss.volume), (int)
                            Math.floorDiv(loss.z, loss.volume));
            Platform.dissipated(
                    level,
                    pos,
                    GasStack.of(GasRegistry.behavior(key.gasId()), (int) Math.min(Integer.MAX_VALUE, loss.volume)),
                    key.cause());
        });
    }

    // ---------------------------------------------------------------- Jets

    private static final double JET_MAX_SPEED = 0.6;

    private final Long2ObjectOpenHashMap<float[]> jets = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<int[]> jetBounds = new Long2ObjectOpenHashMap<>();

    @Override
    public void gasJet(int x, int y, int z, int dx, int dy, int dz, float strength) {
        float[] flow = jets.computeIfAbsent(BlockPos.asLong(x, y, z), key -> new float[3]);
        flow[0] += dx * strength;
        flow[1] += dy * strength;
        flow[2] += dz * strength;
        int[] box = jetBounds.computeIfAbsent(GasGrid.columnKey(x >> 4, z >> 4), key -> new int[] {x, y, z, x, y, z});
        box[0] = Math.min(box[0], x);
        box[1] = Math.min(box[1], y);
        box[2] = Math.min(box[2], z);
        box[3] = Math.max(box[3], x);
        box[4] = Math.max(box[4], y);
        box[5] = Math.max(box[5], z);
    }

    /** Pushes entities in the direction of the jets. Never makes them faster than the jet. */
    private void applyJets() {
        if (jets.isEmpty()) {
            return;
        }
        for (int[] box : jetBounds.values()) {
            net.minecraft.world.phys.AABB area = new net.minecraft.world.phys.AABB(
                            box[0], box[1], box[2], box[3] + 1, box[4] + 1, box[5] + 1)
                    .inflate(1.0);
            for (net.minecraft.world.entity.Entity entity : level.getEntities(
                    (net.minecraft.world.entity.Entity) null,
                    area,
                    entity -> !entity.isSpectator()
                            && !(entity instanceof net.minecraft.world.entity.player.Player player
                                    && player.getAbilities().flying))) {
                float[] feet = jets.get(entity.blockPosition().asLong());
                float[] eyes =
                        jets.get(BlockPos.containing(entity.getEyePosition()).asLong());
                double fx = (feet == null ? 0 : feet[0]) + (eyes == null ? 0 : eyes[0]);
                double fy = (feet == null ? 0 : feet[1]) + (eyes == null ? 0 : eyes[1]);
                double fz = (feet == null ? 0 : feet[2]) + (eyes == null ? 0 : eyes[2]);
                double strength = Math.sqrt(fx * fx + fy * fy + fz * fz);
                if (strength < 1e-3) {
                    continue;
                }
                double speed = JET_MAX_SPEED * Math.min(2.0, strength);
                Vec3 direction = new Vec3(fx / strength, fy / strength, fz / strength);
                Vec3 motion = entity.getDeltaMovement();
                double missing = speed - motion.dot(direction);
                if (missing > 0) {
                    entity.setDeltaMovement(motion.add(direction.scale(missing)));
                    entity.hurtMarked = true;
                    entity.fallDistance = 0f;
                }
            }
        }
        jets.clear();
        jetBounds.clear();
    }

    private void flush() {
        for (GasSection section : grid.dirtySections) {
            section.queued = false;
            LevelChunk chunk = level.getChunkSource().getChunkNow(section.sx, section.sz);
            if (chunk == null) {
                section.dirty.clear();
                section.carried = null;
                continue;
            }
            GasNetwork.sendToTracking(chunk, GasCellsPacket.ofDirty(section));
        }
        grid.dirtySections.clear();
        for (GasGrid.Column column : tickList) {
            if (column.changed) {
                column.changed = false;
                LevelChunk chunk = level.getChunkSource().getChunkNow(column.cx, column.cz);
                if (chunk != null) {
                    chunk.setUnsaved(true);
                }
            }
        }
    }

    // ---------------------------------------------------------------- Queries

    /** Returns the gas of the chunk by height and type, and how much of the limit is used. */
    public List<String> describeChunk(int x, int y, int z) {
        int cx = x >> 4;
        int cz = z >> 4;
        List<String> lines = new ArrayList<>();
        GasGrid.Column column = grid.columns.get(GasGrid.columnKey(cx, cz));
        long total = 0L;
        java.util.TreeMap<Integer, java.util.TreeMap<String, Long>> bySection =
                new java.util.TreeMap<>(java.util.Comparator.reverseOrder());
        int hottest = 0;
        if (column != null) {
            for (GasSection section : column.sections.values()) {
                for (int i = 0; i < section.count; i++) {
                    long volume = section.amount[i] + section.pending[i];
                    total += volume;
                    hottest = Math.max(hottest, section.heat[i]);
                    bySection
                            .computeIfAbsent(section.sy, key -> new java.util.TreeMap<>())
                            .merge(GasRegistry.name(section.gas[i]), volume, Long::sum);
                }
            }
        }
        lines.add(
                "chunk " + cx + "," + cz + ": total = " + total + ", hottest = " + hottest + " degrees above the air");
        bySection.forEach((sy, gases) -> lines.add("  y " + (sy << 4) + " to " + ((sy << 4) + 15) + ": " + gases));
        lines.add(String.format(
                java.util.Locale.ROOT,
                "air here: %.1f C, %.1f below the daily average",
                airCelsius(x, y, z),
                airCooledBy(x, y, z)));
        BlockPos here = new BlockPos(x, y, z);
        lines.add(String.format(
                java.util.Locale.ROOT,
                "temperature here: %.1f C, players feel %.1f from gas",
                VolatileApi.celsiusAt(level, here),
                VolatileApi.gasHeatAt(level, here)));
        lines.add(String.format(
                java.util.Locale.ROOT,
                "today: %.1f C from the usual, nights cool down %.1f C, rain before sunset: %s",
                -DayClimate.dayVariation() * DayClimate.cold(level.getSeed(), level.getDayTime()),
                DayClimate.swing(DayClimate.cold(level.getSeed(), level.getDayTime())),
                rain().before(level.getDayTime()) ? "yes" : "no"));
        Vec3 wind = windOf(x, y, z);
        lines.add(String.format(
                java.util.Locale.ROOT,
                "wind here: %.1f blocks per second (x %.1f, z %.1f), %s",
                wind.horizontalDistance(),
                wind.x,
                wind.z,
                VolatileApi.wind() == null ? "no wind mod" : openToSky(x, y, z) ? "open sky" : "sheltered"));
        lines.add(String.format(
                java.util.Locale.ROOT, "gas in this dimension took %.2f ms in the last tick", tickNanos / 1_000_000.0));
        for (GasSource source : VolatileApi.sources()) {
            GasSource today = source.kind() == GasSource.Kind.SURFACE ? today(source) : null;
            if (today != null) {
                lines.add("tonight: " + today.gas() + ", " + today.height() + " blocks high");
            }
        }
        lines.add("near y " + y + ": " + GasSources.nearbyGas(grid, cx, cz, y) + " / cap "
                + com.volatilelib.mod.core.GasProperties.chunkGasCap);
        return lines;
    }

    // ---------------------------------------------------------------- Saving

    public void save(ChunkPos pos, CompoundTag chunkTag) {
        GasGrid.Column column = grid.columns.get(GasGrid.columnKey(pos.x, pos.z));
        if (column != null && !column.sections.isEmpty()) {
            ListTag sections = new ListTag();
            for (GasSection section : column.sections.values()) {
                // Three ints per cell: index and gas id, volume, flags
                ListTag palette = new ListTag();
                List<Short> paletteIds = new ArrayList<>();
                int[] data = new int[section.count * 3];
                for (int i = 0; i < section.count; i++) {
                    int paletteIndex = paletteIds.indexOf(section.gas[i]);
                    if (paletteIndex < 0) {
                        paletteIndex = paletteIds.size();
                        paletteIds.add(section.gas[i]);
                        palette.add(StringTag.valueOf(GasRegistry.name(section.gas[i])));
                    }
                    data[i * 3] = (section.index[i] & 0xFFFF) | paletteIndex << 16;
                    data[i * 3 + 1] = section.amount[i] + section.pending[i];
                    data[i * 3 + 2] = section.flags[i] & 0xFF | section.heat[i] << 8;
                }
                CompoundTag tag = new CompoundTag();
                tag.putInt("Y", section.sy);
                tag.put("Palette", palette);
                tag.putIntArray("Cells", data);
                sections.add(tag);
            }
            chunkTag.put(SAVE_KEY, sections);
        }
        if (column != null && column.unloading) {
            grid.columns.remove(GasGrid.columnKey(pos.x, pos.z));
        }
    }

    public void load(ChunkPos pos, CompoundTag chunkTag) {
        if (!chunkTag.contains(SAVE_KEY, Tag.TAG_LIST)) {
            return;
        }
        ListTag sections = chunkTag.getList(SAVE_KEY, Tag.TAG_COMPOUND);
        for (int s = 0; s < sections.size(); s++) {
            CompoundTag tag = sections.getCompound(s);
            int sy = tag.getInt("Y");
            ListTag palette = tag.getList("Palette", Tag.TAG_STRING);
            int[] data = tag.getIntArray("Cells");
            int[] ids = new int[palette.size()];
            for (int i = 0; i < ids.length; i++) {
                ids[i] = GasRegistry.id(palette.getString(i));
            }
            for (int i = 0; i + 2 < data.length; i += 3) {
                int gasId = ids[data[i] >>> 16];
                // Cells emptied after their last cycle
                if (gasId == 0 || data[i + 1] <= 0) {
                    continue;
                }
                int cell = data[i] & 0xFFFF;
                int x = pos.x << 4 | (cell & 15);
                int z = pos.z << 4 | (cell >> 4 & 15);
                int y = sy << 4 | (cell >> 8 & 15);
                if (grid.add(x, y, z, gasId, data[i + 1]) && data[i + 2] != 0) {
                    GasSection section = grid.section(x, y, z);
                    int slot = section.slotOf(cell, gasId);
                    section.flags[slot] = (byte) data[i + 2];
                    section.heat[slot] = (short) (data[i + 2] >>> 8);
                }
            }
        }
    }

    public void onChunkUnload(LevelChunk chunk) {
        ChunkPos pos = chunk.getPos();
        GasGrid.Column column = grid.columns.get(GasGrid.columnKey(pos.x, pos.z));
        if (column == null) {
            return;
        }
        // If the chunk has changes, it is saved after this event and the column is removed then
        if (chunk.isUnsaved()) {
            column.unloading = true;
        } else {
            grid.columns.remove(GasGrid.columnKey(pos.x, pos.z));
        }
    }

    public void sendChunkTo(net.minecraft.server.level.ServerPlayer player, ChunkPos pos) {
        GasGrid.Column column = grid.columns.get(GasGrid.columnKey(pos.x, pos.z));
        if (column != null) {
            for (GasSection section : column.sections.values()) {
                GasNetwork.send(player, GasCellsPacket.ofWhole(section));
            }
        }
    }
}
