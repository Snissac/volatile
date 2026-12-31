package com.volatilelib.mod.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.volatilelib.mod.gas.IdList;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class GasJsonTest {
    private final List<String> problems = new ArrayList<>();

    private GasType create(String json) {
        GasType.Builder gas = GasType.builder("test").canister();
        GasJson.apply(GasJson.parse(json, problems), gas, GasJson.Use.CREATE, problems);
        return gas.build();
    }

    private GasType edit(GasType gas, String json) {
        GasJson.edit(GasJson.parse(json, problems), gas, problems);
        return gas;
    }

    @Test
    void readsEveryField() {
        GasType gas = create(
                """
                {
                  // comment
                  "name": "Purplé gas", "color": "#FF0080", "opacity": 0.25, "fog_color": "000000",
                  "density": 1.5, "breathable": false, "toxicity": 0.5, "flammable": true, "explosive": 0.75,
                  "lethality": 9, "cohesion": 0.5, "filterable": true, "open_sky_dispersal": 0.1, "air_fade": 0.2,
                  "smothers": 0.3, "pockets": { "sealed": 20, "open": 10 }, "canister": false, "fluid": "othermod:hydrogen",
                  "entities": [ "#minecraft:raiders", "!minecraft:witch" ], "dangerous": false,
                  "effects": [ { "effect": "minecraft:speed", "level": 2, "seconds": 10, "min_fraction": 0.3 },
                               { "damage": 4, "damage_type": "minecraft:on_fire", "fire_seconds": 3, "every": 5, "entities": "minecraft:cow" } ],
                  "bird": { "reaction": "lethal", "seconds": 12, "sense_radius": 8, "panic_at": 0.25 }
                }""");
        assertEquals(List.of(), problems);
        assertEquals("Purplé gas", gas.displayName());
        assertEquals(new GasLook(1f, 0f, 128 / 255f, 0.25f, 0f, 0f, 0f, 1f), gas.look());
        assertEquals(1.5f, gas.density());
        assertFalse(gas.breathable());
        assertEquals(0.5f, gas.toxicity());
        assertTrue(gas.flammable());
        assertEquals(0.75f, gas.explosive());
        assertEquals(9f, gas.lethality());
        assertEquals(0.5f, gas.cohesion());
        assertTrue(gas.filterable());
        assertEquals(0.1f, gas.openSkyDispersal());
        assertEquals(0.2f, gas.airFade());
        assertEquals(0.3f, gas.smotherRatio());
        assertEquals(GasPockets.of(20, 10), gas.pockets());
        assertFalse(gas.hasCanister());
        assertEquals("othermod:hydrogen", gas.fluid());
        assertEquals(IdList.of("#minecraft:raiders", "!minecraft:witch"), gas.entities());
        assertFalse(gas.dangerous());
        assertEquals(
                List.of(
                        GasEffect.potion("minecraft:speed", 2, 10).minFraction(0.3f),
                        GasEffect.damage(4f)
                                .damageType("minecraft:on_fire")
                                .withFire(3)
                                .every(5)
                                .entities("minecraft:cow")),
                gas.effects());
        assertEquals(
                BirdReaction.lethal(12).senseRadius(8).panicAt(0.25f).toString(),
                gas.birdReaction().toString());
    }

    @Test
    void liveEditStartsFromTheLaunchValues() {
        GasType gas = edit(GasType.builder("live").toxicity(0.2f).build(), "{ \"density\": 1.5 }");
        gas.rememberLaunch();
        GasJson.editLive(GasJson.parse("{ \"toxicity\": 0.9, \"color\": \"#FF0000\" }", problems), gas, problems);
        assertEquals(0.9f, gas.toxicity());
        GasJson.editLive(GasJson.parse("{ \"lethality\": 3 }", problems), gas, problems);
        assertEquals(0.2f, gas.toxicity());
        assertEquals(3f, gas.lethality());
        GasJson.editLive(null, gas, problems);
        assertEquals(0f, gas.lethality());
        assertEquals(1.5f, gas.density());
        assertEquals(GasLook.DEFAULT, gas.look());
        assertEquals(List.of(), problems);
    }

    @Test
    void datapackCannotTouchTheRegistry() {
        GasType gas = GasType.builder("live").build();
        GasJson.editLive(
                GasJson.parse("{ \"canister\": true, \"fluid\": true, \"density\": 2 }", problems), gas, problems);
        assertFalse(gas.hasCanister());
        assertNull(gas.fluid());
        assertEquals(2f, gas.density());
        assertEquals(2, problems.size(), problems.toString());
    }

    @Test
    void badEntitiesAreReported() {
        GasType gas = edit(
                GasType.builder("a").entities("minecraft:cow").build(),
                """
                { "entities": "Not An Id", "effects": [ { "damage": 5, "entities": "Bad Id" }, { "seconds": 3 }, { "damage": 1 } ] }""");
        assertEquals(IdList.of("minecraft:cow"), gas.entities());
        assertEquals(List.of(GasEffect.damage(1f)), gas.effects());
        assertEquals(3, problems.size(), problems.toString());
    }

    @Test
    void harmfulEffectsMakeTheGasDangerous() {
        assertTrue(create("{ \"effects\": [ { \"fire_seconds\": 2 } ] }").dangerous());
        assertFalse(create("{ \"effects\": [ { \"effect\": \"minecraft:speed\" } ] }")
                .dangerous());
    }

    @Test
    void fluidIsYesNoOrAnId() {
        assertEquals("test", create("{ \"fluid\": true }").fluid());
        assertNull(edit(GasType.builder("test").fluid().build(), "{ \"fluid\": false }")
                .fluid());
        assertEquals(List.of(), problems);
        assertNull(create("{ \"fluid\": \"Not An Id\" }").fluid());
        assertEquals(1, problems.size());
    }

    @Test
    void emptyFileKeepsTheDefaults() {
        GasType gas = create("{}");
        assertEquals(List.of(), problems);
        assertEquals(GasLook.DEFAULT, gas.look());
        assertTrue(gas.breathable());
        assertTrue(gas.hasCanister());
        assertEquals(BirdReaction.Kind.IGNORE, gas.birdReaction().kind());
    }

    @Test
    void editChangesOnlyTheWrittenFields() {
        GasType gas = edit(
                GasType.builder("green")
                        .look(GasLook.of(0f, 1f, 0f, 0.08f))
                        .toxicity(0.6f)
                        .filterable()
                        .pockets(20, 30)
                        .build(),
                "{ \"color\": \"#0000FF\", \"pockets\": { \"open\": 0 } }");
        assertEquals(List.of(), problems);
        assertEquals(GasLook.of(0f, 0f, 1f, 0.08f), gas.look());
        assertEquals(
                gas.look().fullAt(0.15f), edit(gas, "{ \"full_at\": 0.15 }").look());
        assertEquals(gas.look().thickness(2f), edit(gas, "{ \"thickness\": 2 }").look());
        assertEquals(
                2f,
                edit(gas, "{ \"color\": \"#FF0000\", \"opacity\": 0.3 }").look().thickness());
        assertEquals(List.of(), problems);
        assertEquals(0.6f, gas.toxicity());
        assertTrue(gas.filterable());
        assertEquals(GasPockets.of(20, 0), gas.pockets());
    }

    @Test
    void readsWherePocketsForm() {
        GasType gas = edit(
                GasType.builder("green").pockets(20, 30).build(),
                "{ \"pockets\": { \"max_y\": 0, \"min_y\": -40, "
                        + "\"biomes\": \"#minecraft:is_forest\", \"radius\": [2, 4], \"pressure\": [3000, 5000], \"volume\": [100, 100] } }");
        assertEquals(List.of(), problems);
        assertEquals(
                GasPockets.of(20, 30)
                        .minY(-40)
                        .maxY(0)
                        .biomes("#minecraft:is_forest")
                        .radius(2, 4)
                        .pressure(3000, 5000)
                        .volume(100, 100),
                gas.pockets());
        // The other fields are kept
        assertEquals(
                gas.pockets().maxY(10),
                edit(gas, "{ \"pockets\": { \"max_y\": 10 } }").pockets());
        assertEquals(List.of(), problems);
        assertEquals(
                gas.pockets(),
                edit(gas, "{ \"pockets\": { \"radius\": [4, 2] } }").pockets());
        assertEquals(
                gas.pockets(),
                edit(gas, "{ \"pockets\": { \"pressure\": 3000 } }").pockets());
        assertEquals(
                gas.pockets(),
                edit(gas, "{ \"pockets\": { \"radius\": [2, 40] } }").pockets());
        assertEquals(3, problems.size());
    }

    @Test
    void pocketsStayOutsideTheirHeight() {
        GasPockets deep = GasPockets.of(20, 30).maxY(0);
        assertEquals(20, deep.weight(true, 0, null));
        assertEquals(30, deep.weight(false, -50, null));
        assertEquals(0, deep.weight(true, 1, null));
        assertEquals(0, GasPockets.NONE.weight(true, 0, null));
    }

    @Test
    void derivedValuesFollowTheEdit() {
        GasType gas = edit(GasType.builder("calm").build(), "{ \"breathable\": false }");
        assertEquals(30, gas.birdReaction().seconds());
        assertEquals(0.5f, gas.smotherRatio());
        edit(gas, "{ \"lethality\": 5 }");
        assertEquals(5, gas.birdReaction().seconds());
        assertFalse(gas.breathable());
    }

    @Test
    void visibleHidesAndShows() {
        GasType gas = GasType.builder("ghost").invisible().build();
        assertNull(edit(gas, "{ \"density\": 1.1 }").look());
        assertEquals(GasLook.DEFAULT, edit(gas, "{ \"visible\": true }").look());
        assertNull(edit(gas, "{ \"visible\": false, \"color\": \"#FFFFFF\" }").look());
        assertEquals(1f, edit(gas, "{ \"color\": \"#FFFFFF\" }").look().red());
        assertEquals(List.of(), problems);
    }

    @Test
    void explosiveImpliesFlammable() {
        assertTrue(create("{ \"explosive\": 1 }").flammable());
        assertFalse(create("{ \"explosive\": 1, \"flammable\": false }").flammable());
        assertFalse(create("{ \"explosive\": 0 }").flammable());
    }

    @Test
    void badFieldsAreReportedAndSkipped() {
        GasType gas = create(
                """
                { "opacity": 2, "color": "purple", "density": "1", "breathable": "no", "colour": "#FFFFFF", "name": 5,
                  "bird": { "reaction": "angry" }, "effects": [ { "effect": "speed" } ], "pockets": { "sealed": 1.5, "oppen": 1 },
                  "toxicity": 0.5 }""");
        assertEquals(0.5f, gas.toxicity());
        assertEquals(GasLook.DEFAULT, gas.look());
        assertEquals(1f, gas.density());
        assertTrue(gas.breathable());
        assertEquals(List.of(), gas.effects());
        assertEquals(10, problems.size(), problems.toString());
        assertTrue(problems.contains("'opacity' must be a number between 0 and 1"), problems.toString());
        assertTrue(problems.contains("unknown field 'colour'"), problems.toString());
        assertTrue(problems.contains("unknown field 'pockets.oppen'"), problems.toString());
    }

    @Test
    void windCanClearTheGas() {
        assertEquals(
                GasEvaporation.whenCooledLessThan(2f, 100f).orInWindAbove(1.8f),
                create("{ \"evaporates\": { \"cooled_less_than\": 2, \"wind_above\": 1.8, \"seconds\": 100 } }")
                        .evaporation());
        GasEvaporation wind = create("{ \"evaporates\": { \"wind_above\": 2, \"seconds\": 60 } }")
                .evaporation();
        assertEquals(GasEvaporation.inWindAbove(2f, 60f), wind);
        assertEquals(List.of(), problems);
        assertEquals(0f, wind.lost(200f, -50f, 2f, 60f));
        assertEquals(0.5f, wind.lost(20f, 0f, 3f, 60f), 1e-5f);
        create("{ \"evaporates\": { \"seconds\": 60 } }");
        create("{ \"evaporates\": { \"above\": 20, \"cooled_less_than\": 2, \"wind_above\": 1 } }");
        assertEquals(2, problems.size(), problems.toString());
    }

    @Test
    void brokenJsonIsReported() {
        assertEquals(1f, create("{ \"density\": 1.2").density());
        create("[]");
        create("");
        create("{ \"density\": NaN }");
        assertEquals(4, problems.size(), problems.toString());
    }

    @Test
    void acceptsByteOrderMark() {
        assertEquals(1.2f, create("\uFEFF{ \"density\": 1.2 }").density());
        assertEquals(List.of(), problems);
    }

    @Test
    void fingerprintFollowsTheValues() {
        GasType gas = GasType.builder("a").density(1.2f).build();
        int before = gas.fingerprint();
        assertEquals(before, GasType.builder("a").density(1.2f).build().fingerprint());
        assertNotEquals(before, edit(gas, "{ \"opacity\": 0.4 }").fingerprint());
    }
}
