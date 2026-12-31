package com.volatilelib.mod.api;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.volatilelib.mod.core.mc.DayClimate;
import com.volatilelib.mod.core.mc.GasStore;
import com.volatilelib.mod.core.net.GasEditsPacket;
import com.volatilelib.mod.core.platform.Platform;
import com.volatilelib.mod.core.sim.GasRegistry;
import com.volatilelib.mod.gas.IdList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiFunction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.ApiStatus;

/**
 * Loads the datapack files:
 *
 * <pre>{@code
 * data/<mod>/gases/<gas>.json          edits a gas, with the same fields as the config files
 * data/<mod>/gas_sources/<x>.json      adds a gas source (GasSource)
 * data/<mod>/gas_reactions/<x>.json    adds a reaction of gas with blocks (GasReaction)
 * data/<mod>/gas_ducts/<x>.json        adds a hollow block (GasDuct)
 * data/<mod>/gas_climate/<x>.json      changes the default climate
 * }</pre>
 *
 * <p>Datapacks can't create gases, because blocks can't be registered while the game is running.
 */
@ApiStatus.Internal
public final class GasDataPacks
        extends SimplePreparableReloadListener<Map<String, Map<ResourceLocation, JsonElement>>> {
    private static final Gson GSON = new Gson();
    private static final List<String> FOLDERS =
            List.of("gases", "gas_sources", "gas_reactions", "gas_ducts", "gas_climate");

    /** The current edits, by gas. Sent to clients. */
    private static Map<String, String> edits = Map.of();

    /** Returns the current edits, to send to a client. */
    public static GasEditsPacket edits() {
        return new GasEditsPacket(edits);
    }

    @Override
    protected Map<String, Map<ResourceLocation, JsonElement>> prepare(
            ResourceManager manager, ProfilerFiller profiler) {
        Map<String, Map<ResourceLocation, JsonElement>> found = new HashMap<>();
        for (String folder : FOLDERS) {
            Map<ResourceLocation, JsonElement> files = new TreeMap<>();
            SimpleJsonResourceReloadListener.scanDirectory(manager, folder, GSON, files);
            found.put(folder, files);
        }
        return found;
    }

    @Override
    protected void apply(
            Map<String, Map<ResourceLocation, JsonElement>> found, ResourceManager manager, ProfilerFiller profiler) {
        Map<String, JsonObject> gases = new TreeMap<>();
        found.get("gases").forEach((id, json) -> {
            List<String> problems = new ArrayList<>();
            if (!(GasRegistry.find(id.toString()) instanceof GasType)) {
                problems.add("there is no gas '" + id + "' to edit. New gases go in config/volatile_lib/gases");
            } else if (!json.isJsonObject()) {
                problems.add("the file must be a JSON object: { ... }");
            } else {
                gases.put(id.toString(), json.getAsJsonObject());
            }
            report("gases", id, problems);
        });
        edit(gases).forEach((gas, problems) -> report("gases", Platform.id(gas), problems));
        Map<String, String> sent = new TreeMap<>();
        gases.forEach((gas, json) -> sent.put(gas, json.toString()));
        edits = sent;

        // A volume of 0 removes the source
        List<GasSource> sources = rules("gas_sources", found, GasRuleJson::source, GasDataPacks::check).stream()
                .filter(source -> source.volume() > 0)
                .toList();
        List<GasReaction> reactions = rules("gas_reactions", found, GasRuleJson::reaction, GasDataPacks::check);
        List<GasDuct> ducts =
                rules("gas_ducts", found, GasRuleJson::duct, (duct, problems) -> checkBlocks(duct.blocks(), problems));
        VolatileApi.useDataRules(sources, reactions, ducts);
        List<DayClimate.Edit> climate = rules("gas_climate", found, GasRuleJson::climate, (edit, problems) -> {});
        DayClimate.use(climate);
        GasStore.forgetRules();
        LogUtils.getLogger()
                .info(
                        "Datapacks: {} gas edits, {} gas sources, {} gas reactions, {} gas ducts, {} climate edits",
                        gases.size(),
                        sources.size(),
                        reactions.size(),
                        ducts.size(),
                        climate.size());
    }

    /** Applies the edits to all gases. Gases that are not listed go back to their launch values. */
    private static Map<String, List<String>> edit(Map<String, JsonObject> gases) {
        Map<String, List<String>> problems = new TreeMap<>();
        for (RegisteredGas gas : VolatileApi.gases()) {
            if (gas.behavior() instanceof GasType type) {
                List<String> found = new ArrayList<>();
                GasJson.editLive(gases.get(gas.name()), type, found);
                if (gases.containsKey(gas.name())) {
                    found.addAll(missing(type));
                }
                problems.put(gas.name(), found);
            }
        }
        return problems;
    }

    /** Applies the edits received from the server. Problems were already logged there. */
    public static void useServerEdits(Map<String, String> edits) {
        Map<String, JsonObject> gases = new TreeMap<>();
        edits.forEach((gas, json) -> gases.put(gas, GasJson.parse(json, new ArrayList<>())));
        edit(gases);
    }

    private interface Check<T> {
        void check(T rule, List<String> problems);
    }

    private static <T> List<T> rules(
            String folder,
            Map<String, Map<ResourceLocation, JsonElement>> found,
            BiFunction<JsonObject, List<String>, T> reader,
            Check<T> check) {
        List<T> rules = new ArrayList<>();
        found.get(folder).forEach((id, json) -> {
            List<String> problems = new ArrayList<>();
            T rule = json.isJsonObject() ? reader.apply(json.getAsJsonObject(), problems) : null;
            if (rule != null) {
                check.check(rule, problems);
                rules.add(rule);
            } else if (problems.isEmpty()) {
                problems.add("the file must be a JSON object: { ... }");
            }
            report(folder, id, problems);
        });
        return List.copyOf(rules);
    }

    private static void check(GasSource source, List<String> problems) {
        checkGas(source.gas(), problems);
        source.days().forEach(day -> checkGas(day.source().gas(), problems));
        if (source.kind() == GasSource.Kind.FLUID) {
            checkIds(source.from(), BuiltInRegistries.FLUID, "fluid", problems);
        } else {
            checkBlocks(source.from(), problems);
        }
    }

    private static void check(GasReaction reaction, List<String> problems) {
        checkBlocks(reaction.blocks(), problems);
        reaction.gases().ids().forEach(gas -> checkGas(gas.toString(), problems));
        if (reaction.releases() != null) {
            checkGas(reaction.releases(), problems);
        }
        if (reaction.becomes() != null && !reaction.becomes().startsWith("[")) {
            checkBlocks(IdList.ofBlocks(reaction.becomes()), problems);
        }
    }

    private static void checkGas(String gas, List<String> problems) {
        if (GasRegistry.find(gas) == null) {
            problems.add("there is no gas '" + gas + "'");
        }
    }

    private static void checkBlocks(IdList list, List<String> problems) {
        checkIds(list, BuiltInRegistries.BLOCK, "block", problems);
        list.checkStates(
                id -> BuiltInRegistries.BLOCK.containsKey(id) ? BuiltInRegistries.BLOCK.get(id) : null, problems);
    }

    /** Only checks ids of installed mods, since datapacks may have entries for optional ones. */
    private static void checkIds(IdList list, Registry<?> registry, String what, List<String> problems) {
        for (ResourceLocation id : list.ids()) {
            if (!registry.containsKey(id) && Platform.isLoaded(id.getNamespace())) {
                problems.add("there is no " + what + " '" + id + "'");
            }
        }
    }

    /** Returns the missing ids used by this gas. */
    static List<String> missing(GasType gas) {
        List<String> problems = new ArrayList<>();
        checkIds(gas.entities(), BuiltInRegistries.ENTITY_TYPE, "entity", problems);
        for (GasEffect effect : gas.effects()) {
            checkIds(effect.entities(), BuiltInRegistries.ENTITY_TYPE, "entity", problems);
            if (effect.potion() != null && !BuiltInRegistries.MOB_EFFECT.containsKey(Platform.id(effect.potion()))) {
                problems.add("there is no effect '" + effect.potion() + "'");
            }
        }
        return problems;
    }

    private static void report(String folder, ResourceLocation id, List<String> problems) {
        for (String problem : problems) {
            LogUtils.getLogger().error("data/{}/{}/{}.json: {}", id.getNamespace(), folder, id.getPath(), problem);
        }
    }
}
