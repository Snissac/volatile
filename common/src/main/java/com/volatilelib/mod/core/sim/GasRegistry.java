package com.volatilelib.mod.core.sim;

import com.volatilelib.mod.api.GasBehavior;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.annotation.Nullable;

/** The registered gases. Numeric ids are used in cells and packets, and names in saved data. Id 0 means no gas. */
public final class GasRegistry {
    private static final List<String> NAMES = new ArrayList<>();
    private static final List<GasBehavior> BEHAVIORS = new ArrayList<>();
    private static final Map<String, Integer> BY_NAME = new HashMap<>();
    private static final Map<GasBehavior, Integer> BY_BEHAVIOR = new IdentityHashMap<>();

    /**
     * Sorted by name when the registry closes, because mods are loaded in parallel and the ids must be the same on the
     * client and the server.
     */
    private static final Map<String, GasBehavior> WAITING = new TreeMap<>();

    /** Set in the first registry event, after all mods were constructed. */
    private static boolean frozen;

    static {
        NAMES.add("");
        BEHAVIORS.add(null);
    }

    private GasRegistry() {}

    /** Registers a gas. Its numeric id is assigned in {@link #freeze}. */
    public static synchronized void register(String name, GasBehavior behavior) {
        checkOpen();
        if (BY_NAME.containsKey(name) || WAITING.containsKey(name)) {
            throw new IllegalArgumentException("Gas already registered: " + name);
        }
        WAITING.put(name, behavior);
    }

    private static void add(String name, GasBehavior behavior) {
        int id = NAMES.size();
        NAMES.add(name);
        BEHAVIORS.add(behavior);
        BY_NAME.put(name, id);
        BY_BEHAVIOR.put(behavior, id);
    }

    public static synchronized void freeze() {
        if (!frozen) {
            WAITING.forEach(GasRegistry::add);
            WAITING.clear();
            frozen = true;
        }
    }

    public static boolean isFrozen() {
        return frozen;
    }

    /** Returns the gas with this name, or null. Works before the registry closes. */
    @Nullable
    public static synchronized GasBehavior find(String name) {
        Integer id = BY_NAME.get(name);
        return id == null ? WAITING.get(name) : BEHAVIORS.get(id);
    }

    /** Returns a hash of the names, to compare the numeric ids of two computers. */
    public static int namesFingerprint() {
        return String.join("\n", NAMES).hashCode();
    }

    public static void checkOpen() {
        if (frozen) {
            throw new IllegalStateException("The gas registry is closed: register in your mod constructor");
        }
    }

    public static GasBehavior behavior(int id) {
        return BEHAVIORS.get(id);
    }

    public static boolean evaporates(int id) {
        return BEHAVIORS.get(id).evaporation() != null;
    }

    /** Returns the number of ids, including 0. */
    public static int count() {
        return NAMES.size();
    }

    public static String name(int id) {
        return NAMES.get(id);
    }

    /** Returns the id of a gas, or 0 if it doesn't exist. */
    public static int id(String name) {
        return BY_NAME.getOrDefault(name, 0);
    }

    public static int id(GasBehavior behavior) {
        return BY_BEHAVIOR.getOrDefault(behavior, 0);
    }
}
