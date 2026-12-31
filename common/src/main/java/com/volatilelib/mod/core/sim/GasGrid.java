package com.volatilelib.mod.core.sim;

import static com.volatilelib.mod.core.sim.CellPos.DX;
import static com.volatilelib.mod.core.sim.CellPos.DY;
import static com.volatilelib.mod.core.sim.CellPos.DZ;

import com.volatilelib.mod.api.GasLook;
import com.volatilelib.mod.core.GasProperties;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;

/**
 * The gas of a level, by chunk column and section. Stored outside the blocks, to avoid block updates and chunk
 * rebuilds.
 */
public final class GasGrid {
    public static final class Column {
        public final int cx;
        public final int cz;
        public final Int2ObjectOpenHashMap<GasSection> sections = new Int2ObjectOpenHashMap<>();

        /** Changed since the chunk was marked for saving. */
        public boolean changed;

        public boolean unloading;

        /** Whether the entities of the chunk are loaded. */
        public boolean settled;

        /** Whether some cell may be above the normal pressure. */
        public boolean pressureActive;

        Column(int cx, int cz) {
            this.cx = cx;
            this.cz = cz;
        }
    }

    public final Long2ObjectOpenHashMap<Column> columns = new Long2ObjectOpenHashMap<>();
    public final List<GasSection> dirtySections = new ArrayList<>();
    public int tick;

    /**
     * Wind offset of the last section that moved. New sections start with it, so that clouds move as a whole across
     * sections.
     */
    double driftX;

    double driftZ;

    GasWorld world;

    /** The last section used, since most queries are for the same one. */
    private GasSection cached;

    private int cachedX = Integer.MIN_VALUE;
    private int cachedY;
    private int cachedZ;

    public static long columnKey(int cx, int cz) {
        return (cx & 0xFFFFFFFFL) | (cz & 0xFFFFFFFFL) << 32;
    }

    public GasSection section(int x, int y, int z) {
        int sx = x >> 4;
        int sy = y >> 4;
        int sz = z >> 4;
        return sx == cachedX && sy == cachedY && sz == cachedZ ? cached : findSection(sx, sy, sz);
    }

    /** Separate from {@link #section}, so that the JVM can inline the cached case. */
    private GasSection findSection(int sx, int sy, int sz) {
        Column column = columns.get(columnKey(sx, sz));
        GasSection section = column == null ? null : column.sections.get(sy);
        cached = section;
        cachedX = sx;
        cachedY = sy;
        cachedZ = sz;
        return section;
    }

    private void forgetCache() {
        cached = null;
        cachedX = Integer.MIN_VALUE;
    }

    /** Returns the gas with the most volume, or 0. */
    public int gasAt(int x, int y, int z) {
        GasSection section = section(x, y, z);
        if (section == null) {
            return 0;
        }
        int best = section.slot(x, y, z);
        if (best < 0) {
            return 0;
        }
        for (int s = section.next[best]; s >= 0; s = section.next[s]) {
            if (section.amount[s] > section.amount[best]) {
                best = s;
            }
        }
        return section.gas[best];
    }

    /** Returns the volume of a gas, including pending gas. */
    public int amountOf(int x, int y, int z, int gasId) {
        GasSection section = section(x, y, z);
        if (section == null) {
            return 0;
        }
        int s = section.slotOf(GasSection.index(x, y, z), gasId);
        return s < 0 ? 0 : section.amount[s] + section.pending[s];
    }

    /** Returns the volume of all gases, including pending gas. */
    public int cellTotal(int x, int y, int z) {
        GasSection section = section(x, y, z);
        if (section == null) {
            return 0;
        }
        int total = 0;
        for (int s = section.slot(x, y, z); s >= 0; s = section.next[s]) {
            total += section.amount[s] + section.pending[s];
        }
        return total;
    }

    /** Returns the visible level, from 0 to 15. See {@link GasLook#fullAt}. */
    public static byte level(int gasId, int amount) {
        GasLook look = GasRegistry.behavior(gasId).look();
        float full = GasProperties.maxAmount * (look == null ? 1f : look.fullAt());
        return (byte) Math.max(0, Math.min(15, Math.round(amount / full * 15)));
    }

    /** Adds gas to a cell without checking the block. Returns false if the cell already has this gas. */
    public boolean add(int x, int y, int z, int gasId, int amount) {
        return add(x, y, z, gasId, amount, 0);
    }

    public boolean add(int x, int y, int z, int gasId, int amount, int heat) {
        GasSection section = section(x, y, z);
        if (section == null) {
            int sx = x >> 4;
            int sy = y >> 4;
            int sz = z >> 4;
            Column column = columns.computeIfAbsent(columnKey(sx, sz), key -> new Column(sx, sz));
            section = column.sections.get(sy);
            if (section == null) {
                section = new GasSection(sx, sy, sz);
                section.driftX = driftX;
                section.driftZ = driftZ;
                column.sections.put(sy, section);
            }
            forgetCache();
        }
        int cell = GasSection.index(x, y, z);
        if (section.slotOf(cell, gasId) >= 0) {
            return false;
        }
        // Not inlined, because add may replace the array
        int slot = section.add(cell, gasId, amount, level(gasId, amount), tick);
        section.heat[slot] = (short) heat;
        if (world != null) {
            section.setKind(cell, world.kind(x, y, z));
        }
        markDirty(section, cell);
        wake(x, y, z);
        wakeAround(x, y, z);
        markChanged(section);
        return true;
    }

    /** Adds volume to a cell. It counts from the next cycle of the cell. */
    public void give(int x, int y, int z, int gasId, int amount, int heat) {
        GasSection section = section(x, y, z);
        int slot = section == null ? -1 : section.slotOf(GasSection.index(x, y, z), gasId);
        if (slot < 0) {
            add(x, y, z, gasId, amount, heat);
            return;
        }
        section.pending[slot] += amount;
        section.pendingHeat[slot] += (long) amount * heat;
        wake(x, y, z);
        markChanged(section);
    }

    /** Removes up to {@code amount} of a gas, including pending gas, and returns how much was removed. */
    public int take(int x, int y, int z, int gasId, int amount) {
        int total = amountOf(x, y, z, gasId);
        int taken = Math.min(amount, total);
        if (taken <= 0) {
            return 0;
        }
        GasSection section = section(x, y, z);
        int s = section.slotOf(GasSection.index(x, y, z), gasId);
        long energy = section.energy(s);
        section.pending[s] -= taken;
        section.pendingHeat[s] += energy - energy * taken / total - section.energy(s);
        wake(x, y, z);
        wakeAround(x, y, z);
        markChanged(section);
        return taken;
    }

    /** Returns the degrees above ambient of a gas, including pending gas. */
    public int heatOf(int x, int y, int z, int gasId) {
        int total = amountOf(x, y, z, gasId);
        if (total <= 0) {
            return 0;
        }
        GasSection section = section(x, y, z);
        long energy = section.energy(section.slotOf(GasSection.index(x, y, z), gasId));
        return (int) Math.max(0L, Math.min(GasSection.MAX_HEAT, energy / total));
    }

    public void remove(GasSection section, int slot, int x, int y, int z) {
        int cell = section.index[slot] & 0xFFFF;
        section.remove(slot);
        markDirty(section, cell);
        wakeAround(x, y, z);
        markChanged(section);
        if (section.count == 0) {
            Column column = columns.get(columnKey(section.sx, section.sz));
            if (column != null) {
                column.sections.remove(section.sy);
            }
            forgetCache();
        }
    }

    public void markDirty(GasSection section, int cell) {
        section.dirty.set(cell);
        if (!section.queued) {
            section.queued = true;
            dirtySections.add(section);
        }
    }

    public void markChanged(GasSection section) {
        Column column = columns.get(columnKey(section.sx, section.sz));
        if (column != null) {
            column.changed = true;
        }
    }

    public void wake(int x, int y, int z) {
        GasSection section = section(x, y, z);
        if (section != null) {
            int total = 0;
            for (int s = section.slot(x, y, z); s >= 0; s = section.next[s]) {
                section.streak[s] = 0;
                total += section.amount[s] + section.pending[s];
            }
            if (total > GasProperties.maxAmount) {
                Column column = columns.get(columnKey(section.sx, section.sz));
                if (column != null) {
                    column.pressureActive = true;
                }
            }
        }
    }

    /**
     * Wakes the cells around a position. Gas at rest only checks its neighbors from time to time, so leaks would start
     * late without this.
     */
    public void wakeAround(int x, int y, int z) {
        for (int d = 0; d < 6; d++) {
            wake(x + DX[d], y + DY[d], z + DZ[d]);
        }
    }
}
