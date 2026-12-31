package com.volatilelib.mod.core.client;

import com.volatilelib.mod.api.GasLook;
import com.volatilelib.mod.core.compat.CreateCompat;
import com.volatilelib.mod.core.net.GasCellsPacket;
import com.volatilelib.mod.core.platform.Bodies;
import com.volatilelib.mod.core.sim.GasGrid;
import com.volatilelib.mod.core.sim.GasRegistry;
import com.volatilelib.mod.core.sim.GasSection;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The gases and levels received from the server, by section. */
public final class ClientGasGrid {
    /**
     * Each value is {@code gas << 4 | level}, or 0 for no gas. Most cells have a single gas, so the others are stored
     * separately.
     */
    public static final class Cells {
        public final short[] first = new short[4096];
        public final Int2ObjectOpenHashMap<short[]> others = new Int2ObjectOpenHashMap<>();
    }

    private static final Long2ObjectOpenHashMap<Int2ObjectOpenHashMap<Cells>> COLUMNS = new Long2ObjectOpenHashMap<>();

    private ClientGasGrid() {}

    /** Returns null if the section has no gas. */
    @Nullable
    public static Cells section(int sx, int sy, int sz) {
        Int2ObjectOpenHashMap<Cells> column = COLUMNS.get(GasGrid.columnKey(sx, sz));
        return column == null ? null : column.get(sy);
    }

    /** Rebuilds all sections after a look changed. */
    public static void redraw() {
        COLUMNS.forEach((key, column) -> column.keySet()
                .forEach((int sy) -> GasVolumeRenderer.markSectionDirty((int) key.longValue(), sy, (int) (key >> 32))));
    }

    /** Returns the strongest gas of the cell. */
    public static int cell(int x, int y, int z) {
        Cells section = section(x >> 4, y >> 4, z >> 4);
        return section == null ? 0 : section.first[GasSection.index(x, y, z)];
    }

    /** Returns the strongest gas at a point. If the cell is blocked by a body, the nearest free cell is used. */
    public static int cellAt(Level level, Vec3 point) {
        BlockPos at = BlockPos.containing(point);
        int here = cell(at.getX(), at.getY(), at.getZ());
        if (here != 0 || !isCovered(level, at)) {
            return here;
        }
        double least = 1.0;
        for (BlockPos near : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1))) {
            double distance = near.distToCenterSqr(point);
            if (distance < least && !isCovered(level, near)) {
                least = distance;
                here = cell(near.getX(), near.getY(), near.getZ());
            }
        }
        return here;
    }

    private static boolean isCovered(Level level, BlockPos cell) {
        return Bodies.covers(level, cell) || CreateCompat.covers(level, cell);
    }

    public static int gasOf(int cell) {
        return cell >> 4;
    }

    public static int levelOf(int cell) {
        return cell & 15;
    }

    /** Returns how full the block is, from 0 to 15, scaled by {@link GasLook#fullAt}. */
    public static float amountOf(int cell) {
        GasLook look = GasRegistry.behavior(gasOf(cell)).look();
        return look == null ? levelOf(cell) : levelOf(cell) * look.fullAt();
    }

    public static void apply(int sx, int sy, int sz, short[] cells, byte[] counts, short[] values) {
        Cells section = COLUMNS.computeIfAbsent(GasGrid.columnKey(sx, sz), key -> new Int2ObjectOpenHashMap<>())
                .computeIfAbsent(sy, key -> new Cells());
        int value = 0;
        for (int i = 0; i < cells.length; i++) {
            int cell = cells[i];
            int count = counts[i] & ~GasCellsPacket.CARRIED;
            int strongest = value;
            for (int v = value + 1; v < value + count; v++) {
                if (amountOf(values[v]) > amountOf(values[strongest])) {
                    strongest = v;
                }
            }
            section.first[cell] = count == 0 ? 0 : values[strongest];
            if (count > 1) {
                short[] rest = new short[count - 1];
                int filled = 0;
                for (int v = value; v < value + count; v++) {
                    if (v != strongest) {
                        rest[filled++] = values[v];
                    }
                }
                section.others.put(cell, rest);
            } else {
                section.others.remove(cell);
            }
            value += count;
            GasVolumeRenderer.markDirty(sx << 4 | (cell & 15), sy << 4 | (cell >> 8 & 15), sz << 4 | (cell >> 4 & 15));
            if ((counts[i] & GasCellsPacket.CARRIED) != 0) {
                GasVolumeRenderer.markCarried(sx, sy, sz, cell);
            }
        }
    }

    /** Gas data may arrive before the chunk, so its sections have to be drawn again. */
    public static void onChunkLoad(ChunkPos pos) {
        Int2ObjectOpenHashMap<Cells> column = COLUMNS.get(GasGrid.columnKey(pos.x, pos.z));
        if (column != null) {
            for (int sy : column.keySet()) {
                GasVolumeRenderer.markSectionDirty(pos.x, sy, pos.z);
            }
        }
    }

    public static void onChunkUnload(ChunkPos pos) {
        COLUMNS.remove(GasGrid.columnKey(pos.x, pos.z));
    }

    public static void clear() {
        COLUMNS.clear();
    }
}
