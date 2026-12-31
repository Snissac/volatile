package com.volatilelib.mod.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.volatilelib.mod.core.mc.DayClimate;
import com.volatilelib.mod.gas.IdList;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

class GasRuleJsonTest {
    private final List<String> problems = new ArrayList<>();

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    @Test
    void readsASource() {
        GasSource source = GasRuleJson.source(
                json(
                        """
                { "gas": "a:steam", "block": [ "a:reactor", "#a:hot" ], "volume": 300, "celsius": 120, "needs_sky": true }"""),
                problems);
        assertEquals(List.of(), problems);
        assertEquals(GasSource.Kind.BLOCK, source.kind());
        assertEquals(IdList.of("a:reactor", "#a:hot"), source.from());
        assertEquals("a:steam", source.gas());
        assertEquals(300, source.volume());
        assertEquals(100, source.heat());
        assertTrue(source.onlyWithSky());
    }

    @Test
    void zeroVolumeTurnsTheSourceOff() {
        GasSource off = GasRuleJson.source(json("{ \"gas\": \"a:b\", \"block\": \"a:b\", \"volume\": 0 }"), problems);
        assertEquals(List.of(), problems);
        assertEquals(0, off.volume());
        assertNull(GasRuleJson.source(json("{ \"gas\": \"a:b\", \"block\": \"a:b\", \"volume\": -1 }"), problems));
    }

    @Test
    void sourceNeedsOnePlaceGasAndVolume() {
        for (String bad : new String[] {
            "{ \"gas\": \"a:b\", \"volume\": 5 }",
            "{ \"block\": \"a:b\", \"volume\": 5 }",
            "{ \"gas\": \"a:b\", \"block\": \"a:b\" }",
            "{ \"gas\": \"a:b\", \"block\": [], \"volume\": 5 }",
            "{ \"gas\": \"a:b\", \"block\": \"Bad Id\", \"volume\": 5 }",
            "{ \"gas\": \"a:b\", \"block\": \"a:b\", \"fire\": \"a:b\", \"volume\": 5 }"
        }) {
            problems.clear();
            assertNull(GasRuleJson.source(json(bad), problems), bad);
            assertTrue(!problems.isEmpty(), bad);
        }
    }

    @Test
    void readsASurfaceWithConditions() {
        GasSource source = GasRuleJson.source(
                json(
                        """
                { "gas": "a:mist", "surface": "#minecraft:leaves", "volume": 20, "fill": 0.12, "height": 3, "cover": 0.7,
                  "when": { "cooled_by": 4, "colder_than": 15, "warmer_than": -10, "day_chance": 0, "hours": [20, 9], "wind": [1.8, 3],
                            "open_sky": true, "biomes": ["#minecraft:is_forest"] } }"""),
                problems);
        assertEquals(List.of(), problems);
        assertEquals(GasSource.Kind.SURFACE, source.kind());
        assertEquals(0.12f, source.fill());
        assertEquals(3, source.height());
        assertEquals(0.7f, source.cover());
        assertTrue(source.when().needsOpenSky());
        assertEquals(IdList.of("#minecraft:is_forest"), source.when().biomes());
        assertEquals(1.5f, source.when().strength(5f, 7f));
        assertEquals(0.5f, source.when().calm(2.4f), 1e-5f);
        assertEquals(0f, source.when().strength(5f, 3f));
        assertEquals(0f, source.when().strength(16f, 7f));
        assertTrue(!source.when().isDay(1L, 18000L, "a:mist"));
    }

    @Test
    void readsWhereTheGroundIsLow() {
        GasWhen when = GasRuleJson.source(
                        json(
                                "{ \"gas\": \"a:mist\", \"surface\": \"a:b\", \"volume\": 20, "
                                        + "\"when\": { \"min_y\": 40, \"max_y\": 100, \"valley\": [3, 6], \"valley_radius\": 24 } }"),
                        problems)
                .when();
        assertEquals(List.of(), problems);
        assertTrue(when.isHeight(40) && when.isHeight(100) && !when.isHeight(39) && !when.isHeight(101));
        assertTrue(when.readsGround());
        assertEquals(24, when.valleyRadius());
        assertEquals(1f, when.lowness(3f));
        assertEquals(1 / 3f, when.lowness(5f), 1e-6f);
        assertEquals(0f, when.lowness(6f));
        assertTrue(!GasWhen.always().readsGround() && GasWhen.always().isHeight(-2000));
        for (String bad : new String[] {
            "\"valley\": [6, 3]", "\"valley\": 3", "\"valley_radius\": 24", "\"valley\": [3, 6], \"valley_radius\": 200"
        }) {
            problems.clear();
            assertNull(
                    GasRuleJson.source(
                            json("{ \"gas\": \"a:b\", \"surface\": \"a:b\", \"volume\": 5, \"when\": { " + bad
                                    + " } }"),
                            problems),
                    bad);
            assertEquals(1, problems.size(), bad);
        }
    }

    @Test
    void drawsTheDaysByWeight() {
        GasSource source = GasRuleJson.source(
                json(
                        "{ \"gas\": \"a:mist\", \"surface\": \"a:b\", \"volume\": 20, \"height\": 3, \"fill\": 0.12, "
                                + "\"when\": { \"day_chance\": 0.25, \"rain_boost\": 2 }, \"days\": [ { \"weight\": 12, \"rain_weight\": 15, \"height\": 2 }, "
                                + "{ \"weight\": 9, \"rain_weight\": 20 }, { \"weight\": 4, \"rain_weight\": 15, \"height\": 5, \"gas\": \"a:thick\" } ] }"),
                problems);
        assertEquals(List.of(), problems);
        int days = 20000;
        for (boolean rain : new boolean[] {false, true}) {
            int[] seen = new int[6];
            for (long day = 0; day < days; day++) {
                GasSource today = source.today(7L, day * 24000L + 18000L, rain);
                seen[today == null ? 0 : today.height()]++;
                if (today != null) {
                    assertEquals(today.height() == 5 ? "a:thick" : "a:mist", today.gas());
                    assertEquals(0.12f, today.fill());
                    assertEquals(20, today.volume());
                }
            }
            assertEquals(rain ? 0.50 : 0.75, seen[0] / (double) days, 0.012);
            assertEquals(rain ? 0.15 : 0.12, seen[2] / (double) days, 0.012);
            assertEquals(rain ? 0.20 : 0.09, seen[3] / (double) days, 0.012);
            assertEquals(rain ? 0.15 : 0.04, seen[5] / (double) days, 0.012);
        }
    }

    @Test
    void daysOfOtherSourcesHaveNoLayer() {
        GasRuleJson.source(
                json("{ \"gas\": \"a:smoke\", \"burner\": \"a:b\", \"volume\": 20, \"days\": [ { \"height\": 2 } ] }"),
                problems);
        assertEquals(1, problems.size());
    }

    @Test
    void readsTheClimate() {
        assertEquals(
                new DayClimate.Edit(12f, null, null), GasRuleJson.climate(json("{ \"day_swing\": 12 }"), problems));
        assertEquals(List.of(), problems);
        assertEquals(
                new DayClimate.Edit(null, 3f, 4f),
                GasRuleJson.climate(
                        json("{ \"day_swing\": -1, \"day_variation\": 4, \"shade_cooling\": 3, \"x\": 1 }"), problems));
        assertEquals(2, problems.size());
    }

    @Test
    void wrongConditionDropsTheSource() {
        for (String when : new String[] {
            "{ \"cooled_by\": \"4\" }",
            "{ \"day_chance\": 25 }",
            "{ \"hours\": 20 }",
            "{ \"wind\": 2 }",
            "{ \"wind\": [3, 1] }",
            "{ \"day_chance\": \"a:unknown\" }",
            "{ \"full_after\": 0 }",
            "{ \"max_strength\": 0.5 }",
            "{ \"cold\": 1 }",
            "\"night\""
        }) {
            problems.clear();
            assertNull(
                    GasRuleJson.source(
                            json("{ \"gas\": \"a:b\", \"block\": \"a:b\", \"volume\": 5, \"when\": " + when + " }"),
                            problems),
                    when);
            assertTrue(!problems.isEmpty(), when);
        }
        problems.clear();
        GasRuleJson.source(json("{ \"gas\": \"a:b\", \"block\": \"a:b\", \"volume\": 5, \"fill\": 0.5 }"), problems);
        assertEquals(1, problems.size());
    }

    @Test
    void readsAReaction() {
        GasReaction reaction = GasRuleJson.reaction(
                json(
                        """
                { "gas": "a:smog", "blocks": "#minecraft:leaves", "seconds": 120, "min_fraction": 0.2, "becomes": "minecraft:air",
                  "drops": true, "consumes": 50, "releases": "a:oxygen", "grow": true }"""),
                problems);
        assertEquals(List.of(), problems);
        assertEquals(
                GasReaction.on("#minecraft:leaves")
                        .gas("a:smog")
                        .seconds(120)
                        .minFraction(0.2f)
                        .breaks()
                        .consumes(50)
                        .releases("a:oxygen")
                        .grows(),
                reaction);
    }

    @Test
    void rulesTakeBlockStates() {
        GasReaction reaction = GasRuleJson.reaction(
                json("{ \"blocks\": \"#minecraft:candles[lit=true]\", \"becomes\": \"[lit=false]\" }"), problems);
        assertEquals(GasReaction.on("#minecraft:candles[lit=true]").becomes("[lit=false]"), reaction);
        GasSource source = GasRuleJson.source(
                json("{ \"gas\": \"a:b\", \"block\": \"a:reactor[active=true]\", \"volume\": 5 }"), problems);
        assertEquals(IdList.ofBlocks("a:reactor[active=true]"), source.from());
        assertEquals(List.of(), problems);
        assertNull(GasRuleJson.source(
                json("{ \"gas\": \"a:b\", \"fluid\": \"a:oil[level=1]\", \"volume\": 5 }"), problems));
        assertNull(GasRuleJson.reaction(json("{ \"blocks\": \"minecraft:stone\", \"becomes\": \"[lit]\" }"), problems));
        assertEquals(3, problems.size(), problems.toString());
    }

    @Test
    void readsDucts() {
        assertEquals(
                GasDuct.vertical("#forge:chimneys", "!a:b"),
                GasRuleJson.duct(json("{ \"blocks\": [\"#forge:chimneys\", \"!a:b\"] }"), problems));
        assertEquals(
                GasDuct.axis("a:b"), GasRuleJson.duct(json("{ \"blocks\": \"a:b\", \"open\": \"axis\" }"), problems));
        assertEquals(
                GasDuct.connected("a:b"),
                GasRuleJson.duct(json("{ \"blocks\": \"a:b\", \"open\": \"connected\" }"), problems));
        assertEquals(
                GasDuct.sides(List.of(Direction.DOWN, Direction.NORTH), "a:b[facing=north]"),
                GasRuleJson.duct(
                        json("{ \"blocks\": \"a:b[facing=north]\", \"open\": [\"down\", \"north\"] }"), problems));
        assertEquals(
                6,
                GasRuleJson.duct(json("{ \"blocks\": \"a:b\", \"open\": \"all\" }"), problems)
                        .sides()
                        .size());
        assertEquals(List.of(), problems);
        for (String bad : new String[] {
            "{}",
            "{ \"blocks\": \"a:b\", \"open\": \"sideways\" }",
            "{ \"blocks\": \"a:b\", \"open\": [\"left\"] }",
            "{ \"blocks\": \"a:b\", \"open\": 3 }"
        }) {
            problems.clear();
            assertNull(GasRuleJson.duct(json(bad), problems), bad);
            assertEquals(1, problems.size(), bad);
        }
    }

    @Test
    void reactionNeedsBlocksAndSomethingToDo() {
        assertNull(GasRuleJson.reaction(json("{ \"becomes\": \"minecraft:dirt\" }"), problems));
        assertNull(GasRuleJson.reaction(json("{ \"blocks\": \"minecraft:stone\", \"drops\": true }"), problems));
        assertNull(GasRuleJson.reaction(json("{ \"blocks\": \"minecraft:stone\", \"becomes\": \"Dirt\" }"), problems));
        assertNull(GasRuleJson.reaction(
                json("{ \"blocks\": \"minecraft:stone\", \"gas\": \"Bad Id\", \"grow\": true }"), problems));
        assertEquals(5, problems.size(), problems.toString());
    }

    @Test
    void releasesNeedsConsumes() {
        GasRuleJson.reaction(
                json("{ \"blocks\": \"minecraft:stone\", \"becomes\": \"minecraft:dirt\", \"releases\": \"a:b\" }"),
                problems);
        assertEquals(1, problems.size());
    }
}
