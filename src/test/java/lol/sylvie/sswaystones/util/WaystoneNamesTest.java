/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.util;

import static lol.sylvie.sswaystones.util.WaystoneNames.MAX_LENGTH;
import static lol.sylvie.sswaystones.util.WaystoneNames.sanitize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

// What a player types is what everyone sees: no smuggled formatting, no line breaks, no overlong names
class WaystoneNamesTest {
    @Test
    void plainNamesAreUntouched() {
        assertEquals("Spawn Hub", sanitize("Spawn Hub"));
        assertEquals("Ünïcødé 村 ✦", sanitize("Ünïcødé 村 ✦"));
    }

    @Test
    void formattingCodesAreRemovedWithTheirCodeCharacter() {
        assertEquals("Fake Admin Stone", sanitize("§c§lFake §kAdmin§r Stone"));
        assertEquals("trailing", sanitize("trailing§"));
    }

    @Test
    void controlCharactersAreRemoved() {
        assertEquals("line oneline two", sanitize("line one\nline two"));
        assertEquals("tabbed", sanitize("tab\tbed"));
    }

    @Test
    void lengthIsCappedAfterCleaning() {
        String formatted = "§a".repeat(40) + "x".repeat(40);
        assertEquals("x".repeat(MAX_LENGTH), sanitize(formatted));
        assertEquals(MAX_LENGTH, sanitize("y".repeat(100)).length());
    }

    @Test
    void capNeverSplitsASurrogatePair() {
        String name = "a".repeat(MAX_LENGTH - 1) + "😀";
        assertEquals("a".repeat(MAX_LENGTH - 1), sanitize(name));
    }

    @Test
    void nullBecomesEmpty() {
        assertEquals("", sanitize(null));
    }

    @Test
    void invisibleAndReorderingCharactersAreRemoved() {
        // zero-width space, right-to-left override, isolates, line separator
        assertEquals("Spawn", sanitize("Sp\u200Bawn"));
        assertEquals("Spawn", sanitize("\u202ESpawn\u202C"));
        assertEquals("Spawn", sanitize("\u2066Sp\u2069awn\u2028"));
    }

    @Test
    void joinersSomeScriptsNeedAreKept() {
        assertEquals("\u0645\u06CC\u200C\u062E\u0648\u0627\u0647\u0645",
                sanitize("\u0645\u06CC\u200C\u062E\u0648\u0627\u0647\u0645"));
    }

    @Test
    void surroundingSpaceIsTrimmed() {
        assertEquals("Spawn Hub", sanitize("  Spawn Hub \u3000"));
    }

    @Test
    void aFormattingSignNeverLeavesHalfACharacterBehind() {
        // the sign used to take one UTF-16 unit with it and leave the other
        // half of an emoji in the name
        assertEquals("ab", sanitize("a§\uD83D\uDE00b"));
        assertEquals("ab", sanitize("a\uD83Db")); // a lone half is dropped too
    }

    @Test
    void theCapNeverSplitsACharacter() {
        String name = "x".repeat(MAX_LENGTH - 1) + "\uD83D\uDE00";
        assertEquals("x".repeat(MAX_LENGTH - 1), sanitize(name));
    }

    @Test
    void namesWithNothingVisibleAreBlank() {
        assertTrue(WaystoneNames.isBlank(null));
        assertTrue(WaystoneNames.isBlank(""));
        assertTrue(WaystoneNames.isBlank(sanitize("   ")));
        assertTrue(WaystoneNames.isBlank(sanitize("\u200B\u200B")));
        assertTrue(WaystoneNames.isBlank("\u3164\u2800 \u200D"));
        assertFalse(WaystoneNames.isBlank("Spawn"));
        assertFalse(WaystoneNames.isBlank("\u6751"));
    }
}
