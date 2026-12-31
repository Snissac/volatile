package com.volatilelib.mod.core.sim;

import static com.volatilelib.mod.core.sim.CellPos.DX;
import static com.volatilelib.mod.core.sim.CellPos.DY;
import static com.volatilelib.mod.core.sim.CellPos.DZ;
import static com.volatilelib.mod.core.sim.CellPos.NONE;
import static com.volatilelib.mod.core.sim.CellPos.UP;

import com.volatilelib.mod.core.GasProperties;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;

/**
 * The bodies that affect the gas of a level.
 *
 * <p>Gas always stays in the world grid. The walls of a body block the cells where they are displayed, gas inside a
 * room moves with the body, and gas in front of a wall is pushed. The total volume doesn't change.
 */
public final class GasBodies {
    /** The gas in a body is rotated after its corners turned this far, in blocks. */
    private static final double TURN = 0.5;

    /** How far gas is pushed in a straight line, and how many cells the search for free space visits. */
    private static final int PUSH_REACH = 4;

    private static final int SEARCH_CELLS = 4096;

    private static final int[][] NEAR = near(3);

    /** Number of bodies that cover each cell of a section. Bodies that touch may cover the same cell. */
    private static final class Walls {
        final byte[] count = new byte[4096];
        int total;
    }

    private final GasGrid grid;
    private final GasWorld world;
    private final Long2ObjectOpenHashMap<Walls> walls = new Long2ObjectOpenHashMap<>();
    private final List<GasBody> placed = new ArrayList<>();

    private Walls cached;
    private long cachedAt = Long.MIN_VALUE;

    /** Gases being moved, outside the grid. {@code next} links those of the same cell. */
    private int entries;

    private int[] gas = new int[64];
    private int[] volume = new int[64];
    private int[] heat = new int[64];
    private byte[] flags = new byte[64];
    private int[] next = new int[64];

    private final Long2IntOpenHashMap indexOf = new Long2IntOpenHashMap();
    private final IntArrayList leftovers = new IntArrayList();
    private final LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
    private final LongOpenHashSet seen = new LongOpenHashSet();
    private final int[] from = new int[3];
    private final int[] to = new int[3];
    private final double[] motion = new double[3];

    public GasBodies(GasGrid grid, GasWorld world) {
        this.grid = grid;
        this.world = world;
        indexOf.defaultReturnValue(-1);
    }

    private static int[][] near(int reach) {
        List<int[]> found = new ArrayList<>();
        for (int x = -reach; x <= reach; x++) {
            for (int y = -reach; y <= reach; y++) {
                for (int z = -reach; z <= reach; z++) {
                    found.add(new int[] {x, y, z});
                }
            }
        }
        found.sort(Comparator.comparingInt(
                offset -> offset[0] * offset[0] + offset[1] * offset[1] + offset[2] * offset[2]));
        return found.toArray(new int[0][]);
    }

    public boolean isEmpty() {
        return placed.isEmpty();
    }

    public List<GasBody> placed() {
        return placed;
    }

    public boolean isWall(int x, int y, int z) {
        if (walls.isEmpty()) {
            return false;
        }
        long key = CellPos.pack(x >> 4, y >> 4, z >> 4);
        if (key != cachedAt) {
            cached = walls.get(key);
            cachedAt = key;
        }
        return cached != null && cached.count[GasSection.index(x, y, z)] > 0;
    }

    /** Returns whether a body covers a higher cell of the same column. */
    public boolean covers(int x, int y, int z) {
        for (int i = 0; i < placed.size(); i++) {
            if (placed.get(i).covers(x, y, z)) {
                return true;
            }
        }
        return false;
    }

    /** Adds a body that came near gas or was just assembled. */
    public void add(GasBody body, double[] pose) {
        body.place(pose);
        body.turnedAt = pose;
        placed.add(body);
        count(body.walls, 1);
        entries = 0;
        push(body, false, clearWalls(body, false));
    }

    public void remove(GasBody body) {
        placed.remove(body);
        count(body.walls, -1);
        wakeOpened(body.walls);
        body.pose = null;
    }

    /**
     * Replaces a body after its blocks changed. {@code dx}, {@code dy} and {@code dz} are the offset between the
     * corners of the two boxes.
     */
    public void reshape(GasBody old, GasBody body, int dx, int dy, int dz) {
        double[] pose = GasBody.shifted(old.pose, dx, dy, dz);
        placed.remove(old);
        count(old.walls, -1);
        add(body, pose);
        body.turnedAt = GasBody.shifted(old.turnedAt, dx, dy, dz);
        wakeOpened(old.walls);
        old.pose = null;
    }

    /** Moves a body and the gas inside it. Returns false if no cell changed. */
    public boolean move(GasBody body, double[] pose) {
        if (body.isStill(pose)) {
            return false;
        }
        body.middle(body.pose, from);
        body.middle(pose, to);
        boolean turns = body.turned(body.turnedAt, pose) >= TURN;
        double[] turnedAt = body.turnedAt;
        if (turns) {
            body.turnedAt = pose;
        }
        if (!body.place(pose)) {
            return false;
        }
        count(body.oldWalls, -1);
        count(body.walls, 1);
        entries = 0;

        int insideNow = body.inside.size();
        int[] content = new int[insideNow];
        Arrays.fill(content, -1);
        indexOf.clear();
        for (int i = 0; i < insideNow; i++) {
            indexOf.put(body.inside.getLong(i), i);
        }

        // Gas in the rooms moves with the body
        leftovers.clear();
        int insideBefore = body.oldInside.size();
        int[] heads = new int[insideBefore];
        for (int i = 0; i < insideBefore; i++) {
            long cell = body.oldInside.getLong(i);
            heads[i] = lift(cell);
            if (heads[i] < 0) {
                continue;
            }
            int target = indexOf.get(destination(turnedAt, turns ? pose : turnedAt, cell));
            if (target >= 0
                    && content[target] < 0
                    && body.roomOf(body.insideAt.getInt(target)) == body.roomOf(body.oldInsideAt.getInt(i))) {
                content[target] = heads[i];
            } else {
                leftovers.add(i);
            }
        }
        boolean fast =
                Math.max(Math.abs(to[0] - from[0]), Math.max(Math.abs(to[1] - from[1]), Math.abs(to[2] - from[2]))) > 1;
        List<long[]> pushed = clearWalls(body, true);
        for (int i = 0; i < leftovers.size(); i++) {
            int at = leftovers.getInt(i);
            long cell = body.oldInside.getLong(at);
            if (!settle(
                    body,
                    content,
                    heads[at],
                    destination(turnedAt, turns ? pose : turnedAt, cell),
                    body.roomOf(body.oldInsideAt.getInt(at)))) {
                // No cell of the room is free, which happens in rotated gaps of one block
                pushed.add(new long[] {destination(turnedAt, turns ? pose : turnedAt, cell), heads[at]});
            }
        }
        // At more than one block per tick, gas could end up inside the body without crossing a wall
        if (fast) {
            for (int i = 0; i < insideNow; i++) {
                long cell = body.inside.getLong(i);
                if (body.roomBefore(CellPos.unpackX(cell), CellPos.unpackY(cell), CellPos.unpackZ(cell)) == 0) {
                    int head = lift(cell);
                    if (head >= 0) {
                        pushed.add(new long[] {cell, head});
                    }
                }
            }
        }

        for (int i = 0; i < insideBefore; i++) {
            long cell = body.oldInside.getLong(i);
            if (heads[i] >= 0 && indexOf.get(cell) < 0) {
                carry(cell, -1);
            }
        }
        for (int i = 0; i < insideNow; i++) {
            long cell = body.inside.getLong(i);
            // Cells that are now inside keep their gas
            if (content[i] >= 0
                    || fast
                    || body.roomBefore(CellPos.unpackX(cell), CellPos.unpackY(cell), CellPos.unpackZ(cell)) > 0) {
                carry(cell, content[i]);
            }
        }
        push(body, true, pushed);
        wakeOpened(body.oldWalls);
        return true;
    }

    private void count(LongArrayList cells, int change) {
        cachedAt = Long.MIN_VALUE;
        for (int i = 0; i < cells.size(); i++) {
            long cell = cells.getLong(i);
            int x = CellPos.unpackX(cell);
            int y = CellPos.unpackY(cell);
            int z = CellPos.unpackZ(cell);
            long key = CellPos.pack(x >> 4, y >> 4, z >> 4);
            Walls section = walls.get(key);
            if (section == null) {
                section = new Walls();
                walls.put(key, section);
            }
            section.count[GasSection.index(x, y, z)] += change;
            section.total += change;
            if (section.total == 0) {
                walls.remove(key);
            }
        }
    }

    private void wakeOpened(LongArrayList cells) {
        for (int i = 0; i < cells.size(); i++) {
            long cell = cells.getLong(i);
            int x = CellPos.unpackX(cell);
            int y = CellPos.unpackY(cell);
            int z = CellPos.unpackZ(cell);
            if (!isWall(x, y, z)) {
                grid.wakeAround(x, y, z);
            }
        }
    }

    private long destination(double[] turnedFrom, double[] turnedTo, long cell) {
        int x = CellPos.unpackX(cell) - from[0];
        int y = CellPos.unpackY(cell) - from[1];
        int z = CellPos.unpackZ(cell) - from[2];
        if (turnedFrom != turnedTo) {
            // Without scale, the inverse of the rotation is its transpose
            double lx = turnedFrom[0] * x + turnedFrom[4] * y + turnedFrom[8] * z;
            double ly = turnedFrom[1] * x + turnedFrom[5] * y + turnedFrom[9] * z;
            double lz = turnedFrom[2] * x + turnedFrom[6] * y + turnedFrom[10] * z;
            x = (int) Math.round(turnedTo[0] * lx + turnedTo[1] * ly + turnedTo[2] * lz);
            y = (int) Math.round(turnedTo[4] * lx + turnedTo[5] * ly + turnedTo[6] * lz);
            z = (int) Math.round(turnedTo[8] * lx + turnedTo[9] * ly + turnedTo[10] * lz);
        }
        return CellPos.pack(to[0] + x, to[1] + y, to[2] + z);
    }

    /**
     * Moves gas whose destination is blocked to the nearest free cell of the room, or splits it between the cells that
     * have the same gas.
     */
    private boolean settle(GasBody body, int[] content, int head, long cell, int room) {
        int x = CellPos.unpackX(cell);
        int y = CellPos.unpackY(cell);
        int z = CellPos.unpackZ(cell);
        int closest = -1;
        for (int[] offset : NEAR) {
            int target = indexOf.get(CellPos.pack(x + offset[0], y + offset[1], z + offset[2]));
            if (target < 0 || body.roomOf(body.insideAt.getInt(target)) != room) {
                continue;
            }
            if (content[target] < 0) {
                content[target] = head;
                return true;
            }
            closest = closest < 0 ? target : closest;
        }
        for (int i = 0; closest < 0 && i < content.length; i++) {
            closest = body.roomOf(body.insideAt.getInt(i)) == room ? i : -1;
        }
        if (closest < 0) {
            return false;
        }
        for (int e = head; e >= 0; ) {
            int following = next[e];
            share(body, content, e, room, closest);
            e = following;
        }
        return true;
    }

    private void share(GasBody body, int[] content, int entry, int room, int closest) {
        int sharing = 0;
        for (int i = 0; i < content.length; i++) {
            sharing += body.roomOf(body.insideAt.getInt(i)) == room && find(content[i], gas[entry]) >= 0 ? 1 : 0;
        }
        if (sharing == 0) {
            next[entry] = content[closest];
            content[closest] = entry;
            return;
        }
        int left = volume[entry];
        for (int i = 0; i < content.length && left > 0; i++) {
            int same = body.roomOf(body.insideAt.getInt(i)) == room ? find(content[i], gas[entry]) : -1;
            if (same < 0) {
                continue;
            }
            int part = (left + sharing - 1) / sharing--;
            heat[same] = (int) (((long) volume[same] * heat[same] + (long) part * heat[entry]) / (volume[same] + part));
            volume[same] += part;
            flags[same] |= flags[entry];
            left -= part;
        }
    }

    /** Removes the gas from cells that are now walls. If {@code moved}, the gas in the rooms was already moved. */
    private List<long[]> clearWalls(GasBody body, boolean moved) {
        List<long[]> pushed = new ArrayList<>();
        for (int i = 0; i < body.walls.size(); i++) {
            long cell = body.walls.getLong(i);
            int x = CellPos.unpackX(cell);
            int y = CellPos.unpackY(cell);
            int z = CellPos.unpackZ(cell);
            GasSection section = grid.section(x, y, z);
            if (section == null || section.slot(x, y, z) < 0 || moved && body.roomBefore(x, y, z) > 0) {
                continue;
            }
            int head = lift(cell);
            put(cell, -1);
            if (head >= 0) {
                pushed.add(new long[] {cell, head});
            }
        }
        return pushed;
    }

    /**
     * Pushes gas to the cell ahead. If there is no space, it goes to the nearest cells with space around the body, so
     * that it isn't compressed in front of it.
     *
     * <p>If {@code moved}, gas from outside can't enter the rooms.
     */
    private void push(GasBody body, boolean moved, List<long[]> pushed) {
        queue.clear();
        seen.clear();
        for (long[] one : pushed) {
            int x = CellPos.unpackX(one[0]);
            int y = CellPos.unpackY(one[0]);
            int z = CellPos.unpackZ(one[0]);
            int dir = -1;
            if (moved) {
                body.motion(x, y, z, motion);
                dir = main(motion);
            }
            long target = ahead(body, x, y, z, dir);
            if (target != NONE) {
                one[1] = pour(target, (int) one[1], roomAt(target));
            }
            if (one[1] >= 0 && seen.add(one[0])) {
                queue.enqueue(one[0]);
            }
        }
        int at = 0;
        long open = NONE;
        while (true) {
            while (at < pushed.size() && pushed.get(at)[1] < 0) {
                at++;
            }
            if (at == pushed.size()) {
                return;
            }
            if (queue.isEmpty() || seen.size() >= SEARCH_CELLS) {
                break;
            }
            long cell = queue.dequeueLong();
            for (int d = 0; d < 6; d++) {
                // Up first, as with displaced gas
                int dir = d == 0 ? UP : d == UP ? 0 : d;
                int x = CellPos.unpackX(cell) + DX[dir];
                int y = CellPos.unpackY(cell) + DY[dir];
                int z = CellPos.unpackZ(cell) + DZ[dir];
                long key = CellPos.pack(x, y, z);
                if (!seen.add(key)) {
                    continue;
                }
                if (isWall(x, y, z)) {
                    queue.enqueue(key);
                } else if (GasWorld.holdsGas(world.kind(x, y, z)) && !(moved && body.roomIn(x, y, z) > 0)) {
                    queue.enqueue(key);
                    open = open == NONE ? key : open;
                    int room = roomAt(key);
                    for (int i = at; i < pushed.size() && room > 0; i++) {
                        long[] one = pushed.get(i);
                        one[1] = pour(key, (int) one[1], room);
                        room = roomAt(key);
                    }
                }
            }
        }
        if (open == NONE && moved) {
            push(body, false, pushed);
            return;
        }
        // No space left, so the gas is compressed. It is only lost if there are no free cells at all
        for (long[] one : pushed) {
            if (open != NONE) {
                pour(open, (int) one[1], Integer.MAX_VALUE);
                continue;
            }
            for (int e = (int) one[1]; e >= 0; e = next[e]) {
                world.dissipated(
                        CellPos.unpackX(one[0]),
                        CellPos.unpackY(one[0]),
                        CellPos.unpackZ(one[0]),
                        gas[e],
                        volume[e],
                        GasWorld.LOST_TO_AIR);
            }
        }
    }

    private int roomAt(long cell) {
        return GasProperties.maxAmount
                - grid.cellTotal(CellPos.unpackX(cell), CellPos.unpackY(cell), CellPos.unpackZ(cell));
    }

    /** Adds up to {@code room} of the gases to a cell and returns the rest. */
    private int pour(long cell, int head, int room) {
        int x = CellPos.unpackX(cell);
        int y = CellPos.unpackY(cell);
        int z = CellPos.unpackZ(cell);
        while (head >= 0 && room > 0) {
            int part = Math.min(room, volume[head]);
            grid.give(x, y, z, gas[head], part, heat[head]);
            if (flags[head] != 0) {
                GasSection section = grid.section(x, y, z);
                section.flags[section.slotOf(GasSection.index(x, y, z), gas[head])] |= flags[head];
            }
            room -= part;
            volume[head] -= part;
            head = volume[head] > 0 ? head : next[head];
        }
        return head;
    }

    private static int main(double[] motion) {
        int axis = Math.abs(motion[1]) >= Math.abs(motion[0]) && Math.abs(motion[1]) >= Math.abs(motion[2])
                ? 1
                : Math.abs(motion[0]) >= Math.abs(motion[2]) ? 0 : 2;
        if (Math.abs(motion[axis]) < 1e-3) {
            return -1;
        }
        boolean positive = motion[axis] > 0;
        return axis == 1 ? positive ? 1 : 0 : axis == 2 ? positive ? 3 : 2 : positive ? 5 : 4;
    }

    private long ahead(GasBody body, int x, int y, int z, int dir) {
        for (int step = 1; dir >= 0 && step <= PUSH_REACH; step++) {
            int cx = x + DX[dir] * step;
            int cy = y + DY[dir] * step;
            int cz = z + DZ[dir] * step;
            if (isWall(cx, cy, cz)) {
                continue;
            }
            return GasWorld.holdsGas(world.kind(cx, cy, cz)) && body.roomIn(cx, cy, cz) == 0
                    ? CellPos.pack(cx, cy, cz)
                    : NONE;
        }
        return NONE;
    }

    private int find(int head, int gasId) {
        int e = head;
        while (e >= 0 && gas[e] != gasId) {
            e = next[e];
        }
        return e;
    }

    /** Copies the gases of a cell, or returns -1 if it is empty. */
    private int lift(long cell) {
        int x = CellPos.unpackX(cell);
        int y = CellPos.unpackY(cell);
        int z = CellPos.unpackZ(cell);
        GasSection section = grid.section(x, y, z);
        int head = -1;
        for (int s = section == null ? -1 : section.slot(x, y, z); s >= 0; s = section.next[s]) {
            int total = section.amount[s] + section.pending[s];
            if (total <= 0) {
                continue;
            }
            if (entries == gas.length) {
                int size = entries * 2;
                gas = Arrays.copyOf(gas, size);
                volume = Arrays.copyOf(volume, size);
                heat = Arrays.copyOf(heat, size);
                flags = Arrays.copyOf(flags, size);
                next = Arrays.copyOf(next, size);
            }
            gas[entries] = section.gas[s];
            volume[entries] = total;
            heat[entries] = (int) Math.max(0L, Math.min(GasSection.MAX_HEAT, section.energy(s) / total));
            flags[entries] = section.flags[s];
            next[entries] = head;
            head = entries++;
            // The flame block stays in place
            if ((section.flags[s] & GasSection.BURNING) != 0) {
                world.removeFire(x, y + 1, z);
            }
        }
        return head;
    }

    /** Like {@link #put}, but marks the cell as moved by a body, so the client skips the transition. */
    private void carry(long cell, int head) {
        int x = CellPos.unpackX(cell);
        int y = CellPos.unpackY(cell);
        int z = CellPos.unpackZ(cell);
        // Keep empty sections until the clients are updated
        GasSection before = grid.section(x, y, z);
        put(cell, head);
        markCarried(before, GasSection.index(x, y, z));
        markCarried(grid.section(x, y, z), GasSection.index(x, y, z));
    }

    private static void markCarried(GasSection section, int cell) {
        if (section != null && section.dirty.get(cell)) {
            section.carried = section.carried == null ? new BitSet(4096) : section.carried;
            section.carried.set(cell);
        }
    }

    /** Replaces the gases of a cell. Unchanged gases are not woken up. */
    private void put(long cell, int head) {
        int x = CellPos.unpackX(cell);
        int y = CellPos.unpackY(cell);
        int z = CellPos.unpackZ(cell);
        int index = GasSection.index(x, y, z);
        GasSection section = grid.section(x, y, z);
        for (int s = section == null ? -1 : section.slotAt(index); s >= 0; ) {
            if (find(head, section.gas[s]) >= 0) {
                s = section.next[s];
                continue;
            }
            grid.remove(section, s, x, y, z);
            section = grid.section(x, y, z);
            s = section == null ? -1 : section.slotAt(index);
        }
        for (int e = head; e >= 0; e = next[e]) {
            section = grid.section(x, y, z);
            int s = section == null ? -1 : section.slotOf(index, gas[e]);
            if (s < 0) {
                grid.add(x, y, z, gas[e], volume[e], heat[e]);
                section = grid.section(x, y, z);
                section.flags[section.slotOf(index, gas[e])] = flags[e];
                continue;
            }
            int before = section.amount[s] + section.pending[s];
            boolean changed = Math.abs(before - volume[e]) > GasProperties.maxAmount / 30
                    || volume[e] > GasProperties.maxAmount
                    || section.heat[s] != heat[e];
            section.amount[s] = volume[e];
            section.pending[s] = 0;
            section.heat[s] = (short) heat[e];
            section.pendingHeat[s] = 0L;
            section.flags[s] = flags[e];
            byte level = GasGrid.level(gas[e], volume[e]);
            if (section.shown[s] != level) {
                section.shown[s] = level;
                grid.markDirty(section, index);
            }
            if (changed) {
                grid.wake(x, y, z);
                grid.wakeAround(x, y, z);
            }
            grid.markChanged(section);
        }
    }
}
