package com.volatilelib.mod.core.mc;

import com.volatilelib.mod.core.GasProperties;
import com.volatilelib.mod.core.compat.CreateCompat;
import com.volatilelib.mod.core.platform.Bodies;
import com.volatilelib.mod.core.sim.GasBodies;
import com.volatilelib.mod.core.sim.GasBody;
import com.volatilelib.mod.core.sim.GasGrid;
import com.volatilelib.mod.core.sim.GasSection;
import com.volatilelib.mod.core.sim.GasWorld;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Tracks the bodies near gas and keeps their walls updated in {@link GasBodies}. */
final class GasHulls {
    /** Distance at which the walls are created, before the gas reaches them. */
    private static final int MARGIN = 2;

    /**
     * Doors, trapdoors and gates change without a block update, so they are checked more often. Everything else is read
     * again from time to time.
     */
    private static final int DOOR_TICKS = 5;

    private static final int REREAD_TICKS = 100;

    /** Larger bodies are ignored. */
    private static final int MAX_BLOCKS = 2_000_000;

    private static final int PREPARE = 48;

    private static final int KEEP_TICKS = 20;

    private static final class Hull {
        BlockPos corner;

        GasBody shape;
        long readAt;
        boolean stale;
        boolean stored;
        int seen;
        long keepUntil;
        List<BlockPos> doors = List.of();

        /** Blocks that ignite the gas or are put out by it, and the world cells they are in. */
        List<BlockPos> lighters = List.of();

        List<BlockPos> flames = List.of();
        BlockPos[] lightersAt = {};
        BlockPos[] flamesAt = {};
    }

    private final GasStore store;
    private final ServerLevel level;
    private final GasBodies walls;
    private final Map<UUID, Hull> hulls = new HashMap<>();
    private int pass;

    GasHulls(GasStore store, ServerLevel level, GasGrid grid) {
        this.store = store;
        this.level = level;
        this.walls = new GasBodies(grid, store);
    }

    void tick() {
        pass++;
        eachBody(body -> follow(body, false));
        if (hulls.isEmpty()) {
            return;
        }
        Iterator<Hull> iterator = hulls.values().iterator();
        while (iterator.hasNext()) {
            Hull hull = iterator.next();
            if (hull.seen != pass) {
                lift(hull);
                iterator.remove();
            }
        }
    }

    private void eachBody(Consumer<MovingBody> visitor) {
        Bodies.each(level, visitor::accept);
        CreateCompat.each(level, visitor);
    }

    /** Updates the walls of the nearby bodies immediately. Called before gas is released. */
    void prepare(BlockPos pos) {
        eachBody(body -> {
            if (body.box().inflate(PREPARE).contains(Vec3.atCenterOf(pos))) {
                follow(body, true);
            }
        });
    }

    private void follow(MovingBody body, boolean wanted) {
        long now = level.getGameTime();
        AABB box = body.box();
        Hull hull = hulls.get(body.id());
        if (hull != null) {
            hull.seen = pass;
        }
        if (!wanted && !(hull != null && now < hull.keepUntil) && !gasNear(box)) {
            if (hull != null) {
                lift(hull);
            }
            return;
        }
        if (hull == null) {
            hull = new Hull();
            hull.seen = pass;
            hull.stale = true;
            hull.stored = body.isStored();
            hulls.put(body.id(), hull);
        }
        if (wanted) {
            hull.keepUntil = now + KEEP_TICKS;
        }
        boolean moved = false;
        if (hull.stale || now - hull.readAt >= REREAD_TICKS || now % DOOR_TICKS == 0 && doorMoved(hull, body)) {
            moved = read(hull, body, now);
        }
        if (hull.shape == null) {
            return;
        }
        double[] pose = body.pose(hull.corner);
        if (!hull.shape.isPlaced()) {
            walls.add(hull.shape, pose);
            moved = true;
        } else {
            moved |= walls.move(hull.shape, pose);
        }
        if (moved) {
            hull.lightersAt = shown(hull, pose, hull.lighters);
            hull.flamesAt = shown(hull, pose, hull.flames);
            for (BlockPos lighter : hull.lightersAt) {
                wakeNear(lighter);
            }
            for (BlockPos flame : hull.flamesAt) {
                store.grid.wake(flame.getX(), flame.getY(), flame.getZ());
            }
        }
    }

    private void lift(Hull hull) {
        if (hull.shape != null && hull.shape.isPlaced()) {
            walls.remove(hull.shape);
        }
        hull.lightersAt = hull.flamesAt = new BlockPos[0];
    }

    private boolean gasNear(AABB box) {
        int minY = Mth.floor(box.minY) - MARGIN >> 4;
        int maxY = Mth.floor(box.maxY) + MARGIN >> 4;
        for (int cx = Mth.floor(box.minX) - MARGIN >> 4; cx <= Mth.floor(box.maxX) + MARGIN >> 4; cx++) {
            for (int cz = Mth.floor(box.minZ) - MARGIN >> 4; cz <= Mth.floor(box.maxZ) + MARGIN >> 4; cz++) {
                GasGrid.Column column = store.grid.columns.get(GasGrid.columnKey(cx, cz));
                if (column == null) {
                    continue;
                }
                for (GasSection section : column.sections.values()) {
                    if (section.sy >= minY && section.sy <= maxY) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private void wakeNear(BlockPos pos) {
        int range = Math.max(1, GasProperties.volatility);
        for (BlockPos near :
                BlockPos.betweenClosed(pos.offset(-range, -range, -range), pos.offset(range, range, range))) {
            store.grid.wake(near.getX(), near.getY(), near.getZ());
        }
    }

    private static boolean doorMoved(Hull hull, MovingBody body) {
        for (BlockPos door : hull.doors) {
            if (hull.shape != null
                    && hull.shape.isSolid(
                                    door.getX() - hull.corner.getX(),
                                    door.getY() - hull.corner.getY(),
                                    door.getZ() - hull.corner.getZ())
                            != GasStore.closes(
                                    body.blocks(), door, body.blocks().getBlockState(door))) {
                return true;
            }
        }
        return false;
    }

    private boolean read(Hull hull, MovingBody body, long now) {
        hull.stale = false;
        hull.readAt = now;
        int[] low = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] high = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        List<BlockPos> lighters = new ArrayList<>();
        List<BlockPos> flames = new ArrayList<>();
        List<BlockPos> doors = new ArrayList<>();
        body.eachBlock((x, y, z, state) -> {
            low[0] = Math.min(low[0], x);
            low[1] = Math.min(low[1], y);
            low[2] = Math.min(low[2], z);
            high[0] = Math.max(high[0], x);
            high[1] = Math.max(high[1], y);
            high[2] = Math.max(high[2], z);
            if (GasStore.isIgnitionSource(state)) {
                lighters.add(new BlockPos(x, y, z));
            }
            // Contraption blocks can't be changed by the game
            if (body.isStored() && GasStore.canSmother(state)) {
                flames.add(new BlockPos(x, y, z));
            }
            if (state.hasProperty(BlockStateProperties.OPEN)) {
                doors.add(new BlockPos(x, y, z));
            }
        });
        boolean changed = !lighters.equals(hull.lighters) || !flames.equals(hull.flames);
        hull.lighters = lighters;
        hull.flames = flames;
        hull.doors = doors;
        long blocks =
                low[0] > high[0] ? 0L : (long) (high[0] - low[0] + 1) * (high[1] - low[1] + 1) * (high[2] - low[2] + 1);
        if (blocks == 0L || blocks > MAX_BLOCKS) {
            lift(hull);
            hull.shape = null;
            return true;
        }
        BlockPos corner = new BlockPos(low[0], low[1], low[2]);
        int sizeX = high[0] - low[0] + 1;
        int sizeZ = high[2] - low[2] + 1;
        boolean[] solid = new boolean[(int) blocks];
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        body.eachBlock((x, y, z, state) -> solid[((y - low[1]) * sizeZ + z - low[2]) * sizeX + x - low[0]] =
                GasStore.closes(body.blocks(), at.set(x, y, z), state));
        GasBody old = hull.shape;
        if (old != null && corner.equals(hull.corner) && old.hasBlocks(sizeX, high[1] - low[1] + 1, sizeZ, solid)) {
            return changed;
        }
        GasBody shape = new GasBody(sizeX, high[1] - low[1] + 1, sizeZ, solid);
        if (old != null && old.isPlaced()) {
            BlockPos step = corner.subtract(hull.corner);
            walls.reshape(old, shape, step.getX(), step.getY(), step.getZ());
        }
        hull.shape = shape;
        hull.corner = corner;
        return true;
    }

    void changed(BlockPos pos) {
        for (Hull hull : hulls.values()) {
            if (hull.stored && hull.corner != null && holds(hull, pos, 1)) {
                hull.stale = true;
            }
        }
    }

    private static boolean holds(Hull hull, BlockPos pos, int margin) {
        BlockPos at = pos.subtract(hull.corner);
        GasBody shape = hull.shape;
        return shape != null
                && at.getX() >= -margin
                && at.getY() >= -margin
                && at.getZ() >= -margin
                && at.getX() < shape.sizeX + margin
                && at.getY() < shape.sizeY + margin
                && at.getZ() < shape.sizeZ + margin;
    }

    boolean isEmpty() {
        return walls.isEmpty();
    }

    boolean isWall(int x, int y, int z) {
        return walls.isWall(x, y, z);
    }

    boolean covers(int x, int y, int z) {
        return walls.covers(x, y, z);
    }

    /**
     * Returns the stored position of the body block displayed in this cell, or null. Only includes bodies near gas.
     */
    @Nullable
    BlockPos blockAt(int x, int y, int z) {
        for (Hull hull : hulls.values()) {
            int at = !hull.stored || hull.shape == null ? -1 : hull.shape.at(x, y, z);
            if (at >= 0) {
                BlockPos pos = hull.corner.offset(
                        at % hull.shape.sizeX,
                        at / hull.shape.sizeX / hull.shape.sizeZ,
                        at / hull.shape.sizeX % hull.shape.sizeZ);
                if (!level.getBlockState(pos).isAir()) {
                    return pos;
                }
            }
        }
        return null;
    }

    private BlockPos[] shown(Hull hull, double[] pose, List<BlockPos> blocks) {
        BlockPos[] at = new BlockPos[blocks.size()];
        for (int i = 0; i < at.length; i++) {
            BlockPos step = blocks.get(i).subtract(hull.corner);
            at[i] = openNear(MovingBody.at(pose, step.getX() + 0.5, step.getY() + 0.5, step.getZ() + 0.5));
        }
        return at;
    }

    /** Returns the nearest free cell to a point, on the same side of the walls. */
    BlockPos openNear(Vec3 point) {
        BlockPos cell = BlockPos.containing(point);
        if (!isWall(cell.getX(), cell.getY(), cell.getZ())) {
            return cell;
        }
        BlockPos best = cell;
        double least = 1.45 * 1.45;
        for (BlockPos near : BlockPos.betweenClosed(cell.offset(-1, -1, -1), cell.offset(1, 1, 1))) {
            double distance = near.distToCenterSqr(point);
            if (distance < least && store.kind(near.getX(), near.getY(), near.getZ()) != GasWorld.BLOCKED) {
                least = distance;
                best = near.immutable();
            }
        }
        return best;
    }

    boolean lighterNear(int x, int y, int z, int range) {
        for (Hull hull : hulls.values()) {
            for (BlockPos at : hull.lightersAt) {
                if (Math.abs(at.getX() - x) <= range
                        && Math.abs(at.getY() - y) <= range
                        && Math.abs(at.getZ() - z) <= range) {
                    return true;
                }
            }
        }
        return false;
    }

    void eachFlame(int x, int y, int z, Consumer<BlockPos> action) {
        for (Hull hull : hulls.values()) {
            for (int i = 0; i < hull.flamesAt.length; i++) {
                BlockPos at = hull.flamesAt[i];
                if (at.getX() == x && at.getY() == y && at.getZ() == z) {
                    action.accept(hull.flames.get(i));
                }
            }
        }
    }
}
