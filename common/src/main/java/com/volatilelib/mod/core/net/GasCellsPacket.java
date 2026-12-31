package com.volatilelib.mod.core.net;

import com.volatilelib.mod.core.client.ClientGasGrid;
import com.volatilelib.mod.core.sim.GasSection;
import it.unimi.dsi.fastutil.shorts.ShortArrayList;
import java.util.Arrays;
import net.minecraft.network.FriendlyByteBuf;

/** Sends the visible gases of some cells of a section. Cells without gas are cleared. */
public final class GasCellsPacket {
    /** Flag for cells whose gas was moved by a body. */
    public static final byte CARRIED = (byte) 0x80;

    private final int sx;
    private final int sy;
    private final int sz;
    private final short[] cells;
    private final byte[] counts;
    private final short[] values;

    private GasCellsPacket(int sx, int sy, int sz, short[] cells, byte[] counts, short[] values) {
        this.sx = sx;
        this.sy = sy;
        this.sz = sz;
        this.cells = cells;
        this.counts = counts;
        this.values = values;
    }

    /**
     * Collects the visible gases of a cell. Gas in ducts is skipped, because it would be visible through the walls.
     */
    private static byte collect(GasSection section, int cell, ShortArrayList values) {
        byte count = 0;
        for (int s = section.isDuct(cell) ? -1 : section.slotAt(cell); s >= 0; s = section.next[s]) {
            values.add((short) (section.gas[s] << 4 | section.shown[s]));
            count++;
        }
        return count;
    }

    public static GasCellsPacket ofDirty(GasSection section) {
        int count = section.dirty.cardinality();
        short[] cells = new short[count];
        byte[] counts = new byte[count];
        ShortArrayList values = new ShortArrayList(count);
        int i = 0;
        for (int cell = section.dirty.nextSetBit(0); cell >= 0; cell = section.dirty.nextSetBit(cell + 1)) {
            cells[i] = (short) cell;
            counts[i] = collect(section, cell, values);
            counts[i] |= section.carried != null && section.carried.get(cell) ? CARRIED : 0;
            i++;
        }
        section.carried = null;
        section.dirty.clear();
        return new GasCellsPacket(section.sx, section.sy, section.sz, cells, counts, values.toShortArray());
    }

    public static GasCellsPacket ofWhole(GasSection section) {
        short[] cells = new short[section.count];
        byte[] counts = new byte[section.count];
        ShortArrayList values = new ShortArrayList(section.count);
        int filled = 0;
        for (int i = 0; i < section.count; i++) {
            // Only handle each cell once
            int cell = section.index[i] & 0xFFFF;
            if (section.slotAt(cell) == i) {
                cells[filled] = (short) cell;
                counts[filled] = collect(section, cell, values);
                filled++;
            }
        }
        return new GasCellsPacket(
                section.sx,
                section.sy,
                section.sz,
                Arrays.copyOf(cells, filled),
                Arrays.copyOf(counts, filled),
                values.toShortArray());
    }

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeInt(sx);
        buffer.writeInt(sy);
        buffer.writeInt(sz);
        buffer.writeVarInt(cells.length);
        int value = 0;
        for (int i = 0; i < cells.length; i++) {
            buffer.writeShort(cells[i]);
            buffer.writeByte(counts[i]);
            for (int v = 0; v < (counts[i] & ~CARRIED); v++) {
                buffer.writeShort(values[value++]);
            }
        }
    }

    public static GasCellsPacket decode(FriendlyByteBuf buffer) {
        int sx = buffer.readInt();
        int sy = buffer.readInt();
        int sz = buffer.readInt();
        int count = buffer.readVarInt();
        short[] cells = new short[count];
        byte[] counts = new byte[count];
        ShortArrayList values = new ShortArrayList(count);
        for (int i = 0; i < count; i++) {
            cells[i] = buffer.readShort();
            counts[i] = buffer.readByte();
            for (int v = 0; v < (counts[i] & ~CARRIED); v++) {
                values.add(buffer.readShort());
            }
        }
        return new GasCellsPacket(sx, sy, sz, cells, counts, values.toShortArray());
    }

    public void handle() {
        ClientGasGrid.apply(sx, sy, sz, cells, counts, values);
    }
}
