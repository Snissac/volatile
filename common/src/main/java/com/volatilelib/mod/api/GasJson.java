package com.volatilelib.mod.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.volatilelib.mod.core.JsonFields;
import com.volatilelib.mod.gas.IdList;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jetbrains.annotations.ApiStatus;

/**
 * Reads a gas from JSON into a {@link GasType.Builder}.
 *
 * <p>Missing and invalid fields keep the value of the builder. Invalid ones also add a message to {@code problems}. The
 * gas is still created, because removing it would also remove it from existing worlds.
 */
@ApiStatus.Internal
public final class GasJson extends JsonFields {
    /** The origin of a file. Fields that need registration are only accepted at launch. */
    public enum Use {
        /** A config file that creates a gas. */
        CREATE,

        /** A config file that edits the gas of another mod. */
        EDIT,

        /** A datapack. */
        DATAPACK
    }

    private GasJson(List<String> problems) {
        super(problems);
    }

    /** Parses a JSON object. Returns an empty one and adds a problem if the text is invalid. */
    public static JsonObject parse(String text, List<String> problems) {
        try {
            JsonElement root = JsonParser.parseString(text.startsWith("\uFEFF") ? text.substring(1) : text);
            if (root.isJsonObject()) {
                return root.getAsJsonObject();
            }
            problems.add("the file must be a JSON object: { ... }");
        } catch (JsonParseException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            problems.add("invalid JSON: "
                    + String.valueOf(cause.getMessage()).lines().findFirst().orElse(""));
        }
        return new JsonObject();
    }

    /** Applies the fields of {@code json} to the builder. */
    public static void apply(JsonObject json, GasType.Builder gas, Use use, List<String> problems) {
        new GasJson(problems).read(json, gas, use);
    }

    /** Edits an existing gas in place, because blocks and other mods may already hold a reference to it. */
    public static void edit(JsonObject json, GasType gas, List<String> problems) {
        GasType.Builder edited = gas.toBuilder();
        apply(json, edited, Use.EDIT, problems);
        gas.edit(edited);
    }

    /** Edits a gas while the game runs, starting from its launch values. A null {@code json} reverts the edits. */
    public static void editLive(JsonObject json, GasType gas, List<String> problems) {
        GasType.Builder edited = gas.launchValues();
        if (json != null) {
            apply(json, edited, Use.DATAPACK, problems);
        }
        gas.edit(edited);
    }

    private void read(JsonObject json, GasType.Builder gas, Use use) {
        look(json, gas);
        for (Map.Entry<String, JsonElement> field : json.entrySet()) {
            String key = field.getKey();
            JsonElement value = field.getValue();
            switch (key) {
                case "color", "opacity", "full_at", "thickness", "fog_color", "visible" -> {}
                case "name" -> {
                    String name = text(key, value);
                    if (name != null) {
                        gas.fixedName(name);
                    }
                }
                case "density" -> gas.density(
                        number(key, value, 0.05f, 20f, gas.build().density()));
                case "breathable" -> gas.breathable(flag(key, value, gas.build().breathable()));
                case "toxicity" -> gas.toxicity(
                        number(key, value, 0f, 1f, gas.build().toxicity()));
                case "flammable" -> gas.flammable(flag(key, value, gas.build().flammable()));
                case "explosive" -> {
                    gas.explosive(number(key, value, 0f, 1f, gas.build().explosive()));
                    // Explosive gas is always flammable
                    if (gas.build().explosive() > 0f && !json.has("flammable")) {
                        gas.flammable(true);
                    }
                }
                case "lethality" -> gas.lethality(
                        number(key, value, 0f, 1000f, gas.build().lethality()));
                case "cohesion" -> gas.cohesion(
                        number(key, value, 0f, 1f, gas.build().cohesion()));
                case "filterable" -> gas.filterable(flag(key, value, gas.build().filterable()));
                case "open_sky_dispersal" -> gas.openSkyDispersal(
                        number(key, value, 0f, 1f, gas.build().openSkyDispersal()));
                case "air_fade" -> gas.airFade(
                        number(key, value, 0f, 1f, gas.build().airFade()));
                case "evaporates" -> evaporates(value, gas);
                case "smothers" -> {
                    float ratio = number(key, value, 0f, 1f, -1f);
                    if (ratio >= 0f) {
                        gas.smothers(ratio);
                    }
                }
                case "effects" -> effects(value, gas);
                case "pockets" -> pockets(value, gas);
                case "bird" -> bird(value, gas);
                case "entities" -> {
                    IdList entities = ids(key, value);
                    if (entities != null) {
                        gas.entities(entities);
                    }
                }
                case "dangerous" -> gas.dangerous(flag(key, value, gas.build().dangerous()));
                case "fluid" -> {
                    if (use == Use.DATAPACK) {
                        problems.add("'fluid' only works in the config folder");
                    } else {
                        fluid(value, gas);
                    }
                }
                case "canister" -> {
                    if (use != Use.CREATE) {
                        problems.add("'canister' only works in a new gas");
                    } else {
                        gas.canister(flag(key, value, true));
                    }
                }
                default -> problems.add("unknown field '" + key + "'");
            }
        }
    }

    /** Setting any field makes an invisible gas visible, unless {@code visible} is false. */
    private void look(JsonObject json, GasType.Builder gas) {
        if (!json.has("color")
                && !json.has("opacity")
                && !json.has("full_at")
                && !json.has("thickness")
                && !json.has("fog_color")
                && !json.has("visible")) {
            return;
        }
        GasLook look = gas.look() == null ? GasLook.DEFAULT : gas.look();
        float[] color = json.has("color") ? color("color", json.get("color")) : null;
        if (color != null) {
            // The fog uses the new color if fog_color is missing
            look = GasLook.of(color[0], color[1], color[2], look.opacity())
                    .fullAt(look.fullAt())
                    .thickness(look.thickness());
        }
        float[] fog = json.has("fog_color") ? color("fog_color", json.get("fog_color")) : null;
        if (fog != null) {
            look = look.fog(fog[0], fog[1], fog[2]);
        }
        if (json.has("opacity")) {
            float opacity = number("opacity", json.get("opacity"), 0f, 1f, look.opacity());
            look = new GasLook(
                    look.red(),
                    look.green(),
                    look.blue(),
                    opacity,
                    look.fogRed(),
                    look.fogGreen(),
                    look.fogBlue(),
                    look.fullAt(),
                    look.thickness());
        }
        if (json.has("full_at")) {
            look = look.fullAt(number("full_at", json.get("full_at"), 0.01f, 1f, look.fullAt()));
        }
        if (json.has("thickness")) {
            look = look.thickness(
                    number("thickness", json.get("thickness"), 1f, GasLook.MAX_THICKNESS, look.thickness()));
        }
        gas.look(!json.has("visible") || flag("visible", json.get("visible"), true) ? look : null);
    }

    private void effects(JsonElement value, GasType.Builder gas) {
        if (!value.isJsonArray()) {
            problems.add("'effects' must be a list: [ ... ]");
            return;
        }
        List<GasEffect> effects = new ArrayList<>();
        JsonArray list = value.getAsJsonArray();
        for (int i = 0; i < list.size(); i++) {
            GasEffect effect = effect("effects[" + i + "]", list.get(i));
            if (effect != null) {
                effects.add(effect);
            }
        }
        gas.effects(effects);
    }

    private GasEffect effect(String at, JsonElement value) {
        JsonObject json = object(
                at,
                value,
                List.of(
                        "effect",
                        "level",
                        "seconds",
                        "damage",
                        "damage_type",
                        "fire_seconds",
                        "entities",
                        "min_fraction",
                        "every"));
        if (json == null) {
            return null;
        }
        int before = problems.size();
        GasEffect effect = GasEffect.NOTHING;
        if (json.has("effect")) {
            String potion = id(at + ".effect", json.get("effect"), "minecraft:speed");
            int level = json.has("level") ? whole(at + ".level", json.get("level"), 1, 255, 1) : 1;
            float seconds = json.has("seconds") ? number(at + ".seconds", json.get("seconds"), 0.05f, 86400f, 5f) : 5f;
            effect = effect.withPotion(potion, level - 1, Math.max(1, Math.round(seconds * 20f)));
        }
        if (json.has("damage")) {
            String type = json.has("damage_type")
                    ? id(at + ".damage_type", json.get("damage_type"), "minecraft:on_fire")
                    : null;
            effect = effect.withDamage(
                    number(at + ".damage", json.get("damage"), 0f, 100000f, 0f),
                    type == null ? GasEffect.DEFAULT_DAMAGE : type);
        }
        if (json.has("fire_seconds")) {
            effect = effect.withFire(whole(at + ".fire_seconds", json.get("fire_seconds"), 0, 3600, 0));
        }
        if (json.has("min_fraction")) {
            effect = effect.minFraction(number(at + ".min_fraction", json.get("min_fraction"), 0f, 1f, 0f));
        }
        if (json.has("every")) {
            effect = effect.every(whole(at + ".every", json.get("every"), 1, 3600, 1));
        }
        if (json.has("entities")) {
            IdList entities = ids(at + ".entities", json.get("entities"));
            if (entities == null) {
                return null;
            }
            effect = effect.entities(entities);
        }
        if (effect.doesNothing()) {
            // Avoid a second message for the same field
            if (problems.size() == before) {
                problems.add("'" + at + "' needs 'effect', 'damage' or 'fire_seconds'");
            }
            return null;
        }
        return effect;
    }

    /** Reads {@code true}, {@code false} or the id of a fluid of another mod. */
    private void fluid(JsonElement value, GasType.Builder gas) {
        if (isFlag(value)) {
            gas.fluid(value.getAsBoolean() ? gas.build().id() : null);
        } else {
            String fluid = id("fluid", value, "othermod:hydrogen");
            if (fluid != null) {
                gas.fluid(fluid);
            }
        }
    }

    private void pockets(JsonElement value, GasType.Builder gas) {
        JsonObject pockets = object(
                "pockets",
                value,
                List.of("sealed", "open", "min_y", "max_y", "biomes", "radius", "pressure", "volume"));
        if (pockets == null) {
            return;
        }
        GasPockets now = gas.build().pockets();
        now = now.weights(
                pockets.has("sealed")
                        ? whole("pockets.sealed", pockets.get("sealed"), 0, 100000, now.sealed())
                        : now.sealed(),
                pockets.has("open") ? whole("pockets.open", pockets.get("open"), 0, 100000, now.open()) : now.open());
        now = pockets.has("min_y")
                ? now.minY(whole("pockets.min_y", pockets.get("min_y"), -2048, 2048, now.minY()))
                : now;
        now = pockets.has("max_y")
                ? now.maxY(whole("pockets.max_y", pockets.get("max_y"), -2048, 2048, now.maxY()))
                : now;
        IdList biomes = pockets.has("biomes") ? ids("pockets.biomes", pockets.get("biomes")) : null;
        now = biomes != null ? now.biomes(biomes) : now;
        now = now.radius(range("pockets.radius", pockets.get("radius"), 15, now.radius(), "[2, 4]"));
        now = now.pressure(range("pockets.pressure", pockets.get("pressure"), 100000, now.pressure(), "[1000, 5000]"));
        gas.pockets(now.volume(
                range("pockets.volume", pockets.get("volume"), 100_000_000, now.volume(), "[50000, 150000]")));
    }

    /** Reads a pair of numbers in ascending order. Keeps the current value if missing or invalid. */
    private GasPockets.Range range(String key, JsonElement value, int max, GasPockets.Range now, String example) {
        if (value == null) {
            return now;
        }
        int before = problems.size();
        boolean two = value.isJsonArray() && value.getAsJsonArray().size() == 2;
        int from = two ? whole(key, value.getAsJsonArray().get(0), 1, max, 1) : 1;
        int to = two ? whole(key, value.getAsJsonArray().get(1), 1, max, 1) : 0;
        if (problems.size() > before) {
            return now;
        }
        if (from > to) {
            problems.add("'" + key + "' must be two numbers, the smaller first, like " + example);
            return now;
        }
        return new GasPockets.Range(from, to);
    }

    /**
     * Reads {@code { "above": 25, "seconds": 60 }}, {@code { "cooled_less_than": 2, "seconds": 60 }} or {@code false}.
     */
    private void evaporates(JsonElement value, GasType.Builder gas) {
        if (isFlag(value) && !value.getAsBoolean()) {
            gas.evaporates(null);
            return;
        }
        JsonObject json = object("evaporates", value, List.of("above", "cooled_less_than", "wind_above", "seconds"));
        if (json == null) {
            return;
        }
        boolean wind = json.has("wind_above");
        if (json.has("above") && json.has("cooled_less_than")
                || !json.has("above") && !json.has("cooled_less_than") && !wind) {
            problems.add(
                    "'evaporates' needs 'above', 'cooled_less_than' or 'wind_above', and only one of the first two");
            return;
        }
        float seconds =
                json.has("seconds") ? number("evaporates.seconds", json.get("seconds"), 0.1f, 86400f, 60f) : 60f;
        float speed = wind
                ? number("evaporates.wind_above", json.get("wind_above"), 0f, 100f, Float.POSITIVE_INFINITY)
                : Float.POSITIVE_INFINITY;
        GasEvaporation inAir = json.has("above")
                ? GasEvaporation.above(number("evaporates.above", json.get("above"), -100f, 200f, 20f), seconds)
                : json.has("cooled_less_than")
                        ? GasEvaporation.whenCooledLessThan(
                                number("evaporates.cooled_less_than", json.get("cooled_less_than"), -100f, 100f, 0f),
                                seconds)
                        : null;
        gas.evaporates(inAir == null ? GasEvaporation.inWindAbove(speed, seconds) : inAir.orInWindAbove(speed));
    }

    /**
     * Reads {@code "agitated"} or {@code { "reaction": "lethal", "seconds": 10, "sense_radius": 8, "panic_at": 0.25 }}.
     */
    private void bird(JsonElement value, GasType.Builder gas) {
        JsonObject bird;
        if (value.isJsonPrimitive()) {
            bird = new JsonObject();
            bird.add("reaction", value);
        } else {
            bird = object("bird", value, List.of("reaction", "seconds", "sense_radius", "panic_at"));
            if (bird == null) {
                return;
            }
        }
        String kind = bird.has("reaction") ? text("bird.reaction", bird.get("reaction")) : "";
        BirdReaction reaction;
        switch (kind == null ? "" : kind.toLowerCase(Locale.ROOT)) {
            case "ignore" -> reaction = BirdReaction.ignore();
            case "restless" -> reaction = BirdReaction.restless();
            case "agitated" -> reaction = BirdReaction.agitated();
            case "lethal" -> reaction = BirdReaction.lethal(
                    bird.has("seconds") ? whole("bird.seconds", bird.get("seconds"), 1, 3600, 30) : 30);
            default -> {
                problems.add("'bird' must be \"ignore\", \"restless\", \"agitated\" or \"lethal\"");
                return;
            }
        }
        boolean lethal = reaction.kind() == BirdReaction.Kind.LETHAL;
        if (bird.has("sense_radius")) {
            reaction = reaction.senseRadius(whole(
                    "bird.sense_radius",
                    bird.get("sense_radius"),
                    0,
                    BirdReaction.MAX_RADIUS,
                    BirdReaction.DEFAULT_RADIUS));
        }
        if (!lethal && (bird.has("seconds") || bird.has("panic_at"))) {
            problems.add("'bird.seconds' and 'bird.panic_at' only work with \"lethal\"");
        } else if (bird.has("panic_at")) {
            reaction = reaction.panicAt(
                    number("bird.panic_at", bird.get("panic_at"), 0.01f, 1f, BirdReaction.DEFAULT_PANIC));
        }
        gas.bird(reaction);
    }
}
