package com.volatilelib.mod.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.volatilelib.mod.core.JsonFields;
import com.volatilelib.mod.core.mc.DayClimate;
import com.volatilelib.mod.gas.BlockText;
import com.volatilelib.mod.gas.IdList;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleSupplier;
import javax.annotation.Nullable;
import net.minecraft.core.Direction;

/**
 * Reads sources, reactions, ducts and climates from datapacks. Returns null and adds a problem if a required field is
 * missing.
 */
final class GasRuleJson extends JsonFields {
    private static final String GAS_EXAMPLE = "mymod:smoke";

    private GasRuleJson(List<String> problems) {
        super(problems);
    }

    @Nullable
    static GasSource source(JsonObject json, List<String> problems) {
        return new GasRuleJson(problems).source(json);
    }

    @Nullable
    static GasReaction reaction(JsonObject json, List<String> problems) {
        return new GasRuleJson(problems).reaction(json);
    }

    @Nullable
    static GasDuct duct(JsonObject json, List<String> problems) {
        return new GasRuleJson(problems).duct(json);
    }

    private GasDuct duct(JsonObject json) {
        unknown("", json, List.of("blocks", "open"));
        IdList blocks = json.has("blocks") ? blocks("blocks", json.get("blocks")) : IdList.ANY;
        if (blocks == null) {
            return null;
        }
        if (blocks == IdList.ANY) {
            problems.add("a gas duct needs 'blocks'");
            return null;
        }
        JsonElement open = json.get("open");
        if (open == null) {
            return GasDuct.of(blocks, GasDuct.Open.VERTICAL);
        }
        if (open.isJsonArray()) {
            List<Direction> sides = new ArrayList<>();
            for (JsonElement side : open.getAsJsonArray()) {
                Direction found = side.isJsonPrimitive() ? Direction.byName(side.getAsString()) : null;
                if (found == null) {
                    problems.add("'open' has " + side + ", which is not one of up, down, north, south, west or east");
                    return null;
                }
                sides.add(found);
            }
            return GasDuct.of(blocks, sides);
        }
        switch (open.isJsonPrimitive() ? open.getAsString() : "") {
            case "vertical":
                return GasDuct.of(blocks, GasDuct.Open.VERTICAL);
            case "axis":
                return GasDuct.of(blocks, GasDuct.Open.AXIS);
            case "connected":
                return GasDuct.of(blocks, GasDuct.Open.CONNECTED);
            case "all":
                return GasDuct.of(blocks, List.of(Direction.values()));
            default:
                problems.add(
                        "'open' must be \"vertical\", \"axis\", \"connected\", \"all\" or a list of sides like [\"down\", \"north\"]");
                return null;
        }
    }

    private GasSource source(JsonObject json) {
        unknown(
                "",
                json,
                List.of(
                        "gas",
                        "block",
                        "burner",
                        "fire",
                        "fluid",
                        "surface",
                        "volume",
                        "celsius",
                        "needs_sky",
                        "when",
                        "fill",
                        "height",
                        "cover",
                        "days"));
        GasSource source = null;
        for (GasSource.Kind kind : GasSource.Kind.values()) {
            String key = kind.name().toLowerCase(Locale.ROOT);
            if (!json.has(key)) {
                continue;
            }
            if (source != null) {
                problems.add("use only one of 'block', 'burner', 'fire', 'fluid' and 'surface' in each file");
                return null;
            }
            IdList from = kind == GasSource.Kind.FLUID ? ids(key, json.get(key)) : blocks(key, json.get(key));
            if (from == null) {
                return null;
            }
            source = GasSource.of(kind, from);
        }
        String gas = json.has("gas") ? id("gas", json.get("gas"), GAS_EXAMPLE) : null;
        int volume = json.has("volume") ? whole("volume", json.get("volume"), 0, 1_000_000, -1) : -1;
        if (source == null || source.from() == IdList.ANY || gas == null || volume < 0) {
            problems.add(
                    "a gas source needs 'gas', 'volume' and one of 'block', 'burner', 'fire', 'fluid' or 'surface'");
            return null;
        }
        source = source.gas(gas).volume(volume);
        if (json.has("celsius")) {
            source = source.celsius(whole(
                    "celsius", json.get("celsius"), GasReading.AMBIENT_CELSIUS, 3000, GasReading.AMBIENT_CELSIUS));
        }
        if (json.has("needs_sky") && flag("needs_sky", json.get("needs_sky"), false)) {
            source = source.needsSky();
        }
        if (json.has("when")) {
            GasWhen when = when(json.get("when"));
            if (when == null) {
                return null;
            }
            source = source.when(when);
        }
        if (source.kind() != GasSource.Kind.SURFACE && (json.has("fill") || json.has("height") || json.has("cover"))) {
            problems.add("'fill', 'height' and 'cover' only work with 'surface'");
            return source;
        }
        source = layer(source, "", json);
        if (json.has("days") && !json.get("days").isJsonArray()) {
            problems.add("'days' must be a list like [{ \"weight\": 1, \"height\": 2 }]");
        } else if (json.has("days")) {
            for (JsonElement day : json.get("days").getAsJsonArray()) {
                source = day(source, day);
            }
        }
        return source;
    }

    private GasSource layer(GasSource source, String where, JsonObject json) {
        source = json.has("fill") ? source.fill(number(where + "fill", json.get("fill"), 0.07f, 1f, 1f)) : source;
        source = json.has("height")
                ? source.height(whole(where + "height", json.get("height"), 1, GasSource.MAX_HEIGHT, 1))
                : source;
        return json.has("cover") ? source.cover(number(where + "cover", json.get("cover"), 0f, 1f, 1f)) : source;
    }

    private GasSource day(GasSource source, JsonElement value) {
        JsonObject json =
                object("days", value, List.of("weight", "rain_weight", "gas", "volume", "fill", "height", "cover"));
        if (json == null) {
            return source;
        }
        if (source.kind() != GasSource.Kind.SURFACE && (json.has("fill") || json.has("height") || json.has("cover"))) {
            problems.add("'fill', 'height' and 'cover' only work with 'surface'");
            return source;
        }
        float weight = json.has("weight") ? number("days.weight", json.get("weight"), 0f, 1_000_000f, 1f) : 1f;
        float rainWeight = json.has("rain_weight")
                ? number("days.rain_weight", json.get("rain_weight"), 0f, 1_000_000f, weight)
                : weight;
        String gas = json.has("gas") ? id("days.gas", json.get("gas"), GAS_EXAMPLE) : null;
        int volume = json.has("volume")
                ? whole("days.volume", json.get("volume"), 0, 1_000_000, source.volume())
                : source.volume();
        return source.day(
                weight,
                rainWeight,
                today -> layer(
                        gas == null ? today.volume(volume) : today.gas(gas).volume(volume), "days.", json));
    }

    /**
     * Reads a number or the name of a setting from {@link VolatileApi#registerSetting}. If it is invalid the source is
     * dropped, since it would otherwise release gas all the time.
     */
    private DoubleSupplier chance(String key, JsonElement value) {
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            DoubleSupplier setting = VolatileApi.setting(value.getAsString());
            if (setting == null) {
                problems.add("'" + key + "' has " + value + ", which no mod registered as a setting");
                return () -> 0.0;
            }
            return setting;
        }
        float chance = number(key, value, 0f, 1f, 0f);
        return () -> chance;
    }

    /** Reads the climate values. Missing fields keep the config value. */
    static DayClimate.Edit climate(JsonObject json, List<String> problems) {
        GasRuleJson reader = new GasRuleJson(problems);
        reader.unknown("", json, List.of("day_swing", "shade_cooling", "day_variation"));
        return new DayClimate.Edit(
                reader.degrees("day_swing", json),
                reader.degrees("shade_cooling", json),
                reader.degrees("day_variation", json));
    }

    private Float degrees(String key, JsonObject json) {
        int before = problems.size();
        float degrees = json.has(key) ? number(key, json.get(key), 0f, 50f, 0f) : 0f;
        return json.has(key) && problems.size() == before ? degrees : null;
    }

    private GasWhen when(JsonElement value) {
        int before = problems.size();
        JsonObject json = object(
                "when",
                value,
                List.of(
                        "colder_than",
                        "warmer_than",
                        "cooled_by",
                        "full_after",
                        "max_strength",
                        "day_chance",
                        "rain_boost",
                        "hours",
                        "wind",
                        "open_sky",
                        "min_y",
                        "max_y",
                        "valley",
                        "valley_radius",
                        "biomes"));
        GasWhen when = GasWhen.always();
        if (json == null) {
            return null;
        }
        if (json.has("colder_than")) {
            when = when.colderThan(number("when.colder_than", json.get("colder_than"), -100f, 200f, 0f));
        }
        if (json.has("warmer_than")) {
            when = when.warmerThan(number("when.warmer_than", json.get("warmer_than"), -100f, 200f, 0f));
        }
        if (json.has("cooled_by")) {
            when = when.cooledBy(number("when.cooled_by", json.get("cooled_by"), -100f, 100f, 0f));
        }
        if (json.has("full_after")) {
            when = when.fullAfter(number("when.full_after", json.get("full_after"), 0.1f, 100f, 1f));
        }
        if (json.has("max_strength")) {
            when = when.maxStrength(number("when.max_strength", json.get("max_strength"), 1f, 100f, 1f));
        }
        if (json.has("day_chance")) {
            when = when.dayChance(chance("when.day_chance", json.get("day_chance")));
        }
        if (json.has("rain_boost")) {
            when = when.rainBoost(number("when.rain_boost", json.get("rain_boost"), 0f, 1000f, 1f));
        }
        if (json.has("hours")) {
            JsonElement hours = json.get("hours");
            if (hours.isJsonArray() && hours.getAsJsonArray().size() == 2) {
                when = when.hours(
                        number("when.hours", hours.getAsJsonArray().get(0), 0f, 24f, 0f),
                        number("when.hours", hours.getAsJsonArray().get(1), 0f, 24f, 0f));
            } else {
                problems.add("'when.hours' must be two hours, like [20, 5]");
            }
        }
        if (json.has("wind")) {
            JsonElement wind = json.get("wind");
            float from = wind.isJsonArray() && wind.getAsJsonArray().size() == 2
                    ? number("when.wind", wind.getAsJsonArray().get(0), 0f, 100f, 0f)
                    : 1f;
            float to = wind.isJsonArray() && wind.getAsJsonArray().size() == 2
                    ? number("when.wind", wind.getAsJsonArray().get(1), 0f, 100f, 0f)
                    : 0f;
            if (from <= to) {
                when = when.wind(from, to);
            } else {
                problems.add("'when.wind' must be two speeds in blocks per second, the weaker first, like [1.8, 3]");
            }
        }
        if (json.has("open_sky") && flag("when.open_sky", json.get("open_sky"), false)) {
            when = when.openSky();
        }
        when = json.has("min_y") ? when.minY(whole("when.min_y", json.get("min_y"), -2048, 2048, 0)) : when;
        when = json.has("max_y") ? when.maxY(whole("when.max_y", json.get("max_y"), -2048, 2048, 0)) : when;
        if (json.has("valley")) {
            JsonElement valley = json.get("valley");
            boolean two = valley.isJsonArray() && valley.getAsJsonArray().size() == 2;
            float from = two ? number("when.valley", valley.getAsJsonArray().get(0), 0f, 1000f, 0f) : 1f;
            float to = two ? number("when.valley", valley.getAsJsonArray().get(1), 0f, 1000f, 0f) : 0f;
            int radius = json.has("valley_radius")
                    ? whole(
                            "when.valley_radius",
                            json.get("valley_radius"),
                            1,
                            GasWhen.MAX_VALLEY_RADIUS,
                            GasWhen.VALLEY_RADIUS)
                    : GasWhen.VALLEY_RADIUS;
            if (from <= to) {
                when = when.valley(from, to, radius);
            } else {
                problems.add(
                        "'when.valley' must be two heights in blocks above the lowest ground around, the lower first, like [3, 6]");
            }
        } else if (json.has("valley_radius")) {
            problems.add("'when.valley_radius' needs 'when.valley'");
        }
        if (json.has("biomes")) {
            IdList biomes = ids("when.biomes", json.get("biomes"));
            when = biomes == null ? when : when.biomes(biomes);
        }
        return problems.size() == before ? when : null;
    }

    private String becomes(JsonElement value) {
        String text = value.isJsonPrimitive() ? value.getAsString() : "";
        try {
            BlockText block = BlockText.of(text);
            if (block.id().isEmpty()
                    ? !block.state().isEmpty()
                    : ID.matcher(block.id()).matches()) {
                return text;
            }
        } catch (IllegalArgumentException e) {
            // Fall through to the warning
        }
        problems.add(
                "'becomes' must be a block like \"minecraft:dirt\" or \"minecraft:furnace[lit=false]\", or just a state like \"[lit=false]\"");
        return null;
    }

    private GasReaction reaction(JsonObject json) {
        unknown(
                "",
                json,
                List.of(
                        "gas",
                        "blocks",
                        "seconds",
                        "min_fraction",
                        "becomes",
                        "drops",
                        "consumes",
                        "releases",
                        "grow"));
        IdList blocks = json.has("blocks") ? blocks("blocks", json.get("blocks")) : IdList.ANY;
        IdList gases = json.has("gas") ? ids("gas", json.get("gas")) : IdList.ANY;
        if (blocks == null || gases == null) {
            return null;
        }
        String becomes = json.has("becomes") ? becomes(json.get("becomes")) : null;
        int consumes = json.has("consumes") ? whole("consumes", json.get("consumes"), 0, 1_000_000, 0) : 0;
        boolean grow = json.has("grow") && flag("grow", json.get("grow"), false);
        if (blocks == IdList.ANY || becomes == null && consumes == 0 && !grow) {
            problems.add("a gas reaction needs 'blocks' and at least one of 'becomes', 'consumes' or 'grow'");
            return null;
        }
        boolean drops = json.has("drops") && flag("drops", json.get("drops"), false);
        String releases = json.has("releases") ? id("releases", json.get("releases"), GAS_EXAMPLE) : null;
        if (releases != null && consumes == 0) {
            problems.add("'releases' needs 'consumes': the gas used is the gas released");
        }
        return new GasReaction(
                blocks,
                gases,
                json.has("seconds") ? whole("seconds", json.get("seconds"), 1, 1_000_000, 60) : 60,
                json.has("min_fraction") ? number("min_fraction", json.get("min_fraction"), 0f, 1f, 0f) : 0f,
                becomes,
                drops,
                consumes,
                releases,
                grow);
    }
}
