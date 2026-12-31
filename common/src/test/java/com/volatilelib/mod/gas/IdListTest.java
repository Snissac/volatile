package com.volatilelib.mod.gas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.volatilelib.mod.core.platform.Platform;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class IdListTest {
    @Test
    void namesAreAcceptedAndExcluded() {
        assertTrue(IdList.of("a:x", "a:y").hasName("a:x"));
        assertFalse(IdList.of("a:x").hasName("a:z"));
        assertTrue(IdList.of("!a:x").hasName("a:z"));
        assertFalse(IdList.of("!a:x").hasName("a:x"));
        assertFalse(IdList.of("a:x", "!a:x").hasName("a:x"));
    }

    @Test
    void emptyIsEveryone() {
        assertSame(IdList.ANY, IdList.of());
        assertTrue(IdList.ANY.hasName("a:x"));
    }

    @Test
    void idsLeaveTagsOut() {
        assertEquals(
                List.of(Platform.id("minecraft:cow"), Platform.id("minecraft:pig")),
                IdList.of("cow", "#minecraft:raiders", "!minecraft:pig").ids());
    }

    @Test
    void onlyBlockListsTakeStates() {
        assertEquals(
                List.of(Platform.id("minecraft:wheat")),
                IdList.ofBlocks("minecraft:wheat[age=7]", "#minecraft:candles[lit=true]")
                        .ids());
        assertThrows(IllegalArgumentException.class, () -> IdList.of("minecraft:wheat[age=7]"));
        for (String bad : new String[] {
            "a:b[", "a:b[]", "a:b[lit]", "a:b[lit=true", "a:b[lit=true,]", "a:b[lit=true]x", "[lit=true]"
        }) {
            assertThrows(IllegalArgumentException.class, () -> IdList.ofBlocks(bad), bad);
        }
    }

    @Test
    void readsTheState() {
        assertEquals(
                new BlockText("a:b", Map.of("lit", "true", "facing", "north")),
                BlockText.of("a:b[lit=true, facing = north]"));
        assertEquals(new BlockText("", Map.of("lit", "false")), BlockText.of("[lit=false]"));
        assertEquals(new BlockText("a:b", Map.of()), BlockText.of("a:b"));
    }

    @Test
    void badEntriesAreRefused() {
        for (String bad : new String[] {"", "#", "!", "Cow", "a:b:c", "#!a:b"}) {
            assertThrows(IllegalArgumentException.class, () -> IdList.of(bad), bad);
        }
    }
}
