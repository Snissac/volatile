package com.volatilelib.mod.api;

import com.volatilelib.mod.core.platform.Platform;
import com.volatilelib.mod.core.sim.GasRegistry;
import it.unimi.dsi.fastutil.ints.Int2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

/**
 * A gas tank for blocks, items and entities. All gases in the tank share one temperature.
 *
 * <p>Block entities should override {@link #onChanged} to call {@code setChanged()}, save it with {@link #save} and
 * {@link #load}, and expose it through {@link GasCapabilities}. For items use {@link #inItem}.
 */
public class GasTank implements GasHandler {
    private static final String ITEM_KEY = "GasTank";

    private final int volume;
    private final float maxPressure;

    /** Volumes by numeric gas id. These ids change between sessions, so the NBT uses names. */
    private final Int2IntLinkedOpenHashMap amounts = new Int2IntLinkedOpenHashMap();

    /** Sum of volume * degrees above ambient. */
    private double heat;

    private Predicate<GasBehavior> filter = gas -> true;

    /**
     * Creates a tank that holds {@code volume} at normal pressure and compresses gas up to {@code maxPressure}. Use 1
     * for no compression.
     */
    public GasTank(int volume, float maxPressure) {
        if (volume <= 0 || !(maxPressure > 0f)) {
            throw new IllegalArgumentException(
                    "Gas tank needs a positive volume and pressure, got " + volume + " and " + maxPressure);
        }
        this.volume = volume;
        this.maxPressure = maxPressure;
    }

    /** Restricts the gases that the tank accepts. */
    public GasTank only(Predicate<GasBehavior> filter) {
        this.filter = filter;
        return this;
    }

    /** Called when the content changes. */
    protected void onChanged() {}

    @Override
    public List<GasStack> gases() {
        List<GasStack> gases = new ArrayList<>(amounts.size());
        for (Int2IntMap.Entry entry : amounts.int2IntEntrySet()) {
            gases.add(new GasStack(GasRegistry.behavior(entry.getIntKey()), entry.getIntValue(), celsius()));
        }
        return gases;
    }

    @Override
    public int volume() {
        return volume;
    }

    @Override
    public int capacity() {
        return (int) Math.min(Integer.MAX_VALUE, (double) volume * maxPressure);
    }

    /** Returns the temperature of the gas, in degrees Celsius. */
    public int celsius() {
        int total = total();
        return GasReading.AMBIENT_CELSIUS + (total == 0 ? 0 : (int) Math.round(heat / total));
    }

    /** Sets the temperature of the gas, in degrees Celsius. */
    public void setCelsius(int celsius) {
        heat = (double) total() * (celsius - GasReading.AMBIENT_CELSIUS);
        onChanged();
    }

    @Override
    public int total() {
        int total = 0;
        for (int amount : amounts.values()) {
            total += amount;
        }
        return total;
    }

    @Override
    public int insert(GasStack stack, boolean simulate) {
        int id = stack.isEmpty() ? 0 : GasRegistry.id(stack.gas());
        if (id == 0 || !filter.test(stack.gas())) {
            return 0;
        }
        int fits = Math.min(stack.amount(), capacity() - total());
        if (fits <= 0) {
            return 0;
        }
        if (!simulate) {
            amounts.addTo(id, fits);
            heat += (double) fits * (stack.celsius() - GasReading.AMBIENT_CELSIUS);
            onChanged();
        }
        return fits;
    }

    @Override
    public GasStack extract(GasBehavior gas, int amount, boolean simulate) {
        int id = GasRegistry.id(gas);
        int inside = amounts.get(id);
        int taken = Math.min(amount, inside);
        if (taken <= 0) {
            return GasStack.EMPTY;
        }
        GasStack out = new GasStack(gas, taken, celsius());
        if (!simulate) {
            int total = total();
            heat -= heat * taken / total;
            if (taken == inside) {
                amounts.remove(id);
            } else {
                amounts.put(id, inside - taken);
            }
            if (amounts.isEmpty()) {
                heat = 0;
            }
            onChanged();
        }
        return out;
    }

    /** Saves the content to NBT. */
    public CompoundTag save() {
        ListTag gases = new ListTag();
        for (Int2IntMap.Entry entry : amounts.int2IntEntrySet()) {
            CompoundTag gas = new CompoundTag();
            gas.putString("Gas", GasRegistry.name(entry.getIntKey()));
            gas.putInt("Amount", entry.getIntValue());
            gases.add(gas);
        }
        CompoundTag tag = new CompoundTag();
        tag.put("Gases", gases);
        int total = total();
        tag.putDouble("Celsius", GasReading.AMBIENT_CELSIUS + (total == 0 ? 0 : heat / total));
        return tag;
    }

    /** Loads the content from NBT. Gases that no longer exist are dropped. */
    public void load(CompoundTag tag) {
        amounts.clear();
        ListTag gases = tag.getList("Gases", Tag.TAG_COMPOUND);
        for (int i = 0; i < gases.size(); i++) {
            CompoundTag gas = gases.getCompound(i);
            int id = GasRegistry.id(gas.getString("Gas"));
            if (id != 0 && gas.getInt("Amount") > 0) {
                amounts.addTo(id, gas.getInt("Amount"));
            }
        }
        heat = total() * (tag.getDouble("Celsius") - GasReading.AMBIENT_CELSIUS);
    }

    /**
     * Returns the tank stored in the NBT of an item. Changes are saved immediately. Don't keep a reference to it, call
     * this method again instead.
     */
    public static GasTank inItem(ItemStack stack, int volume, float maxPressure) {
        GasTank tank = new GasTank(volume, maxPressure) {
            @Override
            protected void onChanged() {
                Platform.writeItem(stack, ITEM_KEY, total() == 0 ? null : save());
            }
        };
        CompoundTag saved = Platform.readItem(stack, ITEM_KEY);
        if (saved != null) {
            tank.load(saved);
        }
        return tank;
    }
}
