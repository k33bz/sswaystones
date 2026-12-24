/*
  This file is licensed under the MIT License!
  https://github.com/sylvxa/sswaystones/blob/main/LICENSE
*/
package lol.sylvie.sswaystones.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import lol.sylvie.sswaystones.util.WaystoneNames;
import org.junit.jupiter.api.Test;

class LandmarksTest {
    private static final Path TEMPLATES = Path
            .of("src/main/resources/resourcepacks/wild_waystones/data/sswaystones/structure/wild");

    @Test
    void aKnownKindNamesTheWaystoneAfterThePlace() {
        assertEquals("Eventide Tower", Landmarks.of("wizard_tower").nameFor("Eventide"));
        assertEquals("Eventide Stones", Landmarks.of("stone_circle").nameFor("Eventide"));
        assertEquals("minecraft:sea_lantern", Landmarks.of("lighthouse").icon());
    }

    @Test
    void anUnknownKindIsStillALandmarkWithAPlainName() {
        assertTrue(Landmarks.isLandmark("some_pack:keep"));
        assertSame(Landmarks.GENERIC, Landmarks.of("some_pack:keep"));
        assertEquals("Eventide", Landmarks.of("some_pack:keep").nameFor("Eventide"));
        assertEquals("", Landmarks.of("some_pack:keep").icon());
    }

    @Test
    void noMarkerIsNoLandmark() {
        assertFalse(Landmarks.isLandmark(null));
        assertFalse(Landmarks.isLandmark(""));
        assertFalse(Landmarks.isLandmark("  "));
        assertSame(Landmarks.GENERIC, Landmarks.of(null));
    }

    // A waystone name is capped, and a suffix cut in half reads worse than none
    @Test
    void aNameTooLongForAWaystoneDropsTheSuffix() {
        String longWord = "x".repeat(WaystoneNames.MAX_LENGTH - 3);
        assertEquals(longWord, Landmarks.of("wizard_tower").nameFor(longWord));
        String fits = "x".repeat(WaystoneNames.MAX_LENGTH - " Tower".length());
        assertEquals(fits + " Tower", Landmarks.of("wizard_tower").nameFor(fits));
    }

    @Test
    void everyKindFitsAGeneratedNameAndHasOnePlaceholder() {
        for (Landmarks.Kind kind : Landmarks.KINDS) {
            assertEquals(1, kind.namePattern().split("%s", -1).length - 1, kind.id());
            assertTrue(kind.nameFor("Eventide").length() <= WaystoneNames.MAX_LENGTH, kind.id());
            assertTrue(kind.icon().startsWith("minecraft:"), kind.id());
        }
    }

    // The templates are written by scripts/build_structures.py, which keeps its
    // own list of kinds. A kind only one side knows is a waystone with a plain
    // name, or a row here that nothing generates
    @Test
    void theTemplatesAndThisTableNameTheSameKinds() throws IOException {
        Set<String> inTemplates = new TreeSet<>();
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".nbt")).toList())
                inTemplates.addAll(markers(file));
        }
        Set<String> known = Landmarks.KINDS.stream().map(Landmarks.Kind::id)
                .collect(Collectors.toCollection(TreeSet::new));
        assertEquals(known, inTemplates);
    }

    // Every string stored under the key "landmark": tag 8, the name, then the value
    private static List<String> markers(Path template) throws IOException {
        byte[] nbt;
        try (GZIPInputStream in = new GZIPInputStream(Files.newInputStream(template))) {
            nbt = in.readAllBytes();
        }
        byte[] key = "landmark".getBytes(StandardCharsets.UTF_8);
        List<String> found = new java.util.ArrayList<>();
        for (int i = 0; i + 3 + key.length + 2 <= nbt.length; i++) {
            if (nbt[i] != 8 || nbt[i + 1] != 0 || nbt[i + 2] != key.length)
                continue;
            if (!java.util.Arrays.equals(nbt, i + 3, i + 3 + key.length, key, 0, key.length))
                continue;
            int at = i + 3 + key.length;
            int length = ((nbt[at] & 0xFF) << 8) | (nbt[at + 1] & 0xFF);
            found.add(new String(nbt, at + 2, length, StandardCharsets.UTF_8));
        }
        return found;
    }
}
