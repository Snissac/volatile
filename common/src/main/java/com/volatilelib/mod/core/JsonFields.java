package com.volatilelib.mod.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.volatilelib.mod.gas.IdList;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Pattern;
import javax.annotation.Nullable;

/** Reads JSON fields. Invalid ones keep the fallback value and add a message to {@code problems}. */
public abstract class JsonFields {
    private static final Pattern COLOR = Pattern.compile("#?[0-9a-fA-F]{6}");
    protected static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    protected final List<String> problems;

    protected JsonFields(List<String> problems) {
        this.problems = problems;
    }

    @Nullable
    protected JsonObject object(String key, JsonElement value, List<String> fields) {
        if (!value.isJsonObject()) {
            problems.add("'" + key + "' must be an object: { ... }");
            return null;
        }
        unknown(key + ".", value.getAsJsonObject(), fields);
        return value.getAsJsonObject();
    }

    protected void unknown(String prefix, JsonObject json, List<String> fields) {
        for (String field : json.keySet()) {
            if (!fields.contains(field)) {
                problems.add("unknown field '" + prefix + field + "'");
            }
        }
    }

    @Nullable
    protected String text(String key, JsonElement value) {
        if (value.isJsonPrimitive()
                && value.getAsJsonPrimitive().isString()
                && !value.getAsString().isBlank()) {
            return value.getAsString();
        }
        problems.add("'" + key + "' must be a text in quotes");
        return null;
    }

    /** Reads an id, or returns null if it is invalid. The namespace is required. */
    @Nullable
    protected String id(String key, JsonElement value, String example) {
        if (value.isJsonPrimitive() && ID.matcher(value.getAsString()).matches()) {
            return value.getAsString();
        }
        problems.add("'" + key + "' must be an id like \"" + example + "\"");
        return null;
    }

    /** Reads a string or a list of strings, or returns null if all of them are invalid. See {@link IdList}. */
    @Nullable
    protected IdList ids(String key, JsonElement value) {
        return list(
                key, value, IdList::of, "an id like \"minecraft:cow\", \"#minecraft:raiders\" or \"!minecraft:cow\"");
    }

    /** Reads a list of blocks, which may have states. */
    @Nullable
    protected IdList blocks(String key, JsonElement value) {
        return list(
                key,
                value,
                IdList::ofBlocks,
                "a block like \"minecraft:wheat\", \"minecraft:wheat[age=7]\", \"#minecraft:logs\" or \"!minecraft:wheat\"");
    }

    private IdList list(String key, JsonElement value, Function<List<String>, IdList> reader, String example) {
        JsonArray list = value.isJsonArray() ? value.getAsJsonArray() : new JsonArray();
        if (!value.isJsonArray()) {
            list.add(value);
        }
        List<String> entries = new ArrayList<>();
        for (JsonElement entry : list) {
            try {
                String text = entry.getAsString();
                reader.apply(List.of(text));
                entries.add(text);
            } catch (RuntimeException e) {
                problems.add("'" + key + "' has " + entry + ", which is not " + example);
            }
        }
        // If all entries are invalid, an empty list would match everything
        return entries.isEmpty() && !list.isEmpty() ? null : reader.apply(entries);
    }

    protected boolean flag(String key, JsonElement value, boolean fallback) {
        if (isFlag(value)) {
            return value.getAsBoolean();
        }
        problems.add("'" + key + "' must be true or false");
        return fallback;
    }

    protected static boolean isFlag(JsonElement value) {
        return value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean();
    }

    protected float number(String key, JsonElement value, float min, float max, float fallback) {
        Double number = parse(value);
        if (number != null && number.floatValue() >= min && number.floatValue() <= max) {
            return number.floatValue();
        }
        problems.add("'" + key + "' must be a number between " + shown(min) + " and " + shown(max));
        return fallback;
    }

    protected int whole(String key, JsonElement value, int min, int max, int fallback) {
        Double number = parse(value);
        if (number != null && number == Math.rint(number) && number >= min && number <= max) {
            return number.intValue();
        }
        problems.add("'" + key + "' must be a whole number between " + min + " and " + max);
        return fallback;
    }

    private static Double parse(JsonElement value) {
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
            try {
                return Double.parseDouble(value.getAsString());
            } catch (NumberFormatException e) {
                // Valid JSON number, but not a Java one
            }
        }
        return null;
    }

    @Nullable
    protected float[] color(String key, JsonElement value) {
        if (value.isJsonPrimitive() && COLOR.matcher(value.getAsString()).matches()) {
            String hex = value.getAsString();
            int rgb = Integer.parseInt(hex.substring(hex.length() - 6), 16);
            return new float[] {(rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f};
        }
        problems.add("'" + key + "' must be a color like \"#9E33D1\"");
        return null;
    }

    private static String shown(float number) {
        return number == Math.rint(number) ? Integer.toString((int) number) : Float.toString(number);
    }
}
