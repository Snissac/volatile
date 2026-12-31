package com.volatilelib.mod.api;

import com.volatilelib.mod.core.GasProperties;
import com.volatilelib.mod.core.mc.DayClimate;
import com.volatilelib.mod.core.mc.GasSources;
import com.volatilelib.mod.core.mc.GasStore;
import com.volatilelib.mod.core.platform.Bodies;
import com.volatilelib.mod.core.platform.Platform;
import com.volatilelib.mod.core.sim.GasRegistry;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.DoubleSupplier;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

/**
 * The main class of the API.
 *
 * <p>Register gases in the constructor of your mod:
 *
 * <pre>{@code
 * VolatileApi.register(GasType.builder("mymod:purple_gas")
 *         .name("Purple Gas")
 *         .look(GasLook.of(0.62f, 0.2f, 0.82f, 0.5f))
 *         .density(1.2f).unbreathable().filterable()
 *         .canister()
 *         .build());
 * }</pre>
 *
 * <p>The block, the canister item and their models are created automatically. Gases can't be registered later, but
 * sources, reactions, ducts and the values of gases can also be changed by datapacks.
 *
 * <p>Methods that take a {@code ServerLevel} must be called on the server thread. On the client, use
 * {@link GasClientApi}.
 *
 * <p>To move gas between blocks, tanks and machines, get a {@link GasHandler} from {@link #cell}, {@link GasTank} or
 * {@link GasCapabilities} and call {@link GasHandler#move}. Blocks that only release gas can use {@link #emit}.
 *
 * <p>If Sable is installed, positions of blocks on a body are converted to the place where the block is displayed.
 * Bodies move, so don't store the result of {@link #cell}.
 */
public final class VolatileApi {
    /** Mods are loaded in parallel. */
    private static final List<GasSource> SOURCES = new CopyOnWriteArrayList<>();

    private static final List<GasReaction> REACTIONS = new CopyOnWriteArrayList<>();
    private static final List<GasDuct> DUCTS = new CopyOnWriteArrayList<>();
    private static final Map<String, DoubleSupplier> SETTINGS = new ConcurrentHashMap<>();
    private static volatile List<GasSource> sources = List.of();
    private static volatile List<GasReaction> reactions = List.of();
    private static volatile List<GasDuct> ducts = List.of();
    private static volatile GasClimate climate = new DayClimate();
    private static volatile GasWind wind;
    private static final List<LocalHeat> LOCAL_HEAT = new CopyOnWriteArrayList<>();
    private static final List<GasProtection> PROTECTIONS = new CopyOnWriteArrayList<>();

    /** Largest radius of {@link #nearestGas}, in blocks. The search scans a cube, so large values are expensive. */
    public static final int MAX_SEARCH_RADIUS = 16;

    private VolatileApi() {}

    /** Registers a gas, its block and, if enabled, its canister and fluid. They use the namespace of the gas. */
    public static RegisteredGas register(GasType gas) {
        return GasRegistrar.add(checkName(gas.id()), gas, gas.hasCanister());
    }

    /** Registers a gas whose properties change during the game. See {@link GasBehavior}. */
    public static RegisteredGas register(String name, GasBehavior behavior) {
        return GasRegistrar.add(checkName(name), behavior, false);
    }

    private static String checkName(String name) {
        if (name.indexOf(':') < 1 || ResourceLocation.tryParse(name) == null) {
            throw new IllegalArgumentException(
                    "An id must look like \"mymod:my_gas\" (lowercase), got \"" + name + "\"");
        }
        return name;
    }

    /** Registers a source of gas. */
    public static void registerSource(GasSource source) {
        GasRegistry.checkOpen();
        SOURCES.add(source);
        sources = List.copyOf(SOURCES);
    }

    /** Returns all sources, including those of datapacks. */
    public static List<GasSource> sources() {
        return sources;
    }

    /** Registers a reaction of gas with blocks. */
    public static void registerReaction(GasReaction reaction) {
        GasRegistry.checkOpen();
        REACTIONS.add(reaction);
        reactions = List.copyOf(REACTIONS);
    }

    /** Returns all reactions, including those of datapacks. */
    public static List<GasReaction> reactions() {
        return reactions;
    }

    /** Registers a hollow block that gas can go through. */
    public static void registerDuct(GasDuct duct) {
        GasRegistry.checkOpen();
        DUCTS.add(duct);
        ducts = List.copyOf(DUCTS);
    }

    /** Returns all ducts, including those of datapacks. */
    public static List<GasDuct> ducts() {
        return ducts;
    }

    /**
     * Registers a number that datapacks can refer to by name, such as a config value:
     * {@code "day_chance": "mymod:mist_chance"}.
     */
    public static void registerSetting(String name, DoubleSupplier value) {
        GasRegistry.checkOpen();
        if (SETTINGS.putIfAbsent(checkName(name), value) != null) {
            throw new IllegalArgumentException("Setting registered twice: " + name);
        }
    }

    /** Returns the setting with this name, or null. */
    @Nullable
    static DoubleSupplier setting(String name) {
        return SETTINGS.get(name);
    }

    /** Replaces the rules of datapacks. Rules registered by mods are kept. */
    static void useDataRules(List<GasSource> dataSources, List<GasReaction> dataReactions, List<GasDuct> dataDucts) {
        ducts = join(DUCTS, dataDucts);
        sources = join(SOURCES, dataSources);
        reactions = join(REACTIONS, dataReactions);
    }

    private static <T> List<T> join(List<T> first, List<T> second) {
        List<T> all = new ArrayList<>(first);
        all.addAll(second);
        return List.copyOf(all);
    }

    /** Registers a protection against gas. */
    public static void registerProtection(GasProtection protection) {
        GasRegistry.checkOpen();
        PROTECTIONS.add(protection);
    }

    /** Returns the registered protections. */
    public static List<GasProtection> protections() {
        return Collections.unmodifiableList(PROTECTIONS);
    }

    /** Replaces the climate. The last call wins. */
    public static void useClimate(GasClimate newClimate) {
        climate = Objects.requireNonNull(newClimate);
    }

    /** Returns the climate in use. */
    public static GasClimate climate() {
        return climate;
    }

    /** Sets the wind that moves gas. The last call wins, and null disables the wind. */
    public static void useWind(@Nullable GasWind newWind) {
        wind = newWind;
    }

    /** Returns the current wind, or null if there is none. */
    @Nullable
    public static GasWind wind() {
        return wind;
    }

    /**
     * Returns the wind at this position in blocks per second, multiplied by the {@code windStrength} config. Shelter is
     * not checked.
     */
    public static Vec3 windAt(ServerLevel level, BlockPos pos) {
        pos = Bodies.inWorld(level, pos);
        return GasStore.of(level).windOf(pos.getX(), pos.getY(), pos.getZ());
    }

    /**
     * Returns the air at this position. The client doesn't know the world seed, so the daily variation is not included
     * there.
     */
    public static GasAir airAt(Level level, BlockPos pos) {
        pos = Bodies.inWorld(level, pos);
        return climate.at(level, pos, level.getBrightness(LightLayer.SKY, pos) / 15f);
    }

    /** Returns the temperature at this position in degrees Celsius, including local heat and the heat of gas. */
    public static float celsiusAt(ServerLevel level, BlockPos pos) {
        BlockPos shown = GasStore.of(level).shown(pos);
        float celsius = airAt(level, pos).celsius()
                + GasReader.heat(GasStore.of(level).grid, shown.getX(), shown.getY(), shown.getZ());
        for (LocalHeat heat : LOCAL_HEAT) {
            celsius += heat.at(level, pos);
        }
        return celsius;
    }

    /**
     * Returns how many degrees the gas at this position adds to the temperature felt by a player, up to the
     * {@code maxFeltHeat} config. The heat is scaled by the share of the block that the gas fills.
     *
     * <p>This method doesn't use the climate or local heat, so temperature mods can safely call it from their own
     * calculation.
     */
    public static float gasHeatAt(ServerLevel level, BlockPos pos) {
        pos = GasStore.of(level).shown(pos);
        return Math.min(
                GasProperties.maxFeltHeat, GasReader.heat(GasStore.of(level).grid, pos.getX(), pos.getY(), pos.getZ()));
    }

    /** Registers a local heat for {@link #celsiusAt}. It doesn't affect the simulation. */
    public static void addLocalHeat(LocalHeat heat) {
        LOCAL_HEAT.add(Objects.requireNonNull(heat));
    }

    /** Returns all registered gases, ordered by id. Empty until the registry closes. */
    public static List<RegisteredGas> gases() {
        return GasRegistrar.all();
    }

    /** Returns the gases at this position, or {@link GasReading#CLEAN} if there are none. */
    public static GasReading gasesAt(ServerLevel level, BlockPos pos) {
        pos = GasStore.of(level).shown(pos);
        return GasReader.read(GasStore.of(level).grid, pos.getX(), pos.getY(), pos.getZ());
    }

    /**
     * Returns the nearest gas that matches the condition. Walls are ignored.
     *
     * <pre>{@code
     * nearestGas(level, pos, 6, hit -> hit.gas().behavior().flammable() && hit.gas().fraction() >= 0.1f)
     * }</pre>
     *
     * <p>Machines that search continuously should do it every few ticks.
     */
    public static Optional<GasHit> nearestGas(
            ServerLevel level, BlockPos center, int radius, Predicate<GasHit> condition) {
        checkRadius(radius);
        return GasReader.nearest(GasStore.of(level).grid, Bodies.inWorld(level, center), radius, condition);
    }

    /**
     * Returns the total of each gas in a box, with its mean temperature. Both corners are included, and unloaded chunks
     * are skipped.
     */
    public static List<GasStack> gasIn(ServerLevel level, BlockPos from, BlockPos to) {
        // Move the whole box to where its center is displayed, without rotating it
        BlockPos middle = new BlockPos(
                (from.getX() + to.getX()) >> 1, (from.getY() + to.getY()) >> 1, (from.getZ() + to.getZ()) >> 1);
        BlockPos moved = Bodies.inWorld(level, middle).subtract(middle);
        return GasReader.sum(GasStore.of(level).grid, from.offset(moved), to.offset(moved));
    }

    /** Returns the total of each gas in a chunk. */
    public static List<GasStack> gasIn(ServerLevel level, ChunkPos chunk) {
        chunk = new ChunkPos(Bodies.inWorld(level, chunk.getMiddleBlockPosition(0)));
        return gasIn(
                level,
                new BlockPos(chunk.getMinBlockX(), level.getMinBuildHeight(), chunk.getMinBlockZ()),
                new BlockPos(chunk.getMaxBlockX(), level.getMaxBuildHeight(), chunk.getMaxBlockZ()));
    }

    /** Returns the volume that fills a block at normal pressure. 1000 by default, but players can change it. */
    public static int blockCapacity() {
        return GasProperties.maxAmount;
    }

    /** Returns a block of the world as a gas handler that fills up to normal pressure. */
    public static GasHandler cell(ServerLevel level, BlockPos pos) {
        return cell(level, pos, 1f);
    }

    /**
     * Returns a block of the world as a gas handler that fills up to {@code maxPressure}. Gas above 1 pushes to the
     * sides and leaks through any opening.
     */
    public static GasHandler cell(ServerLevel level, BlockPos pos, float maxPressure) {
        pos = GasStore.of(level).shown(pos);
        return cell(GasStore.of(level), pos.getX(), pos.getY(), pos.getZ(), maxPressure);
    }

    private static GasCell cell(GasStore store, int x, int y, int z, float maxPressure) {
        return new GasCell(store.grid, store, x, y, z, maxPressure);
    }

    /**
     * Moves gas one step along a path and returns how much moved. Up to {@code amount} of each block goes to the next
     * one. Stops at the first block that gas can't cross. Meant to be called every few ticks, as fans do.
     */
    public static int push(ServerLevel level, List<BlockPos> path, int amount) {
        int moved = 0;
        for (int i = path.size() - 2; i >= 0; i--) {
            GasHandler from = cell(level, path.get(i));
            if (from.total() > 0) {
                moved += GasHandler.move(from, cell(level, path.get(i + 1)), amount);
            }
        }
        return moved;
    }

    /**
     * Releases gas from a block and returns how much was released. When the block is full, the gas goes into the blocks
     * above. Nothing is released if there is too much gas nearby.
     *
     * <p>Amounts under about 30 disappear in clean air. Collect them in a {@link GasTank} first.
     */
    public static int emit(ServerLevel level, BlockPos pos, GasStack stack) {
        GasStore store = GasStore.of(level);
        // Put the rest in the blocks above
        if (stack.amount() > GasProperties.maxAmount) {
            store.prepare(Bodies.inWorld(level, pos));
        }
        pos = store.shown(pos);
        if (GasSources.nearbyGas(store.grid, pos.getX() >> 4, pos.getZ() >> 4, pos.getY())
                >= GasProperties.chunkGasCap) {
            return 0;
        }
        int left = stack.amount();
        for (int rise = 0; rise < GasSources.MAX_RISE && left > 0; rise++) {
            GasCell cell = cell(store, pos.getX(), pos.getY() + rise, pos.getZ(), 1f);
            if (!cell.isOpen()) {
                break;
            }
            left -= cell.insert(stack.withAmount(left), false);
        }
        return stack.amount() - left;
    }

    static void checkRadius(int radius) {
        if (radius < 0 || radius > MAX_SEARCH_RADIUS) {
            throw new IllegalArgumentException(
                    "nearestGas: radius must be between 0 and " + MAX_SEARCH_RADIUS + ", got " + radius);
        }
    }

    /** Returns the id of the block of a gas. */
    public static ResourceLocation blockId(int gasId) {
        return Platform.id(GasRegistry.name(gasId));
    }
}
