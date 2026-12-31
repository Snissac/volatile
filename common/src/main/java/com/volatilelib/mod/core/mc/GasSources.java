package com.volatilelib.mod.core.mc;

import com.volatilelib.mod.api.GasSource;
import com.volatilelib.mod.api.VolatileApi;
import com.volatilelib.mod.core.GasProperties;
import com.volatilelib.mod.core.compat.CreateCompat;
import com.volatilelib.mod.core.platform.Bodies;
import com.volatilelib.mod.core.sim.GasGrid;
import com.volatilelib.mod.core.sim.GasRegistry;
import com.volatilelib.mod.core.sim.GasSection;
import com.volatilelib.mod.core.sim.GasWorld;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;

/**
 * Emits gas from the registered {@link GasSource}s.
 *
 * <p>Each active chunk is sampled once per interval, and sections without sources are skipped by checking the palette.
 * Lava is sampled at random positions, so larger lakes emit more. Sources stop when there is too much gas nearby in the
 * same chunk.
 */
public final class GasSources {
    private static final GasSource[] NONE = {};

    /** Cached by block state. Cleared when datapacks or tags change. */
    private static final Map<GasSource.Kind, Map<BlockState, GasSource[]>> KNOWN = new EnumMap<>(GasSource.Kind.class);

    /** Blocks that are too rare for random sampling, so the whole section is scanned. */
    private static final Predicate<BlockState> IS_SCANNED = state -> state.is(BlockTags.FIRE)
            || of(GasSource.Kind.BLOCK, state).length > 0
            || !state.hasBlockEntity() && burners(state).length > 0;

    private static final Predicate<BlockState> IS_SAMPLED = state -> of(GasSource.Kind.FLUID, state).length > 0;
    private static final int EMISSION_STEPS = 10;

    /** Smallest volume to emit. Cells with less than this disappear in the next cycle. */
    private static final int MIN_PULSE = 30;

    private int period = 1;
    public static final int CAP_REACH = 16;
    public static final int MAX_RISE = 32;
    private static final Direction[] OUTLETS = {
        Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };
    private static final int UP = Direction.UP.ordinal();
    private static final int DOWN = Direction.DOWN.ordinal();

    private final GasStore store;
    private final ServerLevel level;
    private final LongOpenHashSet visited = new LongOpenHashSet();
    private final GasSurfaces surfaces;

    private final boolean skyDimension;

    GasSources(GasStore store, ServerLevel level) {
        this.store = store;
        this.level = level;
        this.skyDimension = level.dimensionType().hasSkyLight();
        this.surfaces = new GasSurfaces(store, level);
    }

    void tick() {
        if (!GasProperties.emissionEnabled) {
            return;
        }
        // Each visit emits a part of the volume, so the gas comes out gradually
        period = Math.max(1, GasProperties.emissionInterval / EMISSION_STEPS);
        int bucket = (int) Math.floorMod(level.getGameTime(), (long) period);
        visited.clear();
        int radius = level.getServer().getPlayerList().getSimulationDistance();
        for (ServerPlayer player : level.players()) {
            ChunkPos center = player.chunkPosition();
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    visit(center.x + dx, center.z + dz, bucket);
                }
            }
        }
        for (long forced : level.getForcedChunks()) {
            visit(ChunkPos.getX(forced), ChunkPos.getZ(forced), bucket);
        }
        Bodies.each(level, body -> {
            if (!isActive(body.box(), radius)) {
                return;
            }
            int cx = body.center().getX() >> 4;
            int cz = body.center().getZ() >> 4;
            int reach = body.reach();
            for (int dx = -reach; dx <= reach; dx++) {
                for (int dz = -reach; dz <= reach; dz++) {
                    visit(cx + dx, cz + dz, bucket);
                }
            }
        });
        CreateCompat.eachSource(level, period, this::emitFromContraption);
        tickSurfaces(bucket, Math.min(radius, GasSurfaces.REACH));
    }

    private void emitFromContraption(MovingBody body, BlockPos block, BlockState state) {
        for (GasSource source : sourcesOf(state)) {
            GasSource today = usable(source);
            for (int i = 0; today != null && i < OUTLETS.length; i++) {
                BlockPos outlet = block.relative(OUTLETS[i]);
                if (!GasStore.closes(body.blocks(), outlet, body.blocks().getBlockState(outlet))
                        && emitShown(
                                store.cellAt(body.centerOf(outlet)),
                                BlockPos.containing(body.centerOf(block)),
                                today)) {
                    break;
                }
            }
        }
    }

    /** Returns the sources of a block state, without checking its surroundings. */
    public static GasSource[] sourcesOf(BlockState state) {
        GasSource[] blocks = of(GasSource.Kind.BLOCK, state);
        GasSource[] burners = burners(state);
        if (blocks.length == 0 || burners.length == 0) {
            return blocks.length == 0 ? burners : blocks;
        }
        GasSource[] both = Arrays.copyOf(blocks, blocks.length + burners.length);
        System.arraycopy(burners, 0, both, blocks.length, burners.length);
        return both;
    }

    /** Returns whether a player or a forced chunk is near the box. */
    private boolean isActive(AABB box, int radius) {
        int minCx = Mth.floor(box.minX) >> 4;
        int minCz = Mth.floor(box.minZ) >> 4;
        int maxCx = Mth.floor(box.maxX) >> 4;
        int maxCz = Mth.floor(box.maxZ) >> 4;
        for (ServerPlayer player : level.players()) {
            ChunkPos at = player.chunkPosition();
            if (at.x >= minCx - radius && at.x <= maxCx + radius && at.z >= minCz - radius && at.z <= maxCz + radius) {
                return true;
            }
        }
        for (long forced : level.getForcedChunks()) {
            int cx = ChunkPos.getX(forced);
            int cz = ChunkPos.getZ(forced);
            if (cx >= minCx && cx <= maxCx && cz >= minCz && cz <= maxCz) {
                return true;
            }
        }
        return false;
    }

    private void tickSurfaces(int bucket, int radius) {
        surfaces.startTick(skyDimension);
        if (surfaces.isIdle()) {
            return;
        }
        visited.clear();
        for (ServerPlayer player : level.players()) {
            ChunkPos center = player.chunkPosition();
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    LevelChunk chunk = due(center.x + dx, center.z + dz, bucket);
                    if (chunk != null) {
                        surfaces.visit(chunk, period);
                    }
                }
            }
        }
    }

    private void visit(int cx, int cz, int bucket) {
        LevelChunk chunk = due(cx, cz, bucket);
        if (chunk != null) {
            sampleBurners(chunk);
            sampleSections(chunk);
        }
    }

    private LevelChunk due(int cx, int cz, int bucket) {
        return Math.floorMod(cx * 31 + cz, period) == bucket
                        && visited.add(ChunkPos.asLong(cx, cz))
                        && level.shouldTickBlocksAt(ChunkPos.asLong(cx, cz))
                ? level.getChunkSource().getChunkNow(cx, cz)
                : null;
    }

    /**
     * Returns the volume of gas within {@code CAP_REACH} blocks of a height. Only nearby gas counts, so that lava
     * doesn't stop a campfire far above it. Gas that evaporates is ignored, since mist can cover the whole chunk.
     */
    public static long nearbyGas(GasGrid grid, int cx, int cz, int y) {
        GasGrid.Column column = grid.columns.get(GasGrid.columnKey(cx, cz));
        if (column == null) {
            return 0L;
        }
        long total = 0L;
        for (int sy = (y - CAP_REACH) >> 4; sy <= (y + CAP_REACH) >> 4; sy++) {
            GasSection section = column.sections.get(sy);
            if (section == null) {
                continue;
            }
            for (int i = 0; i < section.count; i++) {
                int cellY = sy << 4 | (section.index[i] >> 8 & 15);
                if (Math.abs(cellY - y) <= CAP_REACH && !GasRegistry.evaporates(section.gas[i])) {
                    total += section.amount[i] + section.pending[i];
                }
            }
        }
        return total;
    }

    private void sampleBurners(LevelChunk chunk) {
        for (BlockEntity entity : chunk.getBlockEntities().values()) {
            BlockPos pos = entity.getBlockPos();
            emitAround(pos.getX(), pos.getY(), pos.getZ(), burners(entity.getBlockState()));
        }
    }

    private void emitAround(int x, int y, int z, GasSource[] sources) {
        for (GasSource source : sources) {
            for (Direction outlet : OUTLETS) {
                if (emit(
                        x + outlet.getStepX(),
                        y + outlet.getStepY(),
                        z + outlet.getStepZ(),
                        outlet.getOpposite().ordinal(),
                        source)) {
                    break;
                }
            }
        }
    }

    private void sampleSections(LevelChunk chunk) {
        RandomSource random = level.random;
        ChunkPos pos = chunk.getPos();
        LevelChunkSection[] sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            if (section.hasOnlyAir()) {
                continue;
            }
            int baseY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
            // Fire and blocks are scanned, since random positions would rarely find them
            if (section.maybeHas(IS_SCANNED)) {
                scan(section, pos, baseY);
            }
            if (!section.maybeHas(IS_SAMPLED)) {
                continue;
            }
            for (int s = 0; s < GasProperties.emissionSamples; s++) {
                int fx = random.nextInt(16);
                int fy = random.nextInt(16);
                int fz = random.nextInt(16);
                for (GasSource source : of(GasSource.Kind.FLUID, section.getBlockState(fx, fy, fz))) {
                    emit(pos.getMinBlockX() + fx, baseY + fy + 1, pos.getMinBlockZ() + fz, DOWN, source);
                }
            }
        }
    }

    /** Scans a section. Fire emits in its own cell, and other blocks in the cells around them. */
    private void scan(LevelChunkSection section, ChunkPos pos, int baseY) {
        BlockPos.MutableBlockPos around = new BlockPos.MutableBlockPos();
        for (int fy = 0; fy < 16; fy++) {
            for (int fz = 0; fz < 16; fz++) {
                for (int fx = 0; fx < 16; fx++) {
                    BlockState state = section.getBlockState(fx, fy, fz);
                    if (state.isAir()) {
                        continue;
                    }
                    int x = pos.getMinBlockX() + fx;
                    int y = baseY + fy;
                    int z = pos.getMinBlockZ() + fz;
                    if (state.is(BlockTags.FIRE)) {
                        for (GasSource source : fireSources(around, x, y, z)) {
                            emit(x, y, z, DOWN, source);
                        }
                    }
                    emitAround(x, y, z, of(GasSource.Kind.BLOCK, state));
                    if (!state.hasBlockEntity()) {
                        emitAround(x, y, z, burners(state));
                    }
                }
            }
        }
    }

    public static void forgetKnown() {
        KNOWN.clear();
    }

    static GasSource[] of(GasSource.Kind kind, BlockState state) {
        return KNOWN.computeIfAbsent(kind, key -> new IdentityHashMap<>()).computeIfAbsent(state, key -> {
            if (kind == GasSource.Kind.FLUID && state.getFluidState().isEmpty()) {
                return NONE;
            }
            GasSource[] sources = VolatileApi.sources().stream()
                    .filter(source -> source.kind() == kind
                            && (kind == GasSource.Kind.FLUID
                                    ? source.from().has(state.getFluidState().getType())
                                    : source.from().has(state)))
                    .toArray(GasSource[]::new);
            return sources.length == 0 ? NONE : sources;
        });
    }

    private static GasSource[] burners(BlockState state) {
        return state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT)
                ? of(GasSource.Kind.BURNER, state)
                : NONE;
    }

    private GasSource[] fireSources(BlockPos.MutableBlockPos around, int x, int y, int z) {
        for (Direction direction : Direction.values()) {
            GasSource[] sources = direction == Direction.UP
                    ? NONE
                    : of(
                            GasSource.Kind.FIRE,
                            level.getBlockState(around.set(
                                    x + direction.getStepX(), y + direction.getStepY(), z + direction.getStepZ())));
            if (sources.length > 0) {
                return sources;
            }
        }
        return NONE;
    }

    private GasSource usable(GasSource known) {
        GasSource source = store.today(known);
        return source == null || source.gasId() <= 0 || !skyDimension && source.onlyWithSky() ? null : source;
    }

    private boolean emit(int x, int y, int z, int side, GasSource known) {
        GasSource source = usable(known);
        if (source == null) {
            return false;
        }
        if (Bodies.holds(level, x, z)) {
            return emitFromBody(new BlockPos(x, y, z), side, source);
        }
        return emitHere(x, y, z, side, source);
    }

    /**
     * Emits from a block of a body. The gas appears where the free side of the block is displayed, or where the block
     * itself is displayed if that cell is blocked.
     */
    private boolean emitFromBody(BlockPos outlet, int side, GasSource source) {
        if (!GasWorld.opens(store.kind(outlet.getX(), outlet.getY(), outlet.getZ()), side)) {
            return false;
        }
        return emitShown(store.shown(outlet), Bodies.inWorld(level, outlet.relative(Direction.values()[side])), source);
    }

    /** Emits at a displayed position. The side is rotated with the body. */
    private boolean emitShown(BlockPos at, BlockPos from, GasSource source) {
        int turned = Direction.getNearest(
                        (float) from.getX() - at.getX(), from.getY() - at.getY(), from.getZ() - at.getZ())
                .ordinal();
        return emitHere(at.getX(), at.getY(), at.getZ(), turned, source)
                || emitHere(from.getX(), from.getY(), from.getZ(), turned, source);
    }

    private boolean emitHere(int x, int y, int z, int side, GasSource source) {
        float strength = store.strength(source.when(), x, y, z);
        return strength > 0f
                && emit(x, y, z, side, Math.round(source.volume() * strength), source.heat(), source.gasId());
    }

    /**
     * Emits the volume and returns whether there was space. If the cell is full, the first cell with space above it is
     * used, so that sources keep working in tall rooms.
     */
    private boolean emit(int x, int y, int z, int side, int volume, int heat, int gasId) {
        int kind = store.kind(x, y, z);
        if (!GasWorld.opens(kind, side)) {
            return false;
        }
        int room = cellWithRoom(x, y, z);
        if (room < y && GasWorld.isDuct(kind)) {
            return false;
        }
        if (nearbyGas(store.grid, x >> 4, z >> 4, y) >= GasProperties.chunkGasCap) {
            return true;
        }
        // Below the minimum, emit less often to keep the same average
        float share = volume * (float) period / GasProperties.emissionInterval;
        int pulse = Math.max(MIN_PULSE, Math.round(share));
        if (level.random.nextFloat() >= share / pulse) {
            return true;
        }
        if (room >= y) {
            store.grid.give(
                    x,
                    room,
                    z,
                    gasId,
                    Math.min(pulse, GasProperties.maxAmount - store.grid.cellTotal(x, room, z)),
                    heat);
        }
        return true;
    }

    /** Returns the height of the first cell with space, or a value below y if there is none. */
    private int cellWithRoom(int x, int y, int z) {
        for (int cellY = y; cellY < y + MAX_RISE; cellY++) {
            int kind = store.kind(x, cellY, z);
            if (cellY > y && !GasWorld.opens(kind, DOWN)) {
                break;
            }
            if (store.grid.cellTotal(x, cellY, z) < GasProperties.maxAmount) {
                return cellY;
            }
            if (!GasWorld.opens(kind, UP)) {
                break;
            }
        }
        return y - 1;
    }
}
