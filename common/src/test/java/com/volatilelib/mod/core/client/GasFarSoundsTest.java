package com.volatilelib.mod.core.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class GasFarSoundsTest {
    private static final String ASSETS = "/assets/volatile_lib/";

    private static JsonObject json(String path) throws IOException {
        try (var in = GasFarSoundsTest.class.getResourceAsStream(ASSETS + path)) {
            assertNotNull(in, path);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
                    .getAsJsonObject();
        }
    }

    private static JsonObject first(JsonObject sounds, String event) {
        return sounds.getAsJsonObject(event).getAsJsonArray("sounds").get(0).getAsJsonObject();
    }

    @Test
    void farStartsAtHalfTheReach() {
        assertFalse(GasFarSounds.isFar(32 * 32, 64));
        assertTrue(GasFarSounds.isFar(33 * 33, 64));
        assertFalse(GasFarSounds.isFar(20 * 20, 40));
        assertTrue(GasFarSounds.isFar(21 * 21, 40));
    }

    @Test
    void everySoundHasItsFileAndSubtitle() throws IOException {
        JsonObject sounds = json("sounds.json");
        JsonObject lang = json("lang/en_us.json");
        for (String event : sounds.keySet()) {
            assertTrue(lang.has(sounds.getAsJsonObject(event).get("subtitle").getAsString()), event);
            for (var entry : sounds.getAsJsonObject(event).getAsJsonArray("sounds")) {
                String file = entry.getAsJsonObject().get("name").getAsString().replace("volatile_lib:", "");
                assertNotNull(getClass().getResource(ASSETS + "sounds/" + file + ".ogg"), file);
            }
        }
    }

    @Test
    void windAndExplosionHaveAFarVersionWithTheSameReach() throws IOException {
        JsonObject sounds = json("sounds.json");
        for (String event : new String[] {"gas.leak.wind", "gas.explosion"}) {
            assertEquals(
                    first(sounds, event).get("attenuation_distance").getAsInt(),
                    first(sounds, event + GasFarSounds.FAR)
                            .get("attenuation_distance")
                            .getAsInt(),
                    event);
        }
    }
}
